"""Regression tests: never bind an Excel S01 to an MC question Q-...-001."""
from __future__ import annotations

import copy
import json
import tempfile
import unittest
from pathlib import Path
from sys import path

path.insert(0, str(Path(__file__).resolve().parents[1]))
from converters.import_short_answer_excel import import_rules
from converters.link_short_answer_rules import link_bank, load_rules
from test_excel_rules import make_xlsx


class LinkExcelRulesTest(unittest.TestCase):
    def setUp(self):
        self.scratch = tempfile.TemporaryDirectory()
        self.addCleanup(self.scratch.cleanup)
        self.root = Path(self.scratch.name)
        self.drafts = self.root / "drafts"
        self.approved = self.root / "approved"
        self.drafts.mkdir()
        self.approved.mkdir()
        xlsx = self.root / "source.xlsx"
        make_xlsx(xlsx)
        data = import_rules(xlsx)
        self.rulesfile = self.root / "rules.json"
        self.rulesfile.write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")
        self.rules = load_rules(self.rulesfile)

    @staticmethod
    def short_question(answer="int는 정수이다"):
        return {
            "schemaVersion": "5.0.0",
            "questionId": "Q-PY-BAS-01-102",
            "stageId": "BASIC",
            "conceptId": "PY-BAS-01",
            "difficulty": "EASY",
            "type": "SHORT_ANSWER",
            "stem": "문제2",
            "answer": answer,
            "explanation": "정수 자료형 설명",
            "equivalenceGroupId": "EQ-PY-BAS-01-102",
            "approvalStatus": "DRAFT",
        }

    def save(self, dirpath, question):
        dest = dirpath / (question["questionId"] + ".json")
        dest.write_text(json.dumps(question, ensure_ascii=False, indent=2) + "\n",
                        encoding="utf-8")
        return dest

    def test_join_draft_by_exact_content_not_numeric_id(self):
        mc = {"questionId": "Q-PY-BAS-01-001", "type": "MULTIPLE_CHOICE",
              "approvalStatus": "DRAFT", "answer": "int"}
        mc_file = self.save(self.drafts, mc)
        original_mc = mc_file.read_bytes()
        short_file = self.save(self.drafts, self.short_question())
        original_short = short_file.read_bytes()

        dry_run = link_bank(self.rules, self.drafts, self.approved)
        self.assertEqual(1, dry_run["wouldLinkDrafts"])
        self.assertEqual(original_short, short_file.read_bytes())
        self.assertEqual(original_mc, mc_file.read_bytes())

        applied = link_bank(self.rules, self.drafts, self.approved, apply=True)
        self.assertEqual(1, applied["linkedDrafts"])
        merged = json.loads(short_file.read_text(encoding="utf-8"))
        self.assertEqual(["int", "정수"], merged["ANSWER_RULE"]["requiredKeywords"])
        self.assertEqual(["정수 의미", "자료형 개념"],
                         merged["ANSWER_RULE"]["requiredEvaluationElements"])
        self.assertEqual("DRAFT", merged["approvalStatus"])
        self.assertNotIn("APPROVED_CODE", merged)
        self.assertEqual(original_mc, mc_file.read_bytes())
        second = link_bank(self.rules, self.drafts, self.approved, apply=True)
        self.assertEqual(0, second["linkedDrafts"])
        self.assertEqual(1, second["alreadyLinked"])

    def test_mismatched_canonical_answer_does_not_change_question(self):
        file = self.save(self.drafts, self.short_question("틀린 모범답안"))
        orig = file.read_bytes()
        with self.assertRaisesRegex(ValueError, "answer/stage/difficulty"):
            link_bank(self.rules, self.drafts, self.approved, apply=True)
        self.assertEqual(orig, file.read_bytes())

    def test_conflicting_rule_is_not_silently_overwritten(self):
        question = self.short_question()
        question["ANSWER_RULE"] = {"mode": "EXACT"}
        file = self.save(self.drafts, question)
        orig = file.read_bytes()
        with self.assertRaisesRegex(ValueError, "conflicting existing ANSWER_RULE"):
            link_bank(self.rules, self.drafts, self.approved, apply=True)
        self.assertEqual(orig, file.read_bytes())

    def test_signed_approved_question_cannot_be_modified(self):
        question = self.short_question()
        question["approvalStatus"] = "APPROVED_CODE"
        question["APPROVED_CODE"] = "000001"
        file = self.save(self.approved, question)
        orig = file.read_bytes()
        with self.assertRaisesRegex(ValueError, "approval signature could not be verified"):
            link_bank(self.rules, self.drafts, self.approved, apply=True)
        self.assertEqual(orig, file.read_bytes())

    def test_tampered_source_identity_rejected(self):
        data = json.loads(self.rulesfile.read_text(encoding="utf-8"))
        data["questions"]["PY-BAS-01/S02"]["sourceQuestionId"] = "S77"
        self.rulesfile.write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "unexpected Excel source identity"):
            load_rules(self.rulesfile)

    def test_non_short_answer_does_not_count_as_match(self):
        self.save(self.drafts, {
            "questionId": "Q-PY-BAS-01-001", "type": "MULTIPLE_CHOICE",
            "approvalStatus": "DRAFT", "stem": "문제1", "answer": "score = 85"
        })
        result = link_bank(self.rules, self.drafts, self.approved, apply=True)
        self.assertEqual(0, result["linkedDrafts"])
        self.assertEqual(1, result["nonShortAnswer"])


if __name__ == "__main__":
    unittest.main()
