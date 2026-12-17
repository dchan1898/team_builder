"""Static question, concept and human-approval integrity validation; NEVER execute code."""
from __future__ import annotations

import argparse
import ast
import json
import os
import random
import re
from pathlib import Path

from jsonschema import Draft202012Validator
try:
    from .approval_codes import load_key, load_ledger, verify
except ImportError:  # direct script execution from python/validators
    from approval_codes import load_key, load_ledger, verify

SPEC = Path(__file__).resolve().parents[2] / "specs"
STAGES = ("BASIC", "BEGINNER", "INTERMEDIATE", "ADVANCED")
DIFFICULTIES = ("EASY", "MEDIUM", "HARD", "VERY_HARD")


def _reject_duplicate_keys(pairs):
    obj = {}
    for key, value in pairs:
        if key in obj:
            raise ValueError(f"duplicate JSON key: {key}")
        obj[key] = value
    return obj


def load_json(path: Path):
    return json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=_reject_duplicate_keys)


def validate_concepts(data: dict) -> list[str]:
    errors: list[str] = []
    stages = data.get("stages", [])
    if not isinstance(stages, list) or not isinstance(data.get("concepts"), list):
        return ["missing stage/concept list"]
    ids = [s.get("id") for s in stages]
    stage_map = {s.get("id"): s for s in stages}
    if len(ids) != len(set(ids)) or set(ids) != set(STAGES):
        errors.append("stage IDs must be unique BASIC/BEGINNER/INTERMEDIATE/ADVANCED")
    for order, sid in enumerate(STAGES):
        s = stage_map.get(sid)
        if not s:
            continue
        previous = STAGES[order - 1] if order else None
        if s.get("order") != order + 1 or s.get("prerequisiteStage") != previous:
            errors.append(f"{sid}: stage prerequisite/order mismatch")
        allowed = s.get("allowedDifficulties", [])
        if not allowed or len(allowed) != len(set(allowed)) or any(d not in DIFFICULTIES for d in allowed):
            errors.append(f"{sid}: invalid permitted difficulties")
        start = s.get("startDifficulty")
        if start not in allowed:
            errors.append(f"{sid}: invalid start difficulty")
        if "VERY_HARD" not in allowed and start != "EASY":
            errors.append(f"{sid}: without VERY_HARD the start must be EASY")
        if "VERY_HARD" not in allowed and start in ("HARD", "VERY_HARD"):
            errors.append(f"{sid}: forbidden HARD/VERY_HARD start")
    concepts = data["concepts"]
    concept_ids = [c.get("id") for c in concepts]
    if len(concept_ids) != len(set(concept_ids)):
        errors.append("duplicate concept IDs")
    concept_map = {c.get("id"): c for c in concepts}
    prefixes = {"BASIC": "BAS", "BEGINNER": "BEG",
                "INTERMEDIATE": "INT", "ADVANCED": "ADV"}
    for sid, prefix in prefixes.items():
        group = [c for c in concepts if c.get("stageId") == sid]
        orders = [c.get("orderInStage") for c in group]
        if orders != list(range(1, len(group) + 1)):
            errors.append(f"{sid}: concept order must follow listed prerequisites")
        for i, concept in enumerate(group):
            cid = concept.get("id")
            if not isinstance(cid, str) or not re.fullmatch(r"PY-" + prefix + r"-[0-9]{2}", cid):
                errors.append(f"{cid}: invalid concept ID or stage prefix")
            expected = [group[i - 1]["id"]] if i > 0 else []
            if concept.get("prerequisites") != expected:
                errors.append(f"{cid}: prerequisites must be previous listed concept")
    for c in concepts:
        if c.get("stageId") not in STAGES:
            errors.append(f"{c.get('id')}: invalid or missing stageId")
        for parent in c.get("prerequisites", []):
            if parent not in concept_map:
                errors.append(f"{c.get('id')}: unknown prerequisite {parent}")
    return sorted(set(errors))


def place_options(question: dict, rng: random.Random | None = None) -> dict:
    """Preview/render choice placement; never expose answer labels to students."""
    if question.get("type") != "MULTIPLE_CHOICE":
        raise ValueError("not a multiple-choice question")
    kinds = {"THREE_CHOICE": 2, "FIVE_CHOICE": 4}
    kind = question.get("multipleChoiceKind")
    if kind not in kinds:
        raise ValueError("unknown multiple-choice kind")
    options = question["options"]
    labels = ["RIGHT", *[f"WRONG_ANS_{i}" for i in range(1, kinds[kind] + 1)]]
    if set(options) != set(labels):
        raise ValueError("invalid choice slots")
    placement = question["optionPlacement"]
    if placement["mode"] == "DIRECT":
        pos = placement["rightPosition"]
        if not 1 <= pos <= len(labels):
            raise ValueError("invalid right position")
        labels.remove("RIGHT")
        labels.insert(pos - 1, "RIGHT")
    elif placement["mode"] == "RANDOM":
        (rng or random.SystemRandom()).shuffle(labels)
    else:
        raise ValueError("unknown placement mode")
    # Internal scoring metadata: never send rightPosition to a student.
    return {"choices": [options[slot] for slot in labels],
            "rightPosition": labels.index("RIGHT") + 1}


