#!/usr/bin/env python3
"""Offline benchmark harness. No network, credentials, or gold answers sent to adapter.
Adapter command reads one JSON request from stdin, returns JSON to stdout:
{"text":"...", "evidence":[{"segment_id":"s1","quote":"literal substring"}],
 "clips":[{"start_ms":5000,"end_ms":30000}], "complete":true}
Structural checks do not establish semantic accuracy.
"""
import argparse
import json
import pathlib
import subprocess
import time
import unicodedata

ROOT = pathlib.Path(__file__).resolve().parent

def read_data():
    return (json.loads((ROOT / "inputs.json").read_text(encoding="utf-8")),
            json.loads((ROOT / "gold.json").read_text(encoding="utf-8")))

def normalize(s):
    return " ".join(unicodedata.normalize("NFC", s).casefold().split())

def evaluate(fixture, expected, result):
    issues = []
    if not isinstance(result, dict):
        return {"structural_pass": False, "issues": ["output must be an object"], "semantic_review": "pending"}
    text = result.get("text")
    if not isinstance(text, str) or not text.strip():
        issues.append("empty or invalid text")
        text = ""
    if result.get("complete") is not True:
        issues.append("generation not confirmed complete")
    index = {s["id"]: s for s in fixture["segments"]}
    anchored = set()
    evidence = result.get("evidence")
    if not isinstance(evidence, list):
        evidence = []
        issues.append("invalid evidence list")
    for e in evidence:
        if not isinstance(e, dict):
            issues.append("invalid evidence item")
            continue
        sid, quote = e.get("segment_id"), e.get("quote")
        if not isinstance(sid, str) or sid not in index or not isinstance(quote, str) or not quote.strip():
            issues.append("invalid evidence reference")
            continue
        source = index[sid]["text"]
        if quote not in source or (len(quote.strip()) < 12 and quote != source):
            issues.append("unanchored quotation: " + sid)
        else:
            anchored.add(sid)
    missing = sorted(set(expected["required"]) - anchored)
    if missing:
        issues.append("missing anchors: " + ", ".join(missing))
    for phrase in expected.get("forbidden", []):
        if normalize(phrase) in normalize(text):
            issues.append("known suspicious mutation: " + phrase)
    if "clip" in expected:
        clips = result.get("clips")
        if not isinstance(clips, list) or len(clips) != 1:
            issues.append("expected one complete clip")
        else:
            clip = clips[0]
            if not isinstance(clip, dict) or any(type(clip.get(k)) is not int for k in ("start_ms", "end_ms")):
                issues.append("invalid clip timestamps")
            elif (clip["start_ms"], clip["end_ms"]) != (expected["clip"]["start_ms"], expected["clip"]["end_ms"]):
                issues.append("clip differs from annotated complete idea boundaries")
    return {"structural_pass": not issues, "issues": issues,
            "anchor_coverage": len(set(expected["required"]) & anchored) / len(expected["required"]),
            "semantic_review": "pending", "manual_checks": expected["review"]}

def request_for(fixture):
    # Allowlist fields. Do not send fixture ID, expected answers or scoring rules.
    return {k: fixture[k] for k in ("language", "task", "instruction", "segments")}

def run(command, fixture, timeout):
    start = time.monotonic()
    try:
        p = subprocess.run(command, input=json.dumps(request_for(fixture), ensure_ascii=False),
                           capture_output=True, encoding="utf-8", timeout=timeout, check=False)
        if p.returncode:
            raise ValueError("adapter exit code " + str(p.returncode))
        result = json.loads(p.stdout)
        return result, round(time.monotonic() - start, 3), None
    except (OSError, subprocess.TimeoutExpired, ValueError, UnicodeError) as e:
        return None, round(time.monotonic() - start, 3), type(e).__name__ + ": " + str(e)[:300]

def main():
    p = argparse.ArgumentParser()
    p.add_argument("--model", required=True, help="Exact model/revision/quantization")
    p.add_argument("--runtime", required=True, help="Exact runtime version and configuration")
    p.add_argument("--timeout", type=int, default=300)
    p.add_argument("--output", required=True, type=pathlib.Path)
    p.add_argument("command", nargs=argparse.REMAINDER)
    a = p.parse_args()
    command = a.command[1:] if a.command and a.command[0] == "--" else a.command
    if not command or a.timeout <= 0:
        p.error("adapter command and positive timeout required")
    fixtures, gold = read_data()
    report = {"model": a.model, "runtime": a.runtime, "semantic_quality_verified": False, "cases": []}
    for fixture in fixtures:
        result, seconds, error = run(command, fixture, a.timeout)
        score = evaluate(fixture, gold[fixture["id"]], result)
        if error:
            score["issues"].append(error)
            score["structural_pass"] = False
        report["cases"].append({"id": fixture["id"], "seconds": seconds, "output": result, **score})
    report["structural_passes"] = sum(c["structural_pass"] for c in report["cases"])
    report["total"] = len(fixtures)
    a.output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"Structural checks: {report['structural_passes']}/{report['total']}; semantic review pending")
    return 0 if report["structural_passes"] == report["total"] else 1

if __name__ == "__main__":
    raise SystemExit(main())
