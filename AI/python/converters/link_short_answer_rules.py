"""Safely link imported Excel G/H rules to existing question-bank JSON.

The Excel S01 identifier is NOT an internal Q-PY-... ID. A wrong numeric
mapping can overwrite an MC question. Match existing SHORT_ANSWER questions by
the original concept, stage, difficulty, full stem and full canonical answer.

Run before human APPROVED_CODE issuance: approval signatures bind every field.
Existing approved JSON is immutable; a change requires a separate human review
and a new signed approval, never an automatic patch.
"""
from __future__ import annotations

import argparse
import copy
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from validators.validate_question import load_json, validate_question, SPEC
from validators.approval_codes import load_key, load_ledger, verify


def load_rules(path: Path) -> dict:
    data = load_json(path)
    if not isinstance(data, dict) or data.get("sourceType") != "SHORT_ANSWER_EXCEL":
        raise ValueError("not a short-answer Excel grading sidecar")
    if data.get("schemaVersion") != "5.0.0" or data.get("approvalStatus") != "DRAFT":
        raise ValueError("unexpected sidecar schema or approval status")
    rules = data.get("questions")
    if not isinstance(rules, dict) or not rules:
        raise ValueError("no Excel grading rules")
    for source_key, item in rules.items():
        if not isinstance(item, dict):
            raise ValueError(f"{source_key}: invalid entry")
        expected = f"{item.get('conceptId')}/{item.get('sourceQuestionId')}"
        if source_key != expected:
            raise ValueError(f"{source_key}: unexpected Excel source identity")
        if not all(isinstance(item.get(k), str) and item[k]
                   for k in ("conceptId", "stageId", "difficulty", "stem", "answer")):
            raise ValueError(f"{source_key}: incomplete source identity")
        grading = item.get("ANSWER_RULE")
        if not isinstance(grading, dict) or grading.get("mode") not in ("EXACT", "AI_REVIEW"):
            raise ValueError(f"{source_key}: missing grading rule")
        if grading["mode"] == "AI_REVIEW":
            if not all(isinstance(grading.get(k), list) and grading[k]
                       for k in ("requiredKeywords", "requiredEvaluationElements")):
                raise ValueError(f"{source_key}: incomplete G/H grading rule")
    return rules


def matching_source(question: dict, rules: dict) -> tuple[str, dict] | None:
    """Never join by the numerical suffix alone: S01 may collide with M01."""
    if question.get("type") != "SHORT_ANSWER":
        return None
    same_concept_stem = [
        (source, row) for source, row in rules.items()
        if row["conceptId"] == question.get("conceptId")
        and row["stem"] == question.get("stem")
    ]
    if not same_concept_stem:
        return None
    matches = [
        (source, row) for source, row in same_concept_stem
        if row["answer"] == question.get("answer")
        and row["stageId"] == question.get("stageId")
        and row["difficulty"] == question.get("difficulty")
    ]
    if len(matches) != 1:
        raise ValueError(
            f"{question.get('questionId')}: Excel stem matches but answer/stage/difficulty "
            f"differs, or there are ambiguous source rows"
        )
    return matches[0]


def link_bank(rules: dict, draft_dir: Path, approved_dir: Path, apply: bool = False) -> dict:
    """Join DRAFT before approval; audit signed approved files without mutation."""
    schema = load_json(SPEC / "question.schema.json")
    concepts = load_json(SPEC / "concepts.json")
    jobs = []
    matched_sources = set()
    existing = []
    scanned = {"draft": 0, "approved": 0, "nonShortAnswer": 0,
               "matchedDraft": 0, "alreadyLinked": 0, "matchedApproved": 0}
    for folder, expected_status in ((draft_dir, "DRAFT"), (approved_dir, "APPROVED_CODE")):
        if not folder.is_dir():
            continue
        for path in sorted(folder.glob("*.json")):
            q = load_json(path)
            status = q.get("approvalStatus")
            if status != expected_status:
                raise ValueError(f"{path}: unexpected approval status {status}")
            scanned["draft" if status == "DRAFT" else "approved"] += 1
            if q.get("type") != "SHORT_ANSWER":
                scanned["nonShortAnswer"] += 1
                continue
            match = matching_source(q, rules)
            if match is None:
                continue
            source_key, source = match
            if source_key in matched_sources:
                raise ValueError(f"{source_key}: assigned to more than one JSON question")
            matched_sources.add(source_key)
            new_rule = copy.deepcopy(source["ANSWER_RULE"])
            old_rule = q.get("ANSWER_RULE")
            if status == "APPROVED_CODE":
                # The rules must already be part of the signed JSON.
                # Never modify an approved question or silently trust its label.
                key = load_key()
                ledger = load_ledger(approved_dir.parent / "approvals" / "ledger.json")
                if not verify(q, ledger, key):
                    raise ValueError(f"{path}: approval signature could not be verified")
                if old_rule != new_rule:
                    raise ValueError(
                        f"{path}: signed APPROVED_CODE contents cannot be changed. "
                        "Manual review and re-approval required."
                    )
                scanned["matchedApproved"] += 1
                continue
            if old_rule is not None and old_rule != new_rule:
                raise ValueError(f"{path}: conflicting existing ANSWER_RULE; refusing overwrite")
            linked = dict(q)
            linked["ANSWER_RULE"] = new_rule
            errors = validate_question(linked, schema, concepts)
            if errors:
                raise ValueError(f"{path}: linked question invalid: {'; '.join(errors)}")
            if old_rule == new_rule:
                scanned["alreadyLinked"] += 1
            else:
                jobs.append((path, linked))
                scanned["matchedDraft"] += 1
    # Atomic per-file replacement after all source links have been validated.
    # No approved files, ledger contents, or JSON keys outside ANSWER_RULE touched.
    if apply:
        for path, linked in jobs:
            tmp = path.with_name(path.name + ".grading.tmp")
            try:
                tmp.write_text(json.dumps(linked, ensure_ascii=False, indent=2) + "\n",
                               encoding="utf-8")
                tmp.replace(path)
            finally:
                if tmp.exists():
                    tmp.unlink()
    return {
        "sourceRules": len(rules),
        "matchedSourceRules": len(matched_sources),
        "unmatchedSourceRules": len(rules) - len(matched_sources),
        "wouldLinkDrafts": len(jobs) if not apply else 0,
        "linkedDrafts": len(jobs) if apply else 0,
        "approvedModified": 0,
        "applied": apply,
        **scanned
    }


def main() -> None:
    root = Path(__file__).resolve().parents[2]
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("sidecar", type=Path)
    parser.add_argument("--draft-dir", type=Path, default=root / "data" / "drafts")
    parser.add_argument("--approved-dir", type=Path, default=root / "data" / "approved")
    parser.add_argument("--apply", action="store_true",
                        help="Only update validated DRAFT files; never approved ones")
    args = parser.parse_args()
    report = link_bank(load_rules(args.sidecar), args.draft_dir,
                       args.approved_dir, apply=args.apply)
    print(json.dumps(report, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
