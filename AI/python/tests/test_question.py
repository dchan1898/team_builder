import copy
import json
import random
import tempfile
import unittest
from pathlib import Path
from sys import path

from jsonschema import Draft202012Validator

path.insert(0, str(Path(__file__).resolve().parents[1]))
from validators.approval_codes import issue, verify
from validators.validate_question import (
    SPEC, load_json, place_options, run, validate_concepts, validate_question
)


class QuestionValidationTest(unittest.TestCase):
    def setUp(self):
        self.concepts = load_json(SPEC / "concepts.json")
        self.schema = load_json(SPEC / "question.schema.json")
        # Independent synthetic fixture, not the retired objective sample file.
        self.question = {
            "schemaVersion": "5.0.0",
            "questionId": "Q-PY-BAS-01-999",
            "stageId": "BASIC",
            "conceptId": "PY-BAS-01",
            "difficulty": "EASY",
            "type": "MULTIPLE_CHOICE",
            "multipleChoiceKind": "THREE_CHOICE",
            "stem": "검증 테스트: 다음 코드의 자료형은 무엇인가?",
            "code": "x = 10\nprint(type(x).__name__)",
            "options": {"RIGHT": "int", "WRONG_ANS_1": "float", "WRONG_ANS_2": "str"},
            "optionPlacement": {"mode": "RANDOM"},
            "answer": "int",
            "explanation": "숫자 10은 정수이다.",
            "testCases": [{"input": "", "expectedOutput": "int"}],
            "equivalenceGroupId": "EQ-PY-BAS-01-TEST-999",
            "approvalStatus": "DRAFT",
        }

    def check(self, question, ledger=None, key=None):
        return validate_question(question, self.schema, self.concepts, ledger, key)

    def test_sample_valid(self):
        Draft202012Validator.check_schema(self.schema)
        self.assertEqual([], self.check(self.question))
        self.assertEqual(["MULTIPLE_CHOICE", "SHORT_ANSWER"],
                         self.schema["properties"]["type"]["enum"])
        self.assertEqual("5.0.0", self.question["schemaVersion"])

    def test_concept_stage_chain_and_ids(self):
        self.assertEqual(4, len(self.concepts["stages"]))
        self.assertEqual(10, len(self.concepts["concepts"]))
        self.assertEqual([], validate_concepts(self.concepts))
        cs = self.concepts["concepts"]
        self.assertEqual(["PY-BAS-01"], cs[1]["prerequisites"])
        self.assertEqual(["PY-BEG-02"], cs[4]["prerequisites"])

    def test_duplicate_concept_id(self):
        data = copy.deepcopy(self.concepts)
        data["concepts"][1]["id"] = data["concepts"][0]["id"]
        self.assertTrue(validate_concepts(data))

    def test_invalid_stage_id(self):
        data = copy.deepcopy(self.concepts)
        data["concepts"][0]["stageId"] = "NOT_A_STAGE"
        self.assertTrue(validate_concepts(data))

    def test_forbidden_start_without_very_hard(self):
        data = copy.deepcopy(self.concepts)
        data["stages"][1]["startDifficulty"] = "HARD"
        self.assertTrue(validate_concepts(data))

    def test_concept_cycle_or_wrong_order(self):
        data = copy.deepcopy(self.concepts)
        data["concepts"][0]["prerequisites"] = ["PY-BAS-02"]
        self.assertTrue(validate_concepts(data))

    def test_missing_answer(self):
        q = copy.deepcopy(self.question)
        del q["answer"]
        self.assertTrue(self.check(q))

    def test_wrong_multiple_choice_answer(self):
        self.assertTrue(self.check({**self.question, "answer": "tuple"}))

    def test_code_syntax(self):
        self.assertTrue(self.check({**self.question, "code": "if True print(1)"}))

    def test_wrong_stage_for_concept(self):
        self.assertTrue(self.check({**self.question, "stageId": "BEGINNER"}))

    def test_very_hard_not_allowed_in_basic(self):
        self.assertTrue(self.check({**self.question, "difficulty": "VERY_HARD"}))

    def test_three_choice_requires_slots(self):
        q = copy.deepcopy(self.question)
        del q["options"]["WRONG_ANS_2"]
        self.assertTrue(self.check(q))

    def test_extra_fourth_choice_rejected(self):
        q = copy.deepcopy(self.question)
        q["options"]["WRONG_ANS_3"] = "tuple"
        self.assertTrue(self.check(q))

    def test_five_choice_allowed_and_four_choice_rejected(self):
        q = copy.deepcopy(self.question)
        q["multipleChoiceKind"] = "FIVE_CHOICE"
        q["options"]["WRONG_ANS_3"] = "tuple"
        self.assertTrue(self.check(q))
        q["options"]["WRONG_ANS_4"] = "bool"
        self.assertEqual([], self.check(q))

    def test_duplicate_choice_contents_rejected(self):
        q = copy.deepcopy(self.question)
        q["options"]["WRONG_ANS_2"] = q["options"]["RIGHT"]
        self.assertTrue(self.check(q))

    def test_RIGHT_must_be_first_authored_option(self):
        q = copy.deepcopy(self.question)
        q["options"] = {"WRONG_ANS_1": "float", "RIGHT": "int", "WRONG_ANS_2": "str"}
        self.assertTrue(any("first" in e for e in self.check(q)))

    def test_duplicate_JSON_keys_rejected_before_parsing(self):
        with tempfile.TemporaryDirectory() as temp:
            f = Path(temp) / "bad.json"
            f.write_text('{"RIGHT":"int","RIGHT":"str"}', encoding="utf-8")
            with self.assertRaises(ValueError):
                load_json(f)

    def test_direct_right_position_and_random_layout(self):
        q = copy.deepcopy(self.question)
        q["optionPlacement"] = {"mode": "DIRECT", "rightPosition": 2}
        self.assertEqual([], self.check(q))
        shown = place_options(q)
        self.assertEqual(2, shown["rightPosition"])
        self.assertEqual("int", shown["choices"][1])
        self.assertEqual("float", shown["choices"][0])
        q["optionPlacement"] = {"mode": "RANDOM"}
        first = place_options(q, random.Random(31))
        second = place_options(q, random.Random(31))
        self.assertEqual(first, second)
        self.assertEqual({"int", "float", "str"}, set(first["choices"]))
        self.assertEqual("int", first["choices"][first["rightPosition"] - 1])

    def test_direct_position_out_of_range(self):
        q = copy.deepcopy(self.question)
        q["optionPlacement"] = {"mode": "DIRECT", "rightPosition": 4}
        self.assertTrue(self.check(q))

    def short_question(self):
        return {**{k: v for k, v in self.question.items()
                   if k not in ("multipleChoiceKind", "optionPlacement", "options")},
                "type": "SHORT_ANSWER"}

    def test_short_answer_requires_explicit_rule(self):
        q = self.short_question()
        q.pop("code")
        q.pop("testCases")
        self.assertTrue(self.check(q))
        q["ANSWER_RULE"] = {"mode": "EXACT"}
        self.assertEqual([], self.check(q))
        q["options"] = {}
        self.assertEqual([], self.check(q))

    def test_short_answer_exact_and_variants(self):
        q = self.short_question()
        q["ANSWER_RULE"] = {"mode": "EXACT", "acceptedAnswers": ["int", "정수"]}
        self.assertEqual([], self.check(q))
        q["ANSWER_RULE"]["acceptedAnswers"] = ["float"]
        self.assertTrue(self.check(q))
        q["ANSWER_RULE"] = {"mode": "EXACT"}
        self.assertEqual([], self.check(q))

    def test_short_answer_excel_keywords_and_elements(self):
        q = self.short_question()
        q["ANSWER_RULE"] = {
            "mode": "AI_REVIEW",
            "requiredKeywords": ["int", "float"],
            "requiredEvaluationElements": ["정수형의 의미", "실수형의 의미"]
        }
        self.assertEqual([], self.check(q))
        del q["ANSWER_RULE"]["requiredEvaluationElements"]
        self.assertTrue(self.check(q))
        q["ANSWER_RULE"] = {"mode": "AI_REVIEW"}
        self.assertTrue(self.check(q))
        q["ANSWER_RULE"] = {"mode": "KEYWORDS", "requiredKeywords": ["int"]}
        self.assertTrue(self.check(q))

    def test_code_output_question_is_short_answer_exact(self):
        q = self.short_question()
        q["stem"] = "다음 코드의 출력 결과를 쓰시오."
        q["code"] = "print(2 + 3)"
        q["answer"] = "5"
        q["testCases"] = [{"input": "", "expectedOutput": "5"}]
        q["ANSWER_RULE"] = {"mode": "EXACT"}
        self.assertEqual([], self.check(q))
        q["type"] = "OUTPUT"
        self.assertTrue(self.check(q))

    def test_legacy_grading_field_is_rejected(self):
        q = self.short_question()
        q["ANSWER_RULE"] = {"mode": "EXACT"}
        q["shortAnswerGrading"] = {"mode": "EXACT", "acceptedAnswers": ["int"]}
        self.assertTrue(self.check(q))

    def test_answer_rule_not_allowed_on_multiple_choice(self):
        q = copy.deepcopy(self.question)
        q["ANSWER_RULE"] = {"mode": "EXACT"}
        self.assertTrue(self.check(q))

    def test_short_answer_code_and_test_cases_are_optional(self):
        q = self.short_question()
        q["ANSWER_RULE"] = {"mode": "EXACT"}
        q.pop("code")
        q.pop("testCases")
        self.assertEqual([], self.check(q))
        q["code"] = "if True print(1)"
        self.assertTrue(self.check(q))

    def test_unverified_approved_code_fails_closed(self):
        q = {**self.question, "approvalStatus": "APPROVED_CODE", "APPROVED_CODE": "000001"}
        self.assertTrue(self.check(q))

    def test_signed_approval_record_and_tamper_detection(self):
        ledger = {"version": "1.0.0", "entries": []}
        key = bytes.fromhex("f0" * 32)
        approved, updated = issue(self.question, ledger, key, "reviewer", "checked answer")
        self.assertRegex(approved["APPROVED_CODE"], r"^[0-9]{6}$")
        self.assertEqual([], self.check(approved, updated, key))
        self.assertTrue(verify(approved, updated, key))
        edited = {**approved, "stem": "changed after review"}
        self.assertFalse(verify(edited, updated, key))
        self.assertTrue(self.check(edited, updated, key))
        self.assertFalse(verify(approved, updated, bytes.fromhex("ab" * 32)))
        with self.assertRaises(ValueError):
            issue(self.question, updated, key, "reviewer", "another review")

    def test_draft_duplicate_id_and_content(self):
        with tempfile.TemporaryDirectory() as temp:
            a, b = Path(temp) / "a.json", Path(temp) / "b.json"
            for item in (a, b):
                item.write_text(json.dumps(self.question), encoding="utf-8")
            result = run([a, b])
            self.assertTrue(result["questions"][str(b)])

    def test_policy_and_BKT_versions(self):
        policy = load_json(SPEC / "assessment-policies.json")
        bkt = load_json(SPEC / "bkt-params.json")
        self.assertEqual("2.4.0", policy["version"])
        self.assertEqual("2.9.0", bkt["version"])
        self.assertNotIn("OUTPUT", bkt["guessProbability"])
        self.assertEqual(3, policy["rules"]["conceptAllocation"]["initialLevelRuns"])
        self.assertEqual("PER_STAGE_NOT_PER_CONCEPT", bkt["scope"])
        self.assertTrue(bkt["statePersistence"]["mustRemainSeparate"])
        self.assertEqual(0.3, bkt["defaultParameters"]["pL0"])
        self.assertEqual(0.333, bkt["guessProbability"]["MULTIPLE_CHOICE"]["3"])
        self.assertEqual(0, bkt["defaultParameters"]["pT"])
        self.assertEqual("ALL_ASSESSMENTS", bkt["answerStreakNominalPT"]["appliesTo"])
        pt = bkt["answerStreakNominalPT"]
        self.assertEqual(0, pt["firstAnswerPT"])
        self.assertEqual({
            "EASY": {"CORRECT": {"2": .010, "3": .020, "4+": .030}, "INCORRECT": {"2": -.017, "3": -.033, "4+": -.050}},
            "MEDIUM": {"CORRECT": {"2": .013, "3": .027, "4+": .040}, "INCORRECT": {"2": -.015, "3": -.030, "4+": -.045}},
            "HARD": {"CORRECT": {"2": .015, "3": .030, "4+": .045}, "INCORRECT": {"2": -.013, "3": -.027, "4+": -.040}},
            "VERY_HARD": {"CORRECT": {"2": .017, "3": .033, "4+": .050}, "INCORRECT": {"2": -.010, "3": -.020, "4+": -.030}},
        }, pt["byDifficulty"])
        self.assertEqual(2, pt["mixedDifficulty"]["singleOccurrenceBucket"])
        self.assertEqual(0.5, pt["mixedDifficulty"]["singleOccurrenceMultiplier"])
        self.assertEqual("ACTUAL_COUNT_NOT_BUCKET_COUNT", pt["mixedDifficulty"]["weight"])
        self.assertEqual("KEEP_FULL_PRECISION", pt["mixedDifficulty"]["precision"])
        self.assertEqual("bkt-params.json#/answerStreakNominalPT/byDifficulty",
                         policy["rules"]["promotionTransition"]["answerStreakNominalPT"]["table"])
        self.assertNotIn("levelDirectionStreakNominalPT", bkt)
        self.assertEqual("BY_CONSECUTIVE_CORRECT_OR_INCORRECT_ANSWER_COUNT", bkt["weightedObservation"]["weight"])
        self.assertEqual({"1": .100, "2": .117, "3": .133, "4+": .150},
                         bkt["weightedObservation"]["weightByAnswerStreak"])
        self.assertEqual("pL + weight * (rawPosterior - pL)", bkt["weightedObservation"]["observedPosterior"])
        self.assertEqual("PRIOR_BEFORE_CURRENT_OBSERVATION", bkt["weightedObservation"]["pL"])
        self.assertEqual("KEEP_FULL_PRECISION", bkt["weightedObservation"]["precision"])
        self.assertEqual("nominalPT", bkt["signedPT"]["effectivePT"])
        self.assertNotIn("posteriorDependentPT", bkt)

    def test_version_manifest_records_shared_program_and_file_versions(self):
        manifest = load_json(SPEC / "versions.json")
        self.assertEqual("5.0.0", manifest["files"]["question.schema.json"]["version"])
        self.assertEqual("1.3.0", manifest["version"])
        self.assertEqual("2.1.0", manifest["files"]["concepts.json"]["version"])
        self.assertEqual("2.4.0", manifest["files"]["assessment-policies.json"]["version"])
        self.assertEqual("2.9.0", manifest["files"]["bkt-params.json"]["version"])
        self.assertTrue(manifest["sourceProgram"])

    def test_quota_ranges_have_feasible_totals(self):
        policy = load_json(SPEC / "assessment-policies.json")
        for stage, modes in policy["stages"].items():
            for mode in ("LEVEL", "PROMOTION"):
                entry = modes[mode]
                if entry is None or "quota" not in entry:
                    continue
                lo = sum(q["min"] for q in entry["quota"].values())
                hi = sum(q["max"] for q in entry["quota"].values())
                size = entry["questionCount"]
                if isinstance(size, dict):
                    self.assertLessEqual(lo, size["max"], (stage, mode))
                    self.assertGreaterEqual(hi, size["min"], (stage, mode))
                else:
                    self.assertLessEqual(lo, size, (stage, mode))
                    self.assertGreaterEqual(hi, size, (stage, mode))

    def test_promotion_pairing_and_fixed_advanced(self):
        p = load_json(SPEC / "assessment-policies.json")["rules"]
        self.assertEqual([[1, 2], [2, 3], [3, 4], [4, 5], [5, 6], [6, 7], [7, 8]],
                         p["promotionTransition"]["pairExamples"]["EASY_3_MEDIUM_3_HARD_2"])
        self.assertEqual(["GENERAL_LEVEL", "PROMOTION", "ADVANCED_LEVEL"],
                         p["promotionTransition"]["appliesTo"])
        self.assertTrue(p["promotionTransition"]["adaptiveDifficultyRulesUnchanged"])
        self.assertFalse(p["fixedDifficultyPlans"]["adaptiveDifficultyForAdvancedLevel"])


if __name__ == "__main__":
    unittest.main()
