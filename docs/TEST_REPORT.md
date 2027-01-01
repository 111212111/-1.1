# OCR validation report

Status: **cloud build verified; real-screenshot and device validation pending**
Date: 2027-01-01

## Verified in GitHub Actions

- Python OCR-evaluation regression suite passed.
- Android unit tests: 10 passed, 0 failed, 0 ignored (3 field-extractor, 5 CTC-decoder, 2 field-catalog tests).
- PP-OCRv6 Tiny and Small detector/recognizer assets downloaded and packaged.
- `:ocr-sdk:assembleRelease` produced the AAR; `:app:assembleDebug` produced the Demo APK.
- Verified run: [GitHub Actions run 53105658762](https://github.com/111212111/-1.1/actions/runs/53105658762), commit `e31663d787998db32df50fb6623fa0072917bd00`.

The first universal debug APK measured 108,570,245 bytes and bundled ONNX Runtime native libraries for four ABIs. A follow-up change now emits separate `arm64-v8a` and `armeabi-v7a` APKs; its build and artifact sizes are pending. The AAR measured 31,940,241 bytes and contains all four offline OCR models plus their dictionaries and inference configuration files.

## Not yet measured

No real Tonghuashun or East Money auction screenshots have been included in a human-annotated evaluation set for this repository build. Therefore no real-screenshot field accuracy, character error rate, whole-image accuracy, key-field accuracy, Tiny-vs-Small comparison, or 99%+ acceptance claim is made.

No Android phone/emulator runtime test has been completed. Cloud compilation and unit tests do not prove model inference, installation, runtime memory use, latency, or offline behavior on the target phone.

## Required acceptance run

Collect consented screenshots from both apps covering auction timeline, order-book layouts, and the East Money supplementary watchlist page. Annotate every visible target field and expected missing field. Run the evaluator and record device model, Android version, app versions, sample count, field exact match, character error rate, whole-image exact match, key-field exact match, confidence bins, missed/wrong/low-confidence counts, cold/warm latency, and model profile in this report before release.

The chart/curve and red-green auction-column extraction requires separate pixel-level validation against genuine screenshots. Do not treat generated/synthetic screenshots as real-world validation.
