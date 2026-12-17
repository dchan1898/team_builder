"""Tests for converting the integrated Excel multiple-choice questions to DRAFT JSON."""
from __future__ import annotations

import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch
from sys import path

path.insert(0, str(Path(__file__).resolve().parents[1]))
from converters.import_multiple_choice_excel import extract_multiple_choice, write_drafts
from validators.validate_question import run

CONCEPTS = [
    "PY-BAS-01", "PY-BAS-02", "PY-BEG-01", "PY-BEG-02", "PY-BEG-03",
    "PY-INT-01", "PY-INT-02", "PY-INT-03", "PY-ADV-01", "PY-ADV-02"
]
HEADERS = [
    "개념 ID", "문항 ID", "난이도", "문항 유형", "문제 전문",
    "정답 선택지 / 모범답안 전문", "해설 / 필수 평가 요소",
    "국내 참고 자료", "공개 출처 URL"
]


def make_rows():
    rows = [(4, {chr(65 + i): h for i, h in enumerate(HEADERS)})]
    n = 7
    for concept in CONCEPTS:
        for i in range(1, 11):
            kind = "THREE_CHOICE" if i % 2 else "FIVE_CHOICE"
            count = 3 if kind == "THREE_CHOICE" else 5
            d = {"A": concept, "B": f"M{i:02d}",
                 "C": "MEDIUM" if concept.startswith("PY-ADV") else "EASY",
                 "D": kind, "E": f"{concept}/M{i:02d}에 맞는 값은?",
                 "F": "① 틀린 값", "G": "정답 설명",
                 "H": "공개 참고 자료", "I": "https://example.invalid/ref"}
            rows.append((n, d))
            n += 1
            for position in range(2, count + 1):
                value = ("올바른 값" if position == 2 else f"틀린 값 {position}")
                if position == 2:
                    value += "   ✓ 정답"
                rows.append((n, {"F": "①②③④⑤"[position-1] + " " + value}))
                n += 1
            rows.append((n, {"A": "객관식 문항 경계"}))
            n += 1
    return rows


class MultipleChoiceExcelImportTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.xlsx = self.root / "integrated.xlsx"
        self.xlsx.write_bytes(b"test workbook byte stub")
        self.patcher = patch("converters.import_multiple_choice_excel._worksheet_rows",
                             side_effect=lambda _: iter(make_rows()))
        self.patcher.start()
        self.addCleanup(self.patcher.stop)

    def test_100_questions_and_source_answer_positions(self):
        questions, source = extract_multiple_choice(self.xlsx)
        self.assertEqual(100, len(questions))
        self.assertEqual(50, sum(q["multipleChoiceKind"] == "THREE_CHOICE" for q in questions))
        self.assertEqual(50, sum(q["multipleChoiceKind"] == "FIVE_CHOICE" for q in questions))
        self.assertEqual(2, questions[0]["optionPlacement"]["rightPosition"])
        self.assertEqual("올바른 값", questions[0]["answer"])
        self.assertEqual("올바른 값", questions[0]["options"]["RIGHT"])
        self.assertEqual("틀린 값", questions[0]["options"]["WRONG_ANS_1"])
        self.assertEqual("Q-PY-BAS-01-001", questions[0]["questionId"])
        self.assertEqual("PY-BAS-01/M01", source["mapping"][questions[0]["questionId"]]["sourceQuestionId"])
        self.assertEqual("https://example.invalid/ref", source["mapping"][questions[0]["questionId"]]["sourceUrl"])
        self.assertEqual("DRAFT", questions[0]["approvalStatus"])

    def test_real_draft_bank_is_not_overwritten(self):
        draft = self.root / "drafts"
        draft.mkdir()
        # An unrelated existing draft must be preserved; no legacy example is used.
        independent = {
            "schemaVersion": "5.0.0",
            "questionId": "Q-PY-BAS-01-999",
            "stageId": "BASIC",
            "conceptId": "PY-BAS-01",
            "difficulty": "EASY",
            "type": "MULTIPLE_CHOICE",
            "multipleChoiceKind": "THREE_CHOICE",
            "stem": "독립적인 보호 테스트 문항",
            "options": {"RIGHT": "정답", "WRONG_ANS_1": "오답 1", "WRONG_ANS_2": "오답 2"},
            "optionPlacement": {"mode": "DIRECT", "rightPosition": 1},
            "answer": "정답",
            "explanation": "별개의 테스트 데이터",
            "equivalenceGroupId": "EQ-PY-BAS-01-TEST-999",
            "approvalStatus": "DRAFT",
        }
        original = (json.dumps(independent, ensure_ascii=False) + "\n").encode("utf-8")
        existing = draft / (independent["questionId"] + ".json")
        existing.write_bytes(original)
        mapping = self.root / "grading/source.json"
        report = write_drafts(self.xlsx, draft, mapping, apply=False)
        self.assertEqual(100, report["wouldCreateDrafts"])
        self.assertEqual(1, len(list(draft.glob("*.json"))))
        self.assertFalse(mapping.exists())
        result = write_drafts(self.xlsx, draft, mapping, apply=True)
        self.assertEqual(100, result["draftsCreated"])
        self.assertEqual(101, len(list(draft.glob("*.json"))))
        self.assertEqual(original, existing.read_bytes())
        self.assertTrue(mapping.is_file())
        self.assertTrue(all(not e for e in run(sorted(draft.glob("*.json")))["questions"].values()))
        with self.assertRaisesRegex(ValueError, "already in the draft bank"):
            write_drafts(self.xlsx, draft, self.root / "grading/other.json", apply=True)

    def test_option_marker_missing_rejects_source(self):
        rows = make_rows()
        # Remove a correct marker from the very first question's second option.
        for n, d in rows:
            if d.get("F", "").endswith("✓ 정답"):
                d["F"] = d["F"].replace("✓ 정답", "")
                break
        with patch("converters.import_multiple_choice_excel._worksheet_rows",
                   side_effect=lambda _: iter(rows)):
            with self.assertRaisesRegex(ValueError, "exactly one"):
                extract_multiple_choice(self.xlsx)

    def test_option_numbering_error_rejects_source(self):
        rows = make_rows()
        for n, d in rows:
            if d.get("F", "").startswith("②"):
                d["F"] = d["F"].replace("②", "③", 1)
                break
        with patch("converters.import_multiple_choice_excel._worksheet_rows",
                   side_effect=lambda _: iter(rows)):
            with self.assertRaisesRegex(ValueError, "invalid numbered option"):
                extract_multiple_choice(self.xlsx)


if __name__ == "__main__":
    unittest.main()
