#!/usr/bin/env python3
"""Applies the lot E catalog review to a local database through the Aldebaran API (lot E bis).

The review files (``docs-private/catalogue/revue-wods``, ``revue-mouvements-muscles``), the
translation table of free sentences and the decisions overlay are git-ignored: the catalog never
enters the repository. This script only knows their shape (``review_wods``, ``review_movements``).

Everything is written through the API, so every WOD and movement passes the service's validation
(``FormatProfiles``, ``CatalogRules``, ``WodModelRules``): a refused entry is reported and skipped.
The only SQL writes are the muscle joint actions, which the API does not edit. Reads (ids, titles,
scores) go through ``docker exec <container> psql`` like ``generate_catalog.py``.

Steps (run in this order; each one prints a report and writes it next to the review files):

    convert   converts the review WODs to requests, offline (no login)
    check     previews every converted WOD (``POST /aldebaran/wods/preview``, nothing written);
              signs in with a demo account (password from ``GET /antares/auth/demo``)
    apply     writes, after a pg_dump backup and the user's yes: muscles, movements, then the WOD
              updates (in place, code kept), the additions, then the links between WODs; signs in
              with the platform admin's address, the password typed in the terminal (getpass)
    compare   compares the review files with the database again (what is still different)

Usage, from ``aldebaran-training`` (the dev server ``npm start`` proxies the API on :4200)::

    python3 tools/catalog/apply_review.py convert
    python3 tools/catalog/apply_review.py check --demo-email coach.sparta@demo.test
    python3 tools/catalog/apply_review.py apply --email <admin address> [--only movements|wods|follows]
    python3 tools/catalog/apply_review.py compare
"""

from __future__ import annotations

import argparse
import getpass
import glob
import copy
import json
import subprocess
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

from review_movements import MovementConverter, request_from_response  # noqa: E402
from review_wods import UNIT_SYMBOL, Converter  # noqa: E402

ROOT = Path(__file__).resolve().parents[3]
PRIVATE = ROOT / "docs-private"
WOD_REVIEW = PRIVATE / "catalogue/revue-wods"
MOVEMENT_REVIEW = PRIVATE / "catalogue/revue-mouvements-muscles"
WORK = PRIVATE / "catalogue-perenne/application"
TRANSLATIONS = WORK / "traductions-standards.json"
OVERLAY = WORK / "surcharges-mouvements.json"
LINKS = WORK / "liens-wods.json"
REQUESTS = WORK / "requetes-wods.json"
CORRECTIONS = WORK / "corrections-wods.json"
LOAD_POSITIONS = {"FRONT_RACK", "OVERHEAD", "BEHIND_THE_NECK", "BACK_RACK", "BEAR_HUG", "ZERCHER", "ON_SHOULDER",
                  "OVER_SHOULDER", "GOBLET", "FARMERS_CARRY"}
SCHEMA = "aldebaran"


# --- Database (reads, and the muscle joint actions) ------------------------------------------


class Database:
    def __init__(self, container: str):
        self.container = container

    def run(self, sql: str) -> str:
        command = ["docker", "exec", "-i", self.container, "sh", "-c",
                   'psql -X -q -At -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"']
        result = subprocess.run(command, input=sql, capture_output=True, text=True, check=False)
        if result.returncode != 0:
            sys.exit(f"psql failed: {result.stderr.strip()}")
        return result.stdout

    def json(self, sql: str):
        return json.loads(self.run(f"SELECT COALESCE(json_agg(t), '[]') FROM ({sql}) t;") or "null")

    def movement_ids(self) -> dict[str, int]:
        return {r["name"]: r["id"] for r in self.json(f"SELECT id, name FROM {SCHEMA}.movements")}

    def muscle_ids(self) -> dict[str, int]:
        return {r["code"]: r["id"] for r in self.json(f"SELECT id, code FROM {SCHEMA}.muscles")}

    def public_wods(self) -> dict[str, dict]:
        rows = self.json(
            f"SELECT w.id, w.title, w.code, "
            f"(SELECT count(*) FROM {SCHEMA}.scores s WHERE s.wod_id = w.id) AS scores, "
            f"(SELECT count(*) FROM {SCHEMA}.wods c WHERE c.source_wod_id = w.id) AS copies, "
            f"(SELECT count(*) FROM {SCHEMA}.session_blocks b WHERE b.wod_id = w.id) AS blocks "
            f"FROM {SCHEMA}.wods w WHERE w.is_public AND w.gym_id IS NULL")
        return {r["title"]: r for r in rows}


# --- API ------------------------------------------------------------------------------------


class ApiError(Exception):
    def __init__(self, status: int, body: str):
        super().__init__(f"HTTP {status}: {body[:500]}")
        self.status = status
        self.body = body


