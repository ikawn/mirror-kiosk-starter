package com.ikawn.kioskstarter

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*
import com.ikawn.mirror.MirrorClient
import com.ikawn.mirror.MirrorState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableSharedFlow
import java.util.UUID

class KioskActivity : Activity() {
    private data class Look(val id: UUID, val name: String, val file: String)
    private val items = listOf(
        Look(UUID.fromString("125a1eac-93ec-4e2c-9746-8e45b57e7631"), "Denim jacket", "Denim.jpg"),
        Look(UUID.fromString("9a501bf0-d031-4ee6-8750-d66b2e22acb6"), "Rose tee", "Rose.jpg")
    )
    private val scope = MainScope()
    private var chosen = items.first()
    private var client: MirrorClient? = null
    private var job: Job? = null
    private var observer: Job? = null
    private var changes = MutableSharedFlow<UUID>(extraBufferCapacity = 1)
    private var message = ""
    private var dialog: AlertDialog? = null
    private lateinit var preview: ImageView
    private lateinit var output: FrameLayout
    private lateinit var action: Button
    private lateinit var status: TextView
    private val options = mutableListOf<Button>()
    private val plum = Color.rgb(117, 44, 74)
    private val ink = Color.rgb(37, 40, 34)
    private val offline = BuildConfig.SESSION_ENDPOINT.isEmpty()
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun label(value: String, size: Float) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(ink)
    }
    private fun button() = Button(this).apply {
        isAllCaps = false
        textSize = 17f
        gravity = Gravity.CENTER
        setPadding(dp(16), 0, dp(16), 0)
        stateListAnimator = null
    }
    private fun paint(button: Button, fill: Int, color: Int, stroke: Int) {
        button.setTextColor(color)
        button.background = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(fill)
            setStroke(dp(if (button.isFocused) 3 else 1), if (button.isFocused) ink else stroke)
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (!offline) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val wide = resources.configuration.screenWidthDp >= 760 &&
            resources.configuration.screenWidthDp > resources.configuration.screenHeightDp
        val root = LinearLayout(this).apply {
            orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(Color.WHITE)
        }
        val stage = FrameLayout(this).apply { setBackgroundColor(Color.rgb(247, 245, 242)) }
        preview = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        output = FrameLayout(this)
        stage.addView(preview, -1, -1)
        stage.addView(output, -1, -1)
        root.addView(stage, if (wide) LinearLayout.LayoutParams(0, -1, 1f)
                            else LinearLayout.LayoutParams(-1, 0, 1f))
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            val pad = dp(if (wide) 40 else 22)
            setPadding(pad, dp(20), pad, dp(20))
        }
        val scroll = ScrollView(this).apply { isFillViewport = true; addView(controls) }
        root.addView(scroll, if (wide) dp(410) else -1, if (wide) -1 else -2)
        controls.addView(label("Mirror Kiosk Starter", 16f).apply {
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(plum)
        })
        controls.addView(label("Choose a look", if (wide) 38f else 30f).apply {
            typeface = Typeface.SERIF
            setPadding(0, dp(8), 0, dp(12))
        })
        for (item in items) {
            val b = button().apply {
                setOnClickListener {
                    if (job != null && !changes.tryEmit(item.id)) return@setOnClickListener
                    chosen = item
                    message = ""
                    showItem()
                }
                onFocusChangeListener = View.OnFocusChangeListener { _, _ -> render() }
            }
            options.add(b)
            controls.addView(b, LinearLayout.LayoutParams(-1, dp(54)).apply { bottomMargin = dp(8) })
        }
        status = label("", 15f).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            setPadding(0, dp(10), 0, dp(14))
        }
        controls.addView(status, -1, -2)
        action = button().apply {
            setOnClickListener { primary() }
            onFocusChangeListener = View.OnFocusChangeListener { _, _ -> render() }
        }
        controls.addView(action, -1, dp(56))
        setContentView(root)
        showItem()
    }

    private fun showItem() {
        preview.setImageBitmap(assets.open(chosen.file).use { BitmapFactory.decodeStream(it) })
        preview.contentDescription = chosen.name
        render()
    }

    private fun render() {
        val active = job != null
        val state = client?.state?.value
        val retry = state == MirrorState.CLEANUP_UNCONFIRMED
        preview.visibility = if (active) View.GONE else View.VISIBLE
        output.visibility = if (active) View.VISIBLE else View.GONE
        options.forEachIndexed { i, b ->
            val selected = items[i] == chosen
            b.isSelected = selected
            b.isEnabled = !selected && (!active || state == MirrorState.LIVE)
            b.text = items[i].name
            paint(b, if (selected) ink else Color.WHITE, if (selected) Color.WHITE else ink, if (selected) ink else Color.LTGRAY)
        }
        status.text = when {
            active && state == MirrorState.LIVE -> "Live camera on. Choose another look or stop."
            active -> "Connecting to Mirror…"
            retry -> "Session closure unconfirmed. Retry before continuing."
            message.isNotBlank() -> message
            offline -> "Catalogue preview. The camera is off."
            else -> "Live try-on uses the front camera and store credits."
        }
        action.text = when {
            active -> "Stop"
            retry -> "Retry stop"
            offline -> "How to enable live try-on"
            else -> "Start live try-on"
        }
        action.isEnabled = state != MirrorState.ENDING
        paint(action, plum, Color.WHITE, plum)
    }

    private fun primary() {
        job?.let { it.cancel(); return }
        if (offline) {
            dialog = AlertDialog.Builder(this).setTitle("Connect your store")
                .setMessage("Ask your developer to connect the session server in the starter guide. You can browse both looks without a camera or credits.")
                .setPositiveButton("Back to preview", null).show()
            return
        }
        client?.let { runSession(it, true); return }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 1)
            return
        }
        val input = EditText(this).apply {
            hint = "Single-use code"
            isSaveEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        dialog = AlertDialog.Builder(this).setTitle("Start a store session")
            .setMessage("Enter the code from your store server. Your camera will turn on.")
            .setView(input).setNegativeButton("Cancel", null)
            .setPositiveButton("Start") { _, _ ->
                val ticket = input.text.toString().trim().uppercase()
                input.text.clear()
                if (!ticket.matches(Regex("[A-F0-9]{16}"))) {
                    message = "Check the single-use code."
                    render()
                    return@setPositiveButton
                }
                val sdk = MirrorClient(SessionGateway.provider(ticket)) { id ->
                    assets.open(items.first { it.id == id }.file).use { it.readBytes() }
                }
                changes = MutableSharedFlow(extraBufferCapacity = 1)
                client = sdk
                runSession(sdk, false)
            }.show()
        dialog?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun runSession(sdk: MirrorClient, retry: Boolean) {
        message = ""
        observer = scope.launch { sdk.state.collect { render() } }
        job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                if (retry) sdk.retryEnd() else sdk.tryOn(output, chosen.id, changes)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = "Could not start. Check the store code and connection."
            } finally {
                observer?.cancel()
                if (sdk.state.value != MirrorState.CLEANUP_UNCONFIRMED) client = null
                job = null
                chosen = items.first()
                showItem()
            }
        }
        render()
        job?.start()
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, grants: IntArray) {
        super.onRequestPermissionsResult(code, permissions, grants)
        message = if (grants.firstOrNull() == PackageManager.PERMISSION_GRANTED)
            "Camera allowed. Tap Start when ready." else "Camera access denied. You can still browse."
        render()
    }
    override fun onStop() {
        dialog?.dismiss()
        job?.cancel()
        super.onStop()
    }
    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
