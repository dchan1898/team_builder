import unittest
from sys import path
from pathlib import Path

path.insert(0, str(Path(__file__).resolve().parents[1]))
from validators.answer_rules import assess_short_answer, grade_short_answer


class ShortAnswerAssessmentTest(unittest.TestCase):
    def exact(self):
        return {"type": "SHORT_ANSWER", "stem": "코드 결과", "answer": "5",
                "ANSWER_RULE": {"mode": "EXACT"}}

    def semantic(self):
        return {"type": "SHORT_ANSWER", "stem": "변수 설명", "answer": "값을 저장한다",
                "ANSWER_RULE": {"mode": "AI_REVIEW", "requiredKeywords": ["값", "저장"],
                                "requiredEvaluationElements": ["값 저장", "재대입 개념"]}}

    def test_exact_terminal_no_external_calls(self):
        calls = []
        def evaluator(q, answer):
            calls.append(answer)
            return (True, True, "ok")
        self.assertTrue(grade_short_answer(self.exact(), "5", evaluator).bkt_correct)
        self.assertFalse(grade_short_answer(self.exact(), "6", evaluator).bkt_correct)
        self.assertEqual([], calls)

    def test_exact_variants_optional(self):
        q = self.exact()
        q["ANSWER_RULE"]["acceptedAnswers"] = ["5", "five"]
        self.assertTrue(assess_short_answer(q, "five").bkt_correct)
        self.assertFalse(assess_short_answer(q, "FIVE").bkt_correct)

    def test_stage3_missing_mandatory_word_rejects(self):
        result = grade_short_answer(self.semantic(), "값을 입력한다",
                                    lambda q, answer: (_ for _ in ()).throw(AssertionError("AI was called")))
        self.assertEqual(3, result.stage)
        self.assertFalse(result.bkt_correct)
        self.assertEqual(("저장",), result.missing_keywords)

    def test_required_keyword_alternatives(self):
        q = self.semantic()
        q["ANSWER_RULE"]["requiredKeywords"] = ["괄호", "곱셈", "+"]
        q["ANSWER_RULE"]["keywordAlternatives"] = {
            "괄호": ["( )"], "곱셈": ["*", "곱하기"], "+": ["덧셈", "더하기"]
        }
        for response in ("괄호와 곱하기와 더하기", "(a+b)*c", "( ) 곱셈 덧셈"):
            self.assertEqual("NEEDS_REVIEW", assess_short_answer(q, response).status)
        for response in ("곱셈 덧셈", "괄호 곱하기", "괄호 덧셈", "( * +"):
            self.assertEqual("INCORRECT", assess_short_answer(q, response).status)

    def test_symbol_name_alternatives(self):
        q = self.semantic()
        q["ANSWER_RULE"]["requiredKeywords"] = ["문자", "정수", "따옴표"]
        q["ANSWER_RULE"]["keywordAlternatives"] = {"따옴표": ["' '", '" "']}
        for response in ("문자 정수 따옴표", "문자 정수 ' '", '문자 정수 " "',
                         "'10'은 문자이고 10은 정수이다", '"10"은 문자이고 10은 정수이다'):
            self.assertEqual("NEEDS_REVIEW", assess_short_answer(q, response).status)
        for response in ("문자 정수", "' 문자 정수", '" 문자 정수', "'10'은 문자"):
            self.assertEqual("INCORRECT", assess_short_answer(q, response).status)
        q["ANSWER_RULE"]["requiredKeywords"] = ["소수점"]
        q["ANSWER_RULE"]["keywordAlternatives"] = {"소수점": ["."]}
        self.assertEqual("NEEDS_REVIEW", assess_short_answer(q, "3.5").status)
        self.assertEqual("INCORRECT", assess_short_answer(q, "35").status)

    def test_stage1_full_equality_does_not_shortcut_semantic(self):
        calls = []
        result = grade_short_answer(self.semantic(), "값을 저장한다",
                                     lambda q, a: calls.append(a) or (True, True, "valid"))
        self.assertTrue(result.bkt_correct)
        self.assertEqual(6, result.stage)
        self.assertEqual(1, len(calls))

    def test_stage4_rejects_missing_semantic_element(self):
        r = grade_short_answer(self.semantic(), "값을 저장하지 않는다",
                               lambda q, a: (False, False, "필수 평가 요소 누락"))
        self.assertEqual(("INCORRECT", 4), (r.status, r.stage))

    def test_stage5_rejects_wrong_causal_meaning(self):
        r = grade_short_answer(self.semantic(), "값을 저장하지 않는다",
                               lambda q, a: (True, False, "부정 설명"))
        self.assertEqual(("INCORRECT", 5), (r.status, r.stage))

    def test_stage6_passes_only_when_both_AI_gates_pass(self):
        r = grade_short_answer(self.semantic(), "값을 저장한다",
                               lambda q, a: (True, True, "모범답안과 의미가 같음"))
        self.assertEqual(("CORRECT", 6), (r.status, r.stage))

    def test_external_failure_never_updates_bkt(self):
        def failing(q, a):
            raise TimeoutError()
        r = grade_short_answer(self.semantic(), "값을 저장한다", failing)
        self.assertEqual("NEEDS_REVIEW", r.status)
        self.assertIsNone(r.bkt_correct)

    def test_invalid_external_payload_never_correct(self):
        r = grade_short_answer(self.semantic(), "값을 저장한다",
                               lambda q, a: ("true", True, "wrong types"))
        self.assertEqual("NEEDS_REVIEW", r.status)
        blank_reason = grade_short_answer(self.semantic(), "값을 저장한다",
                                          lambda q, a: (True, True, ""))
        self.assertIsNone(blank_reason.bkt_correct)

    def test_missing_rule_is_not_silent_exact(self):
        with self.assertRaises(ValueError):
            assess_short_answer({"type": "SHORT_ANSWER", "answer": "5"}, "5")

    def test_invalid_response_and_mode(self):
        with self.assertRaises(ValueError):
            assess_short_answer(self.exact(), None)
        q = self.exact()
        q["ANSWER_RULE"] = {"mode": "OTHER"}
        with self.assertRaises(ValueError):
            assess_short_answer(q, "5")


if __name__ == "__main__":
    unittest.main()
