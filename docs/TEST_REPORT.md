# OCR validation report

Status: **cloud build verified; genuine screenshot and phone-device validation pending**
Date: 2027-01-01

## Verified in GitHub Actions

- Python OCR-evaluation regression suite: **10 tests passed**, including chart-curve MAE, 3% tolerance, bar color/height, and missing-chart accounting.
- Android unit tests: **20 passed, 0 failed, 0 ignored** (3 field-extractor, 5 CTC-decoder, 2 field-catalog, 5 PP-OCRv6 input-geometry, 5 auction-chart pixel-analysis tests).
- PP-OCRv6 Tiny and Small detector/recognizer assets downloaded and packaged.
- `:ocr-sdk:assembleRelease` produced the AAR; `:app:assembleDebug` produced separate ABI-specific Demo APKs.
- Auction chart extraction is integrated into the OCR result and JSON schema 1.1.
- Android build run: [GitHub Actions run 53112719880](https://github.com/111212111/-1.1/actions/runs/53112719880), code commit `2cef84482757983845f84a5acfa39e139f45aed6`.
- Chart evaluation run: [GitHub Actions run 53113044086](https://github.com/111212111/-1.1/actions/runs/53113044086), evaluator and test changes passed.

## Build artifact sizes

| Artifact | Size |
|---|---:|
| Demo APK — arm64-v8a | 52,628,339 bytes (about 50.2 MiB) |
| Demo APK — armeabi-v7a | 47,718,955 bytes (about 45.5 MiB) |
| OCR SDK AAR | 31,973,281 bytes (about 30.5 MiB) |

The AAR packages both PP-OCRv6 Tiny and Small detector/recognizer weights, dictionaries, and inference configuration files. The chart trace is pixel geometry only: normalized curve coordinates, red/green bar color and height, coverage values, and warnings. The evaluation script now compares manually annotated curve points and bars separately from field and whole-image accuracy.

## Not yet measured

No genuine Tonghuashun or East Money auction screenshots have been included in a human-annotated evaluation set for this repository build. The default chart region and color thresholds are not yet calibrated against genuine screenshots. Therefore no real-screenshot chart accuracy, field accuracy, character error rate, whole-image accuracy, key-field accuracy, Tiny-vs-Small comparison, or 99%+ acceptance claim is made.

No Android phone/emulator runtime test has been completed. Cloud compilation and unit tests do not prove model inference, installation, runtime memory use, latency, or offline behavior on the target phone.

## Required acceptance run

Collect screenshots from both apps covering auction timelines, order-book layouts, and the East Money supplementary watchlist page. Annotate every visible target field and the chart curve/red-green bars. Run the evaluator and record device model, Android version, app versions, sample count, field exact match, character error rate, whole-image exact match, key-field exact match, chart curve MAE and within-3%-of-height rate, bar color accuracy and height MAE, confidence bins, missed/wrong/low-confidence counts, cold/warm latency, and model profile before release.

Do not treat generated or synthetic screenshots as real-world validation.


## Evaluator coverage update

The screenshot evaluator reports key-field exact match separately for stock code, last price, change percentage, open, high, low, and previous close. It also reports missing-field count (a labeled non-empty value absent from the prediction), wrong-field count (a non-matching prediction that is not merely absent), and the number of predicted images below the configured 0.78 confidence threshold. Per-field exact match, character error rate, whole-image exact match, confidence bins, missing image IDs, and chart curve/bar metrics remain separate. Matching null values are treated as correct; unannotated fields must not be used as evidence of OCR accuracy.
