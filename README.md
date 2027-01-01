# Android A-share Screenshot OCR

Offline Kotlin Android module and demo app built around the official PaddlePaddle PaddleOCR Android SDK, with PP-OCRv6 Tiny/Small ONNX models, for text/quote extraction from Tonghuashun and East Money auction timeline and order-book screenshots. The SDK offers PP-OCRv6 Tiny, Small, and Tiny-with-Small-fallback profiles, grouped recognition for 1–10 stocks per selected phase (two East Money screenshots per stock for morning runs, and/or two Tonghuashun screenshots per stock for closing runs; either phase can run independently), coarse region labeling, field normalization, validation warnings, confidence ranking, and JSON output. Per-image results are retained, while TSV emits one row per stock code. It does not implement investment or trading analysis.

## Build and run

Requirements: JDK 17, Android SDK Platform 35, Android Build Tools 35, and Gradle 8.9 or newer. Fetch the official ONNX model assets before assembling:

```bash
./scripts/fetch_models.sh
gradle :ocr-sdk:testDebugUnitTest :ocr-sdk:assembleRelease :app:assembleDebug
```

Outputs:

- APK: `app/build/outputs/apk/debug/app-debug.apk`
- AAR: `ocr-sdk/build/outputs/aar/ocr-sdk-release.aar`

Model files are shipped as Android assets in the APK/AAR and read from local storage at inference time; network access is not requested by the app. The download script retrieves official PaddleOCR model archives at build preparation time. Model license and attribution details are in `THIRD_PARTY_NOTICES.md`.

## Integration

Add `ocr-sdk/` as an Android library module, then use the Kotlin API in [`docs/API.md`](docs/API.md). When consuming the AAR directly, also add the runtime dependencies: `com.microsoft.onnxruntime:onnxruntime-android:1.21.1`, `org.opencv:opencv:4.12.0`, and `org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0`. AAR files do not bundle Maven transitive dependencies. OCR must run off the main thread. The example app supports separate morning and closing runs, on-screen TSV/JSON display, and local batch history with per-stock and per-image details.

## Evaluation

See [`docs/TEST_REPORT.md`](docs/TEST_REPORT.md) for what has and has not been validated. Use `scripts/evaluate.py` to compare actual OCR JSON with manually labeled screenshot results:

```bash
python3 scripts/evaluate.py --predictions results.json --labels labeled-results.json
```

Only use screenshots for which you have the right to test and retain. Redact personal/account data before storing fixtures. Real-device accuracy and latency require a documented run on genuine, consented screenshots.
The SDK also exposes `StockOcrEngine.getFieldCatalog()` (catalog version 36.1), which maps all 36 workflow columns to their source and processing owner. Rule-engine judgments, user-supplied values, and post-close fields remain outside OCR extraction.
