"""Run only synthetic comparisons via Groq's chat API, when explicitly authorized.
No private input option, no retry, no paid fallback, no API key in logs.
Requires the operator to verify the account remains on the free plan.
"""
import argparse
import json
import os
import time
import urllib.request
import urllib.error
from dataclasses import asdict
from pipeline import Pipeline, Halt

MODELS = ("qwen/qwen3.8-27b", "openai/gpt-oss-120b")
CASES = [
    ["בחתונה פגשתי את חברי. הוא קרא את הספר ולא קרא לחברו.",
     "התלמיד שמע 12 שאלות ולא השיב עליהן."],
    ["השכן קנה מכונית חדשה. אביו אמר לו: \"המכונית צריכה לשרת אותך, ולא אתה אותה\".",
     "הוא ענה שאינו רוצה להיות משועבד לרכושו."],
    ["הרב שאל את התלמיד מדוע עזב את בית המדרש. התלמיד ענה: \"לא עזבתי, אלא יצאתי לרגע\".",
     "הרב שמע את התשובה, אך עדיין ביקש ממנו להסביר את מעשיו."],
    ["חיים למד כדי לקיים מצוות ולשרת את ה'. אחיו רצה לחיות כחילוני, אך לא ויתר על הכבוד למשפחתו.",
     "אין להסיק מכך שהאחים בחרו באותה דרך."],
    ["בספר [אבות 3, 4] מובאת משנה. החכם הזכיר אותה, אך לא פירש כאן את כל דבריה.",
     "הוא ביקש שלא להוסיף לפירוש דבר שלא אמר."],
]

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self,*args,**kwargs):
        return None

class Groq:
    def __init__(self, key, model, budget):
        if model not in MODELS:
            raise ValueError("Modelo no permitido")
        self.key, self.model, self.budget = key,model,budget
        self.usage = []
        self.opener = urllib.request.build_opener(NoRedirect())

    def __call__(self, prompt, data):
        if self.budget[0] <= 0:
            raise Halt("Presupuesto de solicitudes agotado")
        self.budget[0] -= 1
        body = json.dumps({"model":self.model,"messages":[{"role":"system","content":prompt},
                         {"role":"user","content":json.dumps(data,ensure_ascii=False)}],
                         "response_format":{"type":"json_object"},"temperature":0.1,
                         "max_completion_tokens":2400}).encode()
        req = urllib.request.Request("https://api.groq.com/openai/v1/chat/completions",
              data=body,headers={"Authorization":"Bearer "+self.key,"Content-Type":"application/json"})
        start = time.monotonic()
        try:
            with self.opener.open(req,timeout=90) as resp:
                result = json.loads(resp.read(2000000))
        except urllib.error.HTTPError as e:
            raise Halt(f"API detuvo la prueba: HTTP {e.code}; no se reintenta") from None
        except (urllib.error.URLError,ValueError):
            raise Halt("API no disponible o respuesta inválida") from None
        try:
            choice = result["choices"][0]
            if choice["finish_reason"] != "stop":
                raise Halt("Respuesta truncada o incompleta")
            msg = choice["message"]["content"]
            if not isinstance(msg,str):
                raise Halt("Respuesta sin contenido")
            self.usage.append({"model":self.model,"seconds":round(time.monotonic()-start,3),
                               "usage":result.get("usage",{})})
            return msg
        except (KeyError,IndexError,TypeError):
            raise Halt("Formato inesperado de API") from None

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--live-synthetic-free-plan-confirmed",action="store_true")
    p.add_argument("--case-limit",type=int,choices=range(1,len(CASES)+1),default=1)
    a=p.parse_args()
    if not a.live_synthetic_free_plan_confirmed:
        print(json.dumps({"status":"dry_run","synthetic_groups":len(CASES),
                          "models":MODELS,"maximum_calls":2*a.case_limit,
                          "network_requests":0},indent=2))
        return
    key=os.environ.get("GROQ_API_KEY")
    if not key:
        p.error("Se requiere GROQ_API_KEY en el entorno; no se realizó ninguna consulta.")
    budget=[a.case_limit*2]
    t,r=(Groq(key,model,budget) for model in MODELS)
    report=[]
    for i, group in enumerate(CASES[:a.case_limit]):
        result=Pipeline(t,r).group(group,first=2*i+1)
        report.append(asdict(result))
        if result.status=="blocked": break
        if i+1<a.case_limit: time.sleep(7)
    print(json.dumps({"status":"synthetic_uncertified","results":report,
                      "usage":t.usage+r.usage,"attempts":a.case_limit*2-budget[0]},
                     ensure_ascii=False,indent=2))

if __name__=="__main__": main()
