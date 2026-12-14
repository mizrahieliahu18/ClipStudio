#!/usr/bin/env python3
"""Reproduce the Android lab's alignment failure; compare input strategies.
Only the existing synthetic lab passage. Anchors flag review, not prove fidelity.
"""
import argparse, json, pathlib, re, time, urllib.request, unicodedata
SRC = [
  "אדם אחד קבע לעצמו זמן ללמוד בכל ערב. בתחילה חשב שעליו למצוא שעה פנויה בלבד, אולם לאחר כמה ימים הבין שעליו לשמור גם על ההחלטה שקיבל.",
  "פעם באו אליו אורחים בשעה שקבע ללימוד. למחרת שאל את רבו אם עליו לוותר על כל מה שקיבל על עצמו בגלל אותו שינוי.",
  "השיב לו הרב: \"אין הכוונה שעליך להתעלם מן האורחים. עליך לברר אם אפשר לקיים את ההחלטה בשעה אחרת\". התלמיד ביקש ממנו להסביר את הדברים.",
  "כאן יש להבחין בין שינוי הזמן ובין ביטול ההחלטה. אין ללמוד מכאן שכל התחייבות שאדם קיבל על עצמו מותר לו לשנות לפי רצונו.",
  "לאחר ששמע התלמיד את תשובת רבו נתיישבה דעתו. הוא הכיר טובה לרב על שהסביר לו את ההבדל, ולא טען שמעתה לא יהיו לו עוד קשיים.",
  "כעבור שבוע סיפר התלמיד שהקדיש 20 דקות ללימוד גם ביום שבו לא הגיע לבית רבו. בכך לא ביטל את החלטתו, אלא מצא דרך לקיים אותה."
]

RULES = "Translate the Hebrew into natural editorial Spanish. Preserve every idea, actor, negation, number, dialogue and paragraph. Use Rab for the rabbinic teacher. Output only the translation."
# Specific to this frozen synthetic test, never inject these checks into the model prompt.
ANCHORS=[
 [r"cada (noche|tarde)",r"(d[ií]as|jornadas)",r"(decisi[oó]n|prop[oó]sito|compromiso)"],
 [r"(visitas?|visitantes|invitados|hu[eé]spedes)",r"(al d[ií]a siguiente|a la ma[ñn]ana siguiente|al otro d[ií]a)"],
 [r"(ignorar|desatender|pasar por alto|hacer caso omiso)",r"(otra hora|otro momento|horario diferente|distinta hora)"],
 [r"(distinguir|diferencia|diferenciar)",r"(anular|cancelar|revocar|invalidar|abandonar)",r"(voluntad|antojo|deseo|quiera)"],
 [r"(tranquil|seren|calm|sosieg)",r"(agradeci|gratitud|dio las gracias)",r"(dificultad|obst[aá]cul|problema)"],
 [r"(semana)",r"\b(20|veinte)\b",r"(minutos)"],
]
def matches(i, text):
    return [bool(re.search(pattern,text,re.I)) for pattern in ANCHORS[i]]
def norm(s):
    return set(re.findall(r"\w+",unicodedata.normalize("NFC",s.lower())))
def similarity(a,b):
    a,b=norm(a),norm(b)
    return len(a&b)/max(1,min(len(a),len(b)))
def request(port,p,max_tokens):
    body=json.dumps({"messages":[{"role":"user","content":p}],"temperature":0.7,"top_p":0.6,"top_k":20,"repeat_penalty":1.05,"seed":7,"max_tokens":max_tokens,"stream":False}).encode()
    req=urllib.request.Request(f"http://127.0.0.1:{port}/v1/chat/completions",data=body,headers={"Content-Type":"application/json"})
    start=time.monotonic()
    with urllib.request.urlopen(req,timeout=480) as response:
        j=json.load(response)
    c=j["choices"][0]
    return c["message"]["content"].strip(),c.get("finish_reason"),round(time.monotonic()-start,3),j.get("usage",{})
def legacy(i, outputs):
    p="Translate only the TARGET Hebrew paragraph into natural editorial Spanish. Preserve all meaning, speakers, negation, numbers, quotes and the logical links. Do not translate context or instructions. Use Rab, Torá, alumno consistently. Output only the target paragraph. No headings. Never add ideas."
    if i>0:p+="\nPrevious Hebrew context:\n"+SRC[i-1]+"\nPrevious Spanish translation, maintain voice:\n"+outputs[-1]
    if i+1<len(SRC):p+="\nFollowing Hebrew context, not to translate:\n"+SRC[i+1]
    return p+"\nTARGET:\n"+SRC[i]
def prompt(i,mode,outputs):
    if mode=="legacy":return legacy(i,outputs)
    if mode=="spanish_context" and i:
        return RULES+"\nPrevious translation for style only; never repeat it:\n"+outputs[-1]+"\n\nTranslate ONLY this Hebrew paragraph:\n"+SRC[i]
    return RULES+"\n\n"+SRC[i]
def inspect(blocks,finishes):
    rows=[]
    for i,s in enumerate(blocks):
        row={"index":i+1,"no_hebrew":not bool(re.search(r"[\u0590-\u05ff]",s)),"no_instruction_echo":not bool(re.search(r"TARGET:|Previous Hebrew|Following Hebrew|Translate ONLY",s,re.I)),"no_rabino":not bool(re.search(r"\brabinos?\b",s,re.I))}
        if i<len(SRC):
            row["expected_anchors"]=matches(i,s)
            row["other_paragraph_full_anchors"]=[j+1 for j in range(len(SRC)) if j!=i and all(matches(j,s))]
        row["overlap_with_previous"]=[round(similarity(s,prev),2) for prev in blocks[:i]]
        rows.append(row)
    return {"count":len(blocks),"expected_count":len(SRC),"all_stopped":all(f=="stop" for f in finishes),"rows":rows}
def main():
    ap=argparse.ArgumentParser();ap.add_argument("--port",type=int,default=8080);ap.add_argument("--model",required=True);ap.add_argument("--out",type=pathlib.Path,required=True);a=ap.parse_args()
    a.out.mkdir(parents=True,exist_ok=True);records=[]
    for mode in ("legacy","isolated","spanish_context","whole"):
        rec={"mode":mode,"source":SRC}
        try:
            outputs=[];finishes=[];seconds=[];usage=[]
            if mode=="whole":
                out,finish,elapsed,u=request(a.port,RULES+"\n\n"+"\n\n".join(SRC),1200)
                outputs=[p.strip() for p in re.split(r"\n\s*\n",out) if p.strip()]
                finishes=[finish];seconds=[elapsed];usage=[u]
                rec["raw_output"]=out
            else:
                for i in range(len(SRC)):
                    out,finish,elapsed,u=request(a.port,prompt(i,mode,outputs),768)
                    outputs.append(out);finishes.append(finish);seconds.append(elapsed);usage.append(u)
            rec.update(outputs=outputs,finishes=finishes,seconds=seconds,usage=usage,audit=inspect(outputs,finishes))
        except Exception as e:
            rec["error"]=str(e)
        records.append(rec)
        (a.out/"results.json").write_text(json.dumps({"model":a.model,"synthetic":True,"records":records},ensure_ascii=False,indent=2),encoding="utf-8")
        print(mode,rec.get("seconds"),rec.get("audit"),rec.get("error"),flush=True)
    if any("error" in r for r in records):raise SystemExit(1)
if __name__=="__main__":main()
