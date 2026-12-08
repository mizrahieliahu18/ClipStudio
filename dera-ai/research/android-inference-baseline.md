# Existing Android inference baseline

Inspected the actual Derashtudio 1.9.22 APK (authorized project artifact, GitHub run 47964362204, release artifact 16125951218). Local ZIP inspection was performed independently of REA.

- SHA-256: 2d9a5b980c38168de5c774e1d9c8cec4c5f573c834457b662b81e7f3fcd98d52
- Size: 109255217 bytes; 532 archive entries; all ZIP member CRCs passed.
- Native ARM64 libraries include clipeditor, clipeditor_fast, clipwhisper, clipwhisper_fast, litertlm_jni, onnxruntime, onnxruntime4j_jni, mediapipe_tasks_vision_jni, ffmpeg and ffprobe. No embedded files with extensions GGUF, TFLite, LiteRT-LM or ONNX were found. This does not prove absence of all possible embedded models; models can be downloaded or differently named.
- Source app/build.gradle at commit 1c6072e48a0528cfe3688e5e104fef4d9cbeec20 confirms LiteRT-LM Android 0.19.1, ONNX Runtime Android 1.20.0, MediaPipe Tasks Vision 0.10.21 and arm64 build configuration.

Implication: preserve and benchmark the existing native speech, video and local inference components rather than adding redundant runtimes by default. A candidate that uses LiteRT-LM 0.19.x may fit the current runtime; a model conversion requiring 0.20.0 is not assumed compatible. Evaluate the specific model artifact, CPU/GPU backend, actual long-context support and RAM/thermal profile before integrating.

Sources:
- https://github.com/mizrahieliahu18/ClipStudio/blob/1c6072e48a0528cfe3688e5e104fef4d9cbeec20/app/build.gradle
- https://huggingface.co/litert-community/Qwen3.5-4B
- https://github.com/google-ai-edge/LiteRT-LM/blob/main/docs/api/kotlin/getting_started.md
- https://github.com/ggml-org/llama.cpp/blob/master/docs/android.md
- https://github.com/ggml-org/whisper.cpp

REA 7.0.0 inspection: separate workflow dera-ai-rea-apk.yml; target is only our own signed APK, static inventory, no execution. REA could not be installed in the assistant's container because npm DNS was unavailable. The CI job completed successfully (run 48007385524, artifact 16144136006). The downloaded report confirms REA 7.0.0, exit code 0, identical APK SHA-256, complete container-entry coverage, 509 unique nodes, 533 occurrences including root, 532 edges, and zero inventory integrity contradictions. The report is a summary projection, not complete retained evidence. REA reports a case-folding archive-name collision and notes that ZIP inventory excludes non-entry bytes such as APK signing blocks. No runtime behavior, security certification, model quality or signature validation follows from this static inspection. No model inference benchmark or third-party proprietary model extraction has occurred.
