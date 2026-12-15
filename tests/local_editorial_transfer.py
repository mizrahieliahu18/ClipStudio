#!/usr/bin/env python3
"""CPU benchmark of compact editorial guidance, with source-conditioned micro-edits.
Only invented passages. No author manuscript or real correction pairs are exported.
The fixtures and anchors are not a universal quality score. No weights are trained.
"""
import argparse, json, pathlib, re, unicodedata
from local_lab_alignment import SRC, RULES, request
ROOT=pathlib.Path(__file__).resolve().parents[1]
GLOSS=ROOT/"app/src/main/assets/contexto_editorial.tsv"
SHORT=("Write clear, natural Spanish, not Hebrew word order. Within each paragraph, "
       "rebuild sentences around their meaning; keep subjects, negations, questions, "
       "contrasts, names, numbers and every fact. Do not embellish. "
       "Preserve paragraph breaks. Use Rab for the teacher. Output only the translation.")
def normalize(s):
    return " "+" ".join(re.findall(r"[\u05d0-\u05ea]+", re.sub(r"[\u0591-\u05c7]","",s)))+" "
def matching(source):
    h=normalize(source); hits=[]
    for line in GLOSS.read_text(encoding="utf-8").splitlines():
        if not line or line.startswith("#"):continue
        fields=line.split("\t")
        if len(fields)!=4:continue
        keys,kind,guide,attested=fields
        for key in keys.split("|"):
            k=normalize(key).strip()
            # Prefer precise expressions; single-word discourse particles overload this model.
            if len(k.split())<2:continue
            if " "+k+" " in h or " ו"+k+" " in h:
                hits.append((len(k.split()),len(k),key,guide));break
    hits.sort(key=lambda x:(-x[0],-x[1],x[2]))
    selected=[]
    for _,__,key,guide in hits:
        row=key+": "+guide
        if len("\n".join(selected+[row]))<=450 and len(selected)<3:
            selected.append(row)
    return selected
def prompt(source,mode):
    if mode=="baseline":return RULES+"\n\n"+source,[]
    hints=matching(source) if mode=="selective" else []
    p=SHORT
    if hints:p+="\nContextual meaning hints (not text to translate):\n"+"\n".join(hints)
    return p+"\n\n"+source,hints
def edit(source,translated):
    # Only narrow reversible changes. No general rewriting; never infer missing meaning.
    h=normalize(source); out=translated; changes=[]
    rules=[]
    if re.search(r" (?:הרב|רבו|לרב|מרבו|רבם|לרבו) ",h):
        rules.append(("teacher",r"\brabino\b","Rab"))
        rules.append(("teacher-cap",r"\bRabino\b","Rab"))
    if " שעה אחרת " in h or " בשעה אחרת " in h:
        rules.append(("time-preposition",r"\ben otra hora\b","a otra hora"))
    if " בשעה שקבע " in h or " בשעה שהחליט " in h:
        rules.append(("relative-time",r"\ben la hora que\b","a la hora en que"))
    if " נתיישבה דעתו " in h and out.count("su mente se calmó")==1:
        rules.append(("idiom-calm",r"\bsu mente se calmó\b","recuperó la tranquilidad"))
    for name,pattern,replacement in rules:
        old=out;out,n=re.subn(pattern,replacement,out)
        if n:changes.append({"rule":name,"count":n,"before":old,"after":out})
    return out,changes
