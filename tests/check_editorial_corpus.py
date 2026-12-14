"""Verify the contextual reference against the already bundled corpus, offline."""
import json
import pathlib
import re

assets = pathlib.Path("app/src/main/assets")
def normalize(s):
    return " " + re.sub(r"[^\u05d0-\u05ea]+", " ", re.sub(r"[\u0591-\u05c7]", "", s)).strip() + " "

pairs = json.loads((assets / "pares_hebreo.json").read_text(encoding="utf-8"))
assert len(pairs) == 1259 and all(p["he"].strip() and p["es"].strip() for p in pairs)
hebrew = [normalize(p["he"]) for p in pairs]
records = [l.split("\t") for l in (assets / "contexto_editorial.tsv").read_text(encoding="utf-8").splitlines() if l.strip() and not l.startswith("#")]
seen = set()
attested = 0
for variants, function, guidance, expected in records:
    assert function.strip() and guidance.strip()
    keys = variants.split("|")
    assert all(k.strip() for k in keys)
    assert not any(k in seen for k in keys), variants
    seen.update(keys)
    count = sum(any(" " + k + " " in h or " ו" + k + " " in h for k in keys) for h in hebrew)
    assert count == int(expected), (variants, count, expected)
    attested += count > 0
assert len(records) == 184 and attested == 119
print(f"Verified {len(pairs)} pairs, {len(records)} contextual records, {len(seen)} distinct expression spellings, {attested} records with source-side matches. Occurrence is not proof of translation alignment.")
