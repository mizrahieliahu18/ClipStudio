#!/usr/bin/env python3
"""Compare whole passages with paragraph-group translation. Synthetic text only."""
import argparse
import json
import pathlib
import re
import time
import urllib.request
from local_grammar_benchmark import guided_prompt

# These are invented, coherent editorial passages, not actual Torah sources or manuscripts.
CHAPTERS = [
 {
  "id": "learning_and_commitment",
  "paragraphs": [
   ("אדם אחד קבע לעצמו זמן ללימוד בכל ערב. בתחילה חשב שהקושי העיקרי הוא למצוא שעה פנויה, אולם לאחר כמה ימים הבחין שהקושי האמיתי הוא לשמור על ההחלטה גם כאשר סדר יומו משתנה.", ["fijó tiempo de estudio cada noche", "al principio creía que el problema era encontrar una hora libre", "después de unos días distinguió mantener la decisión aunque cambie su rutina"]),
   ("לכאורה יש לשאול: אם כבר מצא האדם את הזמן הדרוש לו, מדוע עליו להתאמץ שוב בכל יום? אין הכוונה לכך שעליו לקבל בכל ערב החלטה חדשה, אלא שעליו לזכור את ההחלטה שקיבל בתחילה ולא לוותר עליה בקלות.", ["pregunta por qué debe esforzarse diariamente si encontró el tiempo", "no implica tomar una nueva decisión cada noche", "recordar y no abandonar fácilmente decisión inicial"]),
   ("פעם הגיע התלמיד לבית רבו בשעה שמונה. אמר לו הרב: \"האם הצלחת לשמור על הזמן שקבעת?\" השיב התלמיד: \"בשלושת הימים הראשונים כן, אך ביום הרביעי באו אלי אורחים ולא יכולתי ללמוד באותה שעה\".", ["llegó a las ocho", "pregunta del Rab sobre tiempo fijado", "respuesta: primeros tres días sí", "cuarto día recibió visitas y no pudo estudiar a esa hora"]),
   ("הרב לא אמר לו שהיה עליו להתעלם מן האורחים. הוא שאל אם באותו יום היתה לו אפשרות ללמוד בשעה אחרת. התלמיד השיב שלא חשב על כך, משום שסבר שאם אינו יכול ללמוד בשעה הקבועה, כבר הפסיד את לימודו באותו ערב.", ["Rab no dijo ignorar visitas", "preguntó por posibilidad de estudiar a otra hora", "alumno no pensó en ello", "creía perdido estudio de esa noche si no podía a hora habitual"]),
   ("כאן יש להבחין בין שני דברים: עצם ההחלטה ללמוד בכל יום, והזמן שנבחר לקיום ההחלטה. כאשר משתנות הנסיבות, אין הכרח לבטל את ההחלטה עצמה. עם זאת, אין ללמוד מכאן שכל אדם רשאי לשנות כל התחייבות שקיבל על עצמו.", ["distinguir decisión diaria de horario elegido", "cambio de circunstancias no obliga cancelar decisión", "no autorización general para cambiar compromisos"]),
   ("עלה בדעתו של התלמיד להקדים את לימודו ביום שלמחרת. הוא שאל את רבו אם הבין את הדברים כראוי, ורק לאחר ששמע את תשובתו נתיישבה דעתו. הוא הכיר טובה לרב על שהראה לו את ההבדל בין שינוי לבין ביטול.", ["se le ocurrió adelantar estudio del día siguiente", "preguntó si entendió correctamente", "solo después de respuesta recuperó tranquilidad", "agradeció distinción entre cambiar y cancelar"]),
   ("לא כל מי ששמע את השיחה הסיק ממנה אותה מסקנה. שני תלמידים אחרים ביקשו לברר אם מדובר במקרה מסוים או בהדרכה כללית. הרב השיב להם שבשיחה זו אין הוא בא לקבוע הלכה, אלא להסביר את הדרך שבה יוכל התלמיד לבחון את החלטתו.", ["no todos dedujeron misma conclusión", "otros dos alumnos preguntaron caso específico o instrucción general", "Rab no establece Halajá en esta conversación", "explica cómo examinar su decisión"]),
   ("לאחר שבוע סיפר התלמיד שהצליח ללמוד במשך 20 דקות גם ביום שבו לא היה יכול להגיע לבית רבו. אין הוא טוען שמעתה לא יהיו לו עוד קשיים. הוא רק למד שלא כל שינוי בסדר היום מחייב אותו לוותר על מה שקיבל על עצמו.", ["una semana después", "estudió 20 minutos aun sin poder llegar a casa del Rab", "no afirma que no tendrá más dificultades", "no todo cambio obliga renunciar a compromiso"])
  ]
 },
 {
  "id":"listening_and_responsibility",
  "paragraphs":[
   ("שני תלמידים ישבו בבית המדרש ושמעו שיעור מפי רבם. בסיום השיעור ביקש ראובן לחזור על הדברים עם שמעון. אולם שמעון לא שמע את תחילת השיעור, ולכן לא ידע אם הבין את עיקר הדברים כראוי.", ["dos alumnos en Bet Hamidrash", "Reubén pidió repasar con Shimón", "Shimón no oyó el inicio", "no sabía si entendió idea principal"]),
   ("בלשון הגמרא אפשר לשאול: מאי טעמא? משום דלא שמיע ליה לשמעון מה שאמר הרב בתחילה. ואי תימא דשמיע ליה, מאי נפקא מינה אם שמע את תחילת הדברים או את סופם?", ["pregunta por motivo", "Shimón no oyó lo dicho por Rab al principio", "objeción si sí oyó", "diferencia práctica inicio o final"]),
   ("התשובה היא שראובן הזכיר בסוף דבריו תנאי מסוים שכבר הוסבר קודם לכן. מי שלא שמע את התנאי עלול להבין את הדברים כאילו נאמרו בכל מקרה. אין זה אומר שכל מה ששמע שמעון היה שגוי, אלא שחסר לו חלק מן ההסבר.", ["Reubén mencionó al final una condición explicada antes", "sin oírla podría creer aplicación general", "no todo lo oído era erróneo", "faltó parte de explicación"]),
   ("אמר שמעון לראובן: \"איני מבקש שתקבל את דברי, אלא שתאמר לי מה שמעת\". ראובן חזר על הדברים כפי שזכר אותם, והוסיף שאולי שכח פרט אחד. שניהם החליטו שלא להציג את השערתם כאילו היתה תשובה ודאית.", ["Shimón pide decir lo escuchado, no aceptar sus palabras", "Reubén repitió según recordaba", "quizá olvidó un detalle", "ambos no presentarán suposición como certeza"]),
   ("כאשר חזר הרב לבית המדרש, שאלו אותו התלמידים מה היתה כוונתו. הרב הסביר שהזכיר שני מקרים שונים, ובאחד מהם האדם פטור מן החיוב ובשני הוא חייב. לא היה בדבריו היתר כללי, והוא לא ביקש להוסיף מקרה שלישי שלא נדון בשיעור.", ["volvió el Rab al Bet Hamidrash", "dos casos distintos", "primero exento de obligación, segundo obligado", "sin permiso general", "no pretendió añadir tercer caso"]),
   ("כדי להבין את ההבדל בין המקרים, הזכיר הרב גם את ההבחנה בין לכתחילה ובין בדיעבד. אם בדיעבד יצא האדם ידי חובתו, אין הדבר מוכיח שמותר היה לו לנהוג כך לכתחילה. שמעון חזר על הדברים והפעם הקפיד להזכיר את התנאי.", ["diferencia inicial y posterior", "cumplimiento posterior no prueba permiso inicial", "Shimón repitió y cuidó mencionar condición"]),
   ("בסופו של דבר הודו שני התלמידים לרב על ההסבר. ראובן לא ביקש להוכיח שזכר את השיעור טוב יותר מחברו, ושמעון לא טען שמעתה הוא מבין כל עניין. שניהם למדו את החשיבות של בירור הדברים לפני שמייחסים לאדם אחר עמדה שלא הביע.", ["ambos agradecieron", "Reubén no quiso demostrar mejor recuerdo", "Shimón no afirmó comprender todo", "importancia de aclarar antes de atribuir una postura no expresada"])
  ]
 }
]

