# SDK API

The `ocr-sdk` Android library has no network permission or server dependency. Model files are loaded only from packaged assets. Call OCR on a worker thread; inference is CPU-bound.

```kotlin
val engine = StockOcrEngine.create(
    context,
    StockOcrConfig(
        modelProfile = OcrModelProfile.TINY_WITH_SMALL_FALLBACK,
        app = StockApp.AUTO,
        cpuThreads = 4,
        minimumFallbackConfidence = 0.78f,
        maximumBatchSize = 40
    )
)
try {
    val result = engine.recognize(
        listOf(StockImage(id = "screenshot-001", bitmap = bitmap))
    )
    val json = result.toJson()
} finally {
    engine.close()
}
```

`StockOcrEngine.recognizeFiles` accepts readable local image files, decodes and recognizes them sequentially, and recycles each decoded bitmap immediately after that image finishes (including when recognition throws). The engine owns these internally decoded bitmaps. This avoids retaining a full batch of decoded images in memory. For `recognize`, bitmap ownership remains with the caller. The caller must provide 1–40 unique image IDs and recycle the bitmaps when finished. The demo supports morning-only, closing-only, or combined batches. For each selected phase, provide two screenshots per stock: East Money for morning and Tonghuashun for closing. Each phase supports 1–10 stocks independently; when both phases are included, their stock counts do not need to match. Images are joined by six-digit stock code, with normalized stock name as a fallback key. JSON retains each per-image result and includes a grouped stock summary; TSV emits one row per stock. Auction change comes from morning images and close change comes from closing images. Incomplete two-image groups are warned only for phases actually included in the batch.

## Field catalog (36.1)

`StockOcrEngine.getFieldCatalog()` returns the stable 36-column field catalog from the current engine specification. Each entry includes its index, JSON/API key, Chinese column name, source, and handling owner. `OCR_VISIBLE` fields may be extracted from screenshots; `DETERMINISTIC_DERIVED` fields are calculated only from confirmed raw values; `ENGINE_REQUIRED`, `USER_INPUT`, and `POST_CLOSE` fields are deliberately not filled by the OCR module. In particular, this SDK does not decide official patterns, condition judgments, fake-order judgments, Primary/Secondary codes, or morning tiers.

## Result contract (schema 1.2)

Each result contains the source app guess, source image dimensions, normalized fields, text boxes with confidence and coarse region labels, warnings, an aggregate heuristic confidence, fallback usage, and elapsed milliseconds. Numeric fields are decimal strings without locale separators; `changePercent` includes `%`. Unknown values are JSON `null`. Confidence is a ranking signal, not a calibrated probability. This SDK extracts visible text and fields; it does not calculate trading signals or recommend trades.

Fields: `stockCode`, `stockName`, `lastPrice`, `changePercent`, `openPrice`, `highPrice`, `lowPrice`, `previousClose`, `volume`, `turnover`, `bidPrices`, `askPrices`, `auctionTime`, `volumeRatio`, `auctionAmountWan`, `auctionTurnoverRate`, `floatMarketCapYi`, `limitUpSealSuccessRate`, `limitUpCountOneYear`, `nextDayOpenChangePercent`, `nextDayCloseChangePercent`, `tradeDate`, `isFirstBoard`, and `boardHeight`. Dates are normalized to `YYYY-MM-DD` only when they form a valid calendar date; impossible dates are left null and reported as warnings. Board status and height are populated only from explicit header labels such as `首板`, `非首板`, or `2连板`; no board classification is inferred from price action. Volume is normalized to shares when a `手` suffix is read; `万`/`亿` suffixes are expanded to their base unit. Turnover is normalized to yuan where the suffix is recognized.

Detection preprocessing currently follows the vendored official Android SDK defaults: 64-pixel minimum-side limit, resize dimensions rounded to a multiple of 32, and a 4000-pixel maximum-side cap. Recognition uses a 48-pixel fixed height, preserves aspect ratio, batches crops, and pads to the batch maximum width in normalized tensor space. These are the SDK defaults passed by this adapter; they must be revalidated against the exact PP-OCRv6 Tiny/Small model YAMLs and genuine screenshot tests. The Demo APK is emitted as separate `arm64-v8a` and `armeabi-v7a` builds to avoid bundling all ONNX Runtime native ABIs into one oversized universal APK. OpenCV is provided by the official `org.opencv:opencv:4.12.0` AAR and initialized with `OpenCVLoader.initLocal()`; this replaces the older QuickBird OpenCV 4.5.3 binary.