class Api:
    """A signed-in session on the local API (cookies and the XSRF token, like Sirius)."""

    def __init__(self, base_url: str):
        self.base = base_url.rstrip("/")
        # Cookies kept by hand: the local API sets Secure cookies that a browser sends to
        # localhost but the standard cookie jar does not
        self.cookies: dict[str, str] = {}

    def xsrf(self) -> str | None:
        return self.cookies.get("XSRF-TOKEN")

    def keep_cookies(self, headers):
        for header in headers.get_all("Set-Cookie") or []:
            name, _, rest = header.partition("=")
            value = rest.split(";", 1)[0]
            if value:
                self.cookies[name.strip()] = value
            else:
                self.cookies.pop(name.strip(), None)

    def call(self, method: str, path: str, body=None):
        # The local Traefik allows 100 API requests a minute: wait and retry when it says so
        for _ in range(30):
            try:
                return self.send(method, path, body)
            except ApiError as error:
                if error.status != 429:
                    raise
                time.sleep(2)
        raise ApiError(429, "rate limit")

    def send(self, method: str, path: str, body=None):
        data = json.dumps(body).encode() if body is not None else None
        request = urllib.request.Request(self.base + path, data=data, method=method)
        request.add_header("Accept", "application/json")
        if data is not None:
            request.add_header("Content-Type", "application/json")
        token = self.xsrf()
        if token and method != "GET":
            request.add_header("X-XSRF-TOKEN", token)
        if self.cookies:
            request.add_header("Cookie", "; ".join(f"{k}={v}" for k, v in self.cookies.items()))
        try:
            with urllib.request.urlopen(request) as response:
                self.keep_cookies(response.headers)
                raw = response.read().decode()
                return json.loads(raw) if raw else None
        except urllib.error.HTTPError as error:
            self.keep_cookies(error.headers)
            raise ApiError(error.code, error.read().decode(errors="replace")) from None

    def sign_in(self, email: str, password: str):
        try:
            self.call("GET", "/antares/auth/demo")  # sets the XSRF cookie
        except ApiError:
            pass
        user = self.call("POST", "/antares/auth/login", {"email": email, "password": password})
        print(f"Connecté : {user.get('email', email)}")

    def demo_password(self) -> str:
        return self.call("GET", "/antares/auth/demo")["password"]


# --- Review files ---------------------------------------------------------------------------


def review_wods() -> list[tuple[str, dict]]:
    out = []
    for path in sorted(glob.glob(str(WOD_REVIEW / "*.json"))):
        for wod in json.loads(Path(path).read_text())["wods"]:
            out.append((Path(path).stem, wod))
    return out


def review_movements() -> tuple[list[dict], dict]:
    movements, muscles = [], {}
    for path in sorted(glob.glob(str(MOVEMENT_REVIEW / "*.json"))):
        data = json.loads(Path(path).read_text())
        movements.extend(data.get("movements") or [])
        if "muscles" in data:
            muscles = data
    return movements, muscles


def load(path: Path, default):
    return json.loads(path.read_text()) if path.exists() else default


def write_report(name: str, lines: list[str]):
    path = WORK / name
    path.write_text("\n".join(lines) + "\n")
    print(f"Rapport : {path}")


# --- convert ---------------------------------------------------------------------------------


def convert(_args):
    converter = Converter(load(TRANSLATIONS, {}))
    corrections = load(CORRECTIONS, {})
    entries, report = [], ["# Conversion des WODs de la revue", ""]
    for lot, wod in review_wods():
        if wod["action"] not in ("add", "update"):
            continue
        result = converter.convert(wod)
        correct(result.request, corrections.get(wod["title"]), result.problems)
        entries.append({
            "lot": lot, "action": wod["action"], "title": wod["title"],
            "previousTitle": wod.get("previousTitle"), "request": result.request,
            "follows": result.follows,
        })
        for problem in result.problems:
            report.append(f"- {wod['title']} : {problem}")
    REQUESTS.write_text(json.dumps(entries, ensure_ascii=False, indent=1))
    print(f"{len(entries)} WODs convertis -> {REQUESTS}")
    write_report("rapport-conversion.md", report + ["", f"{len(report) - 2} point(s)."])


def merge(target: dict, values: dict):
    for key, value in values.items():
        if isinstance(value, dict) and isinstance(target.get(key), dict):
            merge(target[key], value)
        else:
            target[key] = value


def correct(request: dict, correction: dict | None, problems: list[str]):
    """Per-title corrections decided while applying the review (corrections-wods.json): values
    merged into the request, lines by order, lines removed, standards added."""
    if not correction:
        return
    merge(request, correction.get("request") or {})
    by_order = {str(line["orderIndex"]): line for line in request["movements"]}
    for order, values in (correction.get("lines") or {}).items():
        merge(by_order[order], values)
    removed = {int(o) for o in correction.get("removeLines") or []}
    request["movements"] = [line for line in request["movements"] if line["orderIndex"] not in removed]
    for i, line in enumerate(request["movements"], start=1):
        line["orderIndex"] = i
    if correction.get("standardEn"):
        add_standard(request["rules"], correction["standardEn"], correction["standardFr"])
    problems.append(f"corrigé : {correction.get('_why', '')}")