def request(port, p, max_tokens):
    body=json.dumps({"messages":[{"role":"user","content":p}],"temperature":0.7,"top_p":0.6,"top_k":20,"repeat_penalty":1.05,"seed":7,"max_tokens":max_tokens,"stream":False}).encode()
    req=urllib.request.Request(f"http://127.0.0.1:{port}/v1/chat/completions",data=body,headers={"Content-Type":"application/json"})
    start=time.monotonic()
    with urllib.request.urlopen(req,timeout=420) as response:
        j=json.load(response)
    choice=j["choices"][0]
    return choice["message"]["content"],choice.get("finish_reason"),j.get("usage",{}),time.monotonic()-start

def make_prompt(he, previous_he="", previous_es=""):
    base=guided_prompt(he,"grammar")
    suffix="\n\n"+he
    assert base.endswith(suffix)
    instruction=base[:-len(suffix)]
    instruction += '\nUse Torá, Rab, Bet Hamidrash, Guemará, Mishná and Halajá when applicable. Preserve paragraph breaks and dialogue. Do not add headings or notes.'
    if previous_he:
        instruction += "\nPrevious paragraph (context only; do not translate or repeat it):\n"+previous_he
        instruction += "\nIts translation (context only; do not repeat it):\n"+previous_es
    return instruction+"\n\nTranslate only the following new passage:\n"+he

