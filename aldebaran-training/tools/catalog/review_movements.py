"""Converts the movement / muscle review of lot E (``docs-private/catalogue/revue-mouvements-muscles``).

Each reviewed movement becomes a ``MovementRequest`` built from the movement as Aldebaran serves it
(``GET /aldebaran/movements/{id}``) with the review's values on top, then the decisions taken after
the review (an overlay file kept with the review: the agents' JSON are proposals, the decisions win).
Like ``review_wods``, the module holds no catalog content, only the shape of the files.

What the review JSON carries and where it goes:

* ``roles`` (muscle code, role), ``adjustments`` (kind, trigger, muscle, role), ``jointActions``
  (trigger or null, action, regime), ``patterns``, ``descriptionEn/Fr``, ``coachingCuesEn/Fr`` (a
  ``;`` list becomes lines, decision S), ``equipment`` / ``techniques`` (the full allowed lists),
  ``components`` (chain), ``usualNames`` (texts of existing usual names), ``newUsualNames``,
  ``impliedEquipment``;
* ignored: ``category`` (D241: only Split Squat and Thruster move, done by V26), ``newName`` and
  ``merge`` (V26), ``sources`` (review provenance).

Overlay operations, per movement name (``surcharges-mouvements.json``)::

    {"roles": {"<muscle code>": "SYNERGIST" | null}, "addAdjustments": [...], "removeAdjustments": [...],
     "addJointActions": [...], "removeJointActions": [...], "addEquipment": [...],
     "removeEquipment": [...], "addTechniques": [...], "removeTechniques": [...],
     "addRequiredRules": [...], "removeUsualNames": ["<nameEn>"], "usualNames": [...]}
"""

from __future__ import annotations

import copy


def split_values(value) -> list[str]:
    """A review list: a JSON list or a space separated string."""
    if not value:
        return []
    if isinstance(value, str):
        return [v for v in value.replace(",", " ").split() if v]
    return list(value)


def cues(text):
    """Coaching cues separated by ';' become one cue per line (decision S)."""
    if not text or ";" not in text:
        return text
    return "\n".join(part.strip() for part in text.split(";") if part.strip())


def trigger_kind(adjustment: dict) -> str:
    """The box is equipment since V21 (no BOX technique): an older review names it a technique."""
    if adjustment["trigger"] == "BOX":
        return "EQUIPMENT"
    return adjustment["kind"]


def request_from_response(movement: dict) -> dict:
    """The MovementRequest that keeps a movement as Aldebaran serves it."""
    return {
        "name": movement["name"],
        "nameAbbreviation": movement.get("nameAbbreviation"),
        "category": movement["category"],
        "equipment": sorted(movement.get("equipment") or []),
        "techniques": sorted(movement.get("techniques") or []),
        "muscles": [
            {"muscleId": m["muscle"]["id"], "role": m["role"]}
            for m in movement.get("targetedMuscles") or []
        ],
        "descriptionEn": movement.get("descriptionEn"),
        "descriptionFr": movement.get("descriptionFr"),
        "coachingCuesEn": movement.get("coachingCuesEn"),
        "coachingCuesFr": movement.get("coachingCuesFr"),
        "videoUrl": movement.get("videoUrl"),
        "imageUrl": movement.get("imageUrl"),
        "impliedEquipment": movement.get("impliedEquipment"),
        "impliedRequiresPosition": bool(movement.get("impliedRequiresPosition")),
        "requiredRules": sorted(movement.get("requiredRules") or []),
        "dumbbellBases": list(movement.get("dumbbellBases") or []),
        "components": [
            {k: c.get(k) for k in ("componentOrder", "movementId", "countsForRecords", "techniques",
                                   "equipment")}
            for c in movement.get("components") or []
        ],
        "acceptedMovementIds": sorted(a["id"] for a in movement.get("acceptedMovements") or []),
        "roleAdjustments": [
            {k: a.get(k) for k in ("triggerKind", "trigger", "muscleId", "role")}
            for a in movement.get("roleAdjustments") or []
        ],
        "jointActions": [dict(j) for j in movement.get("jointActions") or []],
        "usualNames": [dict(u) for u in movement.get("usualNames") or []],
        "perSet": movement.get("perSet"),
        "patterns": sorted(movement.get("patterns") or []),
        "quantities": movement.get("quantities"),
        "heightKind": movement.get("heightKind"),
        "advancing": bool(movement.get("advancing")),
    }


