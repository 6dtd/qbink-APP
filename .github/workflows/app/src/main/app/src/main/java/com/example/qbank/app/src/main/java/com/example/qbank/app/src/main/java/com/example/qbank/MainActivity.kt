package com.example.qbank

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.qbank.databinding.ActivityMainBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

class MainActivity : AppCompatActivity() {
    private lateinit var b: ActivityMainBinding
    private val repo by lazy { (application as App).repo }

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { importFile(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        refreshCount()

        b.btnImport.setOnClickListener {
            picker.launch(arrayOf("text/plain", "application/json", "*/*"))
        }

        b.btnFloat.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
                Toast.makeText(this, "请开启悬浮窗权限后返回", Toast.LENGTH_LONG).show()
            } else {
                startForegroundService(Intent(this, FloatWindowService::class.java))
                moveTaskToBack(true)
            }
        }

        b.btnClear.setOnClickListener {
            lifecycleScope.launch(Dispatchers.IO) {
                repo.clear()
                withContext(Dispatchers.Main) { refreshCount() }
            }
        }
    }

    private fun refreshCount() {
        lifecycleScope.launch(Dispatchers.IO) {
            val c = repo.count()
            withContext(Dispatchers.Main) { b.tvCount.text = "题库：$c 题" }
        }
    }

    private fun importFile(uri: Uri) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val text = contentResolver.openInputStream(uri)
                    ?.bufferedReader()?.use { it.readText() } ?: return@launch
                val list = parse(text)
                if (list.isEmpty()) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(this@MainActivity, "没解析到题目", Toast.LENGTH_LONG).show()
                    }
                    return@launch
                }
                repo.import(list)
                withContext(Dispatchers.Main) {
                    refreshCount()
                    Toast.makeText(this@MainActivity, "已导入 ${list.size} 题", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "失败：${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun parse(text: String): List<Question> {
        val t = text.trim()
        return if (t.startsWith("[")) parseJson(t) else parseTxt(t)
    }

    private fun parseJson(t: String): List<Question> {
        val arr = JSONArray(t)
        val out = ArrayList<Question>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val q = o.optString("q").ifEmpty { o.optString("question") }
            val a = o.optString("a").ifEmpty { o.optString("answer") }
            if (q.isNotBlank()) out.add(Question(question = q.trim(), answer = a.trim(), norm = normalize(q)))
        }
        return out
    }

    private fun parseTxt(t: String): List<Question> {
        val out = ArrayList<Question>()
        t.lines().forEach { line ->
            val l = line.trim()
            if (l.isEmpty()) return@forEach
            val parts = l.split("|", "\t", limit = 2)
            if (parts.size == 2 && parts[0].isNotBlank()) {
                out.add(
                    Question(
                        question = parts[0].trim(),
                        answer = parts[1].trim(),
                        norm = normalize(parts[0].trim())
                    )
                )
            }
        }
        return out
    }
}
