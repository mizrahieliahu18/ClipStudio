# Dera AI — design contract

Independent research branch. No changes to the released Android app or main. No APK generated from this branch until a separate integration decision.

## Goal
General-purpose audiovisual understanding and content production, not a chatbot trained for a single speaker. The same engine must support a lecture, interview, meeting, podcast, tutorial or a custom workflow. Torah editing is one opt-in profile, never the default.

## Non-negotiable guarantees
- Preserve immutable original audio/transcript and stable time anchors. Derived corrections never overwrite evidence.
- Profiles specify vocabulary, voice, formatting, output expectations and optional examples. Examples cannot become factual sources.
- Model outputs are untrusted proposals. Validate schemas, evidence IDs, quotations and coverage independently; a model cannot certify its own accuracy.
- Local-first, offline-capable; optional external providers only when explicitly enabled. Never silently route to a paid provider or send material to an unapproved destination.
- Explicit states: queued, running, waiting for quota, paused, incomplete, needs review, completed. A checkpoint is tied to source/profile/task/model configuration hashes.
- Each stage is resumable and idempotent. Cancellation does not erase the last successful checkpoint.
- No single model is mandatory. Choose adapters using measured performance, capabilities, language, context, device memory, and privacy policy.
- No new user installation just to validate an isolated motor component.

## Layered design
1. Evidence store: immutable segments with stable IDs and timestamps; corrected variants are derived.
2. Profile: reusable task policies, vocabulary, language, approved style preferences.
3. Planner: create a task graph and coverage ledger from evidence, not fixed token slices alone.
4. Model adapters: local inference, speech, and approved cloud. Typed failures distinguish throttling from invalid credentials, unavailable service, malformed output.
5. Scheduler: preferred provider plus authorized fallbacks; cooldown per provider; earliest eligible retry; persistent checkpoint. No busy waiting.
6. Verifier: structural checks, quote anchoring, coverage, independent review, explicit unresolved findings.
7. Memory: scoped user-approved vocabulary, style rules and corrections, with provenance, revision and deletion. Not automatic model training. No cross-profile factual leakage.
8. Producers: transcript, document, booklet, summary, clip proposals and subtitles; output formats are outside the core.

## Research gates
A. Pure-core tests: quota routing, cancellation, persistence, evidence integrity, schema rejection, profile isolation and failure injection.
B. Text benchmark: diverse synthetic and authorized real examples, with human gold teaching/claim lists and independent review. Include source errors, false references, dates and numbers, code-switching and long recordings.
C. Inference benchmark: evaluate local candidates on actual devices (quality, peak RAM, latency, energy, context, thermal load), plus free cloud baselines. No model winner selected without results. Model weights and licenses must be checked individually.
D. Android integration: real lifecycle, process-death recovery, network loss, migration, accessibility, Word/folleto/both, subtitle and clip export. Do not touch existing project data.
E. Release gate: reproducible tests, signed APK and explicit quality limitations. Compiling does not count as proving AI quality.

## Current scope
Initial pure Java research module and deterministic tests only. No actual LLM or speech model is trained or bundled yet. Live inference, model selection, semantic accuracy, Android performance and integration remain unverified. No private conference files or secrets are stored in the repository.
