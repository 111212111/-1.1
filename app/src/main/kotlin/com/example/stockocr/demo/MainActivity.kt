package com.example.stockocr.demo

import android.content.Intent
import android.app.AlertDialog
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.example.stockocr.OcrModelProfile
import com.example.stockocr.StockImage
import com.example.stockocr.StockImagePhase
import com.example.stockocr.StockApp
import com.example.stockocr.StockOcrConfig
import com.example.stockocr.StockOcrEngine
import com.example.stockocr.StockOcrBatchResult
import com.example.stockocr.StockOcrResult
import org.json.JSONArray
import org.json.JSONObject
import java.util.Date
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var output: TextView
    private lateinit var progress: ProgressBar
    private lateinit var profiles: RadioGroup
    private var morningImages: List<Uri> = emptyList()
    private var closeImages: List<Uri> = emptyList()
    private var jsonResult: String? = null
    private var tsvResult: String? = null
    private var showingTsv = true

    private val morningImagePicker = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        morningImages = uris
        updateSelectionSummary()
    }

    private val closeImagePicker = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        closeImages = uris
        updateSelectionSummary()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "A 股截图 OCR"
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 20, 24, 20)
        }
        content.addView(TextView(this).apply {
            text = "完全离线处理：早盘东方财富、收盘同花顺可分别识别；每个阶段每只股票 2 张截图，每批 1–10 只股票"
            textSize = 18f
        })
        profiles = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
            addView(radio("Tiny，速度优先", OcrModelProfile.TINY))
            addView(radio("Small，精度优先", OcrModelProfile.SMALL))
            addView(radio("Tiny + 低置信度时 Small 复核", OcrModelProfile.TINY_WITH_SMALL_FALLBACK))
            check(2)
        }
        content.addView(profiles)
        content.addView(Button(this).apply {
            text = "选择早盘东方财富截图（每只股票 2 张）"
            setOnClickListener { morningImagePicker.launch(arrayOf("image/*")) }
        })
        content.addView(Button(this).apply {
            text = "选择收盘同花顺截图（每只股票 2 张）"
            setOnClickListener { closeImagePicker.launch(arrayOf("image/*")) }
        })
        content.addView(Button(this).apply {
            text = "开始识别"
            setOnClickListener { recognizeSelected() }
        })
        content.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(Button(this@MainActivity).apply {
                text = "显示 TSV"
                setOnClickListener { showTsv() }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(Button(this@MainActivity).apply {
                text = "显示 JSON"
                setOnClickListener { showJson() }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        content.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(Button(this@MainActivity).apply {
                text = "分享 TSV"
                setOnClickListener { shareTsv() }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(Button(this@MainActivity).apply {
                text = "分享 JSON"
                setOnClickListener { shareJson() }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        })
        content.addView(Button(this).apply {
            text = "历史识别记录"
            setOnClickListener { showHistory() }
        })
        progress = ProgressBar(this).apply { visibility = ProgressBar.GONE }
        content.addView(progress)
        output = TextView(this).apply {
            text = "识别结果将以 TSV 表格文本显示在这里。"
            textSize = 13f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        content.addView(output, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        val scroll = ScrollView(this).apply { addView(content) }
        setContentView(scroll)
    }

    private fun updateSelectionSummary() {
        val morningStocks = morningImages.size / 2
        val closeStocks = closeImages.size / 2
        output.text = "早盘东方财富：" + morningImages.size + " 张（" + morningStocks + " 只股票）\n" +
            "收盘同花顺：" + closeImages.size + " 张（" + closeStocks + " 只股票）\n" +
            "早盘和收盘可以分开识别；已选择的每个阶段截图数量须为偶数，每阶段最多 10 只股票。"
    }

    private fun radio(label: String, profile: OcrModelProfile) =
        RadioButton(this).apply {
            text = label
            tag = profile
            id = profile.ordinal
        }

    private fun recognizeSelected() {
        if (morningImages.isEmpty() && closeImages.isEmpty()) {
            output.text = "请至少选择一个阶段的截图：早盘东方财富或收盘同花顺。"
            return
        }
        if (morningImages.isNotEmpty() &&
            (morningImages.size % 2 != 0 || morningImages.size / 2 !in 1..10)
        ) {
            output.text = "早盘截图必须为偶数张，每只股票 2 张，最多 10 只股票。"
            return
        }
        if (closeImages.isNotEmpty() &&
            (closeImages.size % 2 != 0 || closeImages.size / 2 !in 1..10)
        ) {
            output.text = "收盘截图必须为偶数张，每只股票 2 张，最多 10 只股票。"
            return
        }
        if (morningImages.size + closeImages.size > 40) {
            output.text = "单批最多识别 40 张截图。"
            return
        }
        progress.visibility = ProgressBar.VISIBLE
        output.text = "正在设备本地识别并按股票代码合并…"
        val inputsToLoad = morningImages.map { it to StockImagePhase.MORNING } +
            closeImages.map { it to StockImagePhase.CLOSE }
        val profile = OcrModelProfile.entries[profiles.checkedRadioButtonId]
        worker.execute {
            var engine: StockOcrEngine? = null
            try {
                val activeEngine = StockOcrEngine.create(
                    this,
                    StockOcrConfig(modelProfile = profile, maximumBatchSize = 40)
                )
                engine = activeEngine
                val imageResults = mutableListOf<StockOcrResult>()
                inputsToLoad.forEachIndexed { index, (uri, phase) ->
                    // Decode, recognize, and release one screenshot at a time.
                    // Keeping a 40-image batch of full-resolution Bitmaps alive
                    // can exhaust memory on ordinary Android phones.
                    val bitmap = contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it)
                    } ?: error("无法读取图片：$uri")
                    try {
                        val source = if (phase == StockImagePhase.MORNING) StockApp.EAST_MONEY else StockApp.TONG_HUASHUN
                        val image = StockImage(
                            id = "$index-${uri.lastPathSegment ?: "image"}",
                            bitmap = bitmap,
                            phase = phase,
                            sourceAppHint = source
                        )
                        imageResults += activeEngine.recognize(listOf(image)).results
                    } finally {
                        if (!bitmap.isRecycled) bitmap.recycle()
                    }
                }
                val batch = StockOcrBatchResult(imageResults)
                val json = batch.toJson()
                val tsv = batch.toTsv()
                // A local history write failure must not discard an otherwise
                // successful OCR batch or misreport inference as failed.
                val historySaved = runCatching {
                    saveHistory(json, tsv, inputsToLoad.size, profile.name)
                }.isSuccess
                runOnUiThread {
                    jsonResult = json
                    tsvResult = tsv
                    showingTsv = true
                    output.text = tsv
                    progress.visibility = ProgressBar.GONE
                    if (!historySaved) {
                        Toast.makeText(
                            this,
                            "识别已完成，但本地历史记录保存失败；当前结果仍可查看和分享。",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            } catch (error: Exception) {
                runOnUiThread {
                    output.text = "识别失败：${error.message ?: error.javaClass.simpleName}"
                    progress.visibility = ProgressBar.GONE
                }
            } finally {
                engine?.close()
            }
        }
    }

    private fun showTsv() {
        val value = tsvResult
        output.text = value ?: "尚无 TSV 结果，请先运行识别。"
        showingTsv = true
    }

    private fun showJson() {
        val value = jsonResult
        output.text = value ?: "尚无 JSON 结果，请先运行识别。"
        showingTsv = false
    }

    private val historyDatabase by lazy { OcrHistoryDatabase(this) }

    private fun historyRecords(): JSONArray {
        val preferences = getSharedPreferences("stock_ocr_history", MODE_PRIVATE)
        if (!preferences.getBoolean("sqlite_migrated", false)) {
            // Do not swallow malformed JSON or row-level migration failures:
            // the legacy preference must remain intact until SQLite commits.
            val legacyJson = preferences.getString("records", null)
            val legacy = if (legacyJson.isNullOrBlank()) JSONArray() else JSONArray(legacyJson)
            historyDatabase.migrateLegacy(legacy)

            // SQLite owns the authoritative migration marker. If this preference
            // commit is interrupted, the next read sees the SQLite marker and
            // safely completes cleanup without inserting duplicate rows.
            preferences.edit()
                .putBoolean("sqlite_migrated", true)
                .remove("records")
                .commit()
        }
        return historyDatabase.readAll()
    }

    private fun summarize(json: String): JSONObject {
        val root = JSONObject(json)
        val results = root.optJSONArray("results") ?: JSONArray()
        val stocks = root.optJSONArray("stocks")
        val names = mutableListOf<String>()
        val sources = linkedSetOf<String>()
        var warnings = 0
        var confidenceTotal = 0.0
        var elapsedTotal = 0L
        val summaryItems = stocks ?: results
        for (i in 0 until summaryItems.length()) {
            val item = summaryItems.optJSONObject(i) ?: continue
            val fields = item.optJSONObject("fields") ?: JSONObject()
            val name = item.optString("stockName").takeUnless { it.isBlank() || it == "null" }
                ?: fields.optString("stockName").takeUnless { it.isBlank() || it == "null" } ?: "未识别名称"
            val code = item.optString("stockCode").takeUnless { it.isBlank() || it == "null" }
                ?: fields.optString("stockCode").takeUnless { it.isBlank() || it == "null" } ?: "代码缺失"
            names += "$name($code)"
        }
        for (i in 0 until results.length()) {
            val item = results.optJSONObject(i) ?: continue
            sources += when (item.optString("sourceApp")) {
                "TONG_HUASHUN" -> "同花顺"
                "EAST_MONEY" -> "东方财富"
                else -> "来源待识别"
            }
            warnings += item.optJSONArray("warnings")?.length() ?: 0
            confidenceTotal += item.optDouble("confidence", 0.0)
            elapsedTotal += item.optLong("elapsedMs", 0L)
        }
        if (stocks != null) sources.clear().also { sources += "东方财富早盘 / 同花顺收盘" }
        return JSONObject()
            .put("stockSummary", names.joinToString("、"))
            .put("sourceSummary", sources.joinToString(" / "))
            .put("warningCount", warnings)
            .put("averageConfidence", if (results.length() > 0) confidenceTotal / results.length() else 0.0)
            .put("elapsedMs", elapsedTotal)
    }

    private fun saveHistory(json: String, tsv: String, imageCount: Int, modelProfile: String) {
        val summary = summarize(json)
        val record = JSONObject()
            .put("time", System.currentTimeMillis())
            .put("imageCount", imageCount)
            .put("modelProfile", modelProfile)
            .put("json", json)
            .put("tsv", tsv)
            .put("stockSummary", summary.optString("stockSummary"))
            .put("sourceSummary", summary.optString("sourceSummary"))
            .put("warningCount", summary.optInt("warningCount"))
            .put("averageConfidence", summary.optDouble("averageConfidence"))
            .put("elapsedMs", summary.optLong("elapsedMs"))
        historyDatabase.save(record)
    }

    private fun showHistory() {
        val records = runCatching { historyRecords() }.getOrElse { error ->
            output.text = "历史记录读取或迁移失败，旧版记录未主动清除：${error.message ?: error.javaClass.simpleName}"
            return
        }
        if (records.length() == 0) {
            output.text = "暂无历史识别记录。完成一次识别后会自动保存。"
            return
        }
        val items = Array(records.length()) { index ->
            val item = records.getJSONObject(index)
            val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(item.getLong("time")))
            val confidence = "%.1f%%".format(Locale.getDefault(), item.optDouble("averageConfidence") * 100)
            val legacySummary = if (item.has("stockSummary")) JSONObject() else summarize(item.optString("json", "{}"))
            val stockSummary = item.optString("stockSummary", legacySummary.optString("stockSummary", "股票信息未记录"))
            val source = item.optString("sourceSummary", legacySummary.optString("sourceSummary", "来源未知"))
            val warningCount = item.optInt("warningCount", legacySummary.optInt("warningCount"))
            "$time\n$source · ${item.optInt("imageCount")} 张 · 置信度 $confidence\n$stockSummary\n警告 $warningCount 条 · 耗时 ${item.optLong("elapsedMs")} ms"
        }
        AlertDialog.Builder(this).setTitle("历史识别记录（最近 100 次）")
            .setItems(items) { _, which -> showHistoryRecord(records.getJSONObject(which)) }
            .setNegativeButton("关闭", null)
            .setNeutralButton("清空记录") { _, _ ->
                historyDatabase.clear()
                output.text = "历史记录已清空。"
            }
            .show()
    }

    private fun showHistoryRecord(record: JSONObject) {
        jsonResult = record.optString("json")
        tsvResult = record.optString("tsv")
        showingTsv = true
        output.text = tsvResult.orEmpty()
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(record.optLong("time")))
        val legacySummary = if (record.has("stockSummary")) JSONObject() else summarize(record.optString("json", "{}"))
        val details = buildString {
            append("识别时间：" + time + "\n")
            append("截图数量：" + record.optInt("imageCount") + " 张\n")
            append("模型配置：" + record.optString("modelProfile", "历史版本") + "\n")
            append("来源：" + record.optString("sourceSummary", legacySummary.optString("sourceSummary", "来源未知")) + "\n")
            append("股票：" + record.optString("stockSummary", legacySummary.optString("stockSummary", "股票信息未记录")) + "\n")
            append("平均置信度：%.1f%%\n".format(Locale.getDefault(), record.optDouble("averageConfidence", legacySummary.optDouble("averageConfidence")) * 100))
            append("总识别耗时：" + record.optLong("elapsedMs", legacySummary.optLong("elapsedMs")) + " ms\n")
            append("警告数量：" + record.optInt("warningCount", legacySummary.optInt("warningCount")) + " 条\n\n")
            append("可查看本批每只股票的36字段结果，以及每张截图的识别文本、置信度、模型复核和竞价曲线覆盖情况。")
        }
        AlertDialog.Builder(this).setTitle("历史识别批次详情")
            .setMessage(details)
            .setPositiveButton("查看36字段") { _, _ -> showHistoryStockFields(record) }
            .setNeutralButton("逐图识别详情") { _, _ -> showHistoryImageList(record) }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun showHistoryStockFields(record: JSONObject) {
        val rows = record.optString("tsv").lineSequence().filter { it.isNotBlank() }.toList()
        if (rows.size < 2) {
            AlertDialog.Builder(this).setTitle("历史字段详情")
                .setMessage("该批次没有可读取的TSV字段记录。")
                .setPositiveButton("关闭", null).show()
            return
        }
        val headers = rows.first().split('\t')
        val stockRows = rows.drop(1).map { it.split('\t') }
        val labels = stockRows.map { values ->
            val name = values.getOrNull(1).orEmpty().ifBlank { "未识别名称" }
            val code = values.getOrNull(2).orEmpty().ifBlank { "代码缺失" }
            name + "（" + code + "）"
        }.toTypedArray()
        AlertDialog.Builder(this).setTitle("选择股票查看36字段")
            .setItems(labels) { _, which ->
                val values = stockRows[which]
                val body = headers.mapIndexed { index, header ->
                    val value = values.getOrNull(index).orEmpty().ifBlank { "空（未识别或不由OCR填写）" }
                    header + "：" + value
                }.joinToString("\n")
                showScrollableDialog(labels[which], body)
            }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun showHistoryImageList(record: JSONObject) {
        val root = runCatching { JSONObject(record.optString("json", "{}")) }.getOrElse { JSONObject() }
        val results = root.optJSONArray("results") ?: JSONArray()
        if (results.length() == 0) {
            AlertDialog.Builder(this).setTitle("逐图识别详情")
                .setMessage("该历史批次没有逐图识别结果。")
                .setPositiveButton("关闭", null).show()
            return
        }
        val images = Array(results.length()) { index -> results.getJSONObject(index) }
        val labels = Array(results.length()) { index ->
            val item = images[index]
            val phase = if (item.optString("phase") == "MORNING") "早盘" else "收盘"
            val app = when (item.optString("sourceApp")) {
                "EAST_MONEY" -> "东方财富"
                "TONG_HUASHUN" -> "同花顺"
                else -> "来源待识别"
            }
            val confidence = "%.1f%%".format(Locale.getDefault(), item.optDouble("confidence") * 100)
            phase + " · " + app + " · 置信度 " + confidence + " · " + item.optLong("elapsedMs") + " ms"
        }
        AlertDialog.Builder(this).setTitle("逐张截图识别记录（" + results.length() + "张）")
            .setItems(labels) { _, which -> showHistoryImageDetail(images[which]) }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun showHistoryImageDetail(item: JSONObject) {
        val image = item.optJSONObject("image") ?: JSONObject()
        val fields = item.optJSONObject("fields") ?: JSONObject()
        val detections = item.optJSONArray("detections") ?: JSONArray()
        val warnings = item.optJSONArray("warnings") ?: JSONArray()
        val chart = item.optJSONObject("auctionChart")
        val chartWarnings = chart?.optJSONArray("warnings") ?: JSONArray()
        val chartWarningSet = (0 until chartWarnings.length()).map { chartWarnings.optString(it) }.toSet()
        val uniqueWarnings = (0 until warnings.length()).map { warnings.optString(it) }.distinct()
        val body = buildString {
            append("截图：" + item.optString("id") + "\n")
            append("阶段：" + item.optString("phase") + "\n")
            append("来源：" + item.optString("sourceApp") + "\n")
            append("尺寸：" + image.optInt("width") + " × " + image.optInt("height") + "\n")
            append("置信度：%.1f%%\n".format(Locale.getDefault(), item.optDouble("confidence") * 100))
            append("是否使用Small复核：" + (if (item.optBoolean("usedFallbackModel")) "是" else "否") + "\n")
            append("识别耗时：" + item.optLong("elapsedMs") + " ms\n\n")
            append("字段提取：\n")
            val keys = fields.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = fields.opt(key)
                if (value != null && value != JSONObject.NULL && value.toString().isNotBlank()) {
                    append(key + "：" + value + "\n")
                }
            }
            append("\n识别文本框（" + detections.length() + "个）：\n")
            for (index in 0 until detections.length()) {
                val detection = detections.optJSONObject(index) ?: continue
                append(detection.optString("text") + "  [" + detection.optString("region") + ", ")
                append("%.2f".format(Locale.getDefault(), detection.optDouble("confidence")))
                append("]\n")
            }
            if (chart != null) {
                append("\n集合竞价曲线：采样点 " + (chart.optJSONArray("samples")?.length() ?: 0) + "，")
                append("曲线覆盖率 %.1f%%，红绿柱覆盖率 %.1f%%\n".format(
                    Locale.getDefault(), chart.optDouble("lineCoverage") * 100,
                    chart.optDouble("barCoverage") * 100
                ))
                val samples = chart.optJSONArray("samples") ?: JSONArray()
                if (samples.length() > 0) {
                    append("曲线采样（横轴 x；纵轴 y，0 为顶部、1 为底部）：\n")
                    val previewCount = minOf(16, samples.length())
                    val indices = (0 until previewCount).map { index ->
                        if (previewCount == 1) 0 else index * (samples.length() - 1) / (previewCount - 1)
                    }
                    indices.forEach { sampleIndex ->
                        val sample = samples.optJSONObject(sampleIndex) ?: return@forEach
                        val lineY = if (sample.isNull("lineY")) "缺失" else
                            "%.3f".format(Locale.getDefault(), sample.optDouble("lineY"))
                        append("x=%.3f  y=%s  柱高=%.3f  柱色=%s\n".format(
                            Locale.getDefault(), sample.optDouble("x"), lineY,
                            sample.optDouble("barHeight"), sample.optString("barColor")
                        ))
                    }
                }
                for (index in 0 until chartWarnings.length()) {
                    append("曲线提示：" + chartWarnings.optString(index) + "\n")
                }
            }
            val nonChartWarnings = uniqueWarnings.filterNot { it in chartWarningSet }
            append("\n识别警告（" + nonChartWarnings.size + "条）：\n")
            nonChartWarnings.forEach { append("• " + it + "\n") }
        }
        showScrollableDialog("单张截图识别详情", body)
    }

    private fun showScrollableDialog(title: String, body: String) {
        val textView = TextView(this).apply {
            text = body
            textSize = 14f
            setTextIsSelectable(true)
            setPadding(32, 20, 32, 20)
        }
        val scroll = ScrollView(this).apply {
            addView(textView, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (resources.displayMetrics.heightPixels * 0.65f).toInt()
            )
        }
        AlertDialog.Builder(this).setTitle(title)
            .setView(scroll)
            .setPositiveButton("关闭", null)
            .show()
    }

    private fun shareTsv() {
        val tsv = tsvResult ?: run {
            output.text = "尚无 TSV 结果，请先运行识别或打开一条历史记录。"
            return
        }
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/tab-separated-values"
            putExtra(Intent.EXTRA_TEXT, tsv)
        }
        startActivity(Intent.createChooser(shareIntent, "分享 OCR TSV"))
    }

    private fun shareJson() {
        val json = jsonResult ?: run {
            output.text = "尚无 JSON 结果，请先运行识别或打开一条历史记录。"
            return
        }
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_TEXT, json)
        }
        startActivity(Intent.createChooser(shareIntent, "分享 OCR JSON"))
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
