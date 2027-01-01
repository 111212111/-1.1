# OCR validation report

Status: **cloud build verified; real-screenshot and device validation pending**
Date: 2027-01-01

## Verified in GitHub Actions

- Python OCR-evaluation regression suite passed.
- Android unit tests: **15 passed, 0 failed, 0 ignored** (3 field-extractor, 5 CTC-decoder, 2 field-catalog, 5 PP-OCRv6 input-geometry tests).
- PP-OCRv6 Tiny and Small detector/recognizer assets downloaded and packaged.
- `:ocr-sdk:assembleRelease` produced the AAR; `:app:assembleDebug` produced separate ABI-specific Demo APKs.
- Verified run: [GitHub Actions run 53106083686](https://github.com/111212111/-1.1/actions/runs/53106083686), code commit `4fe14a9cbb7f21e1ad08d334a4688da9a9920812`.

## Build artifact sizes

| Artifact | Size |
|---|---:|
| Demo APK — arm64-v8a | 52,628,339 bytes (about 50.2 MiB) |
| Demo APK — armeabi-v7a | 47,718,955 bytes (about 45.5 MiB) |
| OCR SDK AAR | 31,954,298 bytes (about 30.5 MiB) |

The earlier universal debug APK measured 108,570,245 bytes. ABI splitting reduced each installable APK by bundling only its matching ONNX Runtime native library. The AAR contains the four offline PP-OCRv6 model weights, dictionaries, and inference configuration files.

## Not yet measured

No real Tonghuashun or East Money auction screenshots have been included in a human-annotated evaluation set for this repository build. Therefore no real-screenshot field accuracy, character error rate, whole-image accuracy, key-field accuracy, Tiny-vs-Small comparison, or 99%+ acceptance claim is made.

No Android phone/emulator runtime test has been completed. Cloud compilation and unit tests do not prove model inference, installation, runtime memory use, latency, or offline behavior on the target phone.

## Required acceptance run

Collect consented screenshots from both apps covering auction timeline, order-book layouts, and the East Money supplementary watchlist page. Annotate every visible target field and expected missing field. Run the evaluator and record device model, Android version, app versions, sample count, field exact match, character error rate, whole-image exact match, key-field exact match, confidence bins, missed/wrong/low-confidence counts, cold/warm latency, and model profile in this report before release.

The chart/curve and red-green auction-column extraction requires separate pixel-level validation against genuine screenshots. Do not treat generated/synthetic screenshots as real-world validation.
