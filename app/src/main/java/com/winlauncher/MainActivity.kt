package com.winlauncher

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AppItem(val label: String, val pkg: String, val icon: Drawable)

class WinLogo(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(0, 164, 239) }
    override fun onDraw(canvas: Canvas) {
        val s = minOf(width, height) * 0.38f
        val gap = s * 0.1f
        val x0 = (width - (2 * s + gap)) / 2f
        val y0 = (height - (2 * s + gap)) / 2f
        for (i in 0..1) for (j in 0..1) {
            val l = x0 + i * (s + gap)
            val t = y0 + j * (s + gap)
            canvas.drawRect(l, t, l + s, t + s, p)
        }
    }
}

class MainActivity : Activity() {

    private val PICK_IMAGE = 101
    private lateinit var prefs: SharedPreferences
    private lateinit var root: FrameLayout
    private lateinit var wallpaper: ImageView
    private lateinit var taskbar: FrameLayout
    private lateinit var buttons: LinearLayout
    private lateinit var clock: TextView
    private lateinit var startMenu: LinearLayout
    private lateinit var search: EditText
    private lateinit var appList: ListView
    private var allApps: List<AppItem> = emptyList()
    private var shownApps: List<AppItem> = emptyList()
    private val handler = Handler(Looper.getMainLooper())

    private val gradients = listOf(
        "Windows 11 Bloom" to intArrayOf(Color.parseColor("#0A1F5C"), Color.parseColor("#1565C0"), Color.parseColor("#64B5F6")),
        "Windows 10 Hero" to intArrayOf(Color.parseColor("#003A70"), Color.parseColor("#0078D7"), Color.parseColor("#5CC1FF")),
        "Dark Night" to intArrayOf(Color.parseColor("#0F0F14"), Color.parseColor("#1B1B2F"), Color.parseColor("#3A3A5C")),
        "Purple Sunset" to intArrayOf(Color.parseColor("#2D0A4E"), Color.parseColor("#8E24AA"), Color.parseColor("#FF8A65")),
        "Green Forest" to intArrayOf(Color.parseColor("#06251C"), Color.parseColor("#0B6E4F"), Color.parseColor("#7BD389"))
    )

    private val tick = object : Runnable {
        override fun run() {
            clock.text = SimpleDateFormat("h:mm a\nM/d/yyyy", Locale.US).format(Date())
            handler.postDelayed(this, 15000)
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("win", MODE_PRIVATE)

        root = FrameLayout(this)
        wallpaper = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setOnClickListener { hideStart() }
            setOnLongClickListener { showDesktopMenu(); true }
        }
        root.addView(wallpaper, FrameLayout.LayoutParams(-1, -1))

        val icons = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START)
        icons.setMargins(dp(24), dp(16), 0, 0)
        root.addView(buildDesktopIcons(), icons)

        buildStartMenu()
        root.addView(startMenu)
        buildTaskbar()
        root.addView(taskbar)

