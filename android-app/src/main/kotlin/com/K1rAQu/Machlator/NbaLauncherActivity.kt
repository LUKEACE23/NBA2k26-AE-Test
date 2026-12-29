package com.K1rAQu.Machlator

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Dedicated landscape entry point for the NBA 2K26 Arcade Edition launcher.
 *
 * When storage access is granted and NBA 2K26 AE is already linked in [GameLibrary],
 * this screen forwards straight into [MainActivity] (unless opened with [EXTRA_MANAGE_FILES]).
 * Otherwise it presents a minimal landscape setup view to grant All Files Access and
 * pick the user's macOS game folder or `.dmg`.
 */
class NbaLauncherActivity : Activity() {
    companion object {
        const val EXTRA_MANAGE_FILES = "manage_files"
        const val NBA_BUNDLE_ID = "com.2ksports.nba2k26arcadeedition"

        private const val REQ_MANAGE_STORAGE = 3001
        private const val REQ_PICK_TREE = 3002
        private const val REQ_PICK_DMG = 3003
        private const val REQ_PICK_INSTALL_DIR = 3004

        private const val COLOR_BG_TOP = 0xFF141112.toInt()
        private const val COLOR_BG_BOTTOM = 0xFF0A0A0D.toInt()
        private const val COLOR_CARD = 0xFF1B1C22.toInt()
        private const val COLOR_ACCENT = 0xFFFF6B2C.toInt()
        private const val COLOR_TEXT = 0xFFF5F6FA.toInt()
        private const val COLOR_MUTED = 0xFFA2A8B6.toInt()
    }

    private lateinit var ui: UiKit
    private lateinit var dmgUi: DmgInstallUi
    private var pendingFolderPick: ((File) -> Unit)? = null
    private var manageMode = false
    private var statusView: TextView? = null
    private var launchBtn: View? = null
    private var accessBtn: View? = null

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun hasAccess(): Boolean = Environment.isExternalStorageManager()

