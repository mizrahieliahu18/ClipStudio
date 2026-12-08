# DERA Speech experiment 002 — character sequence recognition

Measured locally with PyTorch 2.10.0 CPU, seed 42. Source git blob 6db3637ad74a265bc85cc71104d0fb499f07c681 matches the executed file exactly; commit e5190df174343f94f3b9ae50d3f35f74d6177ac1. No pretrained model, APIs, or paid compute. 115,299 parameters, convolutional encoder, CTC objective, greedy character decoding (not a fixed word classifier). 480 synthetic training phrases of 2–3 words, 48 validation, 48 new phrases using known words, 48 phrases including held-out words. No identical phrase across splits; eSpeak variants held out but same synthesis engine, Spanish pronunciations only. No real human audio or native Hebrew.

Commands:
    OPENBLAS_NUM_THREADS=1 OMP_NUM_THREADS=2 python train.py --epochs 8
    OPENBLAS_NUM_THREADS=1 OMP_NUM_THREADS=2 python train.py --resume --epochs 24

| Metric | Epoch 8 | Epoch 32 |
|---|---:|---:|
| Validation character error rate | 12.443% | 6.980% |
| Validation word error rate | 45.6% | 34.4% |
| Known vocabulary/new phrases CER | 73/648 = 11.265% | 29/648 = 4.475% |
| Known vocabulary/new phrases WER | 49/121 = 40.496% | 28/121 = 23.140% |
| Known vocabulary exact phrases | 20/48 | 29/48 |
| Unseen vocabulary CER | 320/744 = 43.011% | 299/744 = 40.188% |
| Unseen vocabulary WER | 134/119 = 112.605% | 120/119 = 100.840% |
| Unseen vocabulary exact phrases | 0/48 | 0/48 |

WER can exceed 100% due to insertions. These repeatedly inspected test subsets are now exploratory benchmarks, not untouched release tests. New held-out human recordings required. Examples at epoch 32: "mi amigo" -> "mi amigo"; "noche casa libro" -> "noche casa libro"; "toda torá cabaña" -> "toda toráá cabaña"; "casa computadora" -> "casa taolm adoa". The model learned acoustic sequences but has severe open-vocabulary errors and memorization. Reject production use.

Local files: /mnt/data/dera_research/speech/sequence/sequence.pt (1,407,479 bytes, SHA256 fbc675c94fd5619d50abcb76be067c037a48407e7465df15131a813c12ac87ff), result.json (SHA256 9898cffa92eeb1d82ee833c269528ba528e9230cf985a6bbb546798bbea9abe3). Checkpoint includes optimizer and RNG; not committed as binary. Resume tested. Cache/checkpoint configuration validation is not yet robust; do not reuse these with changed dataset without implementing versioned fingerprints.

Next: broaden corpus phoneme and grapheme coverage (including native Hebrew), record explicit provenance, use licensed human audio+verbatim transcript pairs, keep speaker-disjoint test sets and fresh unknown-word tests; integrate optional pronunciation lexicon as soft candidates rather than forced replacements. Test lexicon with homophones, distractors, and open vocabulary. No Android integration or release yet. User need not do anything at current stage; when human comparison becomes feasible, ask for authorized real 2–5 minute mixed-language audio and exact transcript, not a polished editorial document. No user content uploaded to public repository.
