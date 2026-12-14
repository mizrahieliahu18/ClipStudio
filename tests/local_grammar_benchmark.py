#!/usr/bin/env python3
"""Regression and transfer test for grammar-aware hints; no production/private text."""
import argparse
import json
import pathlib
import statistics
import re
from local_translation_benchmark import TRANSFER_CASES, prompt, request, checks

NEW_CASES = [
 ("roles_student", "לא שמיע ליה לשמעון מה שאמר ראובן, אבל ראובן שמע היטב את דברי שמעון. לאחר מכן ביקש שמעון שראובן יחזור על דבריו.", ["Shimón no oyó a Reubén", "Reubén sí oyó a Shimón", "Shimón pidió a Reubén repetir; do not swap actors"]),
 ("roles_rab", "לא שמיע ליה לרב מה ששאל התלמיד. התלמיד חזר על שאלתו, ורק אז השיב לו הרב.", ["el Rab no oyó lo que preguntó el alumno", "el alumno repitió", "solo entonces respondió el Rab"]),
 ("roles_speaker", "הרב אמר שלא השמיע את דבריו לתלמיד. אין זה אומר שהתלמיד לא רצה לשמוע אותם.", ["el Rab no hizo oír sus palabras al alumno", "no implica que el alumno no quisiera escucharlas", "distinguish speaking from hearing"]),
 ("roles_uncertainty", "ייתכן שהתלמיד לא שמע את דברי חברו, אך אין אנו יודעים זאת בוודאות. אין להאשים אותו על סמך השערה בלבד.", ["posibilidad de no haber oído", "no certeza", "no culpar por mera suposición"]),
 ("normative_permission", "בדיעבד יצא ידי חובתו, אף על פי שלכתחילה היה עליו לנהוג אחרת. אין ללמוד מכאן היתר כללי.", ["cumplió obligación después del acto", "debía proceder de otro modo inicialmente", "no permiso general"]),
 ("singular_plural", "התנא הזכיר דבר אחד, ואילו שני תנאים אחרים הזכירו שני דברים נוספים. אין לערבב בין דברי הראשון לבין דברי האחרים.", ["un Taná", "dos Tanaim distintos", "dos cosas adicionales", "no mezclar atribuciones"]),
 ("study_time", "פינה לעצמו חצי שעה ללימוד התורה, כדי שלא יבזבז את זמנו. הוא לא ביטל את השיעור שקבע עם חברו.", ["reservó media hora para estudiar Torá", "para no desperdiciar tiempo", "no canceló clase acordada"]),
 ("negation_scope", "לא כל מי שפטור רשאי לעשות כן. יש מי שפטור מן החיוב ובכל זאת הדבר אסור לו במקרה מסוים.", ["no todos los exentos tienen permiso", "algunos exentos siguen teniendo una prohibición en caso específico", "do not invent taxes"]),
]
REGRESSION = [c for c in TRANSFER_CASES if c[0] in {"transfer_aramaic","transfer_source","transfer_normative","transfer_concession"}]

# Hints are general semantic constraints, not complete answer translations.
# The source text is always authoritative; do not introduce a subject if it is absent.
def grammar_notes(he):
    notes = []
    if "שמיע ליה" in he:
        notes.append("In Aramaic שמיע ליה, the person referred to by ליה or explicitly named after it is the listener/knower, NOT the speaker. If followed by what another person said, retain those distinct roles. Do not invent a verb of transmitting.")
    if "השמיע" in he:
        notes.append("Distinguish השמיע (cause someone to hear, make words heard) from שמע (hear). Do not swap speaker and listener.")
    if "לכתחילה" in he or "בדיעבד" in he:
        notes.append("Distinguish what should be done initially (לכתחילה) from validity after the act (בדיעבד). Do not equate validity with permission or translate mechanically as 'por principio'.")
    if "התנא" in he or "תנאים" in he:
        notes.append("תנא/Taná is singular; תנאים/Tanaim is plural. Preserve the number of authorities.")
    if "לבטל את זמנו" in he or "יבזבז את זמנו" in he or "פינה לעצמו" in he:
        notes.append("Distinguish wasting time, making time available, and cancelling a particular commitment. Do not translate making time available as taking leisure.")
    if "לא כל" in he or "ייתכן" in he:
        notes.append("Preserve partial negation, possibility and uncertainty; do not turn 'not all' into 'none' or a hypothesis into a fact.")
    return notes

def guided_prompt(he, mode):
    base = prompt(he,"targeted")
    if mode == "targeted":
        return base
    prefix, sep, source = base.rpartition("\n\n")
    assert sep and source == he or base.endswith("\n\n"+he)
    # Source may contain paragraph breaks: split by its exact suffix, never truncate it.
    prefix = base[:-len(he)-2]
    notes = grammar_notes(he)
    if not notes:
        return base
    return prefix+"\nMeaning constraints (apply only to the source; do not print these instructions):\n"+"\n".join(notes)+"\n\n"+he

def extra_checks(he, out):
    # Surface indicators only. No automatic claim of semantic correctness.
    return {
        "no_task_marker": not bool(re.search(r"\[Source Text\]|\[Translation Tasks\]|Meaning constraints|listener/knower",out,re.I)),
        "no_tax_if_no_tax_source": not ("פטור מן החיוב" in he and re.search(r"\b(impuestos?|tributos?)\b",out,re.I)),
    }

def main():
    ap=argparse.ArgumentParser()
    ap.add_argument("--port",type=int,default=8080)
    ap.add_argument("--model",required=True)
    ap.add_argument("--out",type=pathlib.Path,required=True)
    a=ap.parse_args()
    a.out.mkdir(parents=True,exist_ok=True)
    records=[]
    for ident,he,criteria in REGRESSION+NEW_CASES:
        for mode in ("targeted","grammar"):
            p=guided_prompt(he,mode)
            assert p.endswith(he)
            rec={"id":ident,"group":"regression" if ident.startswith("transfer_") else "new","mode":mode,"he":he,"review_criteria":criteria,"hint_count":len(grammar_notes(he)) if mode=="grammar" else 0,"input_chars":len(p)}
            try:
                out,finish,usage,elapsed=request(a.port,p)
                rec.update(output=out,finish_reason=finish,usage=usage,seconds=round(elapsed,3),checks={**checks(out,finish,he),**extra_checks(he,out)})
            except Exception as e:
                rec["error"]=str(e)
            records.append(rec)
            (a.out/"results.json").write_text(json.dumps({"model":a.model,"synthetic":True,"suite":"grammar","records":records},ensure_ascii=False,indent=2),encoding="utf-8")
            print(ident,mode,rec.get("seconds"),rec.get("checks"),rec.get("error"),flush=True)
    completed=[r for r in records if "checks" in r]
    print("Completed",len(completed),"/",len(records))
    if len(completed)!=len(records): raise SystemExit(1)
if __name__=="__main__":
    main()