def validate_question(
    data: dict, schema: dict, concepts: dict,
    approval_ledger: dict | None = None, approval_key: bytes | None = None
) -> list[str]:
    if not isinstance(data, dict):
        return ["question must be an object"]
    errors = [
        f"{'/'.join(map(str, e.path)) or 'root'}: {e.message}"
        for e in Draft202012Validator(schema).iter_errors(data)
    ]
    concept_map = {item["id"]: item for item in concepts["concepts"]}
    cid = data.get("conceptId")
    if cid not in concept_map:
        errors.append("unknown conceptId")
    elif data.get("stageId") != concept_map[cid]["stageId"]:
        errors.append("stageId does not match conceptId")
    qid = data.get("questionId")
    if isinstance(qid, str) and isinstance(cid, str) and not qid.startswith(f"Q-{cid}-"):
        errors.append("questionId does not match conceptId")
    if data.get("type") == "MULTIPLE_CHOICE":
        options = data.get("options")
        if isinstance(options, dict) and options:
            if next(iter(options)) != "RIGHT":
                errors.append("RIGHT must be the first authored choice slot")
            texts = list(options.values())
            if len(texts) != len(set(texts)):
                errors.append("choice content must be distinct")
            if data.get("answer") != options.get("RIGHT"):
                errors.append("answer must match options.RIGHT")
        if data.get("multipleChoiceKind") not in ("THREE_CHOICE", "FIVE_CHOICE"):
            errors.append("invalid multiple-choice subtype")
    if data.get("type") == "SHORT_ANSWER":
        # EXACT and AI_REVIEW are explicit source-derived modes. Never infer EXACT
        # from an absent ANSWER_RULE; the dedicated Excel marks EXACT in G.
        grading = data.get("ANSWER_RULE")
        if not isinstance(grading, dict):
            errors.append("SHORT_ANSWER requires Excel-derived ANSWER_RULE")
        elif grading.get("mode") == "EXACT" and "acceptedAnswers" in grading:
            if data.get("answer") not in grading["acceptedAnswers"]:
                errors.append("canonical answer must be an accepted exact answer")
    if "shortAnswerGrading" in data:
        errors.append("legacy shortAnswerGrading is removed; use optional ANSWER_RULE")
    if data.get("type") == "OUTPUT":
        errors.append("OUTPUT is removed; use SHORT_ANSWER (default EXACT) with optional code")
    code = data.get("code")
    if isinstance(code, str) and code.strip():
        try:
            ast.parse(code)
        except SyntaxError as exc:
            errors.append(f"Python syntax error: {exc.msg}")
    if data.get("approvalStatus") == "APPROVED_CODE":
        if not verify(data, approval_ledger, approval_key):
            errors.append("APPROVED_CODE has no valid signed ledger record; not approved")
    return sorted(set(errors))


def run(question_paths: list[Path], spec_dir: Path = SPEC) -> dict:
    schema = load_json(spec_dir / "question.schema.json")
    concepts = load_json(spec_dir / "concepts.json")
    ledger = load_ledger(spec_dir.parent / "data" / "approvals" / "ledger.json")
    key = load_key()
    result = {"conceptErrors": validate_concepts(concepts), "questions": {}}
    known_ids: set[str] = set()
    fingerprints: dict[tuple[str, str], str] = {}
    for path in question_paths:
        try:
            question = load_json(path)
            errors = validate_question(question, schema, concepts, ledger, key)
            qid = question.get("questionId")
            if qid in known_ids:
                errors.append("duplicate question ID")
            known_ids.add(qid)
            fingerprint = (
                question.get("stem", "").strip().casefold(),
                (question.get("code") or "").strip(),
            )
            if fingerprint in fingerprints:
                errors.append(f"duplicate question content: {fingerprints[fingerprint]}")
            fingerprints[fingerprint] = str(path)
        except (OSError, ValueError, TypeError, AttributeError) as exc:
            errors = [f"read/parse error: {exc}"]
        result["questions"][str(path)] = sorted(set(errors))
    return result


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("paths", nargs="+", type=Path)
    args = parser.parse_args()
    paths = [path for original in args.paths
             for path in (sorted(original.glob("*.json")) if original.is_dir() else [original])]
    result = run(paths)
    print(json.dumps(result, ensure_ascii=False, indent=2))
    raise SystemExit(1 if result["conceptErrors"] or any(result["questions"].values()) else 0)


if __name__ == "__main__":
    main()
