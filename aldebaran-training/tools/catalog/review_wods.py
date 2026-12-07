"""Converts a WOD of the lot E review (``docs-private/catalogue/revue-wods/*.json``) into a ``WodRequest``.

The review wrote every rule the model could not say yet in provisional ``extensions`` keys; the lot E
synthesis (D198) gave each key its real form, and lot E bis (D240-D249) settled the rest. This module
applies that mapping, and nothing else: it holds no catalog content (titles, values, texts), only the
shape of the review files.

Three outcomes per key, as in the synthesis:

1. a real field of ``WodRequest`` / ``WodRulesDto`` / ``WodMovementRequest`` / ``LineRulesDto``;
2. a FR / EN "standard" text on the WOD or on the line (rare rules, D243), written from the values;
   free English sentences of the review are translated through a table kept with the review files;
3. dropped: rules of a single stadium event, kept in the provenance notes (synthesis, section 7).

The result is the request plus the list of points the converter could not place (``Conversion``):
an unknown key, a missing translation, a line reference out of range. Nothing is written here.
"""

from __future__ import annotations

import copy
from dataclasses import dataclass, field

# --- Units and small formatters ---------------------------------------------------------------

UNIT_SYMBOL = {
    "KG": "kg", "LBS": "lb", "METERS": "m", "KILOMETERS": "km", "MILES": "mi", "FEET": "ft",
    "YARDS": "yd", "INCHES": "in", "CENTIMETERS": "cm", "SECONDS": "s", "MINUTES": "min",
}

# Keys of the synthesis, section 7: rules of one stadium event, left in the provenance notes
DROPPED_WOD_KEYS = {
    "closingSet", "soloAlternative", "buildUp", "startingBars", "partialCredit", "linkedWod",
    # Deduced from FOR_LOAD / MAX + LOAD (synthesis, section 1)
    "liftTotal",
}
DROPPED_LINE_KEYS = {
    # Already said by the calories of the line (synthesis, section 2)
    "repsAreCalories",
}

# Relay order values the enum RelayHandover knows; the others become text
RELAY_HANDOVERS = {"WHOLE_WOD", "EVERY_SET", "EVERY_ROUND"}


def num(value) -> str:
    """A number without a useless decimal part."""
    if isinstance(value, float) and value.is_integer():
        value = int(value)
    return str(value)


def measure(value, unit) -> str:
    return f"{num(value)} {UNIT_SYMBOL.get(unit, unit or '')}".strip()


def clock(seconds: int) -> str:
    """Seconds as m:ss (or h:mm:ss)."""
    seconds = int(seconds)
    hours, rest = divmod(seconds, 3600)
    minutes, secs = divmod(rest, 60)
    return f"{hours}:{minutes:02d}:{secs:02d}" if hours else f"{minutes}:{secs:02d}"


def sentence(text: str) -> str:
    """A free sentence of the review, ended by a full stop."""
    text = text.strip()
    return text if text.endswith((".", "!", "?", "…")) else text + "."


def join_en(items: list[str]) -> str:
    return items[0] if len(items) == 1 else ", ".join(items[:-1]) + " and " + items[-1]


def join_fr(items: list[str]) -> str:
    return items[0] if len(items) == 1 else ", ".join(items[:-1]) + " et " + items[-1]


def line_range(lines) -> list[int]:
    """Line numbers of a review reference: two numbers are a range (first, last), else a list."""
    if not lines:
        return []
    if len(lines) == 2 and lines[0] <= lines[1]:
        return list(range(lines[0], lines[1] + 1))
    return list(lines)


# --- Result -----------------------------------------------------------------------------------


@dataclass
class Conversion:
    """A converted WOD: the request (movement names resolved later) and what could not be placed."""

    title: str
    request: dict
    follows: dict | None = None
    problems: list[str] = field(default_factory=list)


class Texts:
    """FR / EN standard texts of a WOD or a line, built rule after rule."""

    def __init__(self):
        self.en: list[str] = []
        self.fr: list[str] = []

    def add(self, en: str, fr: str):
        self.en.append(en)
        self.fr.append(fr)

    def value(self, existing_en=None, existing_fr=None) -> tuple[str | None, str | None]:
        en = [t for t in [existing_en, *self.en] if t]
        fr = [t for t in [existing_fr, *self.fr] if t]
        return ("\n".join(en) or None, "\n".join(fr) or None)


