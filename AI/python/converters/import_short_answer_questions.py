"""Build 100 DRAFT short-answer question JSONs from two verified Excel sources.

The integrated bank provides original stem, answer, difficulty, explanation and
public reference. The short-answer-only workbook provides G/H grading criteria.
The two source values for stem, answer and difficulty MUST match exactly.
M01..M10 occupy suffix 001..010; S01..S10 use 011..020.
No approval state or code is fabricated by this converter.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import sys
import tempfile
from pathlib import Path
from collections import Counter

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from converters.import_short_answer_excel import _worksheet_rows, import_rules
from validators.validate_question import SPEC, load_json, validate_question, run


def integrated_short_answers(path: Path) -> dict[str, dict]:
    rows = {}
    concept = None
    header = None
    for line, data in _worksheet_rows(path):
        if line == 4:
            header = [data.get(c, "").strip() for c in "ABCDEFGHI"]
            if header != [
                "개념 ID", "문항 ID", "난이도", "문항 유형", "문제 전문",
                "정답 선택지 / 모범답안 전문", "해설 / 필수 평가 요소",
                "국내 참고 자료", "공개 출처 URL"
            ]:
                raise ValueError("integrated source headers changed")
        cid = (data.get("A") or "").strip()
        if re.fullmatch(r"PY-(BAS|BEG|INT|ADV)-[0-9]{2}", cid):
            concept = cid
        sid = (data.get("B") or "").strip()
        if not re.fullmatch(r"S[0-9]{2}", sid):
            continue
        if not concept or data.get("D", "").strip() != "SHORT_ANSWER":
            raise ValueError(f"row {line}: not an identified short answer")
        key = f"{concept}/{sid}"
        if key in rows:
            raise ValueError(f"{key}: repeated source identity")
        rows[key] = {
            "integratedRow": line, "difficulty": data.get("C", "").strip(),
            "stem": data.get("E", "").strip(), "answer": data.get("F", "").strip(),
            "explanation": data.get("G", "").strip(),
            "reference": data.get("H", "").strip(), "sourceUrl": data.get("I", "").strip(),
        }
        if not all(rows[key][k] for k in (
            "difficulty", "stem", "answer", "explanation", "reference", "sourceUrl"
        )):
            raise ValueError(f"{key}: missing required source text")
    if header is None or len(rows) != 100:
        raise ValueError(f"expected 100 integrated short answers; found {len(rows)}")
    return rows


def convert(integrated: Path, specialized: Path) -> tuple[list[dict], dict]:
    one = integrated_short_answers(integrated)
    other = import_rules(specialized)["questions"]
    if set(one) != set(other):
        raise ValueError("integrated and specialized Excel short-answer IDs differ")
    questions = []
    mapping = {}
    for source_key in sorted(one):
        source = one[source_key]
        rubric = other[source_key]
        for field in ("stem", "answer", "difficulty"):
            if source[field] != rubric[field]:
                raise ValueError(f"{source_key}: {field} differs between source workbooks")
        s_num = int(rubric["sourceQuestionId"][1:])
        if not 1 <= s_num <= 10:
            raise ValueError(f"{source_key}: invalid S number")
        qid = f"Q-{rubric['conceptId']}-{10 + s_num:03d}"
        question = {
            "schemaVersion": "5.0.0",
            "questionId": qid,
            "stageId": rubric["stageId"],
            "conceptId": rubric["conceptId"],
            "difficulty": rubric["difficulty"],
            "type": "SHORT_ANSWER",
            "stem": source["stem"],
            "answer": source["answer"],
            "ANSWER_RULE": rubric["ANSWER_RULE"],
            "explanation": source["explanation"],
            "equivalenceGroupId": f"EQ-{rubric['conceptId']}-{rubric['sourceQuestionId']}",
            "approvalStatus": "DRAFT",
        }
        questions.append(question)
        mapping[qid] = {
            "sourceQuestionId": source_key,
            "integratedRow": source["integratedRow"],
            "shortAnswerRow": rubric["sourceRow"],
            "reference": source["reference"],
            "sourceUrl": source["sourceUrl"],
        }
    assert len(questions) == len(set(q["questionId"] for q in questions)) == 100
    assert Counter(q["ANSWER_RULE"]["mode"] for q in questions) == {
        "EXACT": 2, "AI_REVIEW": 98
    }
    provenance = {
        "sourceFile": integrated.name,
        "sourceSha256": hashlib.sha256(integrated.read_bytes()).hexdigest(),
        "specializedFile": specialized.name,
        "specializedSha256": hashlib.sha256(specialized.read_bytes()).hexdigest(),
        "sourceType": "INTEGRATED_EXCEL_SHORT_ANSWER_WITH_SPECIALIZED_RULES",
        "mapping": mapping,
    }
    return questions, provenance


def create_drafts(integrated: Path, specialized: Path, drafts: Path,
                  mapping_file: Path, apply: bool = False) -> dict:
    questions, mapping = convert(integrated, specialized)
    schema = load_json(SPEC / "question.schema.json")
    concepts = load_json(SPEC / "concepts.json")
    for question in questions:
        issues = validate_question(question, schema, concepts)
        if issues:
            raise ValueError(f"{question['questionId']}: {issues}")
        if (drafts / (question["questionId"] + ".json")).exists():
            raise FileExistsError(f"{question['questionId']}: already in draft bank")
    if mapping_file.exists():
        raise FileExistsError(f"existing provenance file: {mapping_file}")
    with tempfile.TemporaryDirectory() as d:
        scratch = Path(d)
        for q in questions:
            (scratch / (q["questionId"] + ".json")).write_text(
                json.dumps(q, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
            )
        combined = [*sorted(drafts.glob("*.json")), *sorted(scratch.glob("*.json"))]
        verdict = run(combined)
        issues = {k: v for k, v in verdict["questions"].items() if v}
        if issues or verdict["conceptErrors"]:
            raise ValueError(f"full draft-bank failed: {issues}")
    if apply:
        if not drafts.is_dir() or not mapping_file.parent.is_dir():
            raise ValueError("existing bank and provenance folders required")
        created = []
        try:
            for q in questions:
                output = drafts / (q["questionId"] + ".json")
                with output.open("x", encoding="utf-8") as writer:
                    created.append(output)
                    json.dump(q, writer, ensure_ascii=False, indent=2)
                    writer.write("\n")
            with mapping_file.open("x", encoding="utf-8") as writer:
                created.append(mapping_file)
                json.dump(mapping, writer, ensure_ascii=False, indent=2)
                writer.write("\n")
        except Exception:
            for file in created:
                if file.exists():
                    file.unlink()
            raise
    return {
        "shortAnswerQuestions": len(questions),
        "exactQuestions": 2,
        "aiReviewQuestions": 98,
        "createdDrafts": len(questions) if apply else 0,
        "existingApprovedModified": 0,
        "sourceMapping": str(mapping_file),
    }


def main() -> None:
    root = Path(__file__).resolve().parents[2]
    parser = argparse.ArgumentParser()
    parser.add_argument("integrated", type=Path)
    parser.add_argument("specialized", type=Path)
    parser.add_argument("--apply", action="store_true")
    parser.add_argument("--draft-dir", type=Path, default=root / "data" / "drafts")
    parser.add_argument("--mapping", type=Path,
                        default=root / "data" / "grading" / "short_answer_sources.json")
    args = parser.parse_args()
    print(json.dumps(create_drafts(args.integrated, args.specialized,
                                   args.draft_dir, args.mapping, args.apply),
                     ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
