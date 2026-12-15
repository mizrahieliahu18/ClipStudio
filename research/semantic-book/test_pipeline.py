"""Synthetic fixtures. No live model or network calls."""
import json
import unittest
from pipeline import Pipeline, DIMENSIONS

SOURCE = ["בחתונה פגשתי את חברי. הוא קרא את הספר ולא קרא לחברו.", "התלמיד שמע 12 שאלות ולא השיב עליהן."]
DRAFT = ["En una alegría me encontré con mi compañero. Llamó al libro y no llamó a su compañero.",
         "El alumno escuchó 12 preguntas y no las respondió."]
FIXED = "En una boda me encontré con mi compañero. Leyó el libro y no llamó a su compañero."

def dumps(rows):
    return json.dumps({"paragraphs":rows},ensure_ascii=False)

def translation(prompt, data):
    return dumps([{"id":r["id"],"spanish":s} for r,s in zip(data["paragraphs"],DRAFT)])

def reviews():
    return [
        {"id":1,"checks":dict.fromkeys(DIMENSIONS,"ok") | {"sentido":"changed","acciones_y_sujetos":"changed"},
         "issues":[{"dimension":"sentido","source_quote":"בחתונה","explanation":"Es una boda, no una emoción"},
                   {"dimension":"acciones_y_sujetos","source_quote":"קרא את הספר","explanation":"Leyó el libro, no lo llamó"}],
         "spanish":FIXED},
        {"id":2,"checks":dict.fromkeys(DIMENSIONS,"ok"),"issues":[],"spanish":DRAFT[1]}]

class Tests(unittest.TestCase):
    def run_reviews(self, mutate=lambda x:x):
        return Pipeline(translation,lambda p,d:dumps(mutate(reviews()))).group(SOURCE)
    def test_review_corrects_two_contextual_senses(self):
        r=self.run_reviews()
        self.assertEqual(r.status,"reviewed_draft")
        self.assertEqual(r.paragraphs[0]["review"]["spanish"],FIXED)
        self.assertEqual(r.paragraphs[0]["draft"],DRAFT[0])
    def test_omission(self):
        self.assertEqual(self.run_reviews(lambda r:r[:1]).status,"blocked")
    def test_reorder(self):
        self.assertEqual(self.run_reviews(lambda r:r[::-1]).status,"blocked")
    def test_duplicate_id(self):
        self.assertEqual(self.run_reviews(lambda r:[r[0],r[0]]).status,"blocked")
    def test_fake_evidence(self):
        def m(r):
            r[0]["issues"][0]["source_quote"]="אין כאן"
            return r
        self.assertEqual(self.run_reviews(m).status,"blocked")
    def test_missing_dimension(self):
        def m(r):
            del r[0]["checks"]["estilo"]
            return r
        self.assertEqual(self.run_reviews(m).status,"blocked")
    def test_unexplained_change(self):
        def m(r):
            r[1]["spanish"]="El alumno escuchó 12 preguntas."
            return r
        self.assertEqual(self.run_reviews(m).status,"blocked")
    def test_missing_evidence(self):
        def m(r):
            r[0]["issues"].pop()
            return r
        self.assertEqual(self.run_reviews(m).status,"blocked")
    def test_uncertain(self):
        def m(r):
            r[1]["checks"]["integridad"]="uncertain"
            r[1]["issues"]=[{"dimension":"integridad","source_quote":"התלמיד","explanation":"Duda"}]
            return r
        self.assertEqual(self.run_reviews(m).status,"blocked")
    def test_number(self):
        def m(r):
            r[0]["spanish"] += " 33"
            return r
        self.assertEqual(self.run_reviews(m).status,"blocked")
    def test_residue(self):
        def m(r):
            r[0]["spanish"] += " שלום"
            return r
        self.assertEqual(self.run_reviews(m).status,"blocked")
    def test_invalid_json(self):
        self.assertEqual(Pipeline(translation,lambda p,d:"oops").group(SOURCE).status,"blocked")
    def test_duplicate_key(self):
        self.assertEqual(Pipeline(translation,lambda p,d:'{"paragraphs":[],"paragraphs":[]}').group(SOURCE).status,"blocked")
    def test_timeout(self):
        def fail(p,d): raise TimeoutError("Modelo no disponible")
        self.assertEqual(Pipeline(translation,fail).group(SOURCE).status,"blocked")
    def test_invalid_draft_does_not_call_critic(self):
        def fail(p,d): self.fail("No debía invocarse")
        self.assertEqual(Pipeline(lambda p,d:dumps([{"id":1,"spanish":""},{"id":2,"spanish":DRAFT[1]}]),fail).group(SOURCE).status,"blocked")
    def test_fingerprint_changes_with_context(self):
        p=Pipeline(translation,lambda p,d:dumps(reviews()))
        self.assertNotEqual(p.group(SOURCE).fingerprint,p.group(SOURCE,following="הבא").fingerprint)

if __name__=="__main__": unittest.main(verbosity=2)
