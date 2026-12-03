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
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AppItem(val label: String, val pkg: String, val icon: Drawable) {
    fun drawable(): Drawable = icon.constantState?.newDrawable() ?: icon
}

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
    private lateinit var desktop: GridLayout
    private lateinit var taskbar: FrameLayout
    private lateinit var buttons: LinearLayout
    private lateinit var clock: TextView
    private lateinit var startMenu: LinearLayout
    private lateinit var search: EditText
    private lateinit var appList: ListView
    private lateinit var pinnedBox: LinearLayout
    private lateinit var pinnedRow: LinearLayout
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

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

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

        desktop = GridLayout(this)
        desktop.orientation = GridLayout.VERTICAL
        val dlp = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START)
        dlp.setMargins(dp(24), dp(16), 0, 0)
        root.addView(desktop, dlp)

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
        refreshPinned()
        refreshDesktop()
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

    private fun findApp(pkg: String): AppItem? = allApps.firstOrNull { it.pkg == pkg }

    private fun filterApps(q: String) {
        shownApps = if (q.isBlank()) allApps else allApps.filter { it.label.contains(q.trim(), ignoreCase = true) }
        (appList.adapter as BaseAdapter).notifyDataSetChanged()
        pinnedBox.visibility = if (q.isBlank()) View.VISIBLE else View.GONE
    }

    private fun launch(app: AppItem) {
        val i = packageManager.getLaunchIntentForPackage(app.pkg)
        hideStart()
        if (i != null) startActivity(i)
    }

    // ---------- Saved data ----------
    private fun loadDesktop(): JSONArray {
        return try {
            JSONArray(prefs.getString("desktop", "[]") ?: "[]")
        } catch (e: Exception) {
            JSONArray()
        }
    }

    private fun saveDesktop(a: JSONArray) {
        prefs.edit().putString("desktop", a.toString()).apply()
    }

    private fun loadPinned(): MutableList<String> {
        return try {
            val a = JSONArray(prefs.getString("pinned", "[]") ?: "[]")
            (0 until a.length()).map { a.getString(it) }.toMutableList()
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    private fun savePinned(l: List<String>) {
        prefs.edit().putString("pinned", JSONArray(l).toString()).apply()
    }

    // ---------- UI helpers ----------
    private fun appIcon(app: AppItem): View = ImageView(this).apply { setImageDrawable(app.drawable()) }

    private fun emojiIcon(e: String): View = TextView(this).apply {
        text = e
        textSize = 28f
        gravity = Gravity.CENTER
    }

    private fun folderIcon(apps: List<AppItem>): View {
        val f = FrameLayout(this)
        f.background = GradientDrawable().apply {
            setColor(Color.argb(110, 255, 255, 255))
            cornerRadius = dp(10).toFloat()
        }
        val g = GridLayout(this)
        g.columnCount = 2
        for (a in apps.take(4)) {
            val iv = ImageView(this)
            iv.setImageDrawable(a.drawable())
            val lp = GridLayout.LayoutParams()
            lp.width = dp(18)
            lp.height = dp(18)
            lp.setMargins(dp(2), dp(2), dp(2), dp(2))
            g.addView(iv, lp)
        }
        f.addView(g, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        return f
    }

    private fun cell(icon: View, label: String, click: () -> Unit, longClick: (() -> Unit)?): View {
        val v = LinearLayout(this)
        v.orientation = LinearLayout.VERTICAL
        v.gravity = Gravity.CENTER_HORIZONTAL
        v.setPadding(dp(4), dp(6), dp(4), dp(4))
        v.setOnClickListener { click() }
        if (longClick != null) v.setOnLongClickListener { longClick(); true }
        v.addView(icon, LinearLayout.LayoutParams(dp(44), dp(44)))
        val t = TextView(this)
        t.text = label
        t.textSize = 11f
        t.setTextColor(Color.WHITE)
        t.setShadowLayer(4f, 0f, 1f, Color.BLACK)
        t.gravity = Gravity.CENTER
        t.maxLines = 1
        t.ellipsize = TextUtils.TruncateAt.END
        v.addView(t, LinearLayout.LayoutParams(-1, -2))
        return v
    }

    // ---------- Desktop ----------
    private fun addDesktopCell(v: View) {
        val lp = GridLayout.LayoutParams()
        lp.width = dp(76)
        lp.height = dp(84)
        desktop.addView(v, lp)
    }

    private fun refreshDesktop() {
        desktop.removeAllViews()
        val rows = ((resources.displayMetrics.heightPixels - dp(48) - dp(24)) / dp(84)).coerceAtLeast(1)
        desktop.rowCount = rows

        addDesktopCell(cell(emojiIcon("⚙️"), "Settings", { hideStart(); startActivity(Intent(Settings.ACTION_SETTINGS)) }, null))
        addDesktopCell(cell(emojiIcon("🖼️"), "Wallpaper", { hideStart(); showWallpaperDialog() }, null))

        val arr = loadDesktop()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optString("t") == "app") {
                val app = findApp(o.optString("p")) ?: continue
                addDesktopCell(cell(appIcon(app), app.label, { launch(app) }, { confirmRemove(i, app.label) }))
            } else {
                val name = o.optString("n", "Folder")
                val pk = o.optJSONArray("a") ?: JSONArray()
                val apps = (0 until pk.length()).mapNotNull { findApp(pk.getString(it)) }
                addDesktopCell(cell(folderIcon(apps), name, { hideStart(); openFolder(i) }, { folderMenu(i) }))
            }
        }
    }

    private fun confirmRemove(idx: Int, label: String) {
        AlertDialog.Builder(this)
            .setMessage("Remove \"$label\" from desktop?")
            .setPositiveButton("Remove") { _, _ -> removeDesktopAt(idx) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun removeDesktopAt(idx: Int) {
        val all = loadDesktop()
        all.remove(idx)
        saveDesktop(all)
        refreshDesktop()
    }

    private fun addToDesktop(pkg: String) {
        val all = loadDesktop()
        for (i in 0 until all.length()) {
            val o = all.getJSONObject(i)
            if (o.optString("t") == "app" && o.optString("p") == pkg) {
                toast("Already on desktop")
                return
            }
        }
        val n = JSONObject()
        n.put("t", "app")
        n.put("p", pkg)
        all.put(n)
        saveDesktop(all)
        refreshDesktop()
        toast("Added to desktop")
    }

    private fun showDesktopMenu() {
        hideStart()
        val items = arrayOf("🖼️ Change wallpaper", "📁 New folder", "🪟 Switch Windows 10 / 11", "⚙️ Settings")
        AlertDialog.Builder(this).setItems(items) { _, w ->
            when (w) {
                0 -> showWallpaperDialog()
                1 -> newFolder()
                2 -> toggleStyle()
                3 -> startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }.show()
    }

    // ---------- Folders ----------
    private fun pickApps(title: String, preselected: Set<String>, onDone: (List<String>) -> Unit) {
        val apps = allApps
        val names = apps.map { it.label }.toTypedArray()
        val checked = BooleanArray(apps.size) { preselected.contains(apps[it].pkg) }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMultiChoiceItems(names, checked) { _, i, c -> checked[i] = c }
            .setPositiveButton("OK") { _, _ ->
                onDone(apps.filterIndexed { i, _ -> checked[i] }.map { it.pkg })
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun newFolder() {
        hideStart()
        val input = EditText(this)
        input.hint = "Folder name"
        input.setSingleLine()
        AlertDialog.Builder(this)
            .setTitle("New folder")
            .setView(input)
            .setPositiveButton("Next") { _, _ ->
                val name = input.text.toString().trim().ifEmpty { "New folder" }
                pickApps("Choose apps for \"$name\"", emptySet()) { pkgs ->
                    val all = loadDesktop()
                    val o = JSONObject()
                    o.put("t", "folder")
                    o.put("n", name)
                    o.put("a", JSONArray(pkgs))
                    all.put(o)
                    saveDesktop(all)
                    refreshDesktop()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun updateFolder(idx: Int, pkgs: List<String>) {
        val all = loadDesktop()
        val o = all.optJSONObject(idx) ?: return
        o.put("a", JSONArray(pkgs))
        saveDesktop(all)
        refreshDesktop()
    }

    private fun renameFolder(idx: Int) {
        val all = loadDesktop()
        val o = all.optJSONObject(idx) ?: return
        val input = EditText(this)
        input.setText(o.optString("n", ""))
        input.setSingleLine()
        AlertDialog.Builder(this)
            .setTitle("Rename folder")
            .setView(input)
            .setPositiveButton("OK") { _, _ ->
                o.put("n", input.text.toString().trim().ifEmpty { "Folder" })
                saveDesktop(all)
                refreshDesktop()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun folderMenu(idx: Int) {
        val items = arrayOf("Open", "Rename", "Delete folder")
        AlertDialog.Builder(this).setItems(items) { _, w ->
            when (w) {
                0 -> openFolder(idx)
                1 -> renameFolder(idx)
                2 -> removeDesktopAt(idx)
            }
        }.show()
    }

    private fun openFolder(idx: Int) {
        val o = loadDesktop().optJSONObject(idx) ?: return
        val name = o.optString("n", "Folder")
        val arr = o.optJSONArray("a") ?: JSONArray()
        val pkgs = (0 until arr.length()).map { arr.getString(it) }
        val apps = pkgs.mapNotNull { findApp(it) }
        var dialog: AlertDialog? = null

        val grid = GridLayout(this)
        grid.columnCount = 4
        if (apps.isEmpty()) {
            val empty = TextView(this)
            empty.text = "Empty folder. Tap \"Edit apps\"."
            empty.setTextColor(Color.LTGRAY)
            empty.textSize = 13f
            empty.setPadding(dp(8), dp(12), dp(8), dp(12))
            grid.addView(empty)
        }
        for (a in apps) {
            val c = cell(appIcon(a), a.label, { dialog?.dismiss(); launch(a) }, {
                AlertDialog.Builder(this)
                    .setMessage("Remove ${a.label} from this folder?")
                    .setPositiveButton("Remove") { _, _ ->
                        updateFolder(idx, pkgs.filter { it != a.pkg })
                        dialog?.dismiss()
                        openFolder(idx)
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            })
            val lp = GridLayout.LayoutParams()
            lp.width = dp(76)
            grid.addView(c, lp)
        }

        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(12), dp(12), dp(12), dp(8))
        box.background = GradientDrawable().apply {
            setColor(Color.argb(245, 38, 38, 48))
            cornerRadius = dp(14).toFloat()
        }
        val title = TextView(this)
        title.text = name
        title.textSize = 16f
        title.setTextColor(Color.WHITE)
        title.setPadding(dp(6), 0, 0, dp(8))
        box.addView(title)
        box.addView(grid)

        dialog = AlertDialog.Builder(this)
            .setView(box)
            .setPositiveButton("Edit apps") { _, _ ->
                pickApps("Apps in \"$name\"", pkgs.toSet()) { sel ->
                    updateFolder(idx, sel)
                    openFolder(idx)
                }
            }
            .setNeutralButton("Rename") { _, _ -> renameFolder(idx) }
            .setNegativeButton("Delete") { _, _ -> removeDesktopAt(idx) }
            .show()
    }

    private fun addToFolder(pkg: String) {
        val all = loadDesktop()
        val idxs = mutableListOf<Int>()
        val names = mutableListOf<String>()
        for (i in 0 until all.length()) {
            val o = all.getJSONObject(i)
            if (o.optString("t") == "folder") {
                idxs.add(i)
                names.add(o.optString("n", "Folder"))
            }
        }
        if (idxs.isEmpty()) {
            toast("Create a folder first: long-press the desktop, then New folder")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Add to folder")
            .setItems(names.toTypedArray()) { _, w ->
                val idx = idxs[w]
                val fo = all.getJSONObject(idx)
                val a = fo.optJSONArray("a") ?: JSONArray()
                val list = (0 until a.length()).map { a.getString(it) }.toMutableList()
                if (!list.contains(pkg)) list.add(pkg)
                updateFolder(idx, list)
                toast("Added to folder")
            }
            .show()
    }

    // ---------- App menu (long-press) ----------
    private fun showAppMenu(app: AppItem) {
        val pinned = loadPinned().contains(app.pkg)
        val items = arrayOf(
            if (pinned) "📌 Unpin from Start" else "📌 Pin to Start",
            "🖥️ Add to desktop",
            "📁 Add to folder",
            "ℹ️ App info"
        )
        AlertDialog.Builder(this).setTitle(app.label).setItems(items) { _, w ->
            when (w) {
                0 -> togglePin(app.pkg)
                1 -> addToDesktop(app.pkg)
                2 -> addToFolder(app.pkg)
                3 -> {
                    hideStart()
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.pkg}")))
                }
            }
        }.show()
    }

    private fun togglePin(pkg: String) {
        val l = loadPinned()
        if (l.contains(pkg)) {
            l.remove(pkg)
            toast("Unpinned")
        } else {
            l.add(pkg)
            toast("Pinned to Start")
        }
        savePinned(l)
        refreshPinned()
    }

    private fun refreshPinned() {
        pinnedRow.removeAllViews()
        val apps = loadPinned().mapNotNull { findApp(it) }
        if (apps.isEmpty()) {
            val hint = TextView(this)
            hint.text = "Long-press any app below to pin it here"
            hint.textSize = 11f
            hint.setTextColor(Color.GRAY)
            hint.setPadding(dp(4), dp(10), 0, dp(10))
            pinnedRow.addView(hint)
        } else {
            for (a in apps) {
                pinnedRow.addView(
                    cell(appIcon(a), a.label, { launch(a) }, { showAppMenu(a) }),
                    LinearLayout.LayoutParams(dp(68), -2)
                )
            }
        }
    }

    // ---------- Taskbar ----------
    private fun buildTaskbar() {
        taskbar = FrameLayout(this)
        buttons = LinearLayou
