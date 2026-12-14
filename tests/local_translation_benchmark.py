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

# New synthetic passages; no reference translations are included in the prompt.
TRANSFER_CASES = [
 ("transfer_halakha", "התלמיד שאל אם מי שפטור מן החיוב רשאי להורות כן גם למי שחייב. רבו השיב: אין הפטור של אדם אחד מוכיח שהדבר מותר לאחר.", ["pregunta si el exento puede instruir lo mismo al obligado", "respuesta: exención de uno no prueba permiso para otro", "no inventar impuestos"]),
 ("transfer_aramaic", "לא שמיע ליה לתלמיד מה שאמר רבו. ואי תימא דשמיע ליה, מאי נפקא מינה אם שמע את תחילת הדברים או את סופם?", ["el discípulo no oyó lo que dijo su Rab", "objeción de que sí oyó", "diferencia práctica entre oír principio o final"]),
 ("transfer_idiom", "עלה בדעתו של התלמיד לחזור אל רבו. הוא הכיר טובה למי שעזר לו להבין את הדברים, ולא ביקש לעצמו כבוד.", ["se le ocurrió regresar al Rab", "gratitud a quien ayudó a comprender", "no buscó honor"]),
 ("transfer_source", "במשנה [אבות 3, 4] מדובר על ההולך בדרך יחידי. אין אנו עוסקים כאן בכל פרטי המשנה אלא בשאלה אחת בלבד: מה מלמדת אותנו הלשון שבחר התנא?", ["Mishná Abot 3, 4", "quien camina solo", "no todos los detalles", "una pregunta sobre la expresión elegida por el Taná"]),
 ("transfer_concession", "לכתחילה ביקש ללמוד עם חברו, אך חברו לא הגיע. אף על פי כן לא הפסיק את לימודו. אין פירוש הדבר שלא היה זקוק לחבר, אלא שלא רצה לבטל את זמנו.", ["originalmente quiso estudiar con compañero", "no llegó", "aun así siguió estudiando", "no niega necesidad del compañero", "no quería perder tiempo"]),
 ("transfer_dialogue", "בשעה שמונה שאל התלמיד את רבו: \"האם אוכל לחזור מחר?\" השיב לו הרב: \"כן, אבל לא לפני השעה עשר\". התלמיד הודה לו ויצא.", ["a las ocho preguntó si podía regresar mañana", "sí pero no antes de las diez", "agradeció y salió", "conservar diálogo"]),
 ("transfer_normative", "יש להבחין בין לכתחילה ובין בדיעבד. אם נאמר שבדיעבד יצא ידי חובתו, אין זה אומר שלכתחילה היה מותר לו לעשות כך.", ["distinguir situación inicial y posterior", "cumplimiento posterior", "no implica permiso inicial"]),
 ("transfer_scope", "לא כל מי ששמע את השיעור הבין את דברי הרב. חלק מן התלמידים ביקשו לשמוע שוב את ההסבר, ואילו שניים מהם לא שאלו דבר.", ["no todos comprendieron", "algunos pidieron repetir explicación", "dos no preguntaron nada"]),
 ("transfer_paragraphs", "אדם אחד למד בכל יום 20 דקות. חברו שאל אותו מדוע אינו לומד יותר. השיב לו שאין לו פנאי בשעות אחרות.\n\nכעבור שבוע פינה לעצמו זמן נוסף, אך לא ביטל את הזמן שקבע בתחילה. מכאן למד חברו שיש להבחין בין תוספת ובין שינוי.", ["20 minutos diarios", "pregunta por qué no estudia más", "sin tiempo en otras horas", "una semana después liberó más tiempo", "no canceló horario original", "distinguir adición de cambio", "dos párrafos"]),
 ("transfer_reserve", "רק לאחר ששמע את תשובת רבו נתיישבה דעתו. קודם לכן חשב שאולי טעה, אך לא היה בטוח בכך. גם לאחר השיחה לא אמר שהוא יודע את כל התשובות.", ["solo después de escuchar respuesta se tranquilizó", "antes pensaba quizá se equivocó, no seguro", "tampoco afirmó saber todas respuestas"]),
]

