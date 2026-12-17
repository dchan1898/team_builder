"""Convert the 100 multiple-choice questions in the integrated Excel to DRAFT JSON.

Input: latest combined Python question bank (worksheet 1; header row 4).
The option text is written across consecutive F cells, marked with ✓ 정답.
Keep the Excel's DIRECT rightPosition and preserve original source citations
in a separate provenance map. Do not modify any original XLSX, existing JSON,
human approvals, or the approval ledger.

M01..M10 per concept map to suffix 001..010. The former standalone
Q-PY-BAS-01-001 sample is not part of the question bank. Source IDs are
retained in the separate provenance map.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import tempfile
from pathlib import Path
from collections import Counter

try:
    from .import_short_answer_excel import _worksheet_rows
except ImportError:  # direct command-line use
    from import_short_answer_excel import _worksheet_rows
import sys
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from validators.validate_question import load_json, validate_question, SPEC

SOURCE_HEADERS = [
    "개념 ID", "문항 ID", "난이도", "문항 유형", "문제 전문",
    "정답 선택지 / 모범답안 전문", "해설 / 필수 평가 요소",
    "국내 참고 자료", "공개 출처 URL",
]
STAGE = {"BAS": "BASIC", "BEG": "BEGINNER", "INT": "INTERMEDIATE", "ADV": "ADVANCED"}
CHOICE_LABELS = "①②③④⑤"
M_ID = re.compile(r"^M([0-9]{2})$")
CONCEPT_ID = re.compile(r"^PY-(BAS|BEG|INT|ADV)-[0-9]{2}$")


def _parse_option(text: str, position: int, source: str) -> tuple[str, bool]:
    if not text or position > 5:
        raise ValueError(f"{source}: missing/extra option")
    raw = text.strip()
    if not raw.startswith(CHOICE_LABELS[position - 1]):
        raise ValueError(f"{source}: invalid numbered option {position}: {raw!r}")
    value = raw[1:].strip()
    right = bool(re.search(r"\s*✓\s*정답\s*$", value))
    if right:
        value = re.sub(r"\s*✓\s*정답\s*$", "", value).strip()
    if not value:
        raise ValueError(f"{source}: empty option text")
    if "✓" in value:
        raise ValueError(f"{source}: stray correct-answer marker")
    return value, right


def extract_multiple_choice(xlsx: Path) -> tuple[list[dict], dict]:
    if not xlsx.is_file():
        raise FileNotFoundError(xlsx)
    sha = hashlib.sha256(xlsx.read_bytes()).hexdigest()
    current = None
    rows = []
    seen = set()
    header = None

    def close_question():
        nonlocal current
        if current is None:
            return
        options = current.pop("rawOptions")
        expect = 3 if current["kind"] == "THREE_CHOICE" else 5
        if len(options) != expect:
            raise ValueError(f"{current['sourceId']}: expected {expect} options; got {len(options)}")
        values = [_parse_option(option, index + 1, current["sourceId"])
                  for index, option in enumerate(options)]
        right = [index for index, (_, is_right) in enumerate(values) if is_right]
        if len(right) != 1:
            raise ValueError(f"{current['sourceId']}: expected exactly one ✓ 정답")
        correct_position = right[0] + 1
        choice_values = [t for t, _ in values]
        if len(set(choice_values)) != expect:
            raise ValueError(f"{current['sourceId']}: duplicate option contents")
        # Author the JSON slots RIGHT first. Wrong choices retain Excel order.
        choices = {"RIGHT": choice_values[right[0]]}
        choices.update({f"WRONG_ANS_{i + 1}": v for i, v in enumerate(
            value for j, value in enumerate(choice_values) if j != right[0])})
        excel_m = current["excelNumber"]
        qid = f"Q-{current['conceptId']}-{excel_m:03d}"
        record = {
            "schemaVersion": "5.0.0",
            "questionId": qid,
            "stageId": current["stageId"],
            "conceptId": current["conceptId"],
            "difficulty": current["difficulty"],
            "type": "MULTIPLE_CHOICE",
            "multipleChoiceKind": current["kind"],
            "stem": current["stem"],
            "options": choices,
            "optionPlacement": {"mode": "DIRECT", "rightPosition": correct_position},
            "answer": choices["RIGHT"],
            "explanation": current["explanation"],
            "equivalenceGroupId": f"EQ-{current['conceptId']}-M{excel_m:02d}",
            "approvalStatus": "DRAFT",
        }
        rows.append((record, {"sourceQuestionId": current["sourceId"],
                              "sourceRow": current["row"],
                              "reference": current["reference"],
                              "sourceUrl": current["sourceUrl"]}))
        current = None

    for row_number, cells in _worksheet_rows(xlsx):
        if row_number == 4:
            header = [cells.get(chr(65 + col), "").strip() for col in range(9)]
            if header != SOURCE_HEADERS:
                raise ValueError(f"unexpected integrated workbook header: {header}")
        source_id = (cells.get("B") or "").strip()
        concept_id = (cells.get("A") or "").strip()
        m = M_ID.fullmatch(source_id)
        if m:
            close_question()
            if not CONCEPT_ID.fullmatch(concept_id):
                raise ValueError(f"row {row_number}: invalid concept ID")
            kind = (cells.get("D") or "").strip()
            if kind not in ("THREE_CHOICE", "FIVE_CHOICE"):
                raise ValueError(f"row {row_number}: unexpected multiple choice kind")
            if int(m.group(1)) not in range(1, 11):
                raise ValueError(f"row {row_number}: unexpected M sequence")
            original = f"{concept_id}/{source_id}"
            if original in seen:
                raise ValueError(f"{original}: duplicate source ID")
            seen.add(original)
            current = {
                "sourceId": original, "excelNumber": int(m.group(1)),
                "row": row_number,
                "conceptId": concept_id,
                "stageId": STAGE[concept_id.split("-")[1]],
                "difficulty": (cells.get("C") or "").strip(),
                "kind": kind,
                "stem": (cells.get("E") or "").strip(),
                "explanation": (cells.get("G") or "").strip(),
                "reference": (cells.get("H") or "").strip(),
                "sourceUrl": (cells.get("I") or "").strip(),
                "rawOptions": [],
            }
            if not all(current[k] for k in ("stem", "explanation", "reference", "sourceUrl", "difficulty")):
                raise ValueError(f"{original}: incomplete stem/explanation/provenance")
        elif source_id or concept_id:
            close_question()
        if current is not None:
            option_text = cells.get("F") or ""
            if option_text:
                current["rawOptions"].append(option_text)
    close_question()
    if header is None:
        raise ValueError("missing workbook header")
    if len(rows) != 100:
        raise ValueError(f"expected 100 multiple-choice questions; got {len(rows)}")
    if Counter(q["multipleChoiceKind"] for q, _ in rows) != {
        "THREE_CHOICE": 50, "FIVE_CHOICE": 50,
    }:
        raise ValueError("3/5-choice distribution mismatch")
    if len({q["questionId"] for q, _ in rows}) != 100:
        raise ValueError("generated JSON question ID collision")
    counts = Counter(q["conceptId"] for q, _ in rows)
    if len(counts) != 10 or any(n != 10 for n in counts.values()):
        raise ValueError("concept allocation mismatch")
    provenance = {
        "sourceFile": xlsx.name,
        "sourceSha256": sha,
        "sourceType": "INTEGRATED_EXCEL_MULTIPLE_CHOICE",
        "mapping": {q["questionId"]: row for q, row in rows},
    }
    return [q for q, _ in rows], provenance


def write_drafts(source: Path, dest_dir: Path, mapping_path: Path, apply: bool = False) -> dict:
    questions, provenance = extract_multiple_choice(source)
    schema = load_json(SPEC / "question.schema.json")
    concepts = load_json(SPEC / "concepts.json")
    for q in questions:
        errors = validate_question(q, schema, concepts)
        if errors:
            raise ValueError(f"{q['questionId']}: {errors}")
    if dest_dir.is_dir():
        existing_ids = {
            x.get("questionId"): x for path in dest_dir.glob("*.json")
            for x in [load_json(path)]
        }
    else:
        existing_ids = {}
    if any(q["questionId"] in existing_ids for q in questions):
        raise ValueError("target JSON question ID is already in the draft bank; refusing overwrite")
    if mapping_path.exists():
        raise FileExistsError(f"provenance mapping already exists: {mapping_path}")
    # Validate output files as a whole, before creating or modifying any files.
    from validators.validate_question import run
    existing = list(dest_dir.glob("*.json")) if dest_dir.is_dir() else []
    with tempfile.TemporaryDirectory() as scratch:
        tmp = Path(scratch)
        for q in questions:
            (tmp / (q["questionId"] + ".json")).write_text(
                json.dumps(q, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        result = run([*existing, *sorted(tmp.glob("*.json"))])
        all_errors = {name: problems for name, problems in result["questions"].items() if problems}
        if result["conceptErrors"] or all_errors:
            raise ValueError(f"full draft bank validation failed: {all_errors} {result['conceptErrors']}")
    report = {
        "sourceQuestions": len(questions),
        "threeChoice": 50,
        "fiveChoice": 50,
        "draftsCreated": 100 if apply else 0,
        "wouldCreateDrafts": 0 if apply else 100,
        "approvedModified": 0,
        "mappingPath": str(mapping_path),
        "sourceSha256": provenance["sourceSha256"],
    }
    if not apply:
        return report
    dest_dir.mkdir(parents=True, exist_ok=True)
    mapping_path.parent.mkdir(parents=True, exist_ok=True)
    created = []
    try:
        for q in questions:
            f = dest_dir / (q["questionId"] + ".json")
            with f.open("x", encoding="utf-8") as handle:
                created.append(f)
                json.dump(q, handle, ensure_ascii=False, indent=2)
                handle.write("\n")
        with mapping_path.open("x", encoding="utf-8") as handle:
            json.dump(provenance, handle, ensure_ascii=False, indent=2)
            handle.write("\n")
        created.append(mapping_path)
    except Exception:
        for f in created:
            if f.exists():
                f.unlink()
        raise
    return report


def main():
    root = Path(__file__).resolve().parents[2]
    parser = argparse.ArgumentParser()
    parser.add_argument("xlsx", type=Path)
    parser.add_argument("--draft-dir", type=Path, default=root / "data" / "drafts")
    parser.add_argument("--mapping", type=Path,
                        default=root / "data" / "grading" / "multiple_choice_sources.json")
    parser.add_argument("--apply", action="store_true")
    args = parser.parse_args()
    print(json.dumps(write_drafts(args.xlsx, args.draft_dir,
                                  args.mapping, apply=args.apply),
                     ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
