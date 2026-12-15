#!/usr/bin/env python3
"""Synthetic regression: vocalized Hebrew, citation digits and religious vocabulary.
No private manuscripts, no automatic semantic approval, no application change.
"""
import argparse,json,pathlib,re,unicodedata
from local_lab_alignment import RULES,request
VALUES=dict(zip("אבגדהוזחטיכלמנסעפצקרשת",[1,2,3,4,5,6,7,8,9,10,20,30,40,50,60,70,80,90,100,200,300,400]))
# Strip combining marks ONLY; preserve Hebrew punctuation and source copy.
def strip_marks(s):
    return "".join(c for c in unicodedata.normalize("NFD",s) if not ("\u0591"<=c<="\u05c7" and unicodedata.category(c).startswith("M")))
def canonical(n):
    if n<1 or n>176:return ""
    out=""
    for val,letter in [(100,"ק"),(90,"צ"),(80,"פ"),(70,"ע"),(60,"ס"),(50,"נ"),(40,"מ"),(30,"ל"),(20,"כ"),(10,"י")]:
        if n in (15,16):return out+("טו" if n==15 else "טז")
        while n>=val:out+=letter;n-=val
    return out+"אבגדהוזחט"[n-1:n] if n else out
def value(s):
    t=re.sub(r"['\"׳״]","",s)
    n=sum(VALUES.get(c,0) for c in t)
    return n if canonical(n)==t else None
PAIR=re.compile(r"\(([א-ת׳״'\"]{1,5})\s*,\s*([א-ת׳״'\"]{1,5})\)")
def candidate_refs(s):
    result=[]
    for m in PAIR.finditer(s):
        a,b=value(m[1]),value(m[2])
        if a and b and a<=150:result.append((m.start(),m.end(),a,b))
    return result
def normalize_fixture_refs(s):
    # Only explicitly labeled synthetic citation fixtures. Bare pairs elsewhere can be ambiguous.
    for start,end,a,b in reversed(candidate_refs(s)):
        s=s[:start]+f"({a}, {b})"+s[end:]
    return s
