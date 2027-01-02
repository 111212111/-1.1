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


## Official Android SDK migration — current verification status

The report above records the earlier custom-backend revision and must not be treated as verification of the official SDK migration.

- Vendored PaddleOCR Android SDK source is pinned to upstream commit `5cf92330404ea5860077b488557bdce2268e980e`.
- The stock adapter now invokes the official SDK with Tiny first and lazily loads the Small model pair for low-confidence fallback.
- The official ONNX session adapter also handles the single-tensor ONNX sequence output shape that caused the earlier non-tensor error.
- Latest source commit at this report update: `e81948065cecb68517fe31ee68d9b42d6d0a42de`.
- Current GitHub Actions build: run `53120718007`, status pending at the time of this update. No APK/AAR from this migration is yet verified.
- The previous successful build run `53112719880` predates the official SDK migration and does not validate the migrated implementation.


## Latest phase-separated workflow build — 2027-01-01

- Source branch: `feat/android-stock-ocr`
- Build commit: `22c857ebb891030ee09eec8093db7f512d4680e7`
- GitHub Actions run: [53153704742](https://github.com/111212111/-1.1/actions/runs/53153704742) — **success**
- Python evaluation regression suite: passed.
- Android unit tests: **30 passed, 0 failed, 0 ignored**.
- `:ocr-sdk:assembleRelease` and `:app:assembleDebug`: passed.
- Offline PP-OCRv6 Tiny/Small model assets were fetched and packaged.
- Build artifacts: arm64-v8a APK 77,761,764 bytes (74.2 MiB); armeabi-v7a APK 64,594,076 bytes (61.6 MiB); AAR 32,089,305 bytes (30.6 MiB).
- Added regression coverage for morning-only, closing-only, and incomplete mixed-phase batches. The demo now allows morning and closing recognition to run separately; grouped warnings are limited to phases included in the batch.
- Local history now exposes per-stock 36-column details and per-image OCR text, confidence, fallback-model status, chart coverage, and warnings.

This remains a **cloud build and unit-test verification only**. No target-phone installation/runtime test or genuine Tonghuashun/East Money annotated accuracy run has been completed. No real-screenshot accuracy or 99%+ acceptance claim is made.


## Evaluator missing-annotation fix — 2027-01-02

- Source branch: `feat/android-stock-ocr`
- Evaluator fix commit: `030c8caa98456352257c4b3ab9ca6822383c9c2d`
- Regression-test commit: `66b1bd9abaf5dd6736dfd5c17ca0b7e433dc55a3`
- GitHub Actions run: [53217553454](https://github.com/111212111/-1.1/actions/runs/53217553454) — **success**.
- Python evaluator suite: **11 tests passed**. The new regression test confirms that fields omitted from a human annotation are excluded from accuracy denominators, while explicitly annotated `null` values remain scored as empty.
- Android unit-test task completed successfully; AAR and Demo APK build tasks completed successfully; build and test-report artifacts were uploaded.
- This run does not establish genuine screenshot accuracy. Human-annotated Tonghuashun/East Money data and target-phone runtime validation remain outstanding.

## Date validation and auction-curve continuity — 2027-01-02

- Strict calendar validation was added for OCR dates. Impossible dates are left null and reported as warnings rather than being normalized into another date.
- The date-validation commit `52ae15a10b4fc0aecb926c15e8183259ec944358` passed GitHub Actions run [53218484380](https://github.com/111212111/-1.1/actions/runs/53218484380). Python evaluator, Android test task, AAR release build, and demo APK build completed successfully.
- Auction curve tracking now limits vertical movement between adjacent columns. A disconnected colored UI element across a curve gap is left as a missing sample rather than being followed as part of the curve.
- Added a synthetic regression test for this disconnected-object case. The curve-continuity source commit is `343da295724964c49da0a65637117e4b572406c5`; its run was superseded by the subsequent test commit before completion. The test commit is `f5d65c39d5da712bc471ad1117b077245b306048`.
- The curve-continuity change is not yet marked verified until a complete workflow run for the latest test commit succeeds. Synthetic pixel tests do not replace calibration against human-annotated genuine screenshots.


## Auction chart continuity verification — 2027-01-02

- The vertical-continuity regression fixture was corrected to create a gap wider than one output sampling bucket. The corrected test commit `e44c60e530281b6d252c071af20ac93ef0eafb6b` passed GitHub Actions run [53223132379](https://github.com/111212111/-1.1/actions/runs/53223132379). Python evaluation tests, Android unit tests, AAR/Demo APK builds, and artifact uploads all passed.
- A further filter now requires a curve-color pixel to have horizontal support in an adjacent column (within two pixels vertically). This is intended to reject isolated colored UI marks, including marks before the tracked curve begins. A dedicated synthetic regression test was added.
- Follow-up source/test/documentation commits: `e1fd7a979365d768aee4699be8fcf9612aa6f2c6`, `44d8beeffd5a1ff3f226d29ac6a4e9be723d7426`, and `07def3b978071d795c369a4eec53496f92fa40fe`. The horizontal-support change remains pending a complete CI run for the latest branch commit.
- Synthetic tests verify pixel-level behavior only. They do not establish chart accuracy on real Tonghuashun/East Money screenshots or the 99%+ OCR acceptance target.


## Auction bar color ambiguity handling — 2027-01-02

- Downsampled chart buckets now preserve the maximum detected bar height but report color as `NONE` when equally high red and green bars compete in the same bucket. This avoids assigning an arbitrary direction/color to mixed evidence.
- Added a synthetic regression test for equal-height red/green bars in one output bucket.
- Source commit: `175a742231d9e77f532f6ebc7f71d8711dda761e`; regression test commit: `d6bf3f8f390776f30e63d285e690b7a9f515e7ec`; API documentation commit: `6c5d50129f996936f81d84187ec1638c44f5ad44`.
- The regression test workflow is queued as run [53228584056](https://github.com/111212111/-1.1/actions/runs/53228584056). This change remains unverified until the full workflow succeeds.
- This is synthetic pixel-level verification only; genuine Tonghuashun/East Money screenshot calibration and 99%+ accuracy acceptance remain outstanding.


## Mixed-color auction bar bucket verification — 2027-01-02

- Equal-height red and green bars that fall into the same downsampled sample bucket now produce the maximum observed bar height with color `NONE`; no arbitrary color is selected.
- The regression fixture now respects the analyzer's minimum 16-sample setting and places both colors in the same three-column bucket.
- Final test-fix commit: `42e5504acad2d37d7a74672412bc8d6b1050f4ff`.
- GitHub Actions run: [53229029428](https://github.com/111212111/-1.1/actions/runs/53229029428) — **success**. Python evaluator, Android unit-test task, model-asset fetch/cache, AAR/Demo APK build, and artifact uploads all completed successfully.
- This is synthetic chart-pixel regression coverage only. It does not establish real screenshot chart accuracy or the 99%+ OCR acceptance target.

## Latest auction-chart integration and history-detail verification — 2027-01-02

- Source branch: `feat/android-stock-ocr`
- Final source commit: `3935904af05fb21475265b3deab8636f027a24c4`
- GitHub Actions run: [53238552463](https://github.com/111212111/-1.1/actions/runs/53238552463) — **success**.
- Python evaluator regression suite: **11 tests passed**.
- Android `:ocr-sdk:testDebugUnitTest`: completed successfully.
- Offline PP-OCRv6 model assets fetched; `:ocr-sdk:assembleRelease` and `:app:assembleDebug` both completed successfully.
- Build artifacts uploaded: `stock-ocr-android-build` and `stock-ocr-test-reports`.
- Auction chart analysis is invoked by the stock OCR engine for each image. Its trace is serialized into JSON; chart warnings are now also merged into image-level warnings so batch/history warning counts include chart-quality failures.
- Historical per-image details now show up to 16 evenly distributed normalized curve samples, including x/y coordinates, bar height, and bar color, in addition to chart coverage and warnings.
- This run verifies compilation and synthetic/unit-test behavior only. It does not verify genuine Tonghuashun/East Money screenshots, phone installation/runtime, offline behavior on the target phone, or the 99%+ real-screenshot acceptance threshold.
- Artifact sizes reported by GitHub: Android build bundle 133,357,674 bytes; test-report bundle 13,295 bytes. These are ZIP artifact sizes, not installed APK sizes.


## Duplicate auction-chart warning display fix — 2027-01-02

- Source branch: `feat/android-stock-ocr`
- Source commit: `e6387dc19fcb0202360dd580260c6727b61c66b0`
- GitHub Actions run: [53238955744](https://github.com/111212111/-1.1/actions/runs/53238955744) — **success**.
- Python OCR-evaluation regression suite: **11 tests passed**.
- Android unit-test task completed successfully.
- PP-OCRv6 model assets were fetched; `:ocr-sdk:assembleRelease` and `:app:assembleDebug` completed successfully.
- Build and test-report artifacts were uploaded: [Android build bundle](https://github.com/111212111/-1.1/actions/runs/53238955744/artifacts/18441771456) (133,360,695 bytes) and [test reports](https://github.com/111212111/-1.1/actions/runs/53238955744/artifacts/18440539946) (13,296 bytes). These are downloadable ZIP bundles, not the installed APK size.
- History detail now presents auction-chart warnings in the dedicated curve-warning section and excludes duplicate copies from the general warning list.
- Verification scope remains cloud compilation and automated tests. Genuine Tonghuashun/East Money screenshot accuracy, target-phone installation/runtime, offline inference on the target phone, and the 99%+ acceptance threshold remain unverified.


## Sequential screenshot decoding in Demo app — 2027-01-02

- Demo app source commit: `f9020b7d49165fd93cff0d4e135dcea5a8f4230c`.
- API documentation commit: `c47fafd2c91aa962cd00f96b659bfed103ca93d3`.
- The previous implementation decoded every selected full-resolution screenshot into a retained Bitmap list before inference. The Demo now decodes one URI, runs OCR for that image, recycles its Bitmap in a `finally` block, and then proceeds to the next image. The compact OCR results are aggregated after the loop.
- This reduces peak screenshot-bitmap memory from potentially dozens of retained images to one active screenshot at a time. Model memory and accumulated OCR result data remain resident.
- **Verification pending:** this source change has not yet been covered by a new GitHub Actions run. The most recent successful workflow predates this change. It must pass Android compilation/tests before being treated as verified.
- This is a memory-lifecycle improvement only; it does not establish target-phone runtime, memory peak, latency, or OCR accuracy.


## Verification update — sequential screenshot decoding — 2027-01-02

The previously pending verification for commit `f9020b7d49165fd93cff0d4e135dcea5a8f4230c` has now completed successfully.

- GitHub Actions run [53239655263](https://github.com/111212111/-1.1/actions/runs/53239655263): **success**.
- Python OCR evaluation regression suite: passed.
- Android SDK setup and PP-OCRv6 Tiny/Small model asset retrieval: passed.
- `:ocr-sdk:testDebugUnitTest`: passed.
- `:ocr-sdk:assembleRelease` and `:app:assembleDebug`: passed.
- APK/AAR build artifact: [download from Actions](https://github.com/111212111/-1.1/actions/runs/53239655263/artifacts/18442565646).
- Test report artifact: [download from Actions](https://github.com/111212111/-1.1/actions/runs/53239655263/artifacts/18441896962).

This verifies compilation and automated tests for sequential Bitmap decoding and release of each screenshot after recognition. It does not measure peak memory on the target phone, nor verify target-device installation, offline runtime, or real screenshot accuracy.


## Complete OCR field evaluation coverage — 2027-01-02

- The evaluator initially compared only 13 of the then-current 24 fields emitted by the per-image `StockFields` result, which could overstate field accuracy.
- The current `StockFields` model has 26 fields, including bid/ask level volumes. `FIELD_KEYS` covers all 26, and a regression guard checks the seven key fields used for key-field accuracy.
- Added a regression guard asserting the 26-field coverage and the seven key fields used for key-field accuracy.
- Source commit: `3db24c808eb93baeaa5040467c7995556cf7a814`.
- Test commit: `75dcf09d9e586210824b61c34fb36e3ed34e77d2`.
- The test commit is an ancestor of the current branch head, and the full workflow passed in run [53258174820](https://github.com/111212111/-1.1/actions/runs/53258174820).
- This corrects metric coverage; it does not itself measure OCR accuracy. Genuine annotated screenshots from both supported apps are still required for any real-world accuracy result.

## Full-field evaluator verification — 2027-01-02

- The evaluator coverage change for all 26 fields emitted by the current per-image `StockFields` model is included in the current branch history. The field-coverage guard also checks the seven key fields used for key-field accuracy.
- Latest branch commit: `ef3ca8a4f546223add67ea112f39047fd40c6a6e`.
- GitHub Actions run: [53258174820](https://github.com/111212111/-1.1/actions/runs/53258174820) — **success**.
- Verified workflow stages: Python OCR-evaluation tests, Android unit tests, PP-OCRv6 Tiny/Small model asset retrieval, AAR release build, Demo APK build, and artifact uploads.
- Build artifact: [stock-ocr-android-build](https://github.com/111212111/-1.1/actions/runs/53258174820/artifacts/18449701455). Test reports: [stock-ocr-test-reports](https://github.com/111212111/-1.1/actions/runs/53258174820/artifacts/18449099612).
- This confirms CI/build integration for the current branch. It does not establish genuine screenshot field accuracy, chart accuracy, target-phone runtime, or the 99%+ acceptance threshold. Human-annotated screenshots from both supported apps and target-device validation remain outstanding.

## Edge-scan regression verification — 2027-01-02

- Latest source branch: `feat/android-stock-ocr`
- Edge fixture correction commit: `4a679629a3fd273b6e1a49ca32807d87460a38a7`.
- GitHub Actions run: [53258840285](https://github.com/111212111/-1.1/actions/runs/53258840285) — **success**.
- The earlier failing fixture drew the yellow curve through the same edge pixels later overwritten by red/green bars, making the strict curve-coverage assertion invalid for that synthetic image. The fixture now places the curve above the bars; the production coverage threshold was not weakened.
- Verified workflow steps: Python OCR evaluation, Android unit tests, PP-OCRv6 Tiny/Small model asset retrieval, AAR release build, Demo APK build, and artifact uploads all succeeded.
- Build artifact: [stock-ocr-android-build](https://github.com/111212111/-1.1/actions/runs/53258840285/artifacts/18449529535) (133,398,555 bytes; contains the workflow's APK/AAR outputs).
- Test report artifact: [stock-ocr-test-reports](https://github.com/111212111/-1.1/actions/runs/53258840285/artifacts/18449479289).
- This is cloud CI and synthetic regression verification only. Genuine screenshot accuracy, on-device inference, offline runtime, latency, and the 99%+ acceptance target remain unverified.


## Auction curve gap-quality detection — 2027-01-02

- Curve validation now checks both overall detected-pixel coverage and the longest consecutive missing interval in the downsampled trace.
- A long blank interval is explicitly warned even when the curve is detected on both sides and total coverage remains high. The trace is not interpolated or presented as complete.
- Added a synthetic regression test with a high-coverage but fragmented curve.
- This change requires a fresh GitHub Actions run before it is considered verified. It does not replace calibration against genuine East Money/Tonghuashun screenshots.


## Header code and percentage extraction regression coverage — 2027-01-02

- Header stock-code extraction now searches left-to-right grouped header lines, recovering six-digit codes split across adjacent OCR boxes.
- The supported leading-digit set remains `0/3/4/6/8/9` to avoid excluding supported mainland A-share market segments; the extractor does not treat arbitrary six-digit strings as valid codes.
- Percentage extraction now accepts a numeric value when the OCR engine drops the percent glyph, because the adjacent field label supplies the unit. It rejects a candidate if another known percentage-field label appears before that number.
- Added unit tests for a split `000721` code, an unsupported `500000` prefix, and a missing percent glyph.
- GitHub Actions has not yet returned a run for these commits. The changes are committed but remain unverified by CI until a run completes.


## Legacy history migration integrity — 2027-01-02

- Legacy SharedPreferences history migration now imports all rows and writes its authoritative migration marker in one SQLite transaction.
- Any malformed row or SQLite insert failure rolls back the complete import. The legacy preference is not removed until the transaction commits.
- A SQLite-side marker makes retry safe if the app is interrupted after the database commit but before SharedPreferences cleanup; rows are not imported twice.
- History read/migration failures are shown in the Demo UI instead of being silently presented as an empty history list.
- Source commits: `443e9d59ec63bf824b9ef7ff431d1b09f335829e` and `d2dd12a3dcc5398b18dd2effd5ef8b81b081141a`.
- GitHub Actions run [53261284426](https://github.com/111212111/-1.1/actions/runs/53261284426) is pending. Compilation and CI verification are not yet confirmed.
- No dedicated SQLite migration instrumentation test has run. CI can verify Kotlin compilation and existing SDK tests, but interrupted-process migration behavior still needs device-level validation.


## Field-evidence confidence and Tiny-to-Small fallback — 2027-01-02

- Replaced the confidence text component based on the mean of every OCR detection with a field-evidence score.
- Only recognized stock identity in the header, known quote/order-book labels, and their closest adjacent numeric values contribute to the OCR text-confidence component. Unrelated navigation labels and chart-axis text are excluded.
- The existing 70% evidence-confidence / 30% seven-key-field coverage weighting and configured fallback threshold are unchanged; no threshold was tuned without real annotated evidence.
- Tiny-to-Small fallback uses the same scorer for both model outputs, so model selection is based on relevant stock-field evidence rather than unrelated screen text.
- Added unit tests covering low-confidence field evidence, unrelated high-confidence UI/chart text, top-header navigation noise, and empty detections.
- Source commits: `9dc4ece63818c28d1755c87bc053061a36f853e7`, `c98e9e892de388a221ed3876350f32737b7f78cd`, `558a9ff7c38322a2f964b113a4a2633d318a799a`, `765c0c88b711be53ac4657cd84ac805e02385532`, and `44749d35972e115da906c1e0e75386e3f566309f`.
- Verification status: awaiting a fresh GitHub Actions run for the latest source commit. The preceding history-migration build succeeded in run [53261284426](https://github.com/111212111/-1.1/actions/runs/53261284426), but that run predates this confidence-scoring change and does not verify it.
- This is a deterministic confidence-scoring regression suite, not a measured real-screenshot accuracy result. The 99%+ acceptance target remains unverified.
