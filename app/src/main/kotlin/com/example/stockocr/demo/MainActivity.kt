package com.example.stockocr.demo

import android.content.Intent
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
import com.example.stockocr.StockOcrConfig
import com.example.stockocr.StockOcrEngine
import java.io.OutputStreamWriter
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var output: TextView
    private lateinit var progress: ProgressBar
    private lateinit var profiles: RadioGroup
    private var selectedImages: List<Uri> = emptyList()
    private var jsonResult: String? = null
    private var tsvResult: String? = null

    private val tsvSaver = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/tab-separated-values")
    ) { uri ->
        val content = tsvResult
        if (uri != null && content != null) {
            runCatching {
                contentResolver.openOutputStream(uri)?.use { stream ->
                    OutputStreamWriter(stream, Charsets.UTF_8).use { it.write(content) }
                } ?: error("无法创建 TSV 文件")
            }.onSuccess {
                output.text = "TSV 文件已保存。"
            }.onFailure { error ->
                output.text = "TSV 保存失败：${error.message}"
            }
        }
    }

    private val imagePicker = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        selectedImages = uris.take(10)
        output.text = if (uris.size > 10) {
            "已选 ${uris.size} 张，只处理前 10 张。\n点击「开始识别」执行本地 OCR。"
        } else {
            "已选 ${uris.size} 张。\n点击「开始识别」执行本地 OCR。"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "A 股截图 OCR"
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 20, 24, 20)
        }
        content.addView(TextView(this).apply {
            text = "完全离线处理 1–10 张同花顺 / 东方财富截图"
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
            text = "选择截图（最多 10 张）"
            setOnClickListener { imagePicker.launch(arrayOf("image/*")) }
        })
        content.addView(Button(this).apply {
            text = "开始识别"
            setOnClickListener { recognizeSelected() }
        })
        content.addView(Button(this).apply {
            text = "导出 / 分享 JSON"
            setOnClickListener { shareJson() }
        })
        content.addView(Button(this).apply {
            text = "保存 36 列 TSV 文件"
            setOnClickListener { saveTsv() }
        })
        progress = ProgressBar(this).apply { visibility = ProgressBar.GONE }
        content.addView(progress)
        output = TextView(this).apply {
            text = "识别结果将显示在这里。"
            textSize = 14f
            setTextIsSelectable(true)
        }
        content.addView(output, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        val scroll = ScrollView(this).apply { addView(content) }
        setContentView(scroll)
    }

    private fun radio(label: String, profile: OcrModelProfile) =
        RadioButton(this).apply {
            text = label
            tag = profile
            id = profile.ordinal
        }

    private fun recognizeSelected() {
        if (selectedImages.isEmpty()) {
            output.text = "请先选择至少一张截图。"
            return
        }
        progress.visibility = ProgressBar.VISIBLE
        output.text = "正在设备本地识别…"
        val uris = selectedImages.toList()
        val profile = OcrModelProfile.entries[profiles.checkedRadioButtonId]
        worker.execute {
            val inputs = mutableListOf<StockImage>()
            var engine: StockOcrEngine? = null
            try {
                uris.forEachIndexed { index, uri ->
                    val bitmap = contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it)
                    }
                        ?: error("无法读取图片：$uri")
                    inputs += StockImage("$index-${uri.lastPathSegment ?: "image"}", bitmap)
                }
                val activeEngine = StockOcrEngine.create(this, StockOcrConfig(modelProfile = profile))
                engine = activeEngine
                val batch = activeEngine.recognize(inputs)
                val json = batch.toJson()
                val tsv = batch.toTsv()
                runOnUiThread {
                    jsonResult = json
                    tsvResult = tsv
                    output.text = json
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

    private fun saveTsv() {
        if (tsvResult == null) {
            output.text = "尚无 TSV 结果，请先运行识别。"
            return
        }
        tsvSaver.launch("stock_ocr_36_fields.tsv")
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
        startActivity(Intent.createChooser(shareIntent, "导出 OCR JSON"))
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
