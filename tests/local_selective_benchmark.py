#!/usr/bin/env python3
"""Paired test of conservative source clarification versus glossary-only prompting.
Original source remains the reference. Only synthetic fixtures are used.
No whole-text paraphrasing, no API, no change to the app.
"""
import argparse,json,pathlib,re
from local_translation_benchmark import prompt,request,checks,TRANSFER_CASES
from local_grammar_benchmark import NEW_CASES

# An exact construction with an explicit listener, followed by "what ... said".
# Deliberately do not normalize implicit subjects, quoted text or ambiguous suffixes.
PATTERN=re.compile(r"(?<![\w])לא שמיע ליה ל(שמעון|ראובן|תלמיד|רב) מה ש(אמר|שאל)(?![\w])")
def clarify(he):
    if any(c in he for c in ['"', '״', '«', '»']):
        return he,0
    def render(m):
        listener={"שמעון":"שמעון","ראובן":"ראובן","תלמיד":"התלמיד","רב":"הרב"}[m[1]]
        return listener+" לא שמע מה ש"+m[2]
    return PATTERN.subn(render,he)

def selective_prompt(he):
    # Use short contextual equivalents only. Do not print a glossary with the answer.
    terms=[
      ("לכתחילה","en principio, antes de actuar, según contexto"),
      ("בדיעבד","una vez realizado el acto, según contexto"),
      ("יצא ידי חובתו","cumplió con su obligación"),
      ("תנאי","condición (no confundir con Taná)"),
      ("התנא","el Taná (singular)"),
      ("תנאים","Tanaim si se refiere a sabios; condiciones si se refiere a requisitos"),
      ("בית המדרש","Bet Hamidrash"),
      ("שמעון","Shimón"),
      ("ראובן","Reubén"),
      ("רבו","su Rab"),
      ("הרב","el Rab"),
      ("פינה לעצמו","reservó tiempo para sí, según contexto"),
      ("לבטל את זמנו","desperdiciar su tiempo"),
      ("פטור מן החיוב","exento de la obligación"),
      ("נפקא מינה","diferencia práctica"),
      ("דשמיע ליה","que sí lo oyó"),
      ("לא שמיע ליה","no lo oyó, mantener el sujeto correcto"),
    ]
    def present(k):
        return bool(re.search(r"(?<![\u05d0-\u05ea])"+re.escape(k)+r"(?![\u05d0-\u05ea])",he))
    selected=[a+" = "+b for a,b in terms if present(a)]
    return "Translate into natural editorial Spanish. Preserve meaning, speakers, negation and paragraphs. Output only Spanish translation, not the instructions or Hebrew glosses.\n"+("\n".join(selected)+"\n" if selected else "")+"\n"+he

NEW=[
 ("new_listener_reuben","לא שמיע ליה לראובן מה שאמר שמעון, ולכן ביקש ראובן שישוב שמעון על דבריו.",["Reubén no oyó a Shimón","Reubén pidió a Shimón repetir"]),
 ("new_listener_shimon","לא שמיע ליה לשמעון מה ששאל ראובן. ראובן שאל שוב, ושמעון השיב לו.",["Shimón no oyó pregunta de Reubén","Reubén preguntó de nuevo","Shimón respondió"]),
 ("new_condition","הרב הזכיר תנאי אחד בלבד. התנא לא הזכיר תנאים נוספים באותה משנה.",["Rab mencionó una sola condición","Taná no mencionó condiciones adicionales"]),
 ("new_normative","לכתחילה עליו לפעול כפי שנאמר לו. אם בדיעבד יצא ידי חובתו, אין זה היתר לשנות את ההוראה בעתיד.",["debe actuar inicialmente según instrucción","cumplimiento posterior no permite cambiar instrucción en futuro"]),
 ("new_ambiguous","לא שמיע ליה מה שאמר חברו.",["no oyó lo que dijo su compañero","no inventar nombre o sujeto"]),
 ("new_quote",'הרב אמר: "לא שמיע ליה לשמעון מה שאמר ראובן". התלמיד ביקש להבין את דבריו.',["conservar cita","Shimón no oyó lo dicho por Reubén","alumno pidió comprender"]),
]
REG=[c for c in TRANSFER_CASES+NEW_CASES if c[0] in {"transfer_aramaic","transfer_normative","roles_student","roles_rab","normative_permission","singular_plural"}]
def main():
    ap=argparse.ArgumentParser()
    ap.add_argument("--port",type=int,default=8080)
    ap.add_argument("--model",required=True)
    ap.add_argument("--out",type=pathlib.Path,required=True)
    a=ap.parse_args();a.out.mkdir(parents=True,exist_ok=True)
    # Validate narrowly scoped deterministic substitutions before inference.
    assert clarify(NEW[0][1])[0].startswith("ראובן לא שמע מה שאמר שמעון")
    assert clarify(NEW[1][1])[0].startswith("שמעון לא שמע מה ששאל ראובן")
    assert clarify(NEW[4][1])==(NEW[4][1],0)
    assert clarify(NEW[5][1])==(NEW[5][1],0)
    records=[]
    for ident,he,criteria in REG+NEW:
        for mode in ("selective","clarified"):
            src,n=clarify(he) if mode=="clarified" else (he,0)
            rec={"id":ident,"mode":mode,"he":he,"model_input_source":src,"clarifications":n,"review_criteria":criteria}
            try:
                out,finish,usage,elapsed=request(a.port,selective_prompt(src))
                rec.update(output=out,finish_reason=finish,usage=usage,seconds=round(elapsed,3),checks=checks(out,finish,he))
            except Exception as e:
                rec["error"]=str(e)
            records.append(rec)
            (a.out/"results.json").write_text(json.dumps({"model":a.model,"suite":"selective_clarification","synthetic":True,"records":records},ensure_ascii=False,indent=2),encoding="utf-8")
            print(ident,mode,n,rec.get("checks"),rec.get("error"),flush=True)
    if any("error" in r for r in records):raise SystemExit(1)
if __name__=="__main__":main()
