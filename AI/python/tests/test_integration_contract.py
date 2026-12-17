"""Ensure team-facing integrated JSON stays consistent with selected AI policy."""
import json
import unittest
from pathlib import Path
from collections import Counter

AI = Path(__file__).resolve().parents[2]
def load(path):
    return json.loads(path.read_text(encoding="utf-8"))


class IntegratedContractTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.c = load(AI / "specs/integration-contract.json")
        cls.bkt = load(AI / "specs/bkt-params.json")
        cls.concepts = load(AI / "specs/concepts.json")
        cls.recs = load(AI / "specs/recommendation-policy.json")
        cls.coverage = load(AI / "data/grading/difficulty-coverage.json")

    def test_user_decisions_and_separate_diagnosis_axes(self):
        self.assertEqual(
            ["B", "B", "A", "A", "B", "B"],
            [self.c["decisions"][str(i)]["choice"] for i in
             ("2-1", "2-2", "2-3", "2-4", "2-5", "2-6")]
        )
        diagnosis = self.c["combinedContract"]["diagnosis"]
        self.assertEqual(["PRE", "POST"], diagnosis["timing"]["values"])
        self.assertEqual(["LEVEL", "PROMOTION"], diagnosis["assessmentMode"]["values"])
        self.assertEqual("PER_STAGE_NOT_PER_CONCEPT", self.bkt["scope"])

    def test_stage_vs_concept_and_recommendation_sections(self):
        self.assertEqual(4, len(self.concepts["stages"]))
        self.assertEqual(10, len(self.concepts["concepts"]))
        stages = [stage["id"] for stage in self.concepts["stages"]]
        self.assertEqual(stages, self.c["combinedContract"]["diagnosis"]["stageId"]["values"])
        result = self.c["combinedContract"]["diagnosticResult"]
        self.assertEqual("stages", result["field"])
        self.assertTrue(result["conceptEvidence"]["forbidConceptPL"])
        self.assertEqual("observedPosterior", result["recommendationPLSource"])
        self.assertEqual(["level", "mentor", "topic"],
                         self.c["combinedContract"]["recommendation"]["sections"])

    def test_signed_json_master_and_needs_review(self):
        self.assertEqual("SIGNED_JSON", self.c["decisions"]["2-3"]["approvedQuestionSourceOfTruth"])
        self.assertEqual(None, self.c["combinedContract"]["grading"]["bktCorrectByStatus"]["NEEDS_REVIEW"])
        self.assertEqual("DO_NOT_COUNT_OR_UPDATE", self.recs["needsReview"])
        qfiles = list((AI / "data/approved").glob("Q-PY-*.json"))
        self.assertEqual(200, len(qfiles))
        all_status = Counter(load(path)["approvalStatus"] for path in qfiles)
        self.assertEqual({"APPROVED_CODE": 200}, all_status)

    def test_keep_quota_policy_and_no_fabricated_questions(self):
        self.assertEqual("2-4_A_KEEP_ASSESSMENT_POLICY_AND_ADD_REQUIRED_QUESTIONS",
                         self.coverage["decision"])
        self.assertEqual(200, self.coverage["approvedQuestionCount"])
        self.assertEqual(0, self.coverage["minimumAdditionalItemsToMeetOneQuotaVector"])
        self.assertEqual(0, self.coverage["newQuestionsApproved"])
        self.assertFalse(self.coverage["affectedModesReady"])


if __name__ == "__main__":
    unittest.main()
