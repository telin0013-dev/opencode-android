package ai.opencode.app.car

import ai.opencode.server.model.OpenCodeToolCall
import ai.opencode.server.model.OpenCodeTranscriptItem
import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer

data class ChatModel(
    val title: String,
    val status: String,
    val items: List<OpenCodeTranscriptItem>,
    val notice: String? = null,
)

class ChatSurfaceRenderer(private val carContext: CarContext) : SurfaceCallback {
    private val main = Handler(Looper.getMainLooper())
    private var virtualDisplay: VirtualDisplay? = null
    private var presentation: Presentation? = null
    private var scrollView: ScrollView? = null
    private var list: LinearLayout? = null
    private var header: TextView? = null
    private var statusView: TextView? = null
    private var root: LinearLayout? = null
    private var visibleArea: Rect? = null
    private var model: ChatModel? = null
    private var renderedKey: Int = 0
    private var firstRender = true

    var textScale: Float = 1.0f
        set(value) {
            field = value.coerceIn(0.6f, 2.0f)
            renderedKey = 0
            model?.let { render(it) }
        }

    override fun onSurfaceAvailable(surfaceContainer: SurfaceContainer) {
        val surface = surfaceContainer.surface ?: return
        main.post {
            release()
            val dm = carContext.getSystemService(DisplayManager::class.java) ?: return@post
            val vd = dm.createVirtualDisplay(
                "OpenCodeAA",
                surfaceContainer.width,
                surfaceContainer.height,
                surfaceContainer.dpi,
                surface,
                0,
            )
            virtualDisplay = vd
            val p = Presentation(carContext, vd.display)
            buildViews(p.context)
            p.setContentView(root!!)
            runCatching { p.show() }
            presentation = p
            applyPadding()
            renderedKey = 0
            firstRender = true
            model?.let { render(it) }
        }
    }

    override fun onVisibleAreaChanged(visibleArea: Rect) {
        main.post {
            this.visibleArea = Rect(visibleArea)
            applyPadding()
        }
    }

    override fun onStableAreaChanged(stableArea: Rect) {}

    override fun onSurfaceDestroyed(surfaceContainer: SurfaceContainer) {
        main.post { release() }
    }

    override fun onScroll(distanceX: Float, distanceY: Float) {
        main.post { scrollView?.scrollBy(0, distanceY.toInt()) }
    }

    override fun onFling(velocityX: Float, velocityY: Float) {
        main.post { scrollView?.fling(-velocityY.toInt()) }
    }

    fun pageUp() = main.post {
        val sv = scrollView ?: return@post
        sv.smoothScrollBy(0, -(sv.height * 0.8f).toInt())
    }

    fun pageDown() = main.post {
        val sv = scrollView ?: return@post
        sv.smoothScrollBy(0, (sv.height * 0.8f).toInt())
    }

    fun scrollToBottom() = main.post {
        scrollView?.let { sv -> sv.post { sv.fullScroll(View.FOCUS_DOWN) } }
    }

    fun update(newModel: ChatModel) {
        main.post {
            model = newModel
            render(newModel)
        }
    }

    fun release() {
        runCatching { presentation?.dismiss() }
        presentation = null
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        scrollView = null
        list = null
        header = null
        statusView = null
        root = null
    }