class MovementConverter:
    """Applies a review entry and the decisions overlay to a movement request."""

    def __init__(self, muscle_ids: dict[str, int], movement_ids: dict[str, int], overlay: dict):
        self.muscle_ids = muscle_ids
        self.movement_ids = movement_ids
        self.overlay = overlay

    def muscle(self, code, problems):
        if code not in self.muscle_ids:
            problems.append(f"muscle inconnu : {code}")
            return None
        return self.muscle_ids[code]

    def apply(self, base: dict | None, entry: dict, problems: list[str]) -> dict:
        request = copy.deepcopy(base) if base else {
            "name": entry["name"], "category": entry.get("category"), "equipment": [],
            "techniques": [], "muscles": [], "requiredRules": [], "dumbbellBases": [],
            "components": [], "acceptedMovementIds": [], "roleAdjustments": [], "jointActions": [],
            "usualNames": [], "patterns": [], "impliedRequiresPosition": False, "advancing": False,
        }
        if "roles" in entry:
            request["muscles"] = [
                {"muscleId": mid, "role": r["role"]}
                for r in entry["roles"] if (mid := self.muscle(r["muscle"], problems)) is not None
            ]
        if "adjustments" in entry:
            request["roleAdjustments"] = [
                {"triggerKind": trigger_kind(a), "trigger": a["trigger"], "muscleId": mid, "role": a["role"]}
                for a in entry["adjustments"] if (mid := self.muscle(a["muscle"], problems)) is not None
            ]
        if "jointActions" in entry:
            request["jointActions"] = [
                {"trigger": j.get("trigger") or "", "action": j["action"], "regime": j["regime"]}
                for j in entry["jointActions"]
            ]
        if "patterns" in entry:
            request["patterns"] = sorted(entry["patterns"])
        for key in ("descriptionEn", "descriptionFr"):
            if entry.get(key):
                request[key] = entry[key]
        for key in ("coachingCuesEn", "coachingCuesFr"):
            if entry.get(key):
                request[key] = entry[key]
            request[key] = cues(request.get(key))
        # The review lists what a movement allows; values decided later (phase 5) are kept, a
        # removal goes through the decisions overlay
        if "equipment" in entry:
            request["equipment"] = sorted(set(request["equipment"]) | set(entry["equipment"]))
        if "techniques" in entry:
            request["techniques"] = sorted(set(request["techniques"]) | set(entry["techniques"]))
        if "impliedEquipment" in entry:
            request["impliedEquipment"] = entry["impliedEquipment"]
        if entry.get("components"):
            request["components"] = [self.component(c, problems) for c in entry["components"]]
        self.usual_names(request, entry)
        self.decisions(request, self.overlay.get(entry["name"]) or {}, problems)
        return request

    def component(self, component, problems):
        name = component["component"]
        if name not in self.movement_ids:
            problems.append(f"composant inconnu : {name}")
        return {
            "componentOrder": component["order"],
            "movementId": self.movement_ids.get(name),
            "countsForRecords": bool(component.get("countsForRecords")),
            "techniques": split_values(component.get("techniques")),
            "equipment": split_values(component.get("equipment")),
        }

    @staticmethod
    def usual_name(entry: dict, existing: dict | None = None) -> dict:
        out = dict(existing or {})
        out["nameEn"] = entry["nameEn"]
        out.pop("new", None)
        for key in ("nameFr", "descriptionEn", "descriptionFr"):
            if entry.get(key) or key not in out:
                out[key] = entry.get(key) or out.get(key)
        if "techniques" in entry or not existing:
            out["techniques"] = split_values(entry.get("techniques"))
        if "equipment" in entry or not existing:
            out["equipment"] = split_values(entry.get("equipment"))
        if "patterns" in entry:
            out["patterns"] = split_values(entry.get("patterns"))
        return out

    def usual_names(self, request, entry):
        """New usual names are added; the others only rewrite the texts of an existing one (the
        phase 5 names removed for having no identity of their own stay removed, CD3)."""
        names = {u["nameEn"]: u for u in request["usualNames"]}
        for usual in entry.get("usualNames") or []:
            if usual.get("new") or usual["nameEn"] in names:
                names[usual["nameEn"]] = self.usual_name(usual, names.get(usual["nameEn"]))
        for usual in entry.get("newUsualNames") or []:
            names[usual["nameEn"]] = self.usual_name(usual, names.get(usual["nameEn"]))
        request["usualNames"] = list(names.values())

    # --- Decisions overlay ---

    def decisions(self, request, ops, problems):
        for code, role in (ops.get("roles") or {}).items():
            mid = self.muscle(code, problems)
            request["muscles"] = [m for m in request["muscles"] if m["muscleId"] != mid]
            if role:
                request["muscles"].append({"muscleId": mid, "role": role})
        for adjustment in ops.get("removeAdjustments") or []:
            mid = self.muscle(adjustment["muscle"], problems)
            request["roleAdjustments"] = [
                a for a in request["roleAdjustments"]
                if not (a["trigger"] == adjustment["trigger"] and a["muscleId"] == mid)
            ]
        for adjustment in ops.get("addAdjustments") or []:
            mid = self.muscle(adjustment["muscle"], problems)
            request["roleAdjustments"] = [
                a for a in request["roleAdjustments"]
                if not (a["trigger"] == adjustment["trigger"] and a["muscleId"] == mid)
            ] + [{"triggerKind": adjustment["kind"], "trigger": adjustment["trigger"], "muscleId": mid,
                  "role": adjustment["role"]}]
        for action in ops.get("removeJointActions") or []:
            request["jointActions"] = [
                j for j in request["jointActions"]
                if not (j["trigger"] == (action.get("trigger") or "") and j["action"] == action["action"])
            ]
        for action in ops.get("addJointActions") or []:
            key = (action.get("trigger") or "", action["action"])
            request["jointActions"] = [
                j for j in request["jointActions"] if (j["trigger"], j["action"]) != key
            ] + [{"trigger": key[0], "action": action["action"], "regime": action["regime"]}]
        for field, add, remove in (("equipment", "addEquipment", "removeEquipment"),
                                   ("techniques", "addTechniques", "removeTechniques"),
                                   ("requiredRules", "addRequiredRules", "removeRequiredRules")):
            values = set(request.get(field) or [])
            values |= set(ops.get(add) or [])
            values -= set(ops.get(remove) or [])
            request[field] = sorted(values)
        triggers = set(ops.get("removeTriggers") or [])
        request["roleAdjustments"] = [a for a in request["roleAdjustments"] if a["trigger"] not in triggers]
        request["jointActions"] = [j for j in request["jointActions"] if j["trigger"] not in triggers]
        removed = set(ops.get("removeUsualNames") or [])
        request["usualNames"] = [u for u in request["usualNames"] if u["nameEn"] not in removed]
        for usual in ops.get("usualNames") or []:
            names = {u["nameEn"]: u for u in request["usualNames"]}
            names[usual["nameEn"]] = self.usual_name(usual, names.get(usual["nameEn"]))
            request["usualNames"] = list(names.values())
        for key in ("descriptionEn", "descriptionFr", "coachingCuesEn", "coachingCuesFr"):
            if ops.get(key):
                request[key] = ops[key]
        for key, value in (ops.get("set") or {}).items():
            request[key] = value