def resolve(request: dict, movement_ids: dict[str, int], problems: list[str]) -> dict:
    """The request with movement names replaced by ids (the API takes ids)."""
    out = json.loads(json.dumps(request))
    for line in out["movements"]:
        name = line.pop("movementName")
        line["movementId"] = movement_ids.get(name)
        if line["movementId"] is None:
            problems.append(f"mouvement inconnu : {name}")
        if line.get("scaled"):
            scaled_name = line["scaled"].pop("movementName")
            line["scaled"]["movementId"] = movement_ids.get(scaled_name)
            if line["scaled"]["movementId"] is None:
                problems.append(f"mouvement Scaled inconnu : {scaled_name}")
    return out


# --- Fitting to the format (as Sirius' fitProfile) --------------------------------------------

# Request fields of each format field (FormatProfiles.filledFields)
FIELDS = {
    "ROUNDS": [("rounds",)], "REST": [("restSeconds",), ("rules", "restAsNeeded")],
    "WORK": [("workSeconds",)], "TIME_CAP": [("timeCapSeconds",), ("rules", "timeCapSecondsFemale")],
    "EMOM_INTERVAL": [("emomInterval",)], "EMOM_ROUNDS": [("emomRounds",)],
    "LADDER": [("ladderStart",), ("ladderStep",)], "LADDER_END": [("rules", "ladderEnd")],
    "REPS_PER_ROUND": [("repsPerRound",), ("rules", "repsPerRoundFemale")],
    "REP_MAX": [("repMax",)], "ATTEMPTS": [("rules", "attemptsPerLift")],
}


def fit(request: dict, profiles: dict, advancing: dict[str, bool], problems: list[str]):
    """Cuts a converted WOD to what its format takes; what is dropped is reported."""
    rules = request["rules"]
    restructure(request)
    profile = profiles.get(f"{request['wodType']}:{request.get('structure')}")
    if profile:
        allowed = set(profile["allowedFields"]) | set(profile["requiredFields"])
        carry_over(request, allowed, profile, problems)
        for field, paths in FIELDS.items():
            if field in allowed:
                continue
            for path in paths:
                holder = rules if path[0] == "rules" else request
                key = path[-1]
                if holder.get(key) not in (None, False):
                    problems.append(f"{key} = {holder[key]!r} retiré (le format ne le prend pas)")
                    holder[key] = False if key == "restAsNeeded" else None
        for field in profile["requiredFields"]:
            if not any((rules if p[0] == "rules" else request).get(p[-1]) for p in FIELDS.get(field, [])):
                problems.append(f"champ {field} requis par le format, absent de la revue")
    # An imposed composition counts every member: the other sex fills the team
    size = request.get("teamSize")
    if size and (rules.get("teamMen") is None) != (rules.get("teamWomen") is None):
        if rules.get("teamMen") is None:
            rules["teamMen"] = size - rules["teamWomen"]
        else:
            rules["teamWomen"] = size - rules["teamMen"]
    lines = request["movements"]
    if request["wodType"] == "FOR_LOAD" and request.get("structure") == "MAX":
        ladder_of_bars(request, problems)
        lines = request["movements"]
        # A team max has no split
        if size:
            for line in lines:
                line["teamSplit"] = None
        if len(lines) == 1 and request["scoreType"] == "LOAD":
            # One lift: the best load (a team adds its members' bests, teamScoreMode)
            request["scoreType"] = "WEIGHT"
        if request.get("repMax") and (size or len(lines) > 1):
            # Without N the reps are the line's: N on each line, the attempts are not sets
            for line in lines:
                if not str(line.get("repsScheme") or "").strip():
                    line["repsScheme"] = str(request["repMax"])
            problems.append(f"repMax = {request['repMax']} retiré, reporté sur les lignes (équipe ou plusieurs lignes)")
            request["repMax"] = None
        for line in lines:
            if line.get("sets"):
                problems.append(f"sets = {line['sets']} retiré ({line['movementName']} : un max n'a pas de séries)")
                line["sets"] = None
    profile = profiles.get(f"{request['wodType']}:{request.get('structure')}")
    if profile:
        for line in lines:
            if "TIME" not in profile["quantities"] and line.get("durationSeconds") \
                    and request["wodType"] == "FOR_LOAD":
                # A strength window (Dragon: a 4RM within 4 min): the line's standard says it
                add_standard(line["rules"], f"Within {minutes(line['durationSeconds'])}.",
                             f"En {minutes(line['durationSeconds'])} maximum.")
                problems.append(f"durée de ligne en standard ({line['movementName']} {line['durationSeconds']} s)")
                line["durationSeconds"] = None
            if "TIME" not in profile["quantities"] and line.get("durationSeconds"):
                problems.append(f"durée de ligne retirée ({line['movementName']} {line['durationSeconds']} s)")
                line["durationSeconds"] = None
            if profile["lineReps"] == "NONE" and line.get("repsScheme") not in (None, "max", "MAX"):
                problems.append(f"reps de ligne retirées ({line['movementName']} {line['repsScheme']})")
                line["repsScheme"] = None
    for line in request["movements"]:
        if request.get("teamMode") == "SYNCHRO" and line.get("teamSplit") in ("EACH", "EACH_IN_TURN"):
            # In synchro every athlete works at once (WodModelRules.splitFits)
            line["teamSplit"] = "TOGETHER"
        if "WORM" in (line.get("equipment") or []) and line["movementName"] in ("Lunge", "Squat") \
                and not set(line.get("techniques") or []) & LOAD_POSITIONS:
            # A worm rides on the shoulders (D248)
            line["techniques"] = sorted(set(line.get("techniques") or []) | {"ON_SHOULDER"})
            problems.append(f"{line['movementName']} au worm : position ON_SHOULDER")
        line_rules = line["rules"]
        if "ALTERNATING" in (line.get("techniques") or []) and not line.get("weight") \
                and not line.get("equipment"):
            # ALTERNATING is a load technique (arms with bells): legs alternating is the standard
            line["techniques"] = [t for t in line["techniques"] if t != "ALTERNATING"]
            line_rules["standardEn"] = "\n".join(t for t in (line_rules.get("standardEn"), "Alternating legs.") if t)
            line_rules["standardFr"] = "\n".join(t for t in (line_rules.get("standardFr"), "En alternant les jambes.") if t)
            problems.append(f"{line['movementName']} : ALTERNATING sans charge → standard")
        name = line.get("movementName")
        if line_rules.get("repDistance") and not advancing.get(name, True):
            # The movement is measured in distance itself: a rep's length is a standard
            text = f"1 rep = {line_rules['repDistance']:g} {UNIT_SYMBOL.get(line_rules.get('repDistanceUnit'), '')}".strip()
            line_rules["standardEn"] = "\n".join(t for t in (line_rules.get("standardEn"), text + ".") if t)
            line_rules["standardFr"] = "\n".join(t for t in (line_rules.get("standardFr"), text + ".") if t)
            line_rules["repDistance"] = line_rules["repDistanceUnit"] = None


