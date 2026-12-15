#!/usr/bin/env python3
"""Independent synthetic long-context translation test, no manuscripts.
Compare the same complete passages with and without compact lexical hints.
The model outputs and literal checks are evidence for human review, not fidelity approval.
"""
import argparse,json,pathlib,re
from local_lab_alignment import RULES,request
CASES=[
 {"id":"material_and_intention","paragraphs":[
 "אדם קנה שולחן חדש לביתו. חברו שאל אותו אם השולחן נועד לכבוד האורחים או לשימושו בכל יום. השיב האיש ששתי המטרות חשובות לו, אבל לא רצה שהחפצים יקבעו את סדר חייו.",
 "הרב הסביר שאין איסור ליהנות מן הדברים הגשמיים. השאלה היא אם האדם משתמש בהם לצורך אמיתי או משתעבד לתאוותיו. אין להסיק מכך שכל אדם שיש לו רכוש רב משועבד לגשמיות.",
 "התלמיד שאל: האם אדם שאינו יכול לקנות שולחן חדש חייב להימנע מלהזמין אורחים? הרב השיב שאין זו כוונת הדברים. גם מי שאין לו שולחן חדש יכול לכבד את אורחיו."],
 "hints":"רב / הרב = Rab; גשמיות = materialismo o lo material según el contexto; תאוות = deseos o apetitos.",
 "review":["Compró mesa nueva; amigo pregunta honor de invitados o uso diario; ambas metas importan, no quiere que objetos determinen vida.","No prohibición de disfrutar lo material; distingue necesidad real de esclavitud a deseos; no todo rico está esclavizado al materialismo.","Alumno pregunta si quien no puede comprar mesa debe evitar invitados; Rab niega y dice que aun sin mesa nueva puede honrarlos."],
 "checks":[[r"mesa",r"invitad|hu[eé]sped",r"no"],[r"material",r"deseo|apetito|pasi[oó]n",r"no"],[r"mesa",r"invitad|hu[eé]sped",r"no"]]},
 {"id":"person_and_people","paragraphs":[
 "גוי אחד הגיע לבית המדרש ושאל את אחד התלמידים שאלה. התלמיד לא ידע את התשובה וביקש מרבו להסביר לו את הדבר לפני שיחזור לדבר עם אותו אדם.",
 "הרב אמר שיש הבדל בין המילה גוי כשהיא מתארת אדם יחיד ובין אותה מילה כשהיא מתארת עם שלם. אין להחליף את שתי המשמעויות בכל מקום, אלא צריך להבין את העניין לפי ההקשר.",
 "למחרת חזר האיש ושמע את ההסבר. הוא הודה לתלמיד על שלא ענה מתוך השערה. התלמיד הודה לרב על שלימד אותו לברר את הדברים לפני שישיב."],
 "hints":"גוי אחד = un gentil o una persona no judía; גוי en contexto colectivo = pueblo o nación; רב / רבו = Rab.",
 "review":["Gentil individual llegó Bet Midrash y preguntó; alumno ignoraba respuesta, pidió explicación a Rab antes de hablar con el hombre.","Diferencia sentido individual y colectivo de la palabra; no intercambiar siempre, contexto.","Al día siguiente volvió el hombre, oyó explicación, agradeció al alumno no contestar por conjetura; alumno agradece al Rab."],
 "checks":[[r"gentil\b|no jud[ií]o",r"pregunt",r"no"],[r"pueblo|naci[oó]n",r"contexto",r"individ|persona"],[r"d[ií]a siguiente|ma[ñn]ana siguiente",r"agrade|gracias",r"no"]]},
 {"id":"presence_and_sources","paragraphs":[
 "הרב קרא לפני התלמידים שני קטעים. בסוף הקטע הראשון ציין מקור (יב, ד), ובסוף הקטע השני ציין מקור (כד, ז). אחד התלמידים חשב בטעות שמדובר באותו מקור.",
 "כדי להסביר את ההבדל אמר הרב שאין הכוונה לאור שאדם רואה בעיניו, אלא לזיו השכינה. הוא ביקש מן התלמידים לשים לב למילים שנאמרו ולא להוסיף דברים שלא נאמרו.",
 "לאחר השיעור ביקש תלמיד אחד לחזור על הפסוק (טו, טז). הוא קרא שלוש מילים, עצר, ושאל את הרב אם הבין אותן כראוי. הרב לא אמר לו שכל פירוש אפשרי הוא נכון."],
 "hints":"מקור = fuente o referencia; זיו השכינה = resplandor de la Presencia Divina; פסוק = Pasuk; הרב = Rab.",
 "review":["Dos fragmentos, fuentes 12,4 y 24,7, alumno cree erróneamente que es misma fuente.","No luz física vista con ojos sino resplandor Presencia Divina; no añadir lo no dicho.","Pidió repetir Pasuk 15,16, leyó tres palabras, se detuvo, preguntó comprensión; Rab no afirma que toda interpretación sea correcta."],
 "refs":[[(12,4),(24,7)],[],[(15,16)]],
 "checks":[[r"fuente|referencia",r"dos",r"equivoc|error"],[r"resplandor|brillo|fulgor",r"presencia divina|she[jc]in",r"no"],[r"pasuk|vers[ií]culo",r"tres|3",r"no"]]},
 {"id":"instrument_and_dialogue","paragraphs":[
 "שני תלמידים עמדו ליד חלון. הראשון ראה בעזרת מראה את האדם שהיה מאחוריו, והשני ראה רק את הצל של אותו אדם. כשסיפרו על מה שראו, לא השתמשו באותן מילים.",
 "שאל אותם הרב: \"האם ראיתם את האדם עצמו או רק דבר שהעיד על הימצאותו?\" התלמיד הראשון השיב שראה את דמותו במראה. השני השיב שלא ראה את פניו כלל.",
 "הרב לא קבע ששניהם ראו אותו הדבר. הוא הסביר להם מדוע חשוב לדייק כאשר מספרים על מה שקרה. כעבור יומיים חזרו התלמידים על השיחה לפני שלושה חברים."],
 "hints":"בעזרת מראה = mediante un espejo; צל = sombra; דמותו = su imagen o figura; הרב = Rab.",
 "review":["Dos alumnos junto ventana; primero ve mediante espejo a persona detrás, segundo solo sombra, diferentes palabras.","Pregunta del Rab persona misma o indicio presencia; primero imagen espejo; segundo no vio rostro.","Rab no establece que ambos vieron lo mismo; precisión del relato; dos días después repiten ante tres amigos."],
 "checks":[[r"espejo",r"sombra",r"no"],[r"espejo",r"rostro|cara",r"no"],[r"no",r"dos d[ií]as|2 d[ií]as",r"tres|3"]]}
]
def normalize_refs(s):
    # Fixture references only; no production parser inferred.
    for he,digits in [("(יב, ד)","(12, 4)"),("(כד, ז)","(24, 7)"),("(טו, טז)","(15, 16)")]:
        s=s.replace(he,digits)
    return s
