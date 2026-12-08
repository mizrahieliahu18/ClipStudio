# Research record: REA and open inference candidates
Date: 2026-12-08

## REA
Upstream: https://github.com/morluto/rea
License: MIT for REA-authored code; dependencies and external tools retain their licenses.
Documentation: https://github.com/morluto/rea/blob/main/docs/ci-analysis.md
CLI: https://github.com/morluto/rea/blob/main/docs/getting-started/cli.md

REA analyzes accessible artifacts, not the weights or private backend of a hosted AI. It cannot recover ChatGPT/Claude/Gemini server code from a client. Study publicly documented behavior, open weights and authorized binaries. Never bypass authentication, license controls or service limits. Prefer reading open source directly over decompiling it.

The isolated CI experiment pins rea-agents 7.0.0 per upstream example, disables npm lifecycle scripts, uses no checkout or private credentials, and analyzes a synthetic two-module application. It captures the evidence and exit code. Successful execution would establish that the CLI works, not that a proprietary model has been reconstructed. No third-party code has yet been copied into the Dera AI core.

## Candidate shortlist (not a winner)
- Qwen3.5-4B official model: https://huggingface.co/Qwen/Qwen3.5-4B (Apache 2.0 model card). Candidate for multilingual reasoning and drafting; quantized weights should be evaluated separately and hashes pinned.
- LiteRT-LM conversion: https://huggingface.co/litert-community/Qwen3.5-4B (Apache 2.0 card; check artifact-specific notes). The card reports a Galaxy S26 GPU test on a 2.71 GB mixed INT4 model with LiteRT-LM 0.19.0, about 14.8 decoded tokens/s for a short benchmark. Third-party report, not Dera AI's measurement. Long-context RAM and sustained thermal performance remain unknown.
- llama.cpp Android: https://github.com/ggml-org/llama.cpp/blob/master/docs/android.md. Alternative local runtime, cross-compile with Android NDK; user need not install Termux. Check actual model architecture support at a pinned revision.
- whisper.cpp: https://github.com/ggml-org/whisper.cpp. Existing local ASR route; compare multilingual accuracy with curated audio and code-switching. Preserve raw output.
- All candidates: confirm licenses, notices, provenance, exact download hashes, memory requirements, and offline behavior before distribution.

## Experiments that determine adoption
1. Run the REA static smoke test and inspect evidence limits; no proprietary extraction.
2. Compare the existing local model and a stronger quantized model on identical multilingual source cases. Record exact revision, quantization, prompt, decoding parameters, context, peak memory and elapsed time.
3. Use independently annotated claims and adversarial unsupported references, negations, dates, and quotation cases. Exact quote matching is necessary but does not prove entailment. Human review and a separately validated semantic evaluator are required.
4. Only integrate a local runtime after it meets quality, memory and reliability gates. The research branch remains separate from main and experimental/ia-gratuita.