def add_standard(rules: dict, en: str, fr: str):
    rules["standardEn"] = "\n".join(t for t in (rules.get("standardEn"), en) if t)
    rules["standardFr"] = "\n".join(t for t in (rules.get("standardFr"), fr) if t)


def minutes(seconds: int) -> str:
    """A duration written as on a whiteboard: "4 min", "1:30 min"."""
    return f"{seconds // 60} min" if seconds % 60 == 0 else f"{seconds // 60}:{seconds % 60:02d} min"


def carry_over(request: dict, allowed: set[str], profile: dict, problems: list[str]):
    """Moves a value the format keeps elsewhere instead of dropping it (D253).

    An EMOM in intervals counts its rounds in emomRounds (Fight Gone Bad: 3), an ascending For Time ladder
    its last rung (Leehan: 7 rungs of 6), a max-reps AMRAP of one line its duration on the line (Open 12.1:
    7 min of burpees).
    """
    rules = request["rules"]
    rounds = request.get("rounds")
    if rounds and "ROUNDS" not in allowed:
        if "EMOM_ROUNDS" in allowed and not request.get("emomRounds") \
                and request.get("structure") != "CLASSIC":
            request["emomRounds"] = rounds
            request["rounds"] = None
            problems.append(f"rounds = {rounds} reporté en emomRounds")
        elif "LADDER_END" in allowed and request.get("ladderStart") and request.get("ladderStep") \
                and not rules.get("ladderEnd"):
            rules["ladderEnd"] = request["ladderStart"] + (rounds - 1) * request["ladderStep"]
            request["rounds"] = None
            problems.append(f"rounds = {rounds} reporté en dernier barreau {rules['ladderEnd']}")
    cap = request.get("timeCapSeconds")
    lines = [line for line in request["movements"] if (line.get("segment") or "MAIN") == "MAIN"]
    if cap and "TIME_CAP" not in allowed and "TIME" in profile["quantities"] and len(lines) == 1 \
            and not lines[0].get("durationSeconds") \
            and str(lines[0].get("repsScheme") or "").strip().lower() in ("", "max"):
        lines[0]["durationSeconds"] = cap
        request["timeCapSeconds"] = None
        problems.append(f"timeCapSeconds = {cap} reporté en durée de la ligne {lines[0]['movementName']}")


