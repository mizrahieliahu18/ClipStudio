import unittest
import evaluate

class EvaluationChecks(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.fixtures, cls.gold = evaluate.read_data()

    def sample(self, fixture):
        expected = self.gold[fixture["id"]]
        result = {"text": "Synthetic evaluator fixture; not a model result.",
                  "complete": True,
                  "evidence": [{"segment_id": s["id"], "quote": s["text"]}
                               for s in fixture["segments"] if s["id"] in expected["required"]]}
        if "clip" in expected:
            result["clips"] = [dict(expected["clip"])]
        return result

    def test_anchors_pass_but_semantics_not_certified(self):
        for f in self.fixtures:
            r = evaluate.evaluate(f, self.gold[f["id"]], self.sample(f))
            self.assertTrue(r["structural_pass"])
            self.assertEqual(r["semantic_review"], "pending")

    def test_corrupt_and_missing(self):
        for f in self.fixtures:
            expected = self.gold[f["id"]]
            for invalid in [None, [], {"complete": False, "text": "", "evidence": []}]:
                self.assertFalse(evaluate.evaluate(f, expected, invalid)["structural_pass"])
            r = self.sample(f)
            r["evidence"][0]["quote"] = "Invented claim absent from evidence."
            self.assertFalse(evaluate.evaluate(f, expected, r)["structural_pass"])

    def test_known_mutations(self):
        for f in self.fixtures:
            expected = self.gold[f["id"]]
            for phrase in expected["forbidden"]:
                r = self.sample(f)
                r["text"] = phrase
                self.assertFalse(evaluate.evaluate(f, expected, r)["structural_pass"])

    def test_clip_boundaries(self):
        f = next(f for f in self.fixtures if f["task"] == "clips")
        r = self.sample(f)
        r["clips"][0]["end_ms"] -= 1000
        self.assertFalse(evaluate.evaluate(f, self.gold[f["id"]], r)["structural_pass"])

    def test_answers_not_in_prompt(self):
        for f in self.fixtures:
            self.assertEqual(set(evaluate.request_for(f)), {"language", "task", "instruction", "segments"})

if __name__ == "__main__":
    unittest.main()
