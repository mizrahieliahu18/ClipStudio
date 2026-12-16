#!/usr/bin/env python3
"""Loopback-only comparison, no external inference. Fixed synthetic held-out groups."""
import argparse, hashlib, json, pathlib, re, time, urllib.request, unicodedata, os
CASES = [
("polysemy", [
 "בְּשִׂמְחַת בְּנוֹ שֶׁל הַשָּׁכֵן פָּגַשְׁתִּי אֶת חֲבֵרִי. הוּא קָרָא סֵפֶר וְאַחַר כָּךְ קָרָא לִבְנוֹ.",
 "אָבִיו קוֹרֵא לַמְּכוֹנִית שֶׁלּוֹ עֲגָלָה, כִּי הוּא לֹא רוֹצֶה לִהְיוֹת מְשֻׁעְבָּד לָרֶכֶב.",
 ], ["En la celebración del hijo del vecino se encontró con su compañero; este leyó un libro y luego llamó a su hijo.",
     "Su padre llama carreta a su carro porque no quiere estar esclavizado al vehículo."]),
("spiritual", [
 "דָּוִד בִּקֵּשׁ לְקַדֵּשׁ אֶת זְמַנּוֹ לַעֲבוֹדַת הַשֵּׁם, אֲבָל אָחִיו חַי כְּחִלּוֹנִי. אֵין זֶה אוֹמֵר שֶׁאָחִיו אֵינוֹ מְכַבֵּד אֶת אָבִיו.",
 "הַרַב הִסְבִּיר שֶׁאֵין לְאָדָם לְצַפּוֹת לְגַן עֵדֶן בִּזְכוּת קַדִּישׁ בִּלְבַד. הוּא דִּבֵּר עַל קִיּוּם מִצְווֹת וְלֹא הוֹסִיף דָּבָר עַל הַשְׁכָּבָה.",
 ], ["David quiso consagrar su tiempo al servicio de Hashem; su hermano vive como una persona secular; no significa que no respete a su padre.",
 "El Rab explicó que no debe esperar Gan Edén solo por el mérito del Kadish; habló del cumplimiento de Mitzvot y no añadió nada sobre Hashkabá."]),
("actors",[
 "רְאוּבֵן לֹא שָׁמַע אֶת דִּבְרֵי שִׁמְעוֹן, אֲבָל שִׁמְעוֹן שָׁמַע אֶת דִּבְרֵי רְאוּבֵן. לְאַחַר מִכֵּן בִּקֵּשׁ רְאוּבֵן מִשִּׁמְעוֹן לַחֲזוֹר עַל דְּבָרָיו.",
 "הָרַב שָׁאַל: \"הַאִם עָנִיתָ עַל 8 שְׁאֵלוֹת?\" הַתַּלְמִיד עָנָה: \"לֹא, עָנִיתִי עַל 3 בִּלְבַד\".",
 ], ["Reubén no oyó a Shimón; Shimón sí oyó a Reubén; Reubén pidió a Shimón repetir sus palabras.",
 "El Rab preguntó si respondió 8 preguntas; el alumno respondió que solo 3."]),
("idiom",[
 "הָאִישׁ הָיָה נָתוּן רֹאשׁוֹ וְרֻבּוֹ בְּתוֹךְ הַעֲבוֹדָה. רַק כַּאֲשֶׁר קִבֵּל אֶת מִכְתַּב חֲבֵרוֹ, עָלָה בְדַעְתּוֹ לָשׁוּב לְבֵיתוֹ.",
 "לְאַחַר שֶׁהִקְשִׁיב לְחֲבֵרוֹ נִתְיַשְּׁבָה דַּעְתּוֹ. לֹא כָּל מִי שֶׁשָּׁמַע אֶת הַשִּׂיחָה הֵבִין אֶת כַּוָּנָתוֹ.",
 ], ["Estaba sumergido de lleno en el trabajo; solo al recibir carta de su compañero se le ocurrió regresar a su casa.",
 "Al escuchar al compañero se tranquilizó; no todos los que oyeron la conversación entendieron su intención."]),
("halakha",[
 "מַאי טַעְמָא? מִשּׁוּם דְּלָא שָׁמִיעַ לֵיהּ לַתַּלְמִיד. וְאִי תֵימָא דְּשָׁמִיעַ לֵיהּ, מַאי נַפְקָא מִינָה?",
 "בַּמִּשְׁנָה [אבות 3, 4] מוּבָא מִקְרֶה מְסֻיָּם. אֵין לִלְמֹד מִמֶּנּוּ שֶׁמִּי שֶׁפָּטוּר מִן הַחִיּוּב רַשַּׁאי לַעֲשׂוֹת כָּךְ לְכַתְּחִלָּה.",
 ], ["¿Cuál es el motivo? porque el alumno no lo oyó; si objetas que sí lo oyó, ¿qué diferencia práctica hay?",
 "Mishná [Abot 3, 4] presenta caso específico; no deducir que quien está exento de obligación puede actuar así inicialmente."]),
]
BASE="Translate the Hebrew into natural editorial Spanish. Preserve every idea, actor, negation, number, dialogue and paragraph. Use Rab for the rabbinic teacher. Output only the translation."
GUIDE="""Traduce al español de México el texto hebreo o arameo que sigue. Conserva todas las ideas y cada párrafo. Antes de elegir una acepción, considera el contexto, sujeto, acción, negación, interlocutor, modismos y relación entre frases. No inventes ni omitas hechos ni explicaciones. Conserva las citas y su numeración, los diálogos con comillas rectas y los contrastes. Español natural, cálido y editorial, sin rayas ni punto y coma. Grafías: Hashem, Gan Edén, Mitzvot, Rab, Pasuk, Mishná, Guemará, Itzjak, Yaakob, Torá, Kadish, Hashkabá, Bet Midrash, Abot. Usa carro para el vehículo. Traduce el texto, no estas instrucciones. Devuelve solo la traducción con los mismos párrafos."""
def strip(s):
    return "".join(c for c in unicodedata.normalize("NFD",s) if not unicodedata.combining(c))