def restructure(request: dict):
    """Structures the review names loosely, fitted to the format profiles (as the catalog writes
    them already: Lynne = AMRAP max reps x 5, T.J. = For Time single, Nukes = AMRAP with blocks)."""
    rules, lines, blocks = request["rules"], request["movements"], request.get("blocks") or []
    if request["wodType"] == "FOR_QUALITY" and request.get("structure") == "MAX" \
            and request.get("scoreType") == "REPS" and len(lines) > 1 \
            and all(str(line.get("repsScheme") or "").lower() == "max" for line in lines):
        # Max sets of several movements, scored in reps: rounds of max sets
        request["wodType"], request["structure"] = "AMRAP", "MAX_REPS"
    if request["wodType"] == "EMOM" and request.get("structure") in ("EVERY_MINUTE", "EVERY_X") \
            and request.get("scoreType") == "REPS":
        # Reps counted in each interval: work intervals of the interval's length
        request["structure"] = "INTERVALS"
        request["workSeconds"] = request.get("emomInterval") or 60
        request["emomInterval"] = None
    if request["wodType"] == "FOR_TIME" and request.get("structure") == "LADDER" \
            and not request.get("ladderStart") and not request.get("repScheme"):
        schemes = [str(line.get("repsScheme") or "").split("-") for line in lines]
        if all(len(sc) == len(schemes[0]) > 1 for sc in schemes):
            # Rungs written per line: the rungs one after the other
            request["structure"] = "CHIPPER"
            request["movements"] = lines = [
                dict(copy.deepcopy(line), repsScheme=scheme[rung])
                for rung in range(len(schemes[0])) for line, scheme in zip(lines, schemes)
            ]
            for i, line in enumerate(lines, start=1):
                line["orderIndex"] = i
    if request["wodType"] == "AMRAP" and request.get("structure") == "MAX_REPS" and blocks:
        # Max reps in windows: one AMRAP window per block
        request["structure"] = "ROUNDS"
    if request["wodType"] == "AMRAP" and not request.get("timeCapSeconds") and blocks \
            and all(b.get("timeCapSeconds") for b in blocks):
        # The whole duration: the windows and the rests between them
        request["timeCapSeconds"] = sum(b["timeCapSeconds"] + (b.get("restAfterSeconds") or 0)
                                        for b in blocks)
    if request["wodType"] == "FOR_TIME" and request.get("structure") == "ROUNDS" \
            and not request.get("rounds") and not blocks:
        # Repeated until a total (T.J.): a single max set until the total
        request["structure"] = "SINGLE"
    if request.get("teamSize") and rules.get("relayHandover") == "EVERY_ROUND" \
            and not request.get("rounds"):
        rules["relayHandover"] = None
        add_standard(rules, "The athletes take over after every round.",
                     "Les athlètes se relaient à chaque tour.")
    if request.get("teamSize") and rules.get("teamScoreMode") == "SUM_OF_MEMBER_BESTS" \
            and request.get("scoreType") not in ("WEIGHT", "LOAD"):
        rules["teamScoreMode"] = None
        add_standard(rules, "Team score: the sum of each athlete's best.",
                     "Score d'équipe : la somme des meilleurs résultats de chaque athlète.")
    if request["wodType"] == "FOR_LOAD" and request.get("structure") == "MAX" \
            and request.get("scoreType") == "WEIGHT" and len(lines) > 1 \
            and not ladder_shape(lines):
        # Several maxes (or a max after a buy-in): their total
        request["scoreType"] = "LOAD"
    if request["wodType"] == "AMRAP" and request.get("structure") == "MAX_REPS":
        if request.get("teamSize"):
            # A max set is done alone; as a team it is an AMRAP of that one line
            request["structure"] = "ROUNDS"
        elif not request.get("rounds"):
            request["rounds"] = 1
    if request["wodType"] == "FOR_TIME" and request.get("structure") == "ROUNDS" \
            and not request.get("rounds") and request.get("blocks"):
        # Rounds counted per block: the blocks hold them
        request["structure"] = "CHIPPER"


def ladder_shape(lines: list[dict]) -> bool:
    """Three bars or more of one lift, one rep each."""
    return len(lines) >= 3 and len({line["movementName"] for line in lines}) == 1 \
        and all((line.get("repsScheme") or "1") == "1" for line in lines)


def ladder_of_bars(request: dict, problems: list[str]):
    """A max climbed bar after bar (a lift ladder: one rep per bar, each heavier) is one N RM line;
    the loads of the bars go in the standard."""
    lines = request["movements"]
    if request["scoreType"] != "WEIGHT" or not ladder_shape(lines):
        return
    loads = []
    for line in lines:
        if line.get("weight") is not None:
            load = f"{line['weight']:g}"
            if line.get("weightFemale") not in (None, line["weight"]):
                load += f"/{line['weightFemale']:g}"
            loads.append(load)
    unit = UNIT_SYMBOL.get(lines[0].get("weightUnit"), "")
    first = dict(lines[0], weight=None, weightFemale=None, weightUnit=None, repsScheme="1")
    request["movements"] = [first]
    request["repMax"] = 1
    rules = request["rules"]
    if loads:
        add_standard(rules, f"Bar after bar: {', '.join(loads)} {unit}.".replace(" .", "."),
                     f"Barre après barre : {', '.join(loads)} {unit}.".replace(" .", "."))
    problems.append(f"échelle de {len(lines)} barres réduite à une ligne 1RM, charges en standard")