def inspect(case,raw,finish):
    ps=[p.strip() for p in re.split(r"\n\s*\n",raw.strip()) if p.strip()]
    rows=[]
    for i,p in enumerate(ps):
        anchors=case["checks"][i] if i<len(case["checks"]) else []
        refs=case.get("refs",[[],[],[]])[i] if i<3 else []
        pos=0; ordered=True
        for a,b in refs:
            m=re.search(rf"(?<!\d){a}\s*[,.:]\s*(?:(?:vers[ií]culo|verso|pasuk)\s+)?{b}(?!\d)",p[pos:],re.I)
            if not m:ordered=False;break
            pos+=m.end()
        rows.append({"anchors":[bool(re.search(a,p,re.I)) for a in anchors],"refs_in_order":ordered,"residual_hebrew":bool(re.search(r"[א-ת]",p)),"wrong_sense_flags":[x for x in ("gentilicio","humedad") if re.search(r"\b"+x+r"\b",p,re.I)]})
    return {"paragraphs":len(ps),"complete":finish=="stop","rows":rows}
def main():
    ap=argparse.ArgumentParser();ap.add_argument("--model");ap.add_argument("--out",type=pathlib.Path);ap.add_argument("--port",type=int,default=8080);ap.add_argument("--self-test",action="store_true");a=ap.parse_args()
    assert len(CASES)==4 and all(len(c["paragraphs"])==len(c["review"])==len(c["checks"])==3 for c in CASES)
    assert normalize_refs("מקור (יב, ד)")=="מקור (12, 4)"
    if a.self_test: print("Long-context fixture checks passed");return
    a.out.mkdir(parents=True,exist_ok=True);rows=[]
    for c in CASES:
        src="\n\n".join(normalize_refs(p) for p in c["paragraphs"])
        for mode in ("normalized_baseline","compact_lexical_hints"):
            prompt=RULES+("\nContextual terminology (not content): "+c["hints"] if mode=="compact_lexical_hints" else "")+"\n\n"+src
            row={"id":c["id"],"mode":mode,"source":src,"review":c["review"],"hints":c["hints"] if mode=="compact_lexical_hints" else ""}
            try:
                raw,finish,seconds,usage=request(a.port,prompt,768)
                row.update(output=raw,finish=finish,seconds=seconds,usage=usage,audit=inspect(c,raw,finish))
            except Exception as e:row["error"]=str(e)
            rows.append(row)
            (a.out/"long-lexical-results.json").write_text(json.dumps({"model":a.model,"synthetic":True,"records":rows},ensure_ascii=False,indent=2),encoding="utf-8")
            print(c["id"],mode,row.get("seconds"),row.get("audit"),row.get("error"),flush=True)
    if any("error" in r for r in rows):raise SystemExit(1)
if __name__=="__main__":main()