    private fun buildViews(context: Context) {
        val r = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        val h = TextView(context).apply {
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        val s = TextView(context).apply {
            setTextColor(MUTED)
            maxLines = 1
        }
        val sv = ScrollView(context).apply {
            isVerticalScrollBarEnabled = true
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val l = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        sv.addView(l, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        r.addView(h, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        r.addView(s, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        r.addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root = r
        header = h
        statusView = s
        scrollView = sv
        list = l
    }

    private fun applyPadding() {
        val r = root ?: return
        val area = visibleArea
        val pad = dp(r.context, 8f)
        if (area == null) {
            r.setPadding(pad, pad, pad, pad)
            return
        }
        val w = virtualDisplay?.display?.let { d ->
            val m = android.util.DisplayMetrics()
            @Suppress("DEPRECATION") d.getRealMetrics(m)
            m.widthPixels to m.heightPixels
        }
        val right = w?.let { (it.first - area.right).coerceAtLeast(0) } ?: 0
        val bottom = w?.let { (it.second - area.bottom).coerceAtLeast(0) } ?: 0
        r.setPadding(area.left + pad, area.top + pad, right + pad, bottom + pad)
    }

    private fun render(m: ChatModel) {
        val l = list ?: return
        val sv = scrollView ?: return
        val key = m.hashCode() * 31 + textScale.hashCode()
        header?.apply {
            text = m.title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f * textScale)
        }
        statusView?.apply {
            text = m.status
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f * textScale)
        }
        if (key == renderedKey) return
        renderedKey = key
        val atBottom = firstRender || sv.scrollY + sv.height >= l.height - dp(sv.context, 48f)
        l.removeAllViews()
        val ctx = l.context
        m.notice?.let { l.addView(noticeView(ctx, it)) }
        for (item in m.items) {
            itemView(ctx, item)?.let { l.addView(it) }
        }
        if (m.items.isEmpty() && m.notice == null) l.addView(noticeView(ctx, "メッセージはまだありません"))
        if (atBottom) {
            firstRender = false
            sv.post { sv.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun itemView(ctx: Context, item: OpenCodeTranscriptItem): View? = when (item) {
        is OpenCodeTranscriptItem.UserText -> bubble(ctx, "あなた", USER, item.text, USER_BG)
        is OpenCodeTranscriptItem.AssistantMarkdown ->
            bubble(ctx, if (item.inProgress) "OpenCode（入力中…）" else "OpenCode", AGENT, cleanMarkdown(item.text), AGENT_BG)
        is OpenCodeTranscriptItem.Tool -> toolLine(ctx, item.call)
        is OpenCodeTranscriptItem.Info -> line(ctx, item.text, MUTED, 13f)
        is OpenCodeTranscriptItem.UserImages -> line(ctx, "あなた：画像 ${item.images.size}枚", MUTED, 13f)
        is OpenCodeTranscriptItem.UserFiles -> line(ctx, "あなた：ファイル ${item.files.size}件", MUTED, 13f)
        else -> null
    }

    private fun bubble(ctx: Context, label: String, labelColor: Int, body: String, bg: Int): View {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val p = dp(ctx, 10f)
            setPadding(p, dp(ctx, 6f), p, dp(ctx, 8f))
            background = GradientDrawable().apply {
                setColor(bg)
                cornerRadius = dp(ctx, 8f).toFloat()
            }
        }
        box.addView(TextView(ctx).apply {
            text = label
            setTextColor(labelColor)
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f * textScale)
        })
        box.addView(TextView(ctx).apply {
            text = body
            setTextColor(TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f * textScale)
            setLineSpacing(0f, 1.15f)
        })
        box.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(ctx, 6f)
            bottomMargin = dp(ctx, 2f)
        }
        return box
    }

    private fun toolLine(ctx: Context, call: OpenCodeToolCall): View {
        val mark = when (call.status) {
            OpenCodeToolCall.Status.Running, OpenCodeToolCall.Status.Streaming -> "⏳"
            OpenCodeToolCall.Status.Error -> "✕"
            else -> "▸"
        }
        val color = if (call.status == OpenCodeToolCall.Status.Error) ERROR else MUTED
        val detail = call.subtitle?.let { "  $it" } ?: ""
        return line(ctx, "$mark ${call.displayName}$detail", color, 13f).apply {
            typeface = Typeface.MONOSPACE
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
    }

    private fun line(ctx: Context, text: String, color: Int, sizeSp: Float): TextView = TextView(ctx).apply {
        this.text = text
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp * textScale)
        val p = dp(ctx, 4f)
        setPadding(p, p / 2, p, p / 2)
    }

    private fun noticeView(ctx: Context, text: String): View = TextView(ctx).apply {
        this.text = text
        setTextColor(MUTED)
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f * textScale)
        val p = dp(ctx, 16f)
        setPadding(p, p, p, p)
    }

    private fun dp(ctx: Context, v: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.resources.displayMetrics).toInt()

    companion object {
        private val BG = Color.parseColor("#101114")
        private val TEXT = Color.parseColor("#E8E8EA")
        private val MUTED = Color.parseColor("#8C8F96")
        private val USER = Color.parseColor("#7AA2F7")
        private val AGENT = Color.parseColor("#9ECE6A")
        private val ERROR = Color.parseColor("#F7768E")
        private val USER_BG = Color.parseColor("#1C2333")
        private val AGENT_BG = Color.parseColor("#1A1C20")

        fun cleanMarkdown(src: String): String = src.lines()
            .filterNot { it.trim().startsWith("```") }
            .joinToString("\n") { line ->
                line.replace(Regex("^#{1,6}\\s+"), "")
                    .replace("**", "")
                    .replace(Regex("`([^`]*)`"), "$1")
                    .replace(Regex("^\\s*[-*]\\s+"), "・")
            }
            .trim()
    }
}