def reference(api: Api, db: Database):
    profiles = api.call("GET", "/aldebaran/wods/reference-data")["formatProfiles"]
    advancing = {r["name"]: r["advancing"] for r in db.json(f"SELECT name, advancing FROM {SCHEMA}.movements")}
    return profiles, advancing


# --- check -----------------------------------------------------------------------------------


def sign_in(args) -> Api:
    api = Api(args.base_url)
    if getattr(args, "demo_email", None):
        api.sign_in(args.demo_email, api.demo_password())
    else:
        api.sign_in(args.email, getpass.getpass(f"Mot de passe de {args.email} : "))
    return api


def check(args):
    db = Database(args.container)
    api = sign_in(args)
    movement_ids = db.movement_ids()
    profiles, advancing = reference(api, db)
    entries = load(REQUESTS, [])
    report, refused = ["# Vérification des WODs convertis (POST /wods/preview)", ""], 0
    for entry in entries:
        problems: list[str] = []
        fitted: list[str] = []
        fit(entry["request"], profiles, advancing, fitted)
        if fitted:
            report.append(f"- {entry['title']} (ajusté) : " + " ; ".join(fitted))
        request = resolve(entry["request"], movement_ids, problems)
        if problems:
            refused += 1
            report.append(f"- **{entry['title']}** : " + " ; ".join(problems))
            continue
        try:
            preview = api.call("POST", "/aldebaran/wods/preview", request)
            advisories = preview.get("advisories") or []
            if advisories and args.advisories:
                report.append(f"- {entry['title']} (à vérifier) : "
                              + " ; ".join(a.get("code", str(a)) for a in advisories))
        except ApiError as error:
            refused += 1
            report.append(f"- **{entry['title']}** : {error_detail(error)}")
    report += ["", f"{refused} refusé(s) sur {len(entries)}."]
    print(f"{refused} refusé(s) sur {len(entries)}")
    write_report("rapport-verification.md", report)


def error_detail(error: ApiError) -> str:
    try:
        body = json.loads(error.body)
        return f"{error.status} {body.get('detail') or body.get('title') or body}"
    except ValueError:
        return str(error)


# --- apply -----------------------------------------------------------------------------------


def apply(args):
    db = Database(args.container)
    api = sign_in(args)
    report = ["# Application de la revue", ""]
    only = args.only
    if only in (None, "muscles"):
        apply_muscles(db, api, report)
    if only in (None, "movements"):
        apply_movements(db, api, report)
    if only in (None, "wods"):
        reset_demo_scores(db, api, report)
        apply_wods(db, api, report)
    if only in (None, "follows"):
        apply_follows(db, api, report)
    write_report("rapport-application.md", report)


def apply_muscles(db: Database, api: Api, report: list[str]):
    _, data = review_movements()
    ids = db.muscle_ids()
    current = {m["id"]: m for m in api.call("GET", "/aldebaran/muscles")}
    report.append("## Muscles")
    for muscle in data.get("muscles") or []:
        if muscle["action"] != "update":
            continue
        mid = ids.get(muscle["code"])
        base = current.get(mid)
        if base is None:
            report.append(f"- {muscle['code']} : absent de la base")
            continue
        request = {
            "medicalName": base["medicalName"], "region": base["region"],
            "parentId": (base.get("parent") or {}).get("id") if isinstance(base.get("parent"), dict)
            else base.get("parentId"),
            "commonNameEn": muscle.get("commonNameEn") or base.get("commonNameEn"),
            "commonNameFr": muscle.get("commonNameFr") or base.get("commonNameFr"),
            "descriptionEn": muscle.get("descriptionEn") or base.get("descriptionEn"),
            "descriptionFr": muscle.get("descriptionFr") or base.get("descriptionFr"),
            "imageUrl": base.get("imageUrl"),
        }
        try:
            api.call("PUT", f"/aldebaran/muscles/{mid}", request)
        except ApiError as error:
            report.append(f"- {muscle['code']} : {error_detail(error)}")
    # Joint actions: added only (the review adds, it never removes), not editable through the API
    values = []
    for muscle in data.get("muscles") or []:
        mid = ids.get(muscle["code"])
        for action in muscle.get("jointActions") or []:
            name = action if isinstance(action, str) else action.get("action")
            values.append(f"({mid}, '{name}')")
    if values:
        db.run(f"INSERT INTO {SCHEMA}.muscle_joint_actions (muscle_id, action) VALUES "
               + ", ".join(values) + " ON CONFLICT DO NOTHING;")
    report.append(f"- actions articulaires : {len(values)} lues, ajoutées si absentes")
    for remark in data.get("movementRemarks") or []:
        report.append(f"- remarque ({remark['movement']}) : {remark['remark']}")


