# DERA Speech: independent acoustic model — experiment 001
User-approved priority: own speech recognition first; editorial writing and independent audit are separate engines. Do not make another general-purpose text LLM the first milestone. No changes to Android app or main.

## Measured results
Ran experiment.py on local CPU with PyTorch 2.10.0+cpu, seed 42, no pretrained recognition weights, 19,172 parameters, 12 epochs, 288 synthetic training utterances and 96 held-out utterances. Train and test eSpeak voice variants/speed/pitch combinations are disjoint, but use the same synthesizer and 12 vocabulary classes. Before training 5/96; after 96/96. Each of the 12 classes scored 8/8: shalom, salon, halaja, naranja, minian, mi_nina, kavana, cabana, tora, toda, shabat, sabado. Hebrew-origin terms are pronounced by Spanish synthetic voices, not actual native Hebrew recordings. Total measured run 8.51 s. Tested source git blob b9142d1cd16bb8362eaf0150e079cbf74fcc73b5 exactly matches GitHub.
Local checkpoint acoustic.pt SHA256 5470253cd7548a7d7053f31697c6b573a5f5f7b10b53b62568ad40cec41a4de7; not uploaded to GitHub. Reproduce using OPENBLAS_NUM_THREADS=1 OMP_NUM_THREADS=2 python experiment.py with NumPy/SciPy/PyTorch/eSpeak. Standard eSpeak WAV streaming header produces premature EOF warnings; actual PCM was read. No model from Whisper, Qwen or other pretrained ASR was used. eSpeak was used only to create synthetic training data.

## Critical negative test: unseen vocabulary
Reloaded the trained weights and tested 8 terms outside the closed set on es-la+f3, speed 170, pitch 50. All 8 were incorrectly forced into known classes:
| spoken | predicted | max softmax |
|---|---|---:|
| computadora | naranja | 0.9977 |
| hospital | toda | 0.8159 |
| buenos días | naranja | 0.9930 |
| mañana | kavana | 0.9081 |
| gracias | shabat | 0.8221 |
| teléfono | mi_nina | 0.9985 |
| perro | shalom | 0.7965 |
| familia | mi_nina | 0.8845 |

This is a closed-set learning proof, NOT a transcription engine. A confidence threshold alone cannot fix out-of-vocabulary overconfidence. The model is rejected for production.

## Next concrete milestones
1. Random-init sequence recognizer (CTC or transducer), shared grapheme/phoneme/byte inventory with language tags; never force all utterances to one dictionary word. Train on phrases and unseen word combinations; independent voices and utterances for validation and test; measure WER/CER, specialized-term recall and false substitutions, code-switch boundaries and timestamps.
2. Source licensed/authorized paired human speech+text for Spanish, Hebrew, and code-switched speech. Verify license and individual dataset constraints before use. Synthetic audio is only a supplement. No private recordings in public repo. General speech first, profiles for optional specialized terms. Preserve user's approved spelling, phonetic variants, script and provenance. Dictionary offers candidates, never a blanket substitution. Distinguish real lexical ambiguity from acoustic uncertainty.
3. Preserve unmodified audio plus time anchors, alternative hypotheses and uncertain tokens; re-listen to doubtful segments. Compare against current transcription as baseline on the same human-annotated audio. No claim of 100% real-world accuracy. No release until continuous speech, open vocabulary, human-speaker separation, noise, multilingual switching and device latency/memory are verified.
4. Audio input adapter: local files and authorized downloads or accessible podcast feeds; Spotify/Apple/YouTube links are not guaranteed to expose downloadable audio, do not bypass restrictions.
5. DERA Editorial consumes immutable speech result and profile; DERA Audit independently checks against transcript and when necessary original audio. External editorial provider may be optional as user explicitly allowed; no charge or unapproved transfer.
