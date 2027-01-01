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
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.example.stockocr.OcrModelProfile
import com.example.stockocr.StockImage
import com.example.stockocr.StockImagePhase
import com.example.stockocr.StockApp
import com.example.stockocr.StockOcrConfig
import com.example.stockocr.StockOcrEngine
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
            text = "完全离线处理 1–10 只股票：每只股票早盘东方财富 2 张、收盘同花顺 2 张"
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
        content.addView(Button(this).apply {
            text = "分享 JSON"
            setOnClickListener { shareJson() }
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
        output.text = "早盘东方财富：${morningImages.size} 张（每只股票 2 张）\\n" +
            "收盘同花顺：${closeImages.size} 张（每只股票 2 张）\\n" +
            "两组数量必须相同，且各自为偶数；最多 10 只股票、共 40 张。"
    }

    private fun radio(label: String, profile: OcrModelProfile) =
        RadioButton(this).apply {
            text = label
            tag = profile
            id = profile.ordinal
        }

    private fun recognizeSelected() {
        if (morningImages.isEmpty() || closeImages.isEmpty()) {
            output.text = "请分别选择早盘东方财富截图和收盘同花顺截图。"
            return
        }
        if (morningImages.size != closeImages.size ||
            morningImages.size % 2 != 0 || closeImages.size % 2 != 0
        ) {
            output.text = "截图数量不匹配：每只股票需要早盘 2 张、收盘 2 张。两组数量必须相同且均为偶数。"
            return
        }
        if (morningImages.size / 2 !in 1..10) {
            output.text = "每批支持 1–10 只股票，每只股票共 4 张截图。"
            return
        }
        progress.visibility = ProgressBar.VISIBLE
        output.text = "正在设备本地识别并按股票代码合并…"
        val inputsToLoad = morningImages.map { it to StockImagePhase.MORNING } +
            closeImages.map { it to StockImagePhase.CLOSE }
        val profile = OcrModelProfile.entries[profiles.checkedRadioButtonId]
        worker.execute {
            val inputs = mutableListOf<StockImage>()
            var engine: StockOcrEngine? = null
            try {
                inputsToLoad.forEachIndexed { index, (uri, phase) ->
                    val bitmap = contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it)
                    } ?: error("无法读取图片：$uri")
                    val source = if (phase == StockImagePhase.MORNING) StockApp.EAST_MONEY else StockApp.TONG_HUASHUN
                    inputs += StockImage(
                        id = "$index-${uri.lastPathSegment ?: "image"}",
                        bitmap = bitmap,
                        phase = phase,
                        sourceAppHint = source
                    )
                }
                val activeEngine = StockOcrEngine.create(
                    this,
                    StockOcrConfig(modelProfile = profile, maximumBatchSize = 40)
                )
                engine = activeEngine
                val batch = activeEngine.recognize(inputs)
                val json = batch.toJson()
                val tsv = batch.toTsv()
                runOnUiThread {
                    jsonResult = json
                    tsvResult = tsv
                    showingTsv = true
                    saveHistory(json, tsv, inputs.size)
                    output.text = tsv
                    progress.visibility = ProgressBar.GONE
                }
            } catch (error: Exception) {
                runOnUiThread {
                    output.text = "识别失败：${error.message ?: error.javaClass.simpleName}"
                    progress.visibility = ProgressBar.GONE
                }
            } finally {
                engine?.close()
                inputs.forEach { if (!it.bitmap.isRecycled) it.bitmap.recycle() }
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

    private fun historyStore() = getSharedPreferences("stock_ocr_history", MODE_PRIVATE)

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

    private fun saveHistory(json: String, tsv: String, imageCount: Int) {
        val store = historyStore()
        val records = runCatching { JSONArray(store.getString("records", "[]")) }.getOrElse { JSONArray() }
        val summary = summarize(json)
        val record = JSONObject()
            .put("time", System.currentTimeMillis())
            .put("imageCount", imageCount)
            .put("json", json)
            .put("tsv", tsv)
            .put("stockSummary", summary.optString("stockSummary"))
            .put("sourceSummary", summary.optString("sourceSummary"))
            .put("warningCount", summary.optInt("warningCount"))
            .put("averageConfidence", summary.optDouble("averageConfidence"))
            .put("elapsedMs", summary.optLong("elapsedMs"))
        val updated = JSONArray().apply {
            put(record)
            for (index in 0 until minOf(records.length(), 99)) put(records.getJSONObject(index))
        }
        store.edit().putString("records", updated.toString()).apply()
    }

    private fun showHistory() {
        val records = runCatching { JSONArray(historyStore().getString("records", "[]")) }.getOrElse { JSONArray() }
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
            "$time\\n$source · ${item.optInt("imageCount")} 张 · 置信度 $confidence\\n$stockSummary\\n警告 $warningCount 条 · 耗时 ${item.optLong("elapsedMs")} ms"
        }
        AlertDialog.Builder(this).setTitle("历史识别记录（最近 100 次）")
            .setItems(items) { _, which -> showHistoryRecord(records.getJSONObject(which)) }
            .setNegativeButton("关闭", null)
            .setNeutralButton("清空记录") { _, _ ->
                historyStore().edit().remove("records").apply()
                output.text = "历史记录已清空。"
            }
            .show()
    }

    private fun showHistoryRecord(record: JSONObject) {
        jsonResult = record.optString("json")
        tsvResult = record.optString("tsv")
        showingTsv = true
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(record.optLong("time")))
        val legacySummary = if (record.has("stockSummary")) JSONObject() else summarize(record.optString("json", "{}"))
        val details = buildString {
            append("识别时间：$time\\n")
            append("截图数量：${record.optInt("imageCount")}\\n")
            append("来源：${record.optString("sourceSummary", legacySummary.optString("sourceSummary", "来源未知"))}\\n")
            append("股票：${record.optString("stockSummary", legacySummary.optString("stockSummary", "股票信息未记录"))}\\n")
            append("平均置信度：%.1f%%\\n".format(Locale.getDefault(), record.optDouble("averageConfidence", legacySummary.optDouble("averageConfidence")) * 100))
            append("识别耗时：${record.optLong("elapsedMs", legacySummary.optLong("elapsedMs"))} ms\\n")
            append("警告数量：${record.optInt("warningCount", legacySummary.optInt("warningCount"))}\\n\\n")
            append("下方主界面可切换显示 TSV / JSON。")
        }
        output.text = tsvResult
        AlertDialog.Builder(this).setTitle("历史识别详情")
            .setMessage(details)
            .setPositiveButton("显示 TSV") { _, _ -> showTsv() }
            .setNeutralButton("显示 JSON") { _, _ -> showJson() }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun shareJson() {
        val json = jsonResult ?: run {
            output.text = "尚无 JSON 结果，请先运行识别。"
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