def apply_movements(db: Database, api: Api, report: list[str]):
    movements, _ = review_movements()
    overlay = {k: v for k, v in load(OVERLAY, {}).items() if not k.startswith("_")}
    report.append("## Mouvements")
    # Additions first: a later movement may name it as a component
    ordered = sorted(movements, key=lambda m: m["action"] != "add")
    names = {m["name"] for m in movements}
    ordered += [{"name": name, "action": "update"} for name in overlay if name not in names]
    for entry in ordered:
        if entry["action"] not in ("add", "update", "ok") or entry.get("mergeInto"):
            continue
        if entry["action"] == "ok" and entry["name"] not in overlay:
            continue
        movement_ids = db.movement_ids()
        converter = MovementConverter(db.muscle_ids(), movement_ids, overlay)
        problems: list[str] = []
        # A movement renamed by a migration (D245) is found by its new name
        mid = movement_ids.get(entry["name"]) or movement_ids.get(entry.get("newName"))
        try:
            if entry["action"] == "add":
                if mid is not None:
                    report.append(f"- {entry['name']} : existe déjà, mis à jour")
                    base = request_from_response(api.call("GET", f"/aldebaran/movements/{mid}"))
                    request = converter.apply(base, entry, problems)
                    api.call("PUT", f"/aldebaran/movements/{mid}", request)
                else:
                    request = converter.apply(None, entry, problems)
                    api.call("POST", "/aldebaran/movements", request)
            else:
                if mid is None:
                    report.append(f"- **{entry['name']}** : absent de la base")
                    continue
                base = request_from_response(api.call("GET", f"/aldebaran/movements/{mid}"))
                request = converter.apply(base, entry, problems)
                api.call("PUT", f"/aldebaran/movements/{mid}", request)
        except ApiError as error:
            problems.append(error_detail(error))
        for problem in problems:
            report.append(f"- **{entry['name']}** : {problem}")


def reset_demo_scores(db: Database, api: Api, report: list[str]):
    """D251: the demo seed's scores lock the catalog WODs it scored. They are deleted through the
    API (records rebuilt), and the demo seed logs them again on the next Aldebaran start, on the
    reviewed WODs (its markers, Fran and Back Squat 1RM, are among them)."""
    rows = db.json(
        f"SELECT s.id FROM {SCHEMA}.scores s JOIN {SCHEMA}.wods w ON w.id = s.wod_id "
        f"JOIN antares.users u ON u.id = s.user_id "
        f"WHERE w.is_public AND w.gym_id IS NULL AND u.demo AND s.session_log_id IS NULL")
    deleted = 0
    for row in rows:
        try:
            api.call("DELETE", f"/aldebaran/scores/{row['id']}")
            deleted += 1
        except ApiError as error:
            if error.status != 404:  # a team score goes with its team
                report.append(f"- score {row['id']} : {error_detail(error)}")
    report.append(f"- {deleted} score(s) démo supprimé(s) sur le catalogue (reseed au redémarrage)")


def apply_wods(db: Database, api: Api, report: list[str]):
    entries = load(REQUESTS, [])
    movement_ids = db.movement_ids()
    profiles, advancing = reference(api, db)
    wods = db.public_wods()
    report.append("## WODs")
    done = {"update": 0, "add": 0}
    # Updates first (in place, code kept), then the additions
    for entry in sorted(entries, key=lambda e: e["action"] != "update"):
        problems: list[str] = []
        fitted: list[str] = []
        fit(entry["request"], profiles, advancing, fitted)
        for note in fitted:
            report.append(f"- {entry['title']} (ajusté) : {note}")
        request = resolve(entry["request"], movement_ids, problems)
        if problems:
            report.append(f"- **{entry['title']}** : " + " ; ".join(problems))
            continue
        try:
            # An addition already applied by an earlier run is updated in place: the script can be run again
            action = "update" if entry["action"] == "add" and entry["title"] in wods else entry["action"]
            if action == "update":
                existing = wods.get(entry.get("previousTitle") or entry["title"]) or wods.get(entry["title"])
                if existing is None:
                    report.append(f"- **{entry['title']}** : introuvable pour la mise à jour")
                    continue
                if existing["scores"]:
                    # Locked by its scores (409): what the scores say must stay true
                    report.append(f"- **{entry['title']}** : {existing['scores']} score(s), non modifié")
                    continue
                api.call("PUT", f"/aldebaran/wods/{existing['id']}", request)
            else:
                api.call("POST", "/aldebaran/wods", request)
            done[action] += 1
        except ApiError as error:
            report.append(f"- **{entry['title']}** ({entry['action']}) : {error_detail(error)}")
    report.append(f"- {done['update']} mis à jour, {done['add']} ajoutés")