# Three new groups test transfer beyond the already observed lab passage.
CASES=[
 {"id":"lab_regression","paragraphs":SRC,
  "checks":[["cada (noche|tarde)","d[ií]as"],["visitas|invitados|visitantes","d[ií]a siguiente"],["ignorar|desatender|pasar por alto","otra hora|otro momento"],["distingu|diferenc","anul|cancel","antojo|voluntad|quiera"],["tranquil|calm|seren","agrade|gracias","dificultad|problema"],["semana","20|veinte","minutos"]],
  "meaning":["Una persona reservó tiempo cada noche, primero creyó que bastaba hallar una hora libre; después entendió que debía mantener su decisión.","Llegaron visitas (plural); al día siguiente consultó a su Rab si debía renunciar a su compromiso por ese cambio; no se especifica casa.","El Rab no dice que ignore a las visitas, debe comprobar si puede cumplir a otra hora; el alumno pidió explicación.","Distinguir cambio de horario y cancelación; no se permite modificar cualquier compromiso a voluntad.","El alumno se tranquilizó tras la respuesta, agradeció la distinción y no afirmó que dejaría de tener dificultades.","Una semana después, estudió 20 minutos aun el día que no llegó a casa de su Rab; encontró cómo cumplir sin cancelar."]},
 {"id":"transfer_dialogue","paragraphs":[
 "שני תלמידים ביקשו לשוחח עם הרב לאחר השיעור. הראשון שאל מדוע עליו לחזור על הדברים אם כבר הבין אותם. השני לא שאל על עצמו, אלא על חברו שלא שמע את תחילת השיעור.",
 "אמר להם הרב: \"אין הכוונה שתחזרו על כל השיעור. עליכם לברר איזה פרט לא שמעתם, ורק אחר כך להחליט כיצד להשלים אותו\". לאחר ששמעו את הדברים נתיישבה דעתם.",
 "למחרת עלה בדעתו של אחד התלמידים לשאול את חברו מה הבין. הוא לא טען שחברו טעה, אלא ביקש לדעת אם שניהם הבינו את התנאי שהזכיר הרב."],
 "checks":[["dos alumnos|dos estudiantes|dos disc[ií]pulos","primero","segundo"],["no (se trata|significa|es|pretendo|quiero)|no.*todo","detalle|parte"],["d[ií]a siguiente|ma[ñn]ana siguiente","condici[oó]n|requisito"]],
 "meaning":["Dos alumnos consultan después de clase; el primero pregunta por qué repasar si entendió, el segundo pregunta por su compañero que no oyó el inicio.","Rab no pide repetir toda la clase; averiguar qué detalle no escucharon antes de decidir cómo completarlo; ambos se tranquilizan.","Al día siguiente uno piensa preguntar qué entendió el otro; no afirma que se equivocó; quiere saber si ambos entendieron la condición."]},
 {"id":"transfer_obligation","paragraphs":[
 "לכאורה יש לשאול: אם אדם יצא ידי חובתו בדיעבד, מדוע אין ראוי שיעשה כך לכתחילה? כדי להבין את הדבר יש להבחין בין שני מקרים.",
 "במקרה הראשון לא היתה לאדם אפשרות אחרת. במקרה השני היתה לו אפשרות אחרת, אבל הוא לא השתמש בה. אין ללמוד מכאן שכל מי שפטור מן החיוב רשאי לחייב את חברו.",
 "כששמע התלמיד את ההסבר, שאל אם מדובר בחיוב או בעצה בלבד. הרב השיב שאינו קובע כאן הלכה חדשה, אלא מסביר את ההבדל בין שני המקרים."],
 "checks":[["obligaci[oó]n|deber","dos casos"],["primer","segundo","exent|libre"],["consejo|recomendaci[oó]n","nueva","dos casos"]],
 "meaning":["Pregunta sobre cumplimiento bediabad frente a conducta lejatjila; distinguir dos casos.","Primero sin alternativa; segundo con alternativa no utilizada; exento de obligación no puede por ello obligar a su compañero.","Alumno pregunta obligación o consejo solamente; Rab no establece nueva Halajá, explica distinción."]},
 {"id":"transfer_cause_and_contrast","paragraphs":[
 "אדם אחד הביא שלושה ספרים לבית המדרש, אך לא מצא את הספר שחברו ביקש. מדוע לא מסר לו אחד מן הספרים האחרים? מפני שלא היה זה הספר הדרוש לו.",
 "חברו לא כעס עליו. אדרבה, הוא הודה לו על המאמץ ואמר שיבוא למחרת. אין הכוונה שלא היה זקוק לספר, אלא שלא רצה להטריח את חברו פעם נוספת.",
 "כעבור יומיים מצא האיש את הספר. הוא הודיע לחברו על כך, אבל לא אמר שכבר מסר לו אותו. רק לאחר שנפגשו בבית המדרש קיבל החבר את הספר."],
 "checks":[["tres libros|3 libros","\\?","libro"],["agrade|gracias","ma[ñn]ana|d[ií]a siguiente"],["dos d[ií]as|2 d[ií]as","no","recibi|recog"]],
 "meaning":["Trajo tres libros al Bet Midrash; no encontró el solicitado; pregunta por qué no dio otro: no era el necesario.","Amigo no se enojó, al contrario agradeció el esfuerzo y dijo que vendría mañana; sí necesitaba libro, no quería molestar otra vez.","Dos días después encontró libro y avisó; no afirmó haberlo entregado; solo cuando se encontraron en Bet Midrash lo recibió el amigo."]}
]
def split(s):return [p.strip() for p in re.split(r"\n\s*\n",s.strip()) if p.strip()]
def audit(case,out,finish):
    blocks=split(out); expected=len(case["paragraphs"])
    rows=[]
    for i,p in enumerate(blocks):
        rows.append({"paragraph":i+1,"anchors":[bool(re.search(a,p,re.I)) for a in case["checks"][i]] if i<expected else [],
                     "has_hebrew":bool(re.search(r"[\u0590-\u05ff]",p)),
                     "number_tokens":re.findall(r"\b\d+\b",p)})
    return {"paragraph_count":len(blocks),"expected":expected,"complete":finish=="stop","rows":rows,
            "instruction_echo":bool(re.search(r"Contextual meaning hints|Output only|Write clear, natural Spanish",out,re.I)),
            "rabino_occurrences":len(re.findall(r"\brabino\b",out,re.I))}
