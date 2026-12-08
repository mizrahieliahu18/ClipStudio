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