def get_json(url, data=None, timeout=180):
    opener=urllib.request.build_opener(urllib.request.ProxyHandler({}))
    req=urllib.request.Request(url,data=None if data is None else json.dumps(data).encode(),headers={"Content-Type":"application/json"})
    with opener.open(req,timeout=timeout) as r: return json.load(r)
def main():
    p=argparse.ArgumentParser()
    p.add_argument("--model",required=True)
    p.add_argument("--port",type=int,default=8080)
    p.add_argument("--mode",choices=["baseline","editorial","translategemma","pivot"],required=True)
    p.add_argument("--output",type=pathlib.Path,required=True)
    p.add_argument("--limit",type=int,default=len(CASES))
    p.add_argument("--private-file",type=pathlib.Path)
    a=p.parse_args()
    records=[]
    cases=CASES[:a.limit]
    if a.private_file:cases=[("private_sample", json.loads(a.private_file.read_text()), [])]
    for ident, paragraphs, criteria in cases:
        source="\n\n".join(map(strip,paragraphs))
        prompt=(BASE if a.mode=="baseline" else GUIDE)+"\n\n"+source
        body={"messages":[{"role":"user","content":prompt}],"max_tokens":850,
           "temperature":0.15 if a.mode=="editorial" else 0.7,"top_p":0.8 if a.mode=="editorial" else 0.6,
           "top_k":20,"seed":7,"stream":False,"chat_template_kwargs":{"enable_thinking":False}}
        start=time.monotonic()
        if a.mode=="translategemma":
            prompt=("You are a professional Hebrew (he) to Spanish (es) translator. "
                    "Your goal is to accurately convey the meaning and nuances of the original Hebrew text while adhering to Spanish grammar, vocabulary, and cultural sensitivities. "
                    "Produce only the Spanish translation, without any additional explanations or commentary. "
                    "Please translate the following Hebrew text into Spanish:\n\n"+source)
            native="<start_of_turn>user\n"+prompt+"<end_of_turn>\n<start_of_turn>model\n"
            raw=get_json(f"http://127.0.0.1:{a.port}/completion",{"prompt":native,"n_predict":850,
                "temperature":0.0,"seed":7,"stop":["<end_of_turn>"],"cache_prompt":False})
            j={"choices":[{"message":{"content":raw.get("content","")},"finish_reason":"length" if raw.get("stopped_limit") else "stop" if raw.get("stop_type") in ("eos","word") or raw.get("stopped_eos") or raw.get("stopped_word") else "unknown"}],"timings":raw.get("timings")}
        elif a.mode=="pivot":
            body["messages"]=[{"role":"user","content":"Translate the following Hebrew or Aramaic into accurate natural English. Preserve every meaning, paragraph, person, number, negation, quote and source. Output only translation.\n\n"+source}]
            first=get_json(f"http://127.0.0.1:{a.port}/v1/chat/completions",body)["choices"][0]
            pivot=first["message"]["content"]
            if first.get("finish_reason")!="stop" or not pivot.strip():
                raise RuntimeError("Pivot incompleto")
            body["messages"]=[{"role":"user","content":"Translate the following English into natural Mexican editorial Spanish. Preserve every idea, paragraph, quote, actor, negation and number. Use Hashem, Torá, Rab, Pasuk, Gan Edén, Mitzvot, Kadish, Hashkabá and Mishná as appropriate. Do not add explanations. Output only translation.\n\n"+pivot}]
            j=get_json(f"http://127.0.0.1:{a.port}/v1/chat/completions",body)
        else:
            j=get_json(f"http://127.0.0.1:{a.port}/v1/chat/completions",body)
        c=j["choices"][0]; s=c["message"].get("content") or ""
        rec={"id":ident,"source":paragraphs,"expected_claims":criteria,"output":s,"seconds":round(time.monotonic()-start,2),
             "finish":c.get("finish_reason"),"usage":j.get("usage"),"timings":j.get("timings"),
             "surface":{"paragraphs":len(re.split(r"\n\s*\n",s.strip()))==len(paragraphs),
             "no_hebrew":not bool(re.search(r"[\u0590-\u05ff]",s)),
             "digits":re.findall(r"\d+",source)==re.findall(r"\d+",s)}}
        if a.mode=="pivot": rec["pivot_english"]=pivot
        records.append(rec)
        a.output.write_text(json.dumps({"model":a.model,"mode":a.mode,"records":records},ensure_ascii=False,indent=2))
        print(ident,rec["seconds"],rec["finish"],rec["surface"],s,flush=True)
if __name__=="__main__":main()
