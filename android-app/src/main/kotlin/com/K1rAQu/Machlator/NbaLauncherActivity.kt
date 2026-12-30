package com.K1rAQu.Machlator

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Dedicated permanent-landscape console-style entry point for NBA 2K26 Arcade Edition.
 *
 * When storage access is granted, NBA 2K26 AE is already linked in [GameLibrary], and no
 * `.dmg` install is active, this screen forwards straight into [MainActivity] (unless opened
 * with [EXTRA_MANAGE_FILES]). Otherwise it renders the branded NBA 2K26 AE console setup view
 * with live `.dmg` import progress tracking, direct launch, and hub navigation.
 */
class NbaLauncherActivity : Activity() {
    companion object {
        const val EXTRA_MANAGE_FILES = "manage_files"
        const val NBA_BUNDLE_ID = "com.2ksports.nba2k26arcadeedition"

        private const val REQ_MANAGE_STORAGE = 3001
        private const val REQ_PICK_TREE = 3002
        private const val REQ_PICK_DMG = 3003
        private const val REQ_PICK_INSTALL_DIR = 3004

        private const val COLOR_BG_TOP = 0xCC121011.toInt()
        private const val COLOR_BG_BOTTOM = 0xF50A0A0D.toInt()
        private const val COLOR_CARD = 0xE6181A20.toInt()
        private const val COLOR_CARD_INNER = 0xFF21242C.toInt()
        private const val COLOR_ACCENT = 0xFFFF6B2C.toInt()
        private const val COLOR_ACCENT_SOFT = 0x33FF6B2C
        private const val COLOR_TEXT = 0xFFF5F6FA.toInt()
        private const val COLOR_MUTED = 0xFFA2A8B6.toInt()
        private const val COLOR_OK = 0xFF4FD59A.toInt()
        private const val COLOR_WARN = 0xFFFFBE5C.toInt()
        private const val COLOR_DANGER = 0xFFFF7482.toInt()
    }

    private lateinit var ui: UiKit
    private lateinit var dmgUi: DmgInstallUi
    private var pendingFolderPick: ((File) -> Unit)? = null
    private var manageMode = false

    private var statusDot: View? = null
    private var statusView: TextView? = null
    private var directPlayBtn: View? = null
    private var hubBtn: View? = null
    private var accessBtn: View? = null
    private var folderBtn: View? = null
    private var dmgBtn: View? = null

    // Live .dmg import progress card views
    private var dmgCard: LinearLayout? = null
    private var dmgTitleView: TextView? = null
    private var dmgPercentView: TextView? = null
    private var dmgBar: ProgressBar? = null
    private var dmgStatusView: TextView? = null
    private var dmgPauseBtn: TextView? = null
    private var dmgCancelBtn: TextView? = null
    private var currentDmgItem: DmgInstallUi.Item? = null

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun hasAccess(): Boolean = Environment.isExternalStorageManager()

    private fun findNbaGame(): GameEntry? {
        val all = GameLibrary.load(this)
        return all.firstOrNull {
            LibraryIds.withoutStore(it.bundleId).equals(NBA_BUNDLE_ID, ignoreCase = true) ||
                it.name.contains("NBA 2K26", ignoreCase = true)
        } ?: all.firstOrNull()
    }

    private fun hasActiveDmgJob(): Boolean {
        if (DmgInstallJob.running || DmgInstallJob.discarding != null) return true
        return ::dmgUi.isInitialized && dmgUi.item() != null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        LauncherTheme.apply(this)
        super.onCreate(savedInstanceState)
        StoreLog.init(this)
        L10n.load(this)

        manageMode = intent.getBooleanExtra(EXTRA_MANAGE_FILES, false)
        val existing = findNbaGame()
        if (!manageMode && hasAccess() && existing != null && !DmgInstallJob.running && DmgInstallJob.discarding == null) {
            openGame(existing, autostart = false)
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
            refreshUi()
            if (found != null && !DmgInstallJob.running && DmgInstallJob.discarding == null && DmgInstallJob.error == null) {
                if (dmgUi.item() == null && !manageMode) {
                    openGame(found, autostart = false)
                }
            }
        }

        val root = FrameLayout(this).apply { setBackgroundColor(0xFF0A0A0D.toInt()) }

        // Ambient basketball arena splash artwork behind a dark charcoal vignette
        runCatching {
            assets.open("splash_art.webp").use { BitmapFactory.decodeStream(it) }
        }.getOrNull()?.let { bmp ->
            root.addView(
                ImageView(this).apply {
                    setImageBitmap(bmp)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    alpha = 0.34f
                },
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ),
            )
        }