GUIDANCE = """Write natural, clear, warm Mexican/Latin American editorial Spanish, not literal Hebrew syntax. Connect related clauses within each paragraph without inventing links. Preserve every proposition, speaker, negation, condition, number, quote, source and paragraph. Do not add facts, citations, interpretations, embellishments or summaries. Avoid redundant connectors and inflated vocabulary. Use Hashem, Torá, Rab, Pasuk, Mishná, Halajá, Guemará, Jajamim and Abot as applicable. Render ordinary Hebrew/Aramaic words in Spanish. Use straight double quotes for speech and brackets for sources. Output only the translation."""
def prompt(he, mode):
    if mode == "baseline":
        return "Translate the following Hebrew text into Spanish. Output only the translation:\n"+he
    if mode in ("compact", "targeted"):
        rules = "Translate the Hebrew/Aramaic text into natural editorial Spanish. Preserve every idea, speaker, number, negation and paragraph. Output only the translation."
        if mode == "targeted":
            glossary = [
                ("פטור מן החיוב", "exento de la obligación, no de un impuesto"),
                ("חייב", "obligado, sin inventar qué debe pagar"),
                ("לא שמיע ליה", "no lo oyó"),
                ("דשמיע ליה", "que sí lo oyó"),
                ("נפקא מינה", "diferencia práctica"),
                ("האי גוונא", "este caso"),
                ("עלה בדעתו", "se le ocurrió"),
                ("נתיישבה דעתו", "recuperó la tranquilidad"),
                ("הכיר טובה", "expresó su gratitud"),
                ("הולך בדרך יחידי", "quien camina solo"),
                ("במשנה", "en la Mishná"),
                ("אבות", "Abot"),
                ("רבו", "su Rab"),
                ("הרב", "el Rab"),
                ("בשעה שמונה", "a las ocho"),
                ("השעה עשר", "las diez"),
            ]
            relevant = [(a,b) for a,b in glossary if a in he]
            if relevant:
                rules += "\nReference the following context-specific translations:\n"+"\n".join(a+" = "+b for a,b in relevant)
        return rules+"\n\n"+he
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
            "paragraph_count":len(re.split(r"\n\s*\n",text.strip()))==len(re.split(r"\n\s*\n",he.strip())),
            "no_instruction_echo":not bool(re.search(r"Hashem,\s*Torá,\s*Rab|Hashem,\s*Rab,\s*Pasuk|Output only the translation",text,re.I)),
            "no_invented_tax":not ("פטור מן החיוב" in he and re.search(r"\b(impuesto|tributo|pagarlo)\b",text,re.I))}
def main():
    ap=argparse.ArgumentParser()
    ap.add_argument("--port",type=int,default=8080)
    ap.add_argument("--model",required=True)
    ap.add_argument("--out",type=pathlib.Path,required=True)
    ap.add_argument("--modes",default="compact,targeted")
    ap.add_argument("--suite",choices=("original","transfer"),default="original")
    a=ap.parse_args()
    modes=a.modes.split(",")
    assert all(m in ("baseline","editorial","compact","targeted") for m in modes)
    a.out.mkdir(parents=True,exist_ok=True)
    results=[]
    for ident,he,criteria in (TRANSFER_CASES if a.suite=="transfer" else CASES):
        for mode in modes:
            record={"id":ident,"mode":mode,"he":he,"review_criteria":criteria}
            try:
                out,finish,usage,elapsed=request(a.port,prompt(he,mode))
                record.update(output=out,finish_reason=finish,usage=usage,seconds=round(elapsed,3),checks=checks(out,finish,he))
            except Exception as e:
                record["error"]=str(e)
            results.append(record)
            print(ident,mode,record.get("seconds"),record.get("checks"),record.get("error"),flush=True)
            (a.out/"results.json").write_text(json.dumps({"model":a.model,"synthetic":True,"suite":a.suite,"records":results},ensure_ascii=False,indent=2),encoding="utf-8")
    good=[r for r in results if "checks" in r]
    print("Completed responses:",len(good),"/",len(results),flush=True)
    if len(good)!=len(results): raise SystemExit(1)
if __name__=="__main__":main()
