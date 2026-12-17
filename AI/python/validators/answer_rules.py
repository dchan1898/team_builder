"""Six-stage SHORT_ANSWER grading; Excel G=KEYWORDS/EXACT and H=evaluation elements.

Stages 1-3 run locally. Stages 4-5 require an external semantic evaluator.
Stage 6 accepts only an explicit pass of BOTH stages. API failures fail closed.
This module never executes student code or updates BKT for NEEDS_REVIEW.
"""
from __future__ import annotations

from dataclasses import dataclass
from typing import Callable


@dataclass(frozen=True)
class Assessment:
    status: str  # CORRECT, INCORRECT, NEEDS_REVIEW
    mode: str
    stage: int
    reason: str
    missing_keywords: tuple[str, ...] = ()
    stage4_pass: bool | None = None
    stage5_pass: bool | None = None

    @property
    def bkt_correct(self) -> bool | None:
        return {"CORRECT": True, "INCORRECT": False, "NEEDS_REVIEW": None}[self.status]


def local_check(question: dict, response: str) -> Assessment:
    """Stages 1-3. An EXACT failure is final; non-EXACT matches go to AI."""
    if question.get("type") != "SHORT_ANSWER" or not isinstance(response, str):
        raise ValueError("SHORT_ANSWER question and text response required")
    rule = question.get("ANSWER_RULE")
    if not isinstance(rule, dict):
        raise ValueError("ANSWER_RULE must be explicit (never default to EXACT)")
    expected = question.get("answer")
    if not isinstance(expected, str) or not expected.strip():
        raise ValueError("canonical reference answer required")
    actual = response.strip()
    same_as_reference = actual == expected.strip()  # stage 1; no implicit success for AI_REVIEW

    if rule.get("mode") == "EXACT":
        allowed = rule.get("acceptedAnswers", [expected])
        if not isinstance(allowed, list) or not allowed or not all(isinstance(x, str) for x in allowed):
            raise ValueError("invalid EXACT acceptedAnswers")
        matched = same_as_reference or any(actual == x.strip() for x in allowed)
        return Assessment("CORRECT" if matched else "INCORRECT", "EXACT", 2,
                          "exact match" if matched else "exact mismatch")

    if rule.get("mode") != "AI_REVIEW":
        raise ValueError("unsupported ANSWER_RULE mode")
    keywords = rule.get("requiredKeywords")
    elements = rule.get("requiredEvaluationElements")
    if not isinstance(keywords, list) or not keywords or not all(isinstance(x, str) and x for x in keywords):
        raise ValueError("requiredKeywords must be populated")
    if not isinstance(elements, list) or not elements or not all(isinstance(x, str) and x for x in elements):
        raise ValueError("requiredEvaluationElements must be populated")
    alternatives = rule.get("keywordAlternatives", {})
    if not isinstance(alternatives, dict) or any(
        k not in keywords or not isinstance(v, list) or not v
        or not all(isinstance(x, str) and x.strip() for x in v)
        for k, v in alternatives.items()
    ):
        raise ValueError("invalid keywordAlternatives")
    import re
    paired_symbols = {
        "( )": r"\([^()]*\)",
        "' '": r"'[^'\r\n]*'",
        '" "': r'"[^"\r\n]*"',
    }
    def matches(word: str) -> bool:
        return word in response or any(
            bool(re.search(paired_symbols[alt], response)) if alt in paired_symbols else alt in response
            for alt in alternatives.get(word, [])
        )
    missing = tuple(k for k in keywords if not matches(k))
    if missing or not actual:
        return Assessment("INCORRECT", "AI_REVIEW", 3,
                          "required keywords absent", missing)
    return Assessment("NEEDS_REVIEW", "AI_REVIEW", 3, "local gates passed; external AI required")


def assess_short_answer(question: dict, response: str) -> Assessment:
    """Name for offline local gating; never invent AI verdict."""
    return local_check(question, response)


def finalize_ai(local: Assessment, stage4_pass: bool, stage5_pass: bool, reason: str) -> Assessment:
    """Stage 4: semantic presence; stage 5: intended meaning/causality."""
    if local.status != "NEEDS_REVIEW" or local.mode != "AI_REVIEW":
        raise ValueError("only a locally passed AI_REVIEW result may be finalized")
    if (not isinstance(stage4_pass, bool) or not isinstance(stage5_pass, bool)
            or not isinstance(reason, str) or not reason.strip()):
        raise ValueError("external verdict must include two strict booleans and a nonempty reason")
    if not stage4_pass:
        return Assessment("INCORRECT", "AI_REVIEW", 4, reason,
                          stage4_pass=False, stage5_pass=stage5_pass)
    if not stage5_pass:
        return Assessment("INCORRECT", "AI_REVIEW", 5, reason,
                          stage4_pass=True, stage5_pass=False)
    return Assessment("CORRECT", "AI_REVIEW", 6, reason,
                      stage4_pass=True, stage5_pass=True)


def grade_short_answer(
    question: dict, response: str,
    ai_evaluator: Callable[[dict, str], tuple[bool, bool, str]],
) -> Assessment:
    """Execute six stages. Exactly one AI invocation on locally passing AI_REVIEW."""
    local = local_check(question, response)
    if local.status != "NEEDS_REVIEW":
        return local
    try:
        fourth, fifth, reason = ai_evaluator(question, response)
        return finalize_ai(local, fourth, fifth, reason)
    except (ValueError, RuntimeError, TimeoutError, OSError, TypeError, KeyError):
        return Assessment("NEEDS_REVIEW", "AI_REVIEW", 4, "external assessment unavailable")
