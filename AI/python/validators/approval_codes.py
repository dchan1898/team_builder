"""Six-digit human-review approval codes with a separately kept HMAC signing key.

The code is a tracking label, not a secret or cryptographic authorization.
Only a verified ledger record plus an out-of-repository key authorizes publication.
No code is issued until a reviewer explicitly requests the 'issue' command.
"""
from __future__ import annotations

import argparse
import hashlib
import hmac
import json
import os
import secrets
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
LEDGER = ROOT / "data" / "approvals" / "ledger.json"
KEY_PATH = Path(os.getenv("LOCALAPPDATA", str(Path.home()))) / "CapstoneAI" / "approval-key.hex"


def canonical(value: object) -> bytes:
    return json.dumps(value, sort_keys=True, ensure_ascii=False, separators=(",", ":")).encode("utf-8")


def content_hash(question: dict) -> str:
    unsigned = {k: v for k, v in question.items() if k not in ("approvalStatus", "APPROVED_CODE")}
    return hashlib.sha256(canonical(unsigned)).hexdigest()


def load_key() -> bytes | None:
    value = os.environ.get("AI_APPROVAL_HMAC_KEY")
    if not value and KEY_PATH.exists():
        value = KEY_PATH.read_text(encoding="ascii").strip()
    if not value:
        return None
    try:
        data = bytes.fromhex(value)
    except ValueError as exc:
        raise ValueError("approval key must be hex") from exc
    if len(data) != 32:
        raise ValueError("approval key must be 32 bytes")
    return data


def new_key() -> Path:
    """Create a local signing key (only on explicit init-key command)."""
    if KEY_PATH.exists():
        raise ValueError("approval key already exists; refusing to overwrite")
    KEY_PATH.parent.mkdir(parents=True, exist_ok=True)
    KEY_PATH.write_text(secrets.token_hex(32) + "\n", encoding="ascii")
    return KEY_PATH


def load_ledger(path: Path = LEDGER) -> dict:
    if not path.exists():
        return {"version": "1.0.0", "entries": []}
    data = json.loads(path.read_text(encoding="utf-8"))
    if not isinstance(data, dict) or not isinstance(data.get("entries"), list):
        raise ValueError("invalid approval ledger format")
    return data


def sign(entry: dict, key: bytes) -> str:
    payload = {name: value for name, value in entry.items() if name != "signature"}
    return hmac.new(key, canonical(payload), hashlib.sha256).hexdigest()


def verify(question: dict, ledger: dict | None, key: bytes | None) -> bool:
    if key is None or ledger is None:
        return False
    if question.get("approvalStatus") != "APPROVED_CODE":
        return False
    qid = question.get("questionId")
    code = question.get("APPROVED_CODE")
    if not isinstance(code, str) or len(code) != 6 or not code.isascii() or not code.isdigit():
        return False
    entries = ledger.get("entries", [])
    if not isinstance(entries, list):
        return False
    matching = [row for row in entries if isinstance(row, dict) and row.get("questionId") == qid]
    if len(matching) != 1:
        return False
    entry = matching[0]
    if sum(isinstance(row, dict) and row.get("APPROVED_CODE") == code for row in entries) != 1:
        return False
    if entry.get("APPROVED_CODE") != code or entry.get("contentSha256") != content_hash(question):
        return False
    signature = entry.get("signature")
    return isinstance(signature, str) and hmac.compare_digest(signature, sign(entry, key))


def issue(question: dict, ledger: dict, key: bytes, reviewer: str, note: str) -> tuple[dict, dict]:
    """Call only AFTER separate human review and successful DRAFT validation."""
    if question.get("approvalStatus") != "DRAFT":
        raise ValueError("only DRAFT questions may be approved")
    if not reviewer.strip() or not note.strip():
        raise ValueError("reviewer and review note are required")
    entries = ledger.get("entries", [])
    if any(row.get("questionId") == question.get("questionId") for row in entries):
        raise ValueError("question already has a code")
    used = {row.get("APPROVED_CODE") for row in entries}
    if len(used) >= 1000000:
        raise ValueError("approval code space exhausted")
    while True:
        code = f"{secrets.randbelow(1000000):06d}"
        if code not in used:
            break
    approved = {**question, "approvalStatus": "APPROVED_CODE", "APPROVED_CODE": code}
    entry = {
        "questionId": question["questionId"],
        "APPROVED_CODE": code,
        "contentSha256": content_hash(approved),
        "schemaVersion": question["schemaVersion"],
        "reviewer": reviewer.strip(),
        "reviewNote": note.strip(),
        "approvedAt": datetime.now(timezone.utc).isoformat(),
    }
    entry["signature"] = sign(entry, key)
    new_ledger = {**ledger, "entries": [*entries, entry]}
    if not verify(approved, new_ledger, key):
        raise ValueError("approval verification failed")
    return approved, new_ledger


def main() -> None:
    parser = argparse.ArgumentParser(description="Human-reviewed approval code issuance")
    sub = parser.add_subparsers(dest="command", required=True)
    sub.add_parser("init-key")
    generate = sub.add_parser("issue")
    generate.add_argument("question", type=Path)
    generate.add_argument("--reviewer", required=True)
    generate.add_argument("--review-note", required=True)
    generate.add_argument("--confirm-reviewed", action="store_true")
    check = sub.add_parser("verify")
    check.add_argument("questions", nargs="*", type=Path)
    args = parser.parse_args()

    if args.command == "init-key":
        print("Local key created at:", new_key())
        return

    key = load_key()
    if key is None:
        raise SystemExit("No approval key: issue/verify denied. Run explicit init-key on the review machine.")
    from validate_question import load_json, validate_question, SPEC
    schema = load_json(SPEC / "question.schema.json")
    concepts = load_json(SPEC / "concepts.json")
    ledger = load_ledger()

    if args.command == "issue":
        if not args.confirm_reviewed:
            raise SystemExit("Human review confirmation required; no code issued")
        original = load_json(args.question)
        errors = validate_question(original, schema, concepts)
        if errors:
            raise SystemExit("Draft validation failed: " + "; ".join(errors))
        approved, updated = issue(original, ledger, key, args.reviewer, args.review_note)
        out = ROOT / "data" / "approved" / args.question.name
        if out.exists():
            raise SystemExit("Approved file already exists; refusing overwrite")
        # A missing or partial ledger/approved file fails the verification gate.
        LEDGER.parent.mkdir(parents=True, exist_ok=True)
        out.parent.mkdir(parents=True, exist_ok=True)
        LEDGER.write_text(json.dumps(updated, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        out.write_text(json.dumps(approved, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        print("Issued APPROVED_CODE for", approved["questionId"], ":", approved["APPROVED_CODE"])
    else:
        paths = args.questions or sorted((ROOT / "data" / "approved").glob("*.json"))
        result = {}
        for path in paths:
            question = load_json(path)
            result[str(path)] = validate_question(question, schema, concepts,
                                                   approval_ledger=ledger, approval_key=key)
        print(json.dumps(result, ensure_ascii=False, indent=2))
        raise SystemExit(1 if any(result.values()) else 0)


if __name__ == "__main__":
    main()