def paragraphs(s):
    return [p.strip() for p in re.split(r"\n\s*\n",s.strip()) if p.strip()]

def evaluate(source, output, finishes):
    return {
      "nonempty":bool(output.strip()),
      "all_requests_stopped":all(f=="stop" for f in finishes),
      "paragraph_count":len(paragraphs(source))==len(paragraphs(output)),
      "numbers_preserved":all(re.search(r"\b"+n+r"\b",output) for n in re.findall(r"\d+",source)),
      "no_hebrew":not bool(re.search(r"[\u0590-\u05ff]",output)),
      "no_instruction_echo":not bool(re.search(r"Translate only the following|Meaning constraints|Previous paragraph \(context only|\[Translation Tasks\]|listener/knower",output,re.I)),
      "no_invented_tax":not ("פטור מן החיוב" in source and re.search(r"\b(impuestos?|tributos?)\b",output,re.I))
    }

def run_case(ch,mode,port):
    original=[p[0] for p in ch["paragraphs"]]
    source="\n\n".join(original)
    groups=[original] if mode=="whole" else [original[i:i+3] for i in range(0,len(original),3)]
    responses=[]
    finishes=[]
    usage=[]
    previous_he=previous_es=""
    elapsed=0
    input_chars=0
    for group in groups:
        p=make_prompt("\n\n".join(group),previous_he,previous_es)
        input_chars+=len(p)
        out,finish,u,seconds=request(port,p,2500 if mode=="whole" else 1300)
        responses.append(out.strip())
        finishes.append(finish)
        usage.append(u)
        elapsed+=seconds
        if finish!="stop" or not out.strip():
            raise RuntimeError("Incomplete translation: "+str(finish))
        previous_he=group[-1]
        # Only carry the preceding translation when paragraph alignment is unambiguous.
        result_paragraphs=paragraphs(out)
        previous_es=result_paragraphs[-1] if len(result_paragraphs)==len(group) else ""
        if not previous_es:
            previous_he=""
    output="\n\n".join(responses)
    return {"id":ch["id"],"mode":mode,"he":source,"output":output,
            "reference_criteria":[p[1] for p in ch["paragraphs"]],
            "source_words":len(source.split()),"source_paragraphs":len(original),"output_paragraphs":len(paragraphs(output)),
            "requests":len(groups),"input_chars":input_chars,"seconds":round(elapsed,3),
            "usage":usage,"finish_reasons":finishes,"checks":evaluate(source,output,finishes)}

def main():
    ap=argparse.ArgumentParser()
    ap.add_argument("--port",type=int,default=8080)
    ap.add_argument("--model",required=True)
    ap.add_argument("--out",type=pathlib.Path,required=True)
    a=ap.parse_args()
    a.out.mkdir(parents=True,exist_ok=True)
    records=[]
    for ch in CHAPTERS:
        for mode in ("whole","grouped"):
            try:
                rec=run_case(ch,mode,a.port)
            except Exception as e:
                rec={"id":ch["id"],"mode":mode,"error":str(e)}
            records.append(rec)
            (a.out/"results.json").write_text(json.dumps({"model":a.model,"suite":"chapter","synthetic":True,"records":records},ensure_ascii=False,indent=2),encoding="utf-8")
            print(ch["id"],mode,rec.get("seconds"),rec.get("checks"),rec.get("error"),flush=True)
    if any("error" in r for r in records):
        raise SystemExit(1)
if __name__=="__main__":
    main()
