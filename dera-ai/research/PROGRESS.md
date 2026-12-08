# Research handoff — 2026-12-08

## Completed before first scheduled run
- Independent Java core (routing, evidence, profile, checkpoint, engine). CI runs 48006498054 and 48006623865 passed.
- REA isolated synthetic smoke test: run 48007256427 passed. No proprietary extraction.
- Multilingual synthetic benchmark inputs and separate gold annotations in benchmark/inputs.json and benchmark/gold.json: Spanish lecture, English interview, mixed-language lecture, meeting, clip boundaries.
- Offline subprocess runner and structural evaluator in benchmark/evaluate.py (commit d824466c98b0df4dfb1fdc85f24c760056e0d67b).
- Evaluator regression tests in benchmark/test_evaluate.py (commit 2c30cb7b646824701c108dd1f61de550849f4b1d). These new Python tests have not yet been executed; previous Java CI success is not evidence they pass.
- No real model has yet been executed or compared. No Android integration or APK.

## Next priority
1. Run `cd dera-ai/benchmark && python3 -m unittest -v test_evaluate` in an available free execution environment. Correct any failures. Do not use billed CI.
2. Implement actual offline model adapter using a pinned, licensed local runtime and weights. Validate artifact digest and model/runtime compatibility, generate structured JSON, reject incomplete output, enforce timeout and cancellation. Prefer actual inference over more architecture files. The runner accepts any executable adapter via stdin/stdout; call `python3 evaluate.py --model EXACT_MODEL --runtime EXACT_RUNTIME --output report.json -- python3 local_adapter.py`.
3. Expand evaluation to semantic review, long-context chunking and independent coverage; current anchors are structural only, and the five synthetic fixtures are not enough to establish real-world quality.
4. Run an end-to-end real model test if resources allow. Record exact results, actual execution environment, latency, RAM, and limitations. No private documents, paid APIs, or paid compute. Do not present mocked adapter results as model accuracy.
5. Preserve main and experimental/ia-gratuita; continue only in research/dera-ai. No APK or release until quality and Android gates are met.

## Additional work before scheduled run
- Implemented benchmark/local_adapter.py at 14cdaddaf89cceb31a1288ef7dd4f2a40a60bb86. It uses the documented llama-cpp-python local chat completion API, GGUF magic and trusted SHA-256 checks, exact runtime version, bounded context/output, structured JSON and runtime finish_reason checks. No networking or paid provider. Runtime installation and GGUF are external prerequisites; model license/provenance must be verified separately. This desktop benchmark adapter is not an Android integration.
- Added benchmark/test_local_adapter.py at 695282316694a0173ca565de38dd277bd3fa83c7, six unit tests with synthetic data/mock backend only; not executed yet. The existing evaluate.py enforces process timeout; actual inference, cancellation behavior under native runtime, semantic quality and device performance remain unverified.
- Inspected available local execution environment: llama_cpp, transformers, onnxruntime and llama-cli absent; no GGUF or safetensors found in inspected cache/data locations; torch present. No paid infrastructure used. Next run should first execute both Python test suites using a free environment, then secure a licensed, hash-pinned real model and compatible runtime if possible. Do not mistake mocks for real inference.
- API reference: https://llama-cpp-python.readthedocs.io/en/latest/ (chat completion and JSON mode).

## Verified local test run and inference boundary hardening
- Reconstructed the six benchmark source/fixture files locally and verified their Git blob hashes against GitHub before testing. Executed `python -m unittest -v test_evaluate test_local_adapter`: 11/11 tests passed. No CI compute or network used.
- Updated local_adapter.py to reject duplicate JSON fields, unknown source IDs, invented or insufficient quotations, absent/duplicate/out-of-range clip boundaries and unexpected clip proposals for other tasks. Added three regression tests. Re-ran both suites: 14/14 passed (0.004 s; mocked and deterministic tests only). GitHub returned blob hashes matching the locally tested files: local_adapter.py f03e88ab47477a2618ad46b64e901f6462805aeb, test_local_adapter.py 6ce8dba6210ef9b10b360d092c411b8f51d0ba7b; commits 11e4f474a23b9962b5643170096f9880bc07ec86 and adbbe4fa07b9d43c436310332ab786fb11517d95.
- Actual inference still blocked here: no installed llama_cpp, transformers, onnxruntime or llama-cli, no model weights found in inspected cache, and DNS/network requests to Hugging Face, PyPI and GitHub from the local shell failed. No real model quality claims, paid compute, or Android test. The exact-match checks do not prove semantic entailment or detect all omissions. Next priority: a real authorized local inference environment, then long-context orchestration and independent semantic review. Do not repeat the 11-test prerequisite; it is complete, and the expanded 14 tests pass.