class Converter:
    """Converts the review WODs; ``translations`` maps a free English sentence to its French."""

    def __init__(self, translations: dict[str, str]):
        self.translations = translations

    # --- Helpers ---

    def fr(self, english: str, problems: list[str]) -> str:
        if english in self.translations:
            return self.translations[english]
        problems.append(f"traduction manquante : {english!r}")
        return english

    @staticmethod
    def names(lines: list[dict], numbers: list[int], problems: list[str]) -> list[str]:
        found = []
        for n in numbers:
            if 1 <= n <= len(lines):
                found.append(lines[n - 1]["movement"])
            else:
                problems.append(f"ligne {n} hors du WOD")
        return found or ["?"]

    # --- WOD ---

    def convert(self, wod: dict) -> Conversion:
        problems: list[str] = []
        ext = dict(wod.get("extensions") or {})
        lines = copy.deepcopy(wod["lines"])
        texts = Texts()

        rules: dict = {}
        request = {
            "title": wod["title"],
            "wodType": wod["wodType"],
            "category": wod.get("category"),
            "scoreType": wod["scoreType"],
            "isPublic": True,
            "competition": False,
            "descriptionEn": wod.get("descriptionEn"),
            "descriptionFr": wod.get("descriptionFr"),
            "notesEn": wod.get("notesEn"),
            "notesFr": wod.get("notesFr"),
            "tiebreakEn": wod.get("tiebreakEn"),
            "tiebreakFr": wod.get("tiebreakFr"),
            "timeCapSeconds": wod.get("timeCapSeconds"),
            "repsPerRound": wod.get("repsPerRound"),
            "emomInterval": wod.get("emomInterval"),
            "emomRounds": wod.get("emomRounds"),
            "repScheme": wod.get("repScheme"),
            "rounds": wod.get("rounds"),
            "restSeconds": wod.get("restSeconds"),
            "workSeconds": wod.get("workSeconds"),
            "ladderStart": wod.get("ladderStart"),
            "ladderStep": wod.get("ladderStep"),
            "structure": wod.get("structure"),
            "teamSize": wod.get("teamSize"),
            "teamMode": wod.get("teamMode"),
            "repMax": wod.get("repMax"),
        }

        # Carried load (D198): the vest fields of the review
        if wod.get("vestWeight") is not None:
            request["carriedLoad"] = wod["vestWeight"]
            request["carriedLoadFemale"] = wod.get("vestWeightFemale")
            request["carriedLoadUnit"] = wod.get("vestWeightUnit")
            rules["carriedLoadType"] = "VEST"

        # Blocks first: they may duplicate lines (a block list reused by several blocks)
        blocks = ext.pop("blocks", None)
        line_blocks: dict[int, int] = {}
        block_dtos = []
        if blocks:
            lines, line_blocks, block_dtos = self.blocks(blocks, lines, problems)

        time_extension = ext.pop("timeExtension", None)
        if time_extension:
            rules["timeGainSeconds"] = time_extension.get("seconds")
            if time_extension.get("everyRounds"):
                rules["timeGainEveryRounds"] = time_extension["everyRounds"]
            elif time_extension.get("afterLines") and not block_dtos:
                # Each tier ends at one of these lines: the tiers become blocks
                start = 1
                for index, last in enumerate(time_extension["afterLines"], start=1):
                    for n in range(start, last + 1):
                        line_blocks[n] = index
                    block_dtos.append({"blockIndex": index})
                    start = last + 1
                if start <= len(lines):
                    # The last tier runs to the end of the WOD
                    last_block = len(block_dtos) + 1
                    for n in range(start, len(lines) + 1):
                        line_blocks[n] = last_block
                    block_dtos.append({"blockIndex": last_block})

        follows = ext.pop("followsWod", None)

        line_requests = [self.line(i + 1, line, lines, wod, problems) for i, line in enumerate(lines)]
        for n, block in line_blocks.items():
            if 1 <= n <= len(line_requests):
                line_requests[n - 1]["rules"]["blockIndex"] = block

        if any(line.pop("partitionsWod", False) for line in line_requests):
            rules["partitioned"] = True
        self.wod_rules(ext, request, rules, texts, lines, line_requests, problems)
        self.carried_load_lines(lines, line_requests, request, rules, problems)

        request["blocks"] = block_dtos or None
        rules["standardEn"], rules["standardFr"] = texts.value(rules.get("standardEn"), rules.get("standardFr"))
        if follows:
            follows_texts = self.follows_extras(follows)
            if follows_texts:
                rules["standardEn"], rules["standardFr"] = texts_join(
                    (rules["standardEn"], rules["standardFr"]), follows_texts)
        request["rules"] = rules
        request["movements"] = line_requests
        return Conversion(wod["title"], request, follows, problems)

    def blocks(self, blocks, lines, problems):
        """Blocks of the review: a line used by two blocks is copied (each block owns its lines)."""
        used: set[int] = set()
        out_lines: list[dict] = []
        line_blocks: dict[int, int] = {}
        dtos = []
        reuse = any(len(b.get("lines") or []) != 2 for b in blocks) and len(
            [n for b in blocks for n in line_range(b.get("lines"))]) != len(
            {n for b in blocks for n in line_range(b.get("lines"))})
        if reuse:
            # The whole WOD is the blocks in turn: lines copied block after block
            for index, block in enumerate(blocks, start=1):
                for n in line_range(block.get("lines")):
                    out_lines.append(copy.deepcopy(lines[n - 1]))
                    line_blocks[len(out_lines)] = index
                dtos.append(self.block_dto(index, block))
            for i, line in enumerate(out_lines, start=1):
                line["order"] = i
            return out_lines, line_blocks, dtos
        for index, block in enumerate(blocks, start=1):
            for n in line_range(block.get("lines")):
                if n in used:
                    problems.append(f"bloc {index} : ligne {n} déjà dans un bloc")
                used.add(n)
                line_blocks[n] = index
            dtos.append(self.block_dto(index, block))
        return lines, line_blocks, dtos

    @staticmethod
    def block_dto(index, block):
        return {
            "blockIndex": index,
            "rounds": block.get("rounds"),
            "timeCapSeconds": block.get("timeCapSeconds"),
            "restAfterSeconds": block.get("restAfterSeconds"),
        }

    def follows_extras(self, follows) -> tuple[str | None, str | None] | None:
        """What a link says beyond its start, shared cap and tiebreak (D243): standard text."""
        texts = Texts()
        if follows.get("simultaneous") or follows.get("concurrent"):
            texts.add("Done at the same time as the linked event.",
                      "Se fait en même temps que l'épreuve liée.")
        if follows.get("requiresCompleted"):
            texts.add("Starts only once the linked event is completed.",
                      "Ne commence qu'une fois l'épreuve liée terminée.")
        gate = follows.get("gate")
        if gate:
            problems: list[str] = []
            text = gate if isinstance(gate, str) else str(gate)
            texts.add(text, self.fr(text, problems))
        en, fr = texts.value()
        return (en, fr) if en else None

    # --- WOD rules ---

    def wod_rules(self, ext, request, rules, texts, lines, line_requests, problems):
        def names(numbers):
            return self.names(lines, numbers, problems)

        for key, value in ext.items():
            if key in DROPPED_WOD_KEYS:
                continue
            if key == "restAsNeeded":
                rules["restAsNeeded"] = bool(value)
            elif key == "attemptWindows":
                rules["attemptsPerLift"] = value.get("attempts")
                if value.get("windowSeconds"):
                    texts.add(f"Each attempt within {clock(value['windowSeconds'])}.",
                              f"Chaque tentative en {clock(value['windowSeconds'])} maximum.")
            elif key == "liftsInOrder":
                texts.add("Lifts in the order given.", "Mouvements dans l'ordre donné.")
            elif key == "restBetweenLinesSeconds":
                texts.add(f"{clock(value)} rest between movements.",
                          f"{clock(value)} de repos entre les mouvements.")
            elif key == "intervalScore":
                texts.add("Score: the lowest interval of each movement.",
                          "Score : l'intervalle le plus faible de chaque mouvement.")
            elif key == "scoreDirection":
                rules["higherIsBetter"] = value == "HIGHER_IS_BETTER"
            elif key == "timeCapSecondsFemale":
                rules["timeCapSecondsFemale"] = value
            elif key == "implementRange":
                unit = value.get("unit")
                texts.add(
                    f"Implements from {measure(value['from'], unit)} to {measure(value['to'], unit)}"
                    f" (women {measure(value['fromFemale'], unit)} to {measure(value['toFemale'], unit)}).",
                    f"Charges de {measure(value['from'], unit)} à {measure(value['to'], unit)}"
                    f" (femmes {measure(value['fromFemale'], unit)} à {measure(value['toFemale'], unit)}).")
            elif key == "barInterval":
                rules["barIntervalSeconds"] = value.get("seconds")
            elif key == "teamComposition":
                rules["teamMen"] = value.get("men")
                rules["teamWomen"] = value.get("women")
            elif key == "relayGroups":
                request["teamGroups"] = [self.team_group(i, g, texts, problems)
                                         for i, g in enumerate(value, start=1)]
            elif key in ("relayOrder", "relayHandover"):
                if isinstance(value, str) and value in RELAY_HANDOVERS:
                    rules["relayHandover"] = value
                elif value == "EVERY_BLOCK":
                    texts.add("Relay: the next athlete takes over after each block.",
                              "Relais : l'athlète suivant prend le relais après chaque bloc.")
                elif value == "EVERY_LINE":
                    texts.add("Relay: the next athlete takes over after each movement.",
                              "Relais : l'athlète suivant prend le relais après chaque mouvement.")
                elif isinstance(value, dict) and value.get("afterLines"):
                    after = join_en(names(value["afterLines"]))
                    after_fr = join_fr(names(value["afterLines"]))
                    texts.add(f"Relay: the next athlete takes over after {after}.",
                              f"Relais : l'athlète suivant prend le relais après {after_fr}.")
                else:
                    problems.append(f"{key} inconnu : {value!r}")
            elif key == "teamScore":
                rules["teamScoreMode"] = value
            elif key in ("relayRule",):
                texts.add(sentence(value), sentence(self.fr(value, problems)))
            elif key == "roundsTimedSeparately":
                if value:
                    rules["scoreMode"] = "SUM_OF_ROUND_TIMES"
            elif key == "vestOptional":
                rules["carriedLoadOptional"] = bool(value)
            elif key == "vestLines":
                rules["carriedLoadAllLines"] = False
                for n in value:
                    if 1 <= n <= len(line_requests):
                        line_requests[n - 1]["rules"]["carriesLoad"] = True
            elif key == "scoredLines":
                texts.add(f"Scored movements: {join_en(names(value))}.",
                          f"Mouvements comptés au score : {join_fr(names(value))}.")
            elif key == "partitioned":
                rules["partitioned"] = bool(value)
            elif key == "nextGroupStartsAtLine":
                name = names([value])[0]
                texts.add(f"The next group starts when the previous one reaches {name}.",
                          f"Le groupe suivant part quand le précédent atteint {name}.")
            elif key == "scaledFormat":
                self.scaled_format(value, rules, texts)
            elif key == "withinGroup":
                if value == "ONE_AT_A_TIME":
                    texts.add("Within a group, one athlete works at a time.",
                              "Dans un groupe, un seul athlète travaille à la fois.")
                elif value == "EVERY_SET":
                    texts.add("Within a group, athletes switch after every set.",
                              "Dans un groupe, les athlètes changent après chaque série.")
                else:
                    problems.append(f"withinGroup inconnu : {value!r}")
            elif key == "fixedRotation":
                texts.add("The athletes keep the same order throughout.",
                          "Les athlètes gardent le même ordre tout du long.")
            elif key == "singleSetPerAthlete":
                texts.add("Each athlete does a single set.", "Chaque athlète fait une seule série.")
            elif key == "neverLighter":
                texts.add("The load never goes down from one attempt to the next.",
                          "La charge ne descend jamais d'une tentative à l'autre.")
            elif key == "sameLoadAllSets":
                texts.add("Same load for every set.", "Même charge pour toutes les séries.")
            elif key == "tethered":
                length = measure(value["ropeLength"], value.get("unit"))
                where_en = f" on {names([value['line']])[0]}" if value.get("line") else ""
                where_fr = f" sur {names([value['line']])[0]}" if value.get("line") else ""
                penalty = value.get("penalty")
                texts.add(
                    f"Athletes tied together by a {length} rope{where_en}"
                    + (f" ({penalty})." if penalty else "."),
                    f"Athlètes reliés par une corde de {length}{where_fr}"
                    + (f" ({self.fr(penalty, problems)})." if penalty else "."))
            elif key == "blockScoring":
                if value == "SUM_OF_BLOCKS":
                    texts.add("Score: the sum of the blocks.", "Score : la somme des blocs.")
                else:
                    problems.append(f"blockScoring inconnu : {value!r}")
            elif key == "measureIncrement":
                step = measure(value["value"], value.get("unit"))
                texts.add(f"Measured in {step} increments.", f"Mesuré par tranches de {step}.")
            elif key in ("anyOrder", "stationRotation", "parallelGroups"):
                rule = value.get("rule")
                if rule:
                    texts.add(sentence(rule), sentence(self.fr(rule, problems)))
                else:
                    moved = names(value.get("lines") or [])
                    texts.add(f"{join_en(moved)} in any order.", f"{join_fr(moved)} dans n'importe quel ordre.")
            elif key == "lastWorkSeconds":
                texts.add(f"The last interval lasts {clock(value)}.",
                          f"Le dernier intervalle dure {clock(value)}.")
            elif key in ("intervalsUntil", "repeatUntil"):
                name = names([value["line"]])[0]
                texts.add(f"Repeat until {value['totalReps']} {name} in total.",
                          f"Recommencer jusqu'à {value['totalReps']} {name} au total.")
            elif key == "allMembersBeforeNextLine":
                texts.add("Every member finishes a movement before the team moves on.",
                          "Chaque membre finit un mouvement avant que l'équipe passe au suivant.")
            elif key == "addedLoadPerLap":
                bags = ", ".join(num(b) for b in value.get("bags") or [])
                unit = UNIT_SYMBOL.get(value.get("unit"), "")
                name = names([value["fromLine"]])[0]
                distribution = value.get("distribution")
                texts.add(
                    f"From {name}, a load is added each lap ({bags} {unit})"
                    + (f", {distribution}." if distribution else "."),
                    f"À partir de {name}, une charge s'ajoute à chaque tour ({bags} {unit})"
                    + (f", {self.fr(distribution, problems)}." if distribution else "."))
            elif key == "relaySequence":
                parts_en, parts_fr = [], []
                for step in value:
                    moved = names(line_range(step.get("lines")))
                    parts_en.append(f"group {step['group']}: {join_en(moved)}")
                    parts_fr.append(f"groupe {step['group']} : {join_fr(moved)}")
                texts.add("Relay order: " + "; ".join(parts_en) + ".",
                          "Ordre du relais : " + " ; ".join(parts_fr) + ".")
            elif key == "timedBlocks":
                parts_en, parts_fr = [], []
                for block in value:
                    moved = names(line_range(block.get("lines")))
                    window = f"{clock(block['startSeconds'])}-{clock(block['endSeconds'])}"
                    parts_en.append(f"{window}: {join_en(moved)}")
                    parts_fr.append(f"{window} : {join_fr(moved)}")
                texts.add("Timed blocks: " + "; ".join(parts_en) + ".",
                          "Blocs chronométrés : " + " ; ".join(parts_fr) + ".")
            elif key == "buyInBeforeClock":
                texts.add("The buy-in is done before the clock starts.",
                          "Le buy-in se fait avant le départ du chrono.")
            elif key == "runIntervals":
                run = names([value["runLine"]])[0]
                between = names(value.get("betweenIntervalsLines") or [])
                every = clock(value["intervalSeconds"])
                texts.add(f"{run} every {every}; {join_en(between)} in between.",
                          f"{run} toutes les {every} ; {join_fr(between)} entre deux.")
            elif key == "repeatBlocks":
                rules["blocksRepeat"] = bool(value)
            elif key == "repsPerRoundFemale":
                rules["repsPerRoundFemale"] = value
            elif key == "groupClock":
                cap = clock(value["capSeconds"])
                en = f"Each group has {cap}"
                fr = f"Chaque groupe a {cap}"
                if value.get("resetBetweenGroups"):
                    en += ", the clock restarting for each group"
                    fr += ", le chrono repartant pour chaque groupe"
                if value.get("maxTransitionSeconds"):
                    en += f", with at most {clock(value['maxTransitionSeconds'])} of transition"
                    fr += f", avec au plus {clock(value['maxTransitionSeconds'])} de transition"
                texts.add(en + ".", fr + ".")
            elif key == "turnSeconds":
                texts.add(f"Each turn lasts {clock(value)}.", f"Chaque tour de rôle dure {clock(value)}.")
            elif key == "repsPerTurn":
                texts.add(f"{value} reps per turn.", f"{value} reps par tour de rôle.")
            elif key == "stations":
                stations = {k: v for k, v in value.items() if len(k) == 1 and isinstance(v, list)}
                en = "; ".join(f"station {k}: {join_en(names(line_range(v)))}" for k, v in stations.items())
                fr = " ; ".join(f"station {k} : {join_fr(names(line_range(v)))}" for k, v in stations.items())
                if value.get("swapEveryRound"):
                    en += "; the pairs swap stations every round"
                    fr += " ; les binômes changent de station à chaque tour"
                texts.add(f"Stations: {en}.", f"Stations : {fr}.")
            elif key == "relayLegs":
                legs = "-".join(num(v) for v in value)
                texts.add(f"Relay legs per athlete: {legs}.", f"Relais par athlète : {legs}.")
            elif key == "workersAtOnce":
                for line in line_requests:
                    line["rules"].setdefault("workersAtOnce", value)
            else:
                problems.append(f"clé de WOD non convertie : {key}")

    def team_group(self, index, group, texts, problems):
        men = group.get("men")
        women = group.get("women")
        sexes = group.get("genders") or group.get("sexes")
        if sexes and sexes not in ("ANY", "XX"):
            men = sexes.count("M")
            women = sexes.count("W") + sexes.count("F")
            if men + women != group["size"]:
                problems.append(f"groupe {index} : sexes {sexes!r} pour {group['size']} athlètes")
        dto = {"groupIndex": index, "size": group["size"], "men": men, "women": women}
        if group.get("timeCapSeconds") or group.get("startsAfterSeconds"):
            en = f"Group {index}"
            fr = f"Groupe {index}"
            if group.get("startsAfterSeconds"):
                en += f" starts at {clock(group['startsAfterSeconds'])}"
                fr += f" part à {clock(group['startsAfterSeconds'])}"
            if group.get("timeCapSeconds"):
                sep = "," if group.get("startsAfterSeconds") else ""
                en += f"{sep} time cap {clock(group['timeCapSeconds'])}"
                fr += f"{sep} time cap {clock(group['timeCapSeconds'])}"
            texts.add(en + ".", fr + ".")
        return dto

    @staticmethod
    def scaled_format(value, rules, texts):
        mapping = {
            "structure": "scaledStructure", "rounds": "scaledRounds",
            "repsPerRound": "scaledRepsPerRound", "timeCapSeconds": "scaledTimeCapSeconds",
            "repScheme": "scaledRepScheme",
        }
        for key, target in mapping.items():
            if value.get(key) is not None:
                rules[target] = value[key]
        if value.get("ladderStart") is not None:
            step = value.get("ladderStep")
            texts.add(
                f"Scaled: the ladder starts at {value['ladderStart']}"
                + (f" and climbs by {step}." if step else "."),
                f"Scaled : l'échelle part de {value['ladderStart']}"
                + (f" et monte de {step}." if step else "."))

    # --- Carried load on some lines (vest on given lines, backpack run, no vest on a line) ---

    def carried_load_lines(self, lines, line_requests, request, rules, problems):
        backpack = [i for i, line in enumerate(lines) if "BACKPACK" in (line.get("equipment") or [])]
        if backpack:
            # D240: no BACKPACK equipment, the ruck is the carried load of these lines
            weights = {(lines[i].get("weight"), lines[i].get("weightFemale"), lines[i].get("weightUnit"))
                       for i in backpack if lines[i].get("weight") is not None}
            if rules.get("carriedLoadType") == "VEST":
                problems.append("gilet et sac à dos dans le même WOD")
                return
            rules["carriedLoadType"] = "BACKPACK"
            if len(weights) == 1:
                weight, female, unit = next(iter(weights))
                request["carriedLoad"], request["carriedLoadFemale"] = weight, female
                request["carriedLoadUnit"] = unit
            elif weights:
                # One carried load per WOD: the loads of each run go in the standard
                parts = []
                for i in backpack:
                    line = lines[i]
                    if line.get("weight") is None:
                        continue
                    load = num(line["weight"])
                    if line.get("weightFemale") not in (None, line["weight"]):
                        load += "/" + num(line["weightFemale"])
                    parts.append(f"{load} {UNIT_SYMBOL.get(line.get('weightUnit'), '')}".strip())
                rules["standardEn"] = "\n".join(t for t in (rules.get("standardEn"),
                                       "Backpack, run after run: " + ", ".join(parts) + ".") if t)
                rules["standardFr"] = "\n".join(t for t in (rules.get("standardFr"),
                                       "Sac à dos, course après course : " + ", ".join(parts) + ".") if t)
            rules["carriedLoadAllLines"] = len(backpack) == len(lines)
            for i in backpack:
                req = line_requests[i]
                req["rules"]["carriesLoad"] = not rules["carriedLoadAllLines"]
                req["equipment"] = [e for e in req["equipment"] if e != "BACKPACK"]
                req["weight"] = req["weightFemale"] = req["weightUnit"] = None
        no_vest = [i for i, line in enumerate(lines) if (line.get("extensions") or {}).get("noVest")]
        if no_vest:
            rules["carriedLoadAllLines"] = False
            for i, req in enumerate(line_requests):
                req["rules"]["carriesLoad"] = i not in no_vest

    # --- Lines ---

    def line(self, order, line, lines, wod, problems) -> dict:
        ext = dict(line.get("extensions") or {})
        texts = Texts()
        line_rules: dict = {}
        techniques = list(line.get("techniques") or [])
        if line["movement"] == "Running" and "WEIGHTED" in techniques:
            # D199 R: Running loses WEIGHTED, the carried object's equipment says it
            techniques.remove("WEIGHTED")
        request = {
            "movementName": line["movement"],
            "orderIndex": order,
            "repsScheme": line.get("repsScheme"),
            "weight": line.get("weight"),
            "weightFemale": line.get("weightFemale"),
            "weightUnit": line.get("weightUnit"),
            "durationSeconds": line.get("durationSeconds"),
            "distance": line.get("distance"),
            "distanceUnit": line.get("distanceUnit"),
            "calories": line.get("calories"),
            "caloriesFemale": line.get("caloriesFemale"),
            "height": line.get("height"),
            "heightFemale": line.get("heightFemale"),
            "heightUnit": line.get("heightUnit"),
            "length": line.get("length"),
            "lengthUnit": line.get("lengthUnit"),
            "equipment": list(line.get("equipment") or []),
            "techniques": techniques,
            "notesEn": line.get("notesEn"),
            "notesFr": line.get("notesFr"),
            "sets": line.get("sets"),
            "segment": line.get("segment"),
            "complexGroup": line.get("complexGroup"),
            "teamSplit": line.get("teamSplit"),
            "percentOfRm": line.get("percentOfRm"),
            "rmReps": line.get("rmReps"),
            "componentTechniques": [
                {"componentOrder": int(k), "technique": t}
                for k, values in (line.get("componentTechniques") or {}).items() for t in values
            ],
        }
        if line.get("repsSchemeFemale"):
            line_rules["repsSchemeFemale"] = line["repsSchemeFemale"]
        request["scaled"] = self.scaled_line(line.get("scaled"), line_rules)

        def names(numbers):
            return self.names(lines, numbers, problems)

        for key, value in ext.items():
            if key in DROPPED_LINE_KEYS or key == "noVest":
                continue
            if key in ("unbroken", "unbrokenSets"):
                line_rules["unbroken"] = bool(value)
            elif key == "relayGroup":
                if isinstance(value, int):
                    line_rules["groupIndex"] = value
                elif isinstance(value, list):
                    groups = [str(v) for v in value]
                    texts.add(f"Done by groups {join_en(groups)}.", f"Fait par les groupes {join_fr(groups)}.")
                elif value == "ALL_AT_ONCE":
                    texts.add("All groups at once.", "Tous les groupes en même temps.")
                # "EACH" / "EACH_IN_TURN": every group does the line in the relay order, the default
                # of a line without group
            elif key == "partnerHold":
                line_rules["partnerHoldLine"] = value.get("line") if isinstance(value, dict) else value
            elif key == "cutoffSeconds":
                line_rules["cutoffSeconds"] = value
            elif key == "cutoffSecondsFemale":
                line_rules["cutoffSecondsFemale"] = value
            elif key == "athletesOnImplement":
                line_rules["athletesOnImplement"] = value
            elif key == "workersAtOnce":
                line_rules["workersAtOnce"] = value
            elif key == "performedBy":
                line_rules["performedBy"] = {"M": "MEN", "W": "WOMEN", "F": "WOMEN"}.get(value, value)
            elif key == "repDistance":
                line_rules["repDistance"] = value["value"]
                line_rules["repDistanceUnit"] = value.get("unit")
            elif key == "distanceFemale":
                line_rules["distanceFemale"] = value
            elif key == "distanceScheme":
                line_rules["distanceScheme"] = value
            elif key == "bodyweightRatio":
                if isinstance(value, dict):
                    line_rules["bodyweightRatio"] = value.get("value") or value.get("men")
                    line_rules["bodyweightRatioFemale"] = value.get("female") or value.get("women")
                else:
                    line_rules["bodyweightRatio"] = value
            elif key == "maxReps":
                line_rules["maxReps"] = bool(value)
            elif key == "partitioned":
                # The WOD is partitioned (Murph): the flag lives on the WOD
                request["partitionsWod"] = True
            elif key == "scaledStandard":
                line_rules["scaledStandardEn"] = value.get("en")
                line_rules["scaledStandardFr"] = value.get("fr")
            elif key == "repsIncrement":
                line_rules["repsIncrement"] = value.get("step")
                line_rules["repsIncrementEveryRounds"] = value.get("everyRounds")
            elif key == "valuesByPosition":
                request["positionValues"] = self.position_values(value, texts, problems)
            elif key == "ladder":
                texts.add(f"Ladder: starts at {value['start']} and climbs by {value['step']}.",
                          f"Échelle : part de {value['start']} et monte de {value['step']}.")
            elif key == "minRepsPerAthlete":
                texts.add(f"At least {value} rep(s) per athlete.", f"Au moins {value} rep(s) par athlète.")
            elif key == "minRepsPerRound":
                texts.add(f"At least {value} rep(s) per round.", f"Au moins {value} rep(s) par tour.")
            elif key == "simultaneousWith":
                other = names([value])[0]
                texts.add(f"Done at the same time as {other}.", f"Se fait en même temps que {other}.")
            elif key == "alternateEvery":
                texts.add(f"Athletes alternate every {value} rep(s).",
                          f"Les athlètes alternent toutes les {value} rep(s).")
            elif key == "swapRoles":
                texts.add("The partners swap roles.", "Les partenaires échangent leurs rôles.")
            elif key == "skipLastRound":
                texts.add("Not done in the last round.", "Pas fait au dernier tour.")
            elif key == "restRemainder":
                texts.add("Rest for the rest of the interval.", "Repos pour le reste de l'intervalle.")
            elif key == "componentsCountSeparately":
                texts.add("Each part of the complex counts as a rep.",
                          "Chaque partie du complexe compte pour une rep.")
            elif key == "obstacles":
                texts.add(sentence(value), sentence(self.fr(value, problems)))
            elif key == "turnSets":
                texts.add(f"Sets per turn: {value}.", f"Séries par tour de rôle : {value}.")
            elif key == "rotationSeconds":
                texts.add(f"Athletes rotate every {clock(value)}.",
                          f"Les athlètes tournent toutes les {clock(value)}.")
            elif key == "interruptEvery":
                start = value.get("startAtSeconds") or 0
                texts.add(f"Every {clock(value['seconds'])} from {clock(start)}, stop to do this movement.",
                          f"Toutes les {clock(value['seconds'])} à partir de {clock(start)}, s'arrêter pour ce mouvement.")
            elif key == "interleaved":
                other = names([value["withLine"]])[0]
                texts.add(f"Interleaved with {other}: every {value['everyReps']} reps.",
                          f"Entrecoupé de {other} : toutes les {value['everyReps']} reps.")
            elif key == "sectionLength":
                length = measure(value["value"], value.get("unit"))
                en = f"Sections of {length}"
                fr = f"Sections de {length}"
                if value.get("restartFromLastSection"):
                    en += "; after a fault, restart from the last section"
                    fr += " ; après une faute, repartir de la dernière section"
                texts.add(en + ".", fr + ".")
            elif key == "shuttleLengths":
                values = "-".join(num(v) for v in value.get("values") or [])
                unit = UNIT_SYMBOL.get(value.get("unit"), "")
                texts.add(f"Shuttles of {values} {unit}.", f"Allers-retours de {values} {unit}.")
            elif key == "maxLoadWindow":
                window = clock(value["windowSeconds"])
                texts.add(f"Heaviest {value['repMax']}RM within {window}.",
                          f"{value['repMax']}RM le plus lourd en {window}.")
            elif key == "weightScheme":
                rule = value.get("rule")
                unit = UNIT_SYMBOL.get(value.get("weightUnit"), "")
                men = "-".join(num(v) for v in value.get("weights") or [])
                women = "-".join(num(v) for v in value.get("weightsFemale") or [])
                en = f"Loads {men} {unit}" + (f" (women {women} {unit})" if women else "")
                fr = f"Charges {men} {unit}" + (f" (femmes {women} {unit})" if women else "")
                if rule:
                    en, fr = f"{en}. {rule}", f"{fr}. {self.fr(rule, problems)}"
                texts.add(en + ("" if en.endswith(".") else "."), fr + ("" if fr.endswith(".") else "."))
            elif key in ("breakPenalty", "penaltyOnBreak"):
                self.penalty(key, value, texts, names, problems)
            elif key == "alternatives":
                self.alternatives(value, texts, problems)
            else:
                problems.append(f"clé de ligne non convertie : {key} ({line['movement']})")

        line_rules["standardEn"], line_rules["standardFr"] = texts.value()
        request["rules"] = line_rules
        return request

    def scaled_line(self, scaled, line_rules):
        if not scaled:
            return None
        if scaled.get("removed"):
            line_rules["scaledRemoved"] = True
            return None
        keys = ["equipment", "techniques", "repsScheme", "weight", "weightFemale", "weightUnit",
                "distance", "distanceUnit", "calories", "caloriesFemale", "height", "heightFemale",
                "heightUnit", "durationSeconds"]
        out = {"movementName": scaled["movement"]}
        for key in keys:
            out[key] = scaled.get(key)
        out["equipment"] = list(out["equipment"] or [])
        out["techniques"] = list(out["techniques"] or [])
        if scaled["movement"] == "Running" and "WEIGHTED" in out["techniques"]:
            out["techniques"].remove("WEIGHTED")
        return out

    def position_values(self, value, texts, problems):
        fields = {"reps": "REPS", "weight": "WEIGHT", "weightFemale": "WEIGHT_FEMALE",
                  "distance": "DISTANCE", "calories": "CALORIES"}
        out = []
        for key, values in value.items():
            if key in fields:
                for position, v in enumerate(values, start=1):
                    if v is not None:
                        out.append({"position": position, "field": fields[key], "value": v})
            elif key == "repsScheme":
                parts = [f"{i}: {v}" for i, v in enumerate(values, start=1)]
                texts.add("Reps per place in the relay: " + ", ".join(parts) + ".",
                          "Reps par place dans le relais : " + ", ".join(parts) + ".")
            elif key == "techniques":
                parts = [f"{i}: {' + '.join(v) if isinstance(v, list) else v}"
                         for i, v in enumerate(values, start=1)]
                texts.add("Variant per place in the relay: " + ", ".join(parts) + ".",
                          "Variante par place dans le relais : " + ", ".join(parts) + ".")
            else:
                problems.append(f"valuesByPosition : champ inconnu {key}")
        return out

    def penalty(self, key, value, texts, names, problems):
        if key == "breakPenalty":
            trigger = value.get("trigger")
            what = measure(value["distance"], value.get("unit"))
            texts.add(f"Penalty: {what} {value['movement']}" + (f" ({trigger})." if trigger else "."),
                      f"Pénalité : {what} de {value['movement']}"
                      + (f" ({self.fr(trigger, problems)})." if trigger else "."))
        else:
            condition = value.get("condition")
            source = names([value["triggerLine"]])[0]
            texts.add(f"Penalty on {source}" + (f": {condition}." if condition else "."),
                      f"Pénalité sur {source}" + (f" : {self.fr(condition, problems)}." if condition else "."))

    def alternatives(self, value, texts, problems):
        parts_en, parts_fr = [], []
        for alt in value:
            label = alt["movement"]
            if alt.get("techniques"):
                label += " (" + ", ".join(t.lower().replace("_", " ") for t in alt["techniques"]) + ")"
            if alt.get("distance") is not None:
                label = f"{measure(alt['distance'], alt.get('distanceUnit'))} {label}"
            if alt.get("length") is not None:
                label += f", {measure(alt['length'], alt.get('lengthUnit'))}"
            parts_en.append(label)
            parts_fr.append(label)
        texts.add("Alternative: " + " or ".join(parts_en) + ".",
                  "Alternative : " + " ou ".join(parts_fr) + ".")


def texts_join(first, second):
    en = "\n".join(t for t in (first[0], second[0]) if t) or None
    fr = "\n".join(t for t in (first[1], second[1]) if t) or None
    return en, fr
