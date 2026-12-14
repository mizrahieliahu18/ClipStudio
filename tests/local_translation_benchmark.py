#!/usr/bin/env python3
"""Finite CPU smoke benchmark of downloadable models. Synthetic text only; no API keys."""
import argparse
import json
import pathlib
import re
import time
import urllib.request

CASES = [
 ("question", "חכם אחד שאל את תלמידיו: מדוע אדם זוכר את דברי חברו, אך שוכח לפעמים את הבטחתו שלו? אין השאלה נוגעת לזיכרון בלבד, אלא גם ליחסו של האדם לאחריות שקיבל על עצמו.", ["pregunta por qué recuerda las palabras del compañero y olvida a veces su propia promesa", "no solo memoria sino responsabilidad"]),
 ("contrast", "לכאורה די בכך שהאדם יודע את ההלכה. אולם אם הוא אינו מקיים אותה, הידיעה לבדה אינה מביאה לידי מעשה.", ["a primera vista basta conocer la Halajá", "si no la cumple, el conocimiento solo no conduce a la acción"]),
 ("objection", "ואם תאמר שאין לאדם פנאי ללמוד, עדיין יש לשאול: כיצד הוא מוצא זמן לדברים אחרים? אין הכוונה שכל זמנו פנוי, אלא שיש לו אפשרות לבחור במה לעסוק.", ["objeción de falta de tiempo", "pregunta cómo encuentra tiempo para otras cosas", "no afirma que todo su tiempo esté libre", "posibilidad de elegir"]),
 ("narrative", "בשעה שמונה הגיע התלמיד לבית רבו. הרב שאל אותו: \"האם הבנת את דברי המשנה?\" השיב התלמיד: \"עדיין לא\". משום כך ישבו שניהם ולמדו עד השעה עשר.", ["llegó a las ocho a casa de su Rab", "pregunta si entendió la Mishná", "respuesta aún no", "estudiaron ambos hasta las diez"]),
 ("conditional", "אילו שמע את הדברים מתחילה, היה יכול להשיב מיד. אבל כיון שלא שמע אלא את סוף הדברים, ביקש מחברו לחזור עליהם.", ["si hubiera escuchado desde el principio habría podido responder inmediatamente", "solo escuchó el final", "pidió al compañero repetir"]),
 ("halakha", "בדיון זה יש להבחין בין שני מקרים. במקרה הראשון האדם פטור מן החיוב, ובמקרה השני הוא חייב. אין להסיק מן הפטור במקרה הראשון היתר לכל מקרה אחר.", ["dos casos", "primero exento", "segundo obligado", "exención no implica permiso general"]),
 ("aramaic", "מאי טעמא? משום דלא שמיע ליה. ואי תימא דשמיע ליה, מאי נפקא מינה בין האי גוונא להאי גוונא?", ["pregunta por motivo", "porque no lo oyó", "si se objeta que sí lo oyó", "pregunta diferencia práctica entre casos"]),
 ("idiom", "עלה בדעתו של האיש לבקש סליחה מחברו. לאחר ששוחחו נתיישבה דעתו, והוא הכיר טובה לחברו על שהקשיב לדבריו.", ["se le ocurrió pedir perdón", "después de conversar recuperó tranquilidad", "agradeció al compañero escucharlo"]),
 ("source", "במשנה [אבות 3, 4] נזכר ההולך בדרך יחידי. בדוגמה זו נדון רק באופן שבו מציג המחבר את דברי המשנה, ולא ננסה להוסיף פירוש שלא נכתב כאן.", ["Mishná Abot 3, 4", "quien camina solo", "solo se analiza cómo presenta el autor las palabras", "no añadir interpretación"]),
 ("paragraphs", "אדם אחד הקדיש בכל יום מעט זמן ללימוד התורה. אף על פי שמלאכתו היתה מרובה, לא ויתר על קביעותו.\n\nחברו שאל אותו כיצד הוא מצליח בכך. השיב לו שהדבר תלוי בהחלטה שקיבל בתחילת היום, ולא במספר השעות שנותרו לו בסופו.", ["cada día un poco de tiempo al estudio de Torá", "mucho trabajo pero no abandonó constancia", "dos párrafos", "pregunta cómo logra hacerlo", "decisión al comenzar día, no horas restantes al final"]),
]
GUIDANCE = """Write natural, clear, warm Mexican/Latin American editorial Spanish, not literal Hebrew syntax. Connect related clauses within each paragraph without inventing links. Preserve every proposition, speaker, negation, condition, number, quote, source and paragraph. Do not add facts, citations, interpretations, embellishments or summaries. Avoid redundant connectors and inflated vocabulary. Use Hashem, Torá, Rab, Pasuk, Mishná, Halajá, Guemará, Jajamim and Abot as applicable. Render ordinary Hebrew/Aramaic words in Spanish. Use straight double quotes for speech and brackets for sources. Output only the translation."""
def prompt(he, mode):
    if mode == "baseline":
        return "Translate the following Hebrew text into Spanish. Output only the translation:\n"+he
    return "[Source Text]\n"+he+"\n[Translation Tasks]\n1. "+GUIDANCE+"\n2. Translate the [Source Text] into Spanish."
def request(port, p):
    body=json.dumps({"messages":[{"role":"user","content":p}],"temperature":0.7,"top_p":0.6,"top_k":20,"repeat_penalty":1.05,"seed":7,"max_tokens":512,"stream":False}).encode()
    req=urllib.request.Request(f"http://127.0.0.1:{port}/v1/chat/completions",data=body,headers={"Content-Type":"application/json"})
    start=time.monotonic()
    with urllib.request.urlopen(req,timeout=240) as response:
        j=json.load(response)
    choice=j["choices"][0]
    return choice["message"]["content"],choice.get("finish_reason"),j.get("usage",{}),time.monotonic()-start
def checks(text, finish, he):
    return {"nonempty":bool(text.strip()),"not_length_truncated":finish=="stop",
            "no_hebrew":not bool(re.search(r"[\u0590-\u05ff]",text)),
            "numbers_preserved":all(re.search(r"\b"+n+r"\b",text) for n in re.findall(r"\d+",he)),
            "paragraph_count":len(re.split(r"\n\s*\n",text.strip()))==len(re.split(r"\n\s*\n",he.strip()))}
def main():
    ap=argparse.ArgumentParser()
    ap.add_argument("--port",type=int,default=8080)
    ap.add_argument("--model",required=True)
    ap.add_argument("--out",type=pathlib.Path,required=True)
    a=ap.parse_args()
    a.out.mkdir(parents=True,exist_ok=True)
    results=[]
    for ident,he,criteria in CASES:
        for mode in ("baseline","editorial"):
            record={"id":ident,"mode":mode,"he":he,"review_criteria":criteria}
            try:
                out,finish,usage,elapsed=request(a.port,prompt(he,mode))
                record.update(output=out,finish_reason=finish,usage=usage,seconds=round(elapsed,3),checks=checks(out,finish,he))
            except Exception as e:
                record["error"]=str(e)
            results.append(record)
            print(ident,mode,record.get("seconds"),record.get("checks"),record.get("error"),flush=True)
            (a.out/"results.json").write_text(json.dumps({"model":a.model,"synthetic":True,"records":results},ensure_ascii=False,indent=2),encoding="utf-8")
    good=[r for r in results if "checks" in r]
    print("Completed responses:",len(good),"/",len(results),flush=True)
    if len(good)!=len(results): raise SystemExit(1)
if __name__=="__main__":main()
