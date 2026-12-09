# DERA Speech progress — 2026-12-08

Verified branch head before this session: 6221437adeaefedb7795f35b77ce198d484d85b7. Human pilot run 48130819050 job 147706201528 and resumed run 48131850333 job 147709818242 both completed successfully. Logs contain exact reports. FLEURS CC BY 4.0 pinned revision 10b20dadef85684efea8561331323382da703432, 400 train / 60 validation / 60 test per language, 2.3362 training hours, 270232 parameters, no pretrained weights. Same corpus and optimizer resumed for 24 additional epochs, total 30.

| Test metric | Epoch 6 | Epoch 30 |
|---|---:|---:|
| Spanish CER | 7509/8288 = 90.60% | 5995/8288 = 72.33% |
| Hebrew CER | 5119/5437 = 94.15% | 4009/5437 = 73.74% |
| Spanish WER | 1425/1432 = 99.51% | 1464/1432 = 102.23% |
| Hebrew WER | 970/970 = 100% | 1009/970 = 104.02% |
| Exact utterances | 0/120 | 0/120 |

Training loss 2.74097 to 0.80288, but WER worsened. Best validation CER Spanish 65.25% epoch 23, Hebrew 71.53% epoch 19. Not a usable ASR; likely overfitting and segmentation errors, not yet diagnosed by alignments. WER can exceed 100% due to insertions. Reused test is exploratory, not untouched release test. Separate monolingual read speech, no verified code-switch or independent speaker audit.

Artifacts retained on GitHub until 2027-01-07: 16198554023 (archive SHA256 2e4e845fe34b8ad4e4f84e8b59df79bca545583683528d35b87d22e45fbb685d), 16200821108 (archive SHA256 d3dd3115ecd11e9e1a0934ba419bb13bc162cfdfa076a350ed9fb6297c436b6d). Metadata verified through connector; archive bytes not independently downloaded in this session. Preserve before expiration.

Added diagnostics.py commit c52565b5623bf4868c42c40a807d32ddc1234b0a, local Python seven assertions passed, exact remote blob 6b8143eaacb53c9478d2eead74567878aba22ecc. Decomposes WER into substitutions, deletions, insertions, and measures aligned unseen-word recall. No forced dictionary correction. Not yet wired into human evaluation. Next: integrate diagnostics, evaluate saved checkpoint on validation only, then controlled broader corpus experiment with best validation checkpoint and no repeated test tuning. Do not merely add more epochs to same tiny corpus. No Android changes, paid compute or private data.

## Checkpoint diagnosis — 2026-12-08
Run 48172148916, job 147852622849, completed successfully; seven alignment assertions passed. Both checkpoint byte hashes verified by evaluation. Exact report saved in human/diagnostic-result.json (commit 4cf0187d8042a6af7bffb6b13a50e723f7727e2e). Validation only: epoch 6 Spanish correct/substitution/deletion/insertion 11/211/1143/0; Hebrew 0/229/743/0. Epoch 30 Spanish 45/1191/129/101; Hebrew 0/789/183/39. Unseen-word recall 0/396 Spanish and 0/490 Hebrew at both checkpoints. Empty outputs fell from 13 and 2 to zero; WER increased to 104.10% and 104.01%. Thus reduced deletion does not imply lexical learning; more epochs on identical corpus are not justified. Next experiment: increase corpus size, retain fixed validation set, save best validation WER checkpoint and avoid loading test data. No evidence of code-switch accuracy yet.

## User-visible expanded experiment
Created expand_train.py (5983ceb6ae6eb096560d2f21978a01e0b6b3db6e) and .github/workflows/dera-speech-expanded.yml (fd3bb53bca505c80683f861c319f0edc41c1c1e9). Up to 1,600 accepted training clips per language, actual counts reported at runtime, same prior own checkpoint with reset optimizer, 18 additional epochs, fixed validation, best WER then CER, no test split loading. Report includes fixed first six reference/hypothesis examples per language, not cherry-picked. Workflow requested via push; no training result verified at creation. Next automation should check this run instead of duplicating it. User can provide an authorized short Spanish/Hebrew audio and literal transcript for a separate private evaluation; do not upload their recording/transcript to public repo. No production readiness claim.

## Contextual encoder v2
Expanded run 48205008709 completed (3,200 recordings, 9.3545h, 18 additional epochs, best at additional epoch 3). Validation WER Spanish 96.63%, Hebrew 99.90%, 0 unseen words correct, 0/120 exact. Still unacceptable. New random-init BiGRU encoder with explicit padding masking, LayerNorm and CTC; acoustic_v2.py commit fd2cb0574720cc477181800de513e99d6a354d29, exact local test blob 7dab4b10c989fe5adac919d8b3210f0c04c225a3. CPU smoke test on two artificial tensors passed padding invariance and loss 7.92246 -> 0.00274303 in 60 steps (not speech accuracy). train_v2.py commit 856d80dbc2528f10cf14f68d0a758092cb3232bf, workflow commit 57a70da3c6d6387f9aa6811684edda540c3d53fa. 800 clips/language cap, eight epochs, fixed validation only; compare against v1, not an isolated architecture ablation because training schedule and corpus sizes differ. No test or private data uploaded. Retain best/last weights. Verify workflow logs and metrics before claiming any improvement. Need a fresh independent human evaluation, multilingual switching, and pronunciation/transliteration design before deployment.