        // Gradient scrim for crisp foreground legibility
        root.addView(
            View(this).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(COLOR_BG_TOP, 0xE00D0E12.toInt(), COLOR_BG_BOTTOM),
                )
            },
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )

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
        LauncherTheme.rotate(this)
        if (::dmgUi.isInitialized) {
            DmgInstallJob.listener = {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        dmgUi.settle()
                        refreshDmgCard()
                        refreshUi()
                    }
                }
            }
            dmgUi.settle()
        }
        if (!manageMode && hasAccess() && !hasActiveDmgJob()) {
            val existing = findNbaGame()
            if (existing != null) {
                openGame(existing, autostart = false)
                return
            }
        }
        refreshUi()
    }

    override fun onPause() {
        super.onPause()
        DmgInstallJob.listener = null
    }

    override fun onDestroy() {
        super.onDestroy()
        DmgInstallJob.listener = null
    }

    private fun buildContent(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(28), dp(18), dp(28), dp(18))
        }

        // Left console hero panel
        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, dp(24), 0)
        }

        val badgeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        badgeRow.addView(TextView(this).apply {
            text = "ARCADE EDITION"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(COLOR_ACCENT)
            letterSpacing = 0.14f
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = GradientDrawable().apply {
                setColor(COLOR_ACCENT_SOFT)
                cornerRadius = dp(999).toFloat()
                setStroke(dp(1), 0x66FF6B2C)
            }
        })
        left.addView(badgeRow)

        val title = TextView(this).apply {
            text = "NBA 2K26 AE"
            textSize = 38f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(COLOR_TEXT)
            letterSpacing = 0.02f
            setPadding(0, dp(10), 0, dp(6))
        }
        left.addView(title)

        // Signature orange court accent stripe
        left.addView(
            View(this).apply {
                background = GradientDrawable().apply {
                    setColor(COLOR_ACCENT)
                    cornerRadius = dp(2).toFloat()
                }
            },
            LinearLayout.LayoutParams(dp(54), dp(4)).apply { bottomMargin = dp(12) },
        )

        val desc = TextView(this).apply {
            text = "Console-style landscape launcher for NBA 2K26 AE.\nSelect your own macOS copy (.app folder or .dmg) to play."
            textSize = 13.5f
            setTextColor(COLOR_MUTED)
            setLineSpacing(dp(3).toFloat(), 1f)
        }
        left.addView(desc)

        // Status pill card with indicator dot
        val statusCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                setColor(COLOR_CARD)
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), 0x28FFFFFF)
            }
        }
        val dot = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(COLOR_WARN)
            }
        }
        statusDot = dot
        statusCard.addView(dot, LinearLayout.LayoutParams(dp(9), dp(9)).apply { rightMargin = dp(10) })

        val status = TextView(this).apply {
            textSize = 12.5f
            setTextColor(COLOR_TEXT)
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        statusView = status
        statusCard.addView(status, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        left.addView(
            statusCard,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(16) },
        )

        row.addView(
            left,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.05f),
        )

        // Right console action card + live .dmg progress card
        val cardScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val cardStack = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        // Live .dmg import progress card (hidden when idle)
        val progressCard = buildDmgProgressCard()
        dmgCard = progressCard
        cardStack.addView(
            progressCard,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(12) },
        )

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(18))
            background = GradientDrawable().apply {
                setColor(COLOR_CARD)
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), 0x28FFFFFF)
            }
        }

        val cardTitle = TextView(this).apply {
            text = if (manageMode) "Manage Game Files" else "Quick Setup"
            textSize = 16.5f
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

        val playDirect = makeButton("Play NBA 2K26 AE", primary = true) {
            findNbaGame()?.let { openGame(it, autostart = true) }
        }
        directPlayBtn = playDirect
        card.addView(
            playDirect,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(10) },
        )

        val openHub = makeButton("Settings, Controls & Saves", primary = false) {
            findNbaGame()?.let { openGame(it, autostart = false) }
        }
        hubBtn = openHub
        card.addView(
            openHub,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(10) },
        )

        val folder = makeButton("Select Game Folder (.app)", primary = false) {
            if (!ensureAccess()) return@makeButton
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), REQ_PICK_TREE)
        }
        folderBtn = folder
        card.addView(
            folder,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(10) },
        )

        val dmg = makeButton("Install from Disk Image (.dmg)", primary = false) {
            if (!ensureAccess()) return@makeButton
            val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            startActivityForResult(pick, REQ_PICK_DMG)
        }
        dmgBtn = dmg
        card.addView(
            dmg,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )

        cardStack.addView(card)
        cardScroll.addView(cardStack)
        row.addView(
            cardScroll,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.95f),
        )
        return row
    }

    private fun buildDmgProgressCard(): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(18), dp(14), dp(18), dp(14))
            background = GradientDrawable().apply {
                setColor(COLOR_CARD)
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), 0x66FF6B2C)
            }
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val nameText = TextView(this).apply {
            text = "Installing…"
            textSize = 14.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(COLOR_TEXT)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        dmgTitleView = nameText
        topRow.addView(nameText, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val pctText = TextView(this).apply {
            text = "0%"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(COLOR_ACCENT)
        }
        dmgPercentView = pctText
        topRow.addView(pctText, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = dp(10)
        })
        card.addView(topRow)

        val progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progress = 0
            val track = GradientDrawable().apply {
                setColor(0xFF282B36.toInt())
                cornerRadius = dp(6).toFloat()
            }
            val fill = android.graphics.drawable.ClipDrawable(
                GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(0xFFFF5A1F.toInt(), 0xFFFF884D.toInt()),
                ).apply { cornerRadius = dp(6).toFloat() },
                Gravity.START,
                android.graphics.drawable.ClipDrawable.HORIZONTAL,
            )
            progressDrawable = LayerDrawable(arrayOf(track, fill)).apply {
                setId(0, android.R.id.background)
                setId(1, android.R.id.progress)
            }
            indeterminateTintList = android.content.res.ColorStateList.valueOf(COLOR_ACCENT)
        }
        dmgBar = progress
        card.addView(
            progress,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(10)).apply {
                topMargin = dp(10)
                bottomMargin = dp(8)
            },
        )

        val detail = TextView(this).apply {
            textSize = 12f
            setTextColor(COLOR_MUTED)
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        dmgStatusView = detail
        card.addView(detail)

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(10), 0, 0)
        }
        val pauseBtn = makeMiniButton("Pause", COLOR_CARD_INNER, COLOR_TEXT) {
            currentDmgItem?.let { dmgUi.tapped(it) }
        }
        dmgPauseBtn = pauseBtn
        actions.addView(pauseBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            rightMargin = dp(8)
        })

        val cancelBtn = makeMiniButton("Cancel", 0x33FF7482, COLOR_DANGER) {
            currentDmgItem?.let { dmgUi.cancel(it) }
        }
        dmgCancelBtn = cancelBtn
        actions.addView(cancelBtn)
        card.addView(actions)

        return card
    }

    private fun makeMiniButton(label: String, bg: Int, fg: Int, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(fg)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = GradientDrawable().apply {
                setColor(bg)
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), 0x26FFFFFF)
            }
            setOnClickListener { onClick() }
        }

    private fun makeButton(label: String, primary: Boolean, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(if (primary) 0xFFFFFFFF.toInt() else COLOR_TEXT)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                if (primary) {
                    colors = intArrayOf(0xFFFF6B2C.toInt(), 0xFFE85216.toInt())
                    orientation = GradientDrawable.Orientation.LEFT_RIGHT
                } else {
                    setColor(COLOR_CARD_INNER)
                    setStroke(dp(1), 0x28FFFFFF)
                }
                cornerRadius = dp(12).toFloat()
            }
            setOnClickListener { onClick() }
        }

    private fun refreshDmgCard() {
        val card = dmgCard ?: return
        if (!::dmgUi.isInitialized) {
            card.visibility = View.GONE
            return
        }
        val item = dmgUi.item()
        currentDmgItem = item
        if (item == null) {
            card.visibility = View.GONE
            return
        }
        card.visibility = View.VISIBLE
        val share = dmgUi.share(item)
        val hasTotal = (if (item.running) DmgInstallJob.total else item.total) > 0L
        dmgTitleView?.text = item.name.ifEmpty { "NBA 2K26 AE" }
        dmgStatusView?.text = dmgUi.status(item)

        val bar = dmgBar
        if (bar != null) {
            if (item.removing || (item.running && !hasTotal)) {
                bar.isIndeterminate = true
                dmgPercentView?.text = "…"
            } else {
                bar.isIndeterminate = false
                val pct = (share * 100f).toInt().coerceIn(0, 100)
                bar.progress = (share * 1000f).toInt().coerceIn(0, 1000)
                dmgPercentView?.text = "$pct%"
            }
        }
        dmgPercentView?.setTextColor(if (item.failed || item.removing) COLOR_DANGER else COLOR_ACCENT)

        dmgPauseBtn?.apply {
            visibility = if (item.removing) View.GONE else View.VISIBLE
            isEnabled = !DmgInstallJob.pausing
            text = when {
                DmgInstallJob.pausing -> "Pausing…"
                item.running -> "Pause"
                item.failed -> "Details"
                else -> "Resume"
            }
        }
        dmgCancelBtn?.visibility = if (item.removing || item.plan == null) View.GONE else View.VISIBLE
    }

    private fun refreshUi() {
        val access = hasAccess()
        val game = findNbaGame()
        refreshDmgCard()

        val busy = DmgInstallJob.running || DmgInstallJob.discarding != null
        accessBtn?.visibility = if (access) View.GONE else View.VISIBLE
        directPlayBtn?.visibility = if (access && game != null && !busy) View.VISIBLE else View.GONE
        hubBtn?.visibility = if (access && game != null) View.VISIBLE else View.GONE
        folderBtn?.alpha = if (busy) 0.5f else 1f
        folderBtn?.isEnabled = !busy
        dmgBtn?.alpha = if (busy) 0.5f else 1f
        dmgBtn?.isEnabled = !busy

        val dotColor = when {
            !access -> COLOR_WARN
            busy -> COLOR_ACCENT
            game != null -> COLOR_OK
            else -> COLOR_WARN
        }
        (statusDot?.background as? GradientDrawable)?.setColor(dotColor)

        statusView?.text = when {
            !access -> "Storage access required so NBA 2K26 AE can read game files directly."
            busy -> "Importing game image — keep the app open until progress completes."
            game != null -> "Ready: ${game.name}\n${game.appDir}"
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

    private fun openGame(entry: GameEntry, autostart: Boolean) {
        val intent = Intent(this, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_GAME_ID, entry.id)
        if (autostart) intent.putExtra(MainActivity.EXTRA_AUTOSTART, true)
        startActivity(intent)
        if (!autostart) finish()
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
                val f = StorageVolumes.ofDocument(this, uri)?.let(::File)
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
            openGame(entry, autostart = false)
        } else {
            AlertDialog.Builder(this)
                .setTitle("Choose Game Bundle")
                .setItems(found.map { it.name }.toTypedArray()) { _, i ->
                    val entry = GameLibrary.add(applicationContext, found[i], beside = found.map { it.appDir })
                    openGame(entry, autostart = false)
                }
                .setNegativeButton(str(R.string.cancel), null)
                .show()
        }
    }
}