CASES=[
 {"id":"instrument","source":"הַתַּלְמִיד רָאָה בְּעֶזְרַת הַמַּרְאָה אֶת הַסֵּפֶר שֶׁהָיָה מֵאֲחוֹרָיו. הוּא לֹא רָאָה אֶת הַסֵּפֶר בְּמִישְׁרִין.","review":"El alumno vio el libro detrás de él con ayuda del espejo; no lo vio directamente. No convertir el instrumento en objeto visto.","anchors":[r"espejo",r"libro",r"no",r"direct"]},
 {"id":"spiritual","source":"הָאָדָם לֹא נִדְרַשׁ לְוַתֵּר עַל כָּל צָרְכֵי הַגּוּף. עָלָיו לְהַבְחִין בֵּין צֹרֶךְ אֲמִתִּי וּבֵין רְדִיפַת תַּאֲווֹת וְגַשְׁמִיּוּת.","review":"No se le exige renunciar a todas las necesidades corporales; debe distinguir necesidad real y búsqueda de deseos/materialismo.","anchors":[r"necesidad",r"deseo|apetito|pasi[oó]n",r"material|corporal",r"no"],"forbidden":[r"humedad",r"calor"]},
 {"id":"person_vs_nation","source":"גּוֹי אֶחָד שָׁאַל אֶת חֲבֵרוֹ שְׁאֵלָה. לְאַחַר מִכֵּן שָׁאֲלוּ שְׁנֵי אֲנָשִׁים אֶת אוֹתָהּ שְׁאֵלָה.","review":"Un gentil individual preguntó a su compañero; luego dos personas preguntaron lo mismo. No pueblo como actor.","anchors":[r"gentil|no jud[ií]o|no hebreo",r"dos",r"pregunt"],"forbidden":[r"un pueblo",r"una naci[oó]n"]},
 {"id":"presence","source":"הָרַב הִסְבִּיר שֶׁאֵין מְדֻבָּר בְּאוֹר גַּשְׁמִי, אֶלָּא בְּזִיו הַשְּׁכִינָה. הַתַּלְמִיד הִקְשִׁיב לַהֶסְבֵּר.","review":"El Rab explicó que no se trata de luz material sino del resplandor de la Presencia Divina; alumno escuchó.","anchors":[r"luz",r"resplandor|brillo|fulgor",r"presencia divina|shejin[aá]|shechin[aá]",r"no"]},
 {"id":"citation_a","source":"הַתַּלְמִיד הִצְבִּיעַ עַל מְקוֹר אֶחָד (יב, ד), וְאַחַר כָּךְ עַל מְקוֹר נוֹסָף (כד, ז). לֹא טָעַן שֶׁשְּׁנֵי הַמְּקוֹרוֹת זֵהִים.","review":"Señaló dos referencias distintas, 12,4 y 24,7; no afirmó identidad. Referencias didácticas, no atribución a libros reales.","refs":[12,4,24,7],"anchors":[r"no",r"fuente|referencia|texto"]},
 {"id":"citation_b","source":"הַמּוֹרֶה בִּקֵּשׁ לִקְרֹא אֶת הַפָּסוּק (טו, טז) וְלָחוּזֹר עַל שָׁלוֹשׁ מִלִּים בִּלְבַד.","review":"El maestro pidió leer el Pasuk 15,16 y repetir solo tres palabras.","refs":[15,16],"anchors":[r"pasuk|vers[ií]culo",r"tres|3",r"palabras"]}
]
def selftest():
    assert strip_marks("בֵּית־מִדְרָשׁ")=="בית־מדרש"
    assert strip_marks("א׃")=="א׃"
    assert value("ט״ו")==15 and value("טז")==16 and value("כג")==23 and value("י")==10
    assert value("יה") is None and value("כן") is None
    assert normalize_fixture_refs("מקור (כג, י)")=="מקור (23, 10)"
    assert candidate_refs("הוא אמר (לא, כן)")==[]
    assert normalize_fixture_refs("א (יב, ד) ב (כד, ז)")=="א (12, 4) ב (24, 7)"
    print("Synthetic citation and vocalization checks passed",flush=True)
def main():
    ap=argparse.ArgumentParser();ap.add_argument("--port",type=int,default=8080);ap.add_argument("--model");ap.add_argument("--out",type=pathlib.Path);ap.add_argument("--self-test",action="store_true");a=ap.parse_args();selftest()
    if a.self_test:return
    a.out.mkdir(parents=True,exist_ok=True);rows=[]
    for case in CASES:
        modes=("raw","unvocalized","numeric_citations") if "refs" in case else ("raw","unvocalized")
        for mode in modes:
            src=case["source"] if mode=="raw" else strip_marks(case["source"])
            if mode=="numeric_citations":src=normalize_fixture_refs(src)
            row={"case":case["id"],"mode":mode,"original":case["source"],"model_input":src,"human_review":case["review"]}
            try:
                out,finish,sec,usage=request(a.port,RULES+"\n\n"+src,768)
                nums=[int(x) for x in re.findall(r"\b\d+\b",out)]
                row.update(output=out,finish=finish,seconds=sec,usage=usage,anchors=[bool(re.search(x,out,re.I)) for x in case["anchors"]],forbidden_hits=[x for x in case.get("forbidden",[]) if re.search(x,out,re.I)],numbers=nums,expected_refs=case.get("refs"),citation_digit_sequence_present=(all(nums.count(n)>=case["refs"].count(n) for n in set(case["refs"])) if "refs" in case else None))
            except Exception as e:row["error"]=str(e)
            rows.append(row)
            (a.out/"vocalized-results.json").write_text(json.dumps({"model":a.model,"synthetic":True,"records":rows},ensure_ascii=False,indent=2),encoding="utf-8")
            print(case["id"],mode,row.get("seconds"),row.get("anchors"),row.get("forbidden_hits"),row.get("citation_digit_sequence_present"),row.get("error"),flush=True)
    if any("error" in x for x in rows):raise SystemExit(1)
if __name__=="__main__":main()
