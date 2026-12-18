package com.example.qbank

import android.app.*
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.example.qbank.databinding.WindowFloatBinding
import kotlinx.coroutines.*

class FloatWindowService : Service() {
    private lateinit var wm: WindowManager
    private lateinit var b: WindowFloatBinding
    private lateinit var params: WindowManager.LayoutParams
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val repo by lazy { (application as App).repo }

    private lateinit var clipboard: ClipboardManager
    private var lastClip = ""
    private var autoSearch = true

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
        if (!autoSearch) return@OnPrimaryClipChangedListener
        val text = clipboard.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        if (text.isBlank() || text == lastClip) return@OnPrimaryClipChangedListener
        lastClip = text
        b.etInput.setText(text)
        b.body.visibility = View.VISIBLE
        b.btnMin.text = "收起"
        doSearch(text, autoPopup = true)
    }

    override fun onCreate() {
        super.onCreate()
        startForegroundCompat()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        b = WindowFloatBinding.inflate(LayoutInflater.from(this))
        setupWindow()
        setupActions()
        startClipboardWatch()
    }

    private fun startClipboardWatch() {
        clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.addPrimaryClipChangedListener(clipListener)
    }

    private fun startForegroundCompat() {
        val ch = NotificationChannel("float", "悬浮窗", NotificationManager.IMPORTANCE_LOW)
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(ch)
        val n = NotificationCompat.Builder(this, "float")
            .setSmallIcon(android.R.drawable.ic_menu_search)
            .setContentTitle("题库搜题")
            .setContentText("自动监听剪贴板中")
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
    }

    private fun setupWindow() {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            WindowManager.LayoutParams.TYPE_PHONE

        params = WindowManager.LayoutParams(
            (resources.displayMetrics.density * 320).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 100
            y = 200
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }

        wm.addView(b.root, params)

        b.tvTitle.setOnTouchListener(object : View.OnTouchListener {
            var downX = 0f; var downY = 0f; var px = 0; var py = 0
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = e.rawX; downY = e.rawY
                        px = params.x; py = params.y
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = px + (e.rawX - downX).toInt()
                        params.y = py + (e.rawY - downY).toInt()
                        wm.updateViewLayout(b.root, params)
                        return true
                    }
                }
                return false
            }
        })
    }

    private fun setupActions() {
        b.btnSearch.setOnClickListener { doSearch(b.etInput.text.toString()) }

        b.btnPaste.setOnClickListener {
            val text = clipboard.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
            b.etInput.setText(text)
            doSearch(text)
        }

        b.btnClose.setOnClickListener { stopSelf() }

        b.btnMin.setOnClickListener {
            if (b.body.visibility == View.VISIBLE) {
                b.body.visibility = View.GONE
                b.btnMin.text = "展开"
            } else {
                b.body.visibility = View.VISIBLE
                b.btnMin.text = "收起"
            }
        }

        b.cbAuto.setOnCheckedChangeListener { _, checked -> autoSearch = checked }
        b.cbAuto.isChecked = true
    }

    private fun doSearch(q: String, autoPopup: Boolean = false) {
        if (q.isBlank()) {
            if (!autoPopup) Toast.makeText(this, "先输入题目", Toast.LENGTH_SHORT).show()
            return
        }
        b.tvResult.text = "搜索中…"
        scope.launch {
            val res = withContext(Dispatchers.IO) { repo.search(q) }
            if (res.isEmpty()) {
                b.tvResult.text = "没有匹配的题目"
                if (autoPopup) {
                    Toast.makeText(this@FloatWindowService, "未找到匹配", Toast.LENGTH_SHORT).show()
                }
            } else {
                b.tvResult.text = res.joinToString("\n\n") { "【题】${it.question}\n【答】${it.answer}" }
                if (autoPopup) {
                    Toast.makeText(
                        this@FloatWindowService,
                        "答案：${res.first().answer}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        try { clipboard.removePrimaryClipChangedListener(clipListener) } catch (_: Exception) {}
        try { wm.removeView(b.root) } catch (_: Exception) {}
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
