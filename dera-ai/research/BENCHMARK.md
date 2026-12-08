# Dera AI model evaluation

This benchmark is independent of Android and provider accounts. Synthetic fixtures are not training data; never expose the expected answers to a candidate. Raw source remains immutable. Real recordings and human-approved references can be added locally with permission.

## Gates
Measure source-claim coverage, contradictions, unsupported assertions, source references, numbers/units, natural language, task suitability, and latency. A literal evidence anchor is not semantic proof. Automated scores are diagnostics, not publication certification.

Run the same tasks and decoding settings across candidate model versions. Save model identifier, exact revision, quantization, runtime, context, seed if supported, generation limits, elapsed time and failures. On a real device also measure peak RAM, battery and thermal throttling. No local model has passed the device gate yet.

## Fixtures
- Spanish lecture: date vs time, an analogy, a negated claim and an uncertain audio token.
- English interview: speaker attribution, disagreement, caveat.
- Mixed-language lecture: transliteration, uncertainty and explicit source references.
- Meeting: decisions vs proposals, responsible party and conditional deadline.
- Clip selection: complete idea boundaries and timestamp validity.

## Scoring
Each fixture records required source anchors and known forbidden mutations. Independently check literal quote spans and coverage IDs. A human reviewer must judge semantic equivalence, relevance and prose; report this score separately. Never score the model as faithful merely because it repeats a source quote next to a fabricated assertion. Report incomplete generations and unavailable providers as failures, not empty passing scores.

## Candidate comparison
Start with current Android model as baseline, then a stronger Qwen candidate and optional alternatives. Use only public/authorized weights with compatible license and recorded digest. No paid API credentials. Compare CPU vs accelerated runtimes where supported; no cloud upload of user content without authorization.