        setContentView(root)
        hideBars()
        applyWallpaper()
        applyStyle()
    }

    override fun onResume() {
        super.onResume()
        loadApps()
        filterApps(search.text.toString())
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        hideStart()
    }

    override fun onBackPressed() {
        hideStart()
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    private fun hideBars() {
        val c = WindowInsetsControllerCompat(window, window.decorView)
        c.hide(WindowInsetsCompat.Type.systemBars())
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    // ---------- Apps ----------
    private fun loadApps() {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val list = packageManager.queryIntentActivities(intent, 0)
        allApps = list
            .filter { it.activityInfo.packageName != packageName }
            .map { AppItem(it.loadLabel(packageManager).toString(), it.activityInfo.packageName, it.loadIcon(packageManager)) }
            .sortedBy { it.label.lowercase() }
    }

    private fun filterApps(q: String) {
        shownApps = if (q.isBlank()) allApps else allApps.filter { it.label.contains(q.trim(), ignoreCase = true) }
        (appList.adapter as BaseAdapter).notifyDataSetChanged()
    }

    private fun launch(app: AppItem) {
        val i = packageManager.getLaunchIntentForPackage(app.pkg)
        hideStart()
        if (i != null) startActivity(i)
    }

    // ---------- Desktop ----------
    private fun buildDesktopIcons(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun item(emoji: String, name: String, action: () -> Unit) {
            val v = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(8), dp(6), dp(8), dp(6))
                setOnClickListener { hideStart(); action() }
            }
            v.addView(TextView(this).apply { text = emoji; textSize = 28f; gravity = Gravity.CENTER })
            v.addView(TextView(this).apply {
                text = name
                textSize = 11f
                setTextColor(Color.WHITE)
                setShadowLayer(4f, 0f, 1f, Color.BLACK)
                gravity = Gravity.CENTER
            })
            col.addView(v, LinearLayout.LayoutParams(dp(76), -2))
        }
        item("⚙️", "Settings") { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        item("🖼️", "Wallpaper") { showWallpaperDialog() }
        return col
    }

    private fun showDesktopMenu() {
        hideStart()
        val items = arrayOf("🖼️ Change wallpaper", "🪟 Switch Windows 10 / 11", "⚙️ Settings")
        AlertDialog.Builder(this).setItems(items) { _, w ->
            when (w) {
                0 -> showWallpaperDialog()
                1 -> toggleStyle()
                2 -> startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }.show()
    }

    // ---------- Taskbar ----------
    private fun buildTaskbar() {
        taskbar = FrameLayout(this)
        buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        taskbar.addView(buttons, FrameLayout.LayoutParams(-2, -1))
        clock = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 11f
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(16), 0)
        }
        taskbar.addView(clock, FrameLayout.LayoutParams(-2, -1, Gravity.END))
        handler.post(tick)
    }

    // ---------- Start menu ----------
    private fun buildStartMenu() {
        startMenu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(14), dp(14), dp(14), dp(8))
        }
        search = EditText(this).apply {
            hint = "Type here to search"
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
            setSingleLine()
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setPadding(dp(12), 0, dp(12), 0)
            background = GradientDrawable().apply {
                setColor(Color.argb(90, 255, 255, 255))
                cornerRadius = dp(8).toFloat()
            }
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) { filterApps(s?.toString() ?: "") }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        appList = ListView(this).apply {
            divider = null
            adapter = object : BaseAdapter() {
                override fun getCount(): Int = shownApps.size
                override fun getItem(position: Int): Any = shownApps[position]
                override fun getItemId(position: Int): Long = position.toLong()
                override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                    val app = shownApps[position]
                    val row = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(8), dp(6), dp(8), dp(6))
                    }
                    row.addView(ImageView(this@MainActivity).apply { setImageDrawable(app.icon) }, LinearLayout.LayoutParams(dp(34), dp(34)))
                    row.addView(TextView(this@MainActivity).apply {
                        text = app.label
                        setTextColor(Color.WHITE)
                        textSize = 14f
                        setPadding(dp(12), 0, 0, 0)
                    })
                    return row
                }
            }
            setOnItemClickListener { _, _, pos, _ -> launch(shownApps[pos]) }
        }
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, 0)
        }
        fun fbtn(t: String, a: () -> Unit) {
            footer.addView(TextView(this).apply {
                text = t
                textSize = 12f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(8), dp(6), dp(8))
                setOnClickListener { a() }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        fbtn("⚙️ Settings") { hideStart(); startActivity(Intent(Settings.ACTION_SETTINGS)) }
        fbtn("🖼️ Wallpaper") { hideStart(); showWallpaperDialog() }
        fbtn("🪟 Win 10/11") { toggleStyle() }

        startMenu.addView(search, LinearLayout.LayoutParams(-1, dp(42)))
        startMenu.addView(appList, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(8) })
        startMenu.addView(footer, LinearLayout.LayoutParams(-1, -2))
    }

    private fun showStart() {
        search.setText("")
        startMenu.visibility = View.VISIBLE
    }

    private fun hideStart() {
        if (startMenu.visibility == View.VISIBLE) {
            startMenu.visibility = View.GONE
            search.clearFocus()
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(search.windowToken, 0)
        }
    }

    private fun toggleStart() {
        if (startMenu.visibility == View.VISIBLE) hideStart() else showStart()
    }

    // ---------- Style (Windows 10 / 11) ----------
    private fun toggleStyle() {
        val next = if (prefs.getString("style", "11") == "11") "10" else "11"
        prefs.edit().putString("style", next).apply()
        hideStart()
        applyStyle()
        Toast.makeText(this, "Windows $next style", Toast.LENGTH_SHORT).show()
    }

    private fun applyStyle() {
        val w11 = prefs.getString("style", "11") == "11"
        val barH = dp(48)

        taskbar.setBackgroundColor(if (w11) Color.argb(235, 30, 30, 38) else Color.argb(245, 18, 18, 18))
        taskbar.layoutParams = FrameLayout.LayoutParams(-1, barH, Gravity.BOTTOM)

        buttons.layoutParams = FrameLayout.LayoutParams(-2, -1, if (w11) Gravity.CENTER_HORIZONTAL else Gravity.START)
        buttons.removeAllViews()
        buttons.addView(WinLogo(this).apply { setOnClickListener { toggleStart() } }, LinearLayout.LayoutParams(dp(48), -1))

        if (w11) {
            buttons.addView(TextView(this).apply {
                text = "🔍"
                textSize = 18f
                gravity = Gravity.CENTER
                setOnClickListener { showStart() }
            }, LinearLayout.LayoutParams(dp(48), -1))
        } else {
            buttons.addView(TextView(this).apply {
                text = "  🔍  Type here to search"
                textSize = 13f
                setTextColor(Color.rgb(60, 60, 60))
                gravity = Gravity.CENTER_VERTICAL
                background = GradientDrawable().apply { setColor(Color.rgb(235, 235, 235)) }
                setOnClickListener { showStart() }
            }, LinearLayout.LayoutParams(dp(190), -1))
        }

        val h = minOf(dp(440), resources.displayMetrics.heightPixels - barH - dp(16))
        startMenu.background = GradientDrawable().apply {
            setColor(if (w11) Color.argb(245, 38, 38, 48) else Color.argb(250, 28, 28, 28))
            cornerRadius = if (w11) dp(14).toFloat() else 0f
        }
        val g = if (w11) (Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL) else (Gravity.BOTTOM or Gravity.START)
        startMenu.layoutParams = FrameLayout.LayoutParams(dp(340), h, g).apply {
            bottomMargin = if (w11) barH + dp(8) else barH
        }
    }

    // ---------- Wallpaper ----------
    private fun showWallpaperDialog() {
        val names = arrayOf("📁 Choose from gallery") + gradients.map { it.first }
        AlertDialog.Builder(this).setTitle("Wallpaper").setItems(names) { _, which ->
            if (which == 0) {
                pickImage()
            } else {
                prefs.edit().putString("wp", "g:${which - 1}").apply()
                applyWallpaper()
            }
        }.show()
    }

    private fun pickImage() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(i, PICK_IMAGE)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == PICK_IMAGE && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: Exception) {
            }
            prefs.edit().putString("wp", "u:$uri").apply()
            applyWallpaper()
        }
    }

    private fun applyWallpaper() {
        val wp = prefs.getString("wp", "g:0") ?: "g:0"
        if (wp.startsWith("u:")) {
            val bmp = decode(Uri.parse(wp.substring(2)))
            if (bmp != null) {
                wallpaper.setImageBitmap(bmp)
                return
            }
        }
        val idx = (wp.removePrefix("g:").toIntOrNull() ?: 0).coerceIn(0, gradients.size - 1)
        wallpaper.setImageDrawable(GradientDrawable(GradientDrawable.Orientation.TL_BR, gradients[idx].second))
    }

    private fun decode(uri: Uri): Bitmap? {
        return try {
            val dm = resources.displayMetrics
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var s = 1
            while (bounds.outWidth / (s * 2) >= dm.widthPixels && bounds.outHeight / (s * 2) >= dm.heightPixels) s *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = s }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        } catch (e: Exception) {
            null
        }
    }
}