def selftest():
    assert len(CASES)==4 and len({c["id"] for c in CASES})==4
    for c in CASES:
        assert len(c["paragraphs"])==len(c["checks"])==len(c["meaning"])
        s="\n\n".join(c["paragraphs"])
        p,h=prompt(s,"selective")
        assert p.endswith(s) and len(h)<=3 and len("\n".join(h))<=450
    assert matching("עלה בדעתו של התלמיד") and not matching("שלום")
    assert edit("השיב לו הרב","El rabino le respondió.")[0]=="El Rab le respondió."
    assert edit("אדם אחד","El rabino le respondió.")[0]=="El rabino le respondió."
    assert edit("בשעה אחרת","Estudió en otra hora.")[0]=="Estudió a otra hora."
    assert edit("נתיישבה דעתו","Entonces su mente se calmó.")[0]=="Entonces recuperó la tranquilidad."
    assert edit("אדם אחד","No se calmó.")[0]=="No se calmó."
    assert edit("הרב","No habló con el Rab.")[0]=="No habló con el Rab."
    assert edit("הרב","Los rabinos estudiaron.")[0]=="Los rabinos estudiaron."
    assert audit(CASES[0],"uno\n\ndos","length")["complete"] is False
    print("Editorial fixture and conservative-edit checks passed",flush=True)
def main():
    ap=argparse.ArgumentParser();ap.add_argument("--port",type=int,default=8080);ap.add_argument("--out",type=pathlib.Path);ap.add_argument("--self-test",action="store_true");a=ap.parse_args()
    selftest()
    if a.self_test:return
    if a.out is None:ap.error("--out required")
    a.out.mkdir(parents=True,exist_ok=True);records=[]
    for c in CASES:
        source="\n\n".join(c["paragraphs"])
        for mode in ("baseline","compact","selective"):
            p,h=prompt(source,mode)
            rec={"case":c["id"],"mode":mode,"source":source,"meaning_review":c["meaning"],"hints":h}
            try:
                raw,finish,seconds,usage=request(a.port,p,768)
                # Apply each correction only against the corresponding source paragraph; no edits if alignment is doubtful.
                b=split(raw);raw_audit=audit(c,raw,finish);edits=[]
                can_edit=(finish=="stop" and len(b)==len(c["paragraphs"]) and not raw_audit["instruction_echo"] and all(all(x["anchors"]) and not x["has_hebrew"] for x in raw_audit["rows"]))
                if can_edit:
                    for i in range(len(b)):
                        b[i],ch=edit(c["paragraphs"][i],b[i]);edits.extend({"paragraph":i+1,**x} for x in ch)
                final="\n\n".join(b) if can_edit else raw
                rec.update(raw=raw,edited=final,edits=edits,edit_gate=can_edit,seconds=seconds,usage=usage,finish=finish,raw_audit=raw_audit,edited_audit=audit(c,final,finish))
            except Exception as e:rec["error"]=str(e)
            records.append(rec)
            (a.out/"editorial-results.json").write_text(json.dumps({"model":"Hy-MT3-1.8B","synthetic":True,"records":records},ensure_ascii=False,indent=2),encoding="utf-8")
            print(c["id"],mode,rec.get("seconds"),rec.get("raw_audit"),len(rec.get("edits",[])),rec.get("error"),flush=True)
    if any("error" in r for r in records):raise SystemExit(1)
if __name__=="__main__":main()