The SDK batch API processes one screenshot at a time to limit peak memory. The Demo app also decodes, recognizes, and recycles each selected screenshot sequentially instead of retaining all full-resolution bitmaps for the entire batch; only compact OCR results remain in memory while the batch is aggregated. Tiny is the default first pass; the combined profile lazily loads and runs the complete Small detector/recognizer pair only if Tiny's field/text confidence falls below the configured threshold. The SDK adapter accepts direct ONNX tensor outputs and single-tensor ONNX sequences.


## Auction chart trace (schema 1.1)

Each result contains an `auctionChart` trace. The default normalized chart rectangle is `left=0.02, top=0.20, right=0.52, bottom=0.88`; applications can override it with `StockOcrConfig.auctionChartRegion` after confirming the layout against a real screenshot template.

The analyzer emits up to 240 horizontal samples. `lineY` is the curve coordinate normalized within the chart rectangle (0 = top, 1 = bottom); `barHeight` is the maximum red/green vertical run normalized by chart height; `barColor` is RED, GREEN, or NONE. A bar candidate must contain at least three consecutive red or green pixels vertically and have same-color support in an adjacent column within two pixels vertically; short marks and isolated one-pixel-wide vertical UI separators are rejected. `lineCoverage` and `barCoverage` report the proportion of source columns containing a detected trace/bar. Low coverage is reported as a warning. Curve candidates must have a similarly colored horizontal neighbor within two pixels vertically, and tracked points are constrained by vertical continuity. Isolated colored marks and disconnected UI objects are therefore less likely to be included; gaps remain missing rather than being interpolated. These are geometric rejection heuristics, not a guarantee that all real chart styles are supported.

This output is raw pixel geometry only. It does not convert curve coordinates to prices or timestamps, infer auction direction, classify fake orders, or make trading judgments. The default rectangle and color thresholds have not yet been calibrated against genuine Tonghuashun and East Money screenshots.


## Human annotation format for auction chart evaluation

The evaluator accepts an optional `auctionChart` label per image. `linePoints` contains manually sampled normalized coordinates `{x, y}`; `bars` contains manually annotated `{x, color, height}` samples, where color is RED, GREEN, or NONE. Coordinates and heights are relative to the chart rectangle and range from 0 to 1.

The evaluator matches each annotation to the nearest predicted x sample and reports curve vertical mean absolute error (MAE), percentage within 3% of chart height, missing curve points, bar color accuracy, bar height MAE, and missing bars. Chart metrics remain separate from OCR field accuracy and whole-image exact match.


## Demo app history

Recognition batches are stored locally on the device. The history list summarizes the batch, and its detail view can display all 36 TSV columns for each stock or inspect individual screenshots, including recognized text boxes, confidence, Tiny/Small fallback usage, auction-chart trace coverage, and warnings. A historical batch can be switched back to its TSV or JSON output; both formats can be shared from the main screen, including after opening a historical batch. TSV is also displayed directly in the app and is not restricted to a file export. No server or screenshot upload is used. If a history database write fails after inference, the current OCR result is still shown and remains shareable; the app separately reports that the history copy was not saved.


### Auction bar bucket color ambiguity

When a downsampled horizontal bucket contains equally high red and green bars, the sample retains the maximum height but reports the color as `NONE`. It does not select one color arbitrarily. A unique highest bar color is retained. This is a conservative ambiguity flag, not a claim that the underlying chart contains no bar.


### Legacy history migration safety

The Demo app imports the previous SharedPreferences history into SQLite in one transaction. Imported rows and a SQLite migration marker commit together; if any row is malformed or an insert fails, the transaction rolls back and the legacy preference is retained for retry. The legacy preference is removed only after the SQLite migration transaction succeeds. If the preference cleanup is interrupted after the SQLite commit, the database marker prevents duplicate imports on the next history read.