    private fun findNbaGame(): GameEntry? {
        val all = GameLibrary.load(this)
        return all.firstOrNull {
            LibraryIds.withoutStore(it.bundleId).equals(NBA_BUNDLE_ID, ignoreCase = true) ||
                it.name.contains("NBA 2K26", ignoreCase = true)
        } ?: all.firstOrNull()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        LauncherTheme.apply(this)
        super.onCreate(savedInstanceState)
        StoreLog.init(this)
        L10n.load(this)

        manageMode = intent.getBooleanExtra(EXTRA_MANAGE_FILES, false)
        val existing = findNbaGame()
        if (!manageMode && hasAccess() && existing != null) {
            openGame(existing)
            return
        }

        ui = UiKit(this, oncePerPress = true)
        ui.fullScreen(window)
        ui.fadeBetweenScreens(this)

        dmgUi = DmgInstallUi(this, ui, pickFolder = { onPicked ->
            pendingFolderPick = onPicked
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), REQ_PICK_INSTALL_DIR)
        }) {
            val found = findNbaGame()
            if (found != null) openGame(found) else refreshUi()
        }

        val root = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(COLOR_BG_TOP, COLOR_BG_BOTTOM),
            )
        }

        val content = buildContent()
        root.addView(
            content,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        root.setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(WindowInsets.Type.navigationBars())
            v.setPadding(bars.left, 0, bars.right, bars.bottom)
            insets
        }
        setContentView(root)
        refreshUi()
    }

    override fun onResume() {
        super.onResume()
        if (!manageMode && hasAccess()) {
            val existing = findNbaGame()
            if (existing != null) {
                openGame(existing)
                return
            }
        }
        refreshUi()
    }

    private fun buildContent(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(28), dp(20), dp(28), dp(20))
        }

        // Left branding panel
        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, dp(24), 0)
        }

        val badge = TextView(this).apply {
            text = "ARCADE EDITION LAUNCHER"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(COLOR_ACCENT)
            letterSpacing = 0.12f
        }
        left.addView(badge)

        val title = TextView(this).apply {
            text = "NBA 2K26 AE"
            textSize = 36f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(COLOR_TEXT)
            setPadding(0, dp(6), 0, dp(8))
        }
        left.addView(title)

        val desc = TextView(this).apply {
            text = "Dedicated landscape launcher powered by Machlator.\nSelect your own macOS copy (.app folder or .dmg) to play."
            textSize = 14f
            setTextColor(COLOR_MUTED)
            setLineSpacing(dp(3).toFloat(), 1f)
        }
        left.addView(desc)

        val status = TextView(this).apply {
            textSize = 13f
            setTextColor(COLOR_TEXT)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(COLOR_CARD)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), 0x33FFFFFF)
            }
        }
        statusView = status
        left.addView(
            status,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(18) },
        )

        row.addView(
            left,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.05f),
        )

        // Right action card
        val cardScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(18))
            background = GradientDrawable().apply {
                setColor(COLOR_CARD)
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), 0x26FFFFFF)
            }
        }

        val cardTitle = TextView(this).apply {
            text = if (manageMode) "Manage Game Files" else "Quick Setup"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(COLOR_TEXT)
            setPadding(0, 0, 0, dp(12))
        }
        card.addView(cardTitle)

        val grantBtn = makeButton("1. Grant All Files Access", primary = true) {
            requestAllFilesAccess()
        }
        accessBtn = grantBtn
        card.addView(
            grantBtn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(10) },
        )

        val folderBtn = makeButton("Select Game Folder (.app)", primary = false) {
            if (!ensureAccess()) return@makeButton
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), REQ_PICK_TREE)
        }
        card.addView(
            folderBtn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(10) },
        )

        val dmgBtn = makeButton("Install from Disk Image (.dmg)", primary = false) {
            if (!ensureAccess()) return@makeButton
            val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            startActivityForResult(pick, REQ_PICK_DMG)
        }
        card.addView(
            dmgBtn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(10) },
        )

        val playBtn = makeButton("Open NBA 2K26 Launcher", primary = true) {
            findNbaGame()?.let { openGame(it) }
        }
        launchBtn = playBtn
        card.addView(
            playBtn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )

        cardScroll.addView(card)
        row.addView(
            cardScroll,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.95f),
        )
        return row
    }

    private fun makeButton(label: String, primary: Boolean, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = 14.5f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(if (primary) 0xFFFFFFFF.toInt() else COLOR_TEXT)
            setPadding(dp(16), dp(13), dp(16), dp(13))
            background = GradientDrawable().apply {
                setColor(if (primary) COLOR_ACCENT else 0xFF282A33.toInt())
                cornerRadius = dp(12).toFloat()
                if (!primary) setStroke(dp(1), 0x33FFFFFF)
            }
            setOnClickListener { onClick() }
        }

    private fun refreshUi() {
        val access = hasAccess()
        val game = findNbaGame()
        accessBtn?.visibility = if (access) View.GONE else View.VISIBLE
        launchBtn?.visibility = if (access && game != null) View.VISIBLE else View.GONE
        statusView?.text = when {
            !access -> "Storage access required so the runtime can read game files directly."
            game != null -> "Linked: ${game.name}\n${game.appDir}"
            else -> "Ready. Select the folder containing NBA 2K26 Arcade Edition.app or choose a .dmg."
        }
    }

    private fun ensureAccess(): Boolean {
        if (hasAccess()) return true
        requestAllFilesAccess()
        return false
    }

    private fun requestAllFilesAccess() {
        runCatching {
            startActivityForResult(
                Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:$packageName"),
                ),
                REQ_MANAGE_STORAGE,
            )
        }.onFailure {
            startActivityForResult(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION), REQ_MANAGE_STORAGE)
        }
    }

    private fun openGame(entry: GameEntry) {
        startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_GAME_ID, entry.id),
        )
        finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_MANAGE_STORAGE) {
            refreshUi()
            return
        }
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            REQ_PICK_INSTALL_DIR -> {
                val place = StorageVolumes.ofTree(this, uri)
                val cb = pendingFolderPick
                pendingFolderPick = null
                if (place?.path != null) cb?.invoke(File(place.path))
                else Toast.makeText(this, "Cannot use that folder path.", Toast.LENGTH_LONG).show()
            }
            REQ_PICK_DMG -> {
                val f = StorageVolumes.ofDocument(this, uri)?.path?.let(::File)
                if (f == null || !f.isFile) {
                    Toast.makeText(this, "Could not resolve .dmg file path.", Toast.LENGTH_LONG).show()
                } else {
                    dmgUi.offer(f)
                }
            }
            REQ_PICK_TREE -> {
                val place = StorageVolumes.ofTree(this, uri)
                val path = place?.path
                if (path == null) {
                    AlertDialog.Builder(this)
                        .setTitle(str(R.string.this_folder_cannot_be_used))
                        .setMessage(str(R.string.the_phone_does_not_let_the_2) + "\n\n" + (place?.report ?: uri.toString()))
                        .setPositiveButton(android.R.string.ok, null)
                        .show()
                } else {
                    scanFolder(File(path))
                }
            }
        }
    }

    private fun scanFolder(folder: File) {
        val cancelled = AtomicBoolean(false)
        val progress = AlertDialog.Builder(this)
            .setTitle(str(R.string.looking_for_games))
            .setMessage(str(R.string.app_bundles_levels_deep, folder.absolutePath, MacBundles.MAX_DEPTH))
            .setNegativeButton(str(R.string.cancel)) { _, _ -> cancelled.set(true) }
            .setOnCancelListener { cancelled.set(true) }
            .show()
        Thread {
            val found = runCatching { MacBundles.scan(folder) { cancelled.get() } }.getOrDefault(emptyList())
            runOnUiThread {
                if (progress.isShowing) progress.dismiss()
                if (!cancelled.get() && !isFinishing && !isDestroyed) handleFound(folder, found)
            }
        }.start()
    }

    private fun handleFound(folder: File, found: List<MacBundle>) {
        if (found.isEmpty()) {
            val images = runCatching {
                folder.walkTopDown().maxDepth(2)
                    .filter { it.isFile && it.name.endsWith(".dmg", ignoreCase = true) }
                    .take(8).toList()
            }.getOrDefault(emptyList())
            if (images.isNotEmpty()) {
                AlertDialog.Builder(this)
                    .setTitle(str(R.string.a_disk_image_is_here))
                    .setItems(images.map { "${it.name} · ${sizeText(it.length())}" }.toTypedArray()) { _, i ->
                        dmgUi.offer(images[i])
                    }
                    .setNegativeButton(str(R.string.cancel), null)
                    .show()
                return
            }
            Toast.makeText(this, "No macOS .app bundle or .dmg found in that folder.", Toast.LENGTH_LONG).show()
            return
        }

        val target = found.firstOrNull {
            LibraryIds.withoutStore(it.bundleId).equals(NBA_BUNDLE_ID, ignoreCase = true) ||
                it.name.contains("NBA 2K26", ignoreCase = true)
        } ?: found.first()

        if (found.size == 1 || target !== found.first()) {
            val entry = GameLibrary.add(applicationContext, target, beside = found.map { it.appDir })
            openGame(entry)
        } else {
            AlertDialog.Builder(this)
                .setTitle("Choose Game Bundle")
                .setItems(found.map { it.name }.toTypedArray()) { _, i ->
                    val entry = GameLibrary.add(applicationContext, found[i], beside = found.map { it.appDir })
                    openGame(entry)
                }
                .setNegativeButton(str(R.string.cancel), null)
                .show()
        }
    }
}