def apply_follows(db: Database, api: Api, report: list[str]):
    """Second pass: links between WODs, by title, once every WOD exists (W12)."""
    entries = load(REQUESTS, [])
    tiebreaks = set(load(LINKS, {}).get("followsTiebreak") or [])
    movement_ids = db.movement_ids()
    profiles, advancing = reference(api, db)
    wods = db.public_wods()
    report.append("## Liens entre WODs")
    linked = 0
    for entry in entries:
        follows = entry.get("follows")
        if not follows:
            continue
        own, target = wods.get(entry["title"]), wods.get(follows.get("title"))
        if own is None or target is None:
            report.append(f"- **{entry['title']}** : lien vers {follows.get('title')!r} introuvable")
            continue
        problems: list[str] = []
        fit(entry["request"], profiles, advancing, [])
        request = resolve(entry["request"], movement_ids, problems)
        rules = request["rules"]
        rules["followsWodId"] = target["id"]
        rules["followsStartOffsetSeconds"] = follows.get("startsAfterSeconds")
        rules["followsSharedCap"] = bool(follows.get("sharedCap"))
        rules["followsTiebreak"] = entry["title"] in tiebreaks
        try:
            api.call("PUT", f"/aldebaran/wods/{own['id']}", request)
            linked += 1
        except ApiError as error:
            report.append(f"- **{entry['title']}** : {error_detail(error)}")
    report.append(f"- {linked} lien(s) posé(s)")


# --- compare ---------------------------------------------------------------------------------


def compare(args):
    """What the review says and the database does not (step 4 of the plan): titles, formats,
    lines, extensions placed, movements and muscles of the review."""
    db = Database(args.container)
    wods = db.public_wods()
    report = ["# Comparaison revue ↔ base", ""]
    rows = db.json(
        f"SELECT w.title, w.wod_type, w.structure, w.score_type, w.time_cap_seconds, w.rounds, "
        f"w.description_en, w.description_fr, "
        f"(SELECT count(*) FROM {SCHEMA}.wod_movements m WHERE m.wod_id = w.id) AS lines "
        f"FROM {SCHEMA}.wods w WHERE w.is_public AND w.gym_id IS NULL")
    by_title = {r["title"]: r for r in rows}
    converted = {e["title"]: e for e in load(REQUESTS, [])}
    # The requests as they were written: fitted to their format like apply does
    profiles, advancing = reference(sign_in(args), db)
    for entry in converted.values():
        fit(entry["request"], profiles, advancing, [])
    missing = differ = 0
    for lot, wod in review_wods():
        if wod["action"] == "delete":
            if wod["title"] in wods:
                report.append(f"- {wod['title']} : toujours présent (à supprimer)")
            continue
        if wod["action"] not in ("add", "update"):
            continue
        row = by_title.get(wod["title"])
        if row is None:
            missing += 1
            report.append(f"- **{wod['title']}** ({lot}) : absent")
            continue
        expected = converted.get(wod["title"], {}).get("request") or {}
        gaps = []
        for key, column in (("wodType", "wod_type"), ("structure", "structure"),
                            ("scoreType", "score_type"), ("timeCapSeconds", "time_cap_seconds"),
                            ("rounds", "rounds"), ("descriptionEn", "description_en"),
                            ("descriptionFr", "description_fr")):
            if (expected.get(key) or None) != (row.get(column) or None):
                gaps.append(key)
        if len(expected.get("movements") or []) != row["lines"]:
            gaps.append(f"lignes {row['lines']} au lieu de {len(expected.get('movements') or [])}")
        if gaps:
            differ += 1
            report.append(f"- {wod['title']} : " + ", ".join(gaps))
    report += ["", f"{missing} absent(s), {differ} différent(s)."]
    print(f"{missing} absent(s), {differ} différent(s)")
    write_report("rapport-comparaison.md", report)


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--container", default="castor-db")
    parser.add_argument("--base-url", default="http://localhost:4200")
    sub = parser.add_subparsers(dest="command", required=True)
    sub.add_parser("convert")
    check_parser = sub.add_parser("check")
    who = check_parser.add_mutually_exclusive_group(required=True)
    who.add_argument("--demo-email")
    who.add_argument("--email")
    check_parser.add_argument("--advisories", action="store_true")
    apply_parser = sub.add_parser("apply")
    apply_parser.add_argument("--email", required=True)
    apply_parser.add_argument("--only", choices=["muscles", "movements", "wods", "follows"])
    compare_parser = sub.add_parser("compare")
    compare_parser.add_argument("--demo-email", required=True)
    args = parser.parse_args()
    WORK.mkdir(parents=True, exist_ok=True)
    {"convert": convert, "check": check, "apply": apply, "compare": compare}[args.command](args)


if __name__ == "__main__":
    main()
