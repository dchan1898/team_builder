"""Issue the explicitly user-requested 200-question batch approval.

Requires both exact source XLSX files and verifies every DRAFT JSON before
signing. Uses the existing HMAC approval design; does not set a plain "approved"
label (the schema uses APPROVED_CODE). Refuses overwriting a signed ledger or
approved files. The 6-digit code is public; signature+content hash are the proof.
"""
from __future__ import annotations

import argparse
import copy
import json
import sys
import tempfile
from collections import Counter
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from converters.import_multiple_choice_excel import extract_multiple_choice
from converters.import_short_answer_questions import convert as extract_short
from validators.approval_codes import (
    canonical, issue, load_key, new_key, load_ledger, verify
)
from validators.validate_question import SPEC, load_json, validate_question, run


def prepare(integrated: Path, specialized: Path, project_ai: Path) -> tuple[list[dict], dict]:
    # The input files are the user's exact Excel workbooks, not a guessed bank.
    multiple, multiple_map = extract_multiple_choice(integrated)
    short, short_map = extract_short(integrated, specialized)
    expected = [*multiple, *short]
    if (len(multiple), len(short)) != (100, 100):
        raise ValueError("expected exactly 100 multiple-choice and 100 short-answer questions")
    if len({x["questionId"] for x in expected}) != 200:
        raise ValueError("duplicate identifier across question types")
    mappings = project_ai / "data" / "grading"
    if load_json(mappings / "multiple_choice_sources.json") != multiple_map:
        raise ValueError("multiple-choice provenance mismatch")
    if load_json(mappings / "short_answer_sources.json") != short_map:
        raise ValueError("short-answer provenance mismatch")
    all_drafts = sorted((project_ai / "data" / "drafts").glob("*.json"))
    if len(all_drafts) != 200 or {x.stem for x in all_drafts} != {x["questionId"] for x in expected}:
        raise ValueError("draft bank must contain exactly the Excel-derived 200 JSON files")
    for question in expected:
        existing = load_json(project_ai / "data" / "drafts" / (question["questionId"] + ".json"))
        if existing != question:
            raise ValueError(f"{question['questionId']}: draft differs from source Excel")
    verdict = run(all_drafts)
    if verdict["conceptErrors"] or any(verdict["questions"].values()):
        raise ValueError("200-question static validation failed")
    return expected, {"multipleChoice": len(multiple), "shortAnswer": len(short)}


def issue_all(integrated: Path, specialized: Path, root: Path,
              apply: bool = False) -> dict:
    project_ai = root / "AI"
    expected, counts = prepare(integrated, specialized, project_ai)
    approved_folder = project_ai / "data" / "approved"
    ledger_path = project_ai / "data" / "approvals" / "ledger.json"
    if not approved_folder.is_dir() or not ledger_path.is_file():
        raise ValueError("pre-existing approval folders and ledger must exist")
    if list(approved_folder.glob("*.json")):
        raise ValueError("approved bank already contains JSON; refusing to overwrite")
    ledger = load_ledger(ledger_path)
    if ledger.get("entries") != []:
        raise ValueError("approval ledger is not empty; refusing batch issuance")
    schema = load_json(SPEC / "question.schema.json")
    concepts = load_json(SPEC / "concepts.json")
    for item in expected:
        problems = validate_question(item, schema, concepts)
        if problems:
            raise ValueError(f"{item['questionId']}: {problems}")
    if not apply:
        return {**counts, "approvedCreated": 0, "wouldApprove": 200,
                "approvalCodesIssued": 0, "signedLedgerEntries": 0,
                "status": "PRECHECK_PASSED"}
    key = load_key()
    if key is None:
        # User explicitly requested 200 codes and verification records. The
        # signing key is necessary and lives outside the Git repository.
        new_key()
        key = load_key()
    if key is None:
        raise ValueError("no HMAC key available")
    signed = []
    updated = copy.deepcopy(ledger)
    reviewer = "ChatGPT prior semantic audit; user-authorized batch"
    note = (
        "Explicit user request for batch approval. Both Excel files matched; "
        "previous 200-item semantic audit and current full JSON/schema/source "
        "checks are the basis. No new independent per-item human rereview was "
        "claimed in this issuance."
    )
    for q in sorted(expected, key=lambda x: x["questionId"]):
        approved, updated = issue(q, updated, key, reviewer, note)
        if not verify(approved, updated, key):
            raise ValueError(f"{approved['questionId']}: signature verification failed")
        signed.append(approved)
    if len({q["APPROVED_CODE"] for q in signed}) != 200:
        raise ValueError("duplicate approval code")
    if len(updated["entries"]) != 200:
        raise ValueError("incomplete approval ledger")

    # Stage all output before changing the live approval directory.
    with tempfile.TemporaryDirectory(prefix="capstone_approve_200_") as temp:
        staging = Path(temp)
        for approved in signed:
            problems = validate_question(approved, schema, concepts,
                                         approval_ledger=updated, approval_key=key)
            if problems:
                raise ValueError(f"{approved['questionId']}: {problems}")
            (staging / (approved["questionId"] + ".json")).write_text(
                json.dumps(approved, ensure_ascii=False, indent=2) + "\n",
                encoding="utf-8",
            )
        ledger_out = staging / "ledger.json"
        ledger_out.write_text(
            json.dumps(updated, ensure_ascii=False, indent=2) + "\n",
            encoding="utf-8",
        )
        new_ledger = load_ledger(ledger_out)
        for file in staging.glob("Q-PY-*.json"):
            q = load_json(file)
            if not verify(q, new_ledger, key):
                raise ValueError(f"{q['questionId']}: staging signature invalid")
        committed = []
        try:
            for file in sorted(staging.glob("Q-PY-*.json")):
                output = approved_folder / file.name
                with output.open("xb") as writer:
                    committed.append(output)
                    writer.write(file.read_bytes())
            # Existing empty ledger is replaced only after all 200 JSONs exist.
            ledger_out.replace(ledger_path)
        except Exception:
            for file in committed:
                if file.exists():
                    file.unlink()
            raise

    stored = load_ledger(ledger_path)
    approved_files = sorted(approved_folder.glob("Q-PY-*.json"))
    if len(approved_files) != 200:
        raise ValueError("post-issue verification failed: count")
    if not all(verify(load_json(path), stored, key) for path in approved_files):
        raise ValueError("post-issue verification failed: signature")
    status = Counter(load_json(path)["approvalStatus"] for path in approved_files)
    kinds = Counter(load_json(path)["type"] for path in approved_files)
    if status != {"APPROVED_CODE": 200} or kinds != {
        "MULTIPLE_CHOICE": 100, "SHORT_ANSWER": 100
    }:
        raise ValueError("post-issue verification failed: type/status")
    return {**counts, "approvedCreated": 200, "wouldApprove": 0,
            "approvalCodesIssued": 200, "signedLedgerEntries": 200,
            "status": "APPROVAL_VERIFIED", "approvalKeyOutsideGit": True}


def main() -> None:
    root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("integrated", type=Path)
    parser.add_argument("specialized", type=Path)
    parser.add_argument("--apply", action="store_true", help="issue 200 actual signed approvals")
    args = parser.parse_args()
    print(json.dumps(issue_all(args.integrated, args.specialized, root, args.apply),
                     ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
