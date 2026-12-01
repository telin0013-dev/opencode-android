package ai.opencode.app.car

import ai.opencode.app.R
import ai.opencode.server.OpenCodeServer
import ai.opencode.server.model.OpenCodeTranscriptItem
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter

data class SessionPick(val id: String, val title: String)

class CarChatScreen(carContext: CarContext) : Screen(carContext) {
    private val renderer = ChatSurfaceRenderer(carContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var pollJob: Job? = null
    private var server: OpenCodeServer? = null
    private var sessionID: String? = CarRepository.savedSessionID(carContext)
    private var title: String? = null
    private var lastItems: List<OpenCodeTranscriptItem> = emptyList()
    private var running = false
    private val scales = listOf(1.0f, 1.25f, 1.5f, 0.85f)
    private var scaleIndex = 0

    init {
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(renderer)
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = startPolling()
            override fun onStop(owner: LifecycleOwner) {
                pollJob?.cancel()
            }
            override fun onDestroy(owner: LifecycleOwner) {
                scope.cancel()
                renderer.release()
            }
        })
    }

    override fun onGetTemplate(): Template {
        val strip = ActionStrip.Builder()
            .addAction(Action.Builder().setTitle("セッション").setOnClickListener { openSessions() }.build())
            .addAction(Action.Builder().setTitle("入力").setOnClickListener { openInput() }.build())
            .addAction(Action.Builder().setTitle("文字").setOnClickListener { cycleScale() }.build())
            .addAction(Action.Builder().setTitle("更新").setOnClickListener { refreshNow() }.build())
            .build()
        val map = ActionStrip.Builder()
            .addAction(Action.PAN)
            .addAction(iconAction(R.drawable.aa_page_up) { renderer.pageUp() })
            .addAction(iconAction(R.drawable.aa_page_down) { renderer.pageDown() })
            .addAction(iconAction(R.drawable.aa_latest) { renderer.scrollToBottom() })
            .build()
        return NavigationTemplate.Builder()
            .setActionStrip(strip)
            .setMapActionStrip(map)
            .build()
    }

    private fun iconAction(res: Int, onClick: () -> Unit): Action = Action.Builder()
        .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, res)).build())
        .setOnClickListener { onClick() }
        .build()

    private fun cycleScale() {
        scaleIndex = (scaleIndex + 1) % scales.size
        renderer.textScale = scales[scaleIndex]
    }

    private fun openSessions() {
        screenManager.pushForResult(CarSessionListScreen(carContext)) { result ->
            val pick = result as? SessionPick ?: return@pushForResult
            sessionID = pick.id
            title = pick.title
            lastItems = emptyList()
            CarRepository.saveSessionID(carContext, pick.id)
            renderer.update(ChatModel(pick.title, "読み込み中…", emptyList(), "読み込み中…"))
        }
    }

    private fun openInput() {
        val s = server
        val id = sessionID
        if (s == null || id == null) {
            CarToast.makeText(carContext, "セッションが選ばれていません", CarToast.LENGTH_SHORT).show()
            return
        }
        screenManager.pushForResult(CarPromptScreen(carContext, s, id)) { result ->
            if (result == true) {
                CarToast.makeText(carContext, "送信しました", CarToast.LENGTH_SHORT).show()
                renderer.scrollToBottom()
            }
        }
    }

    private fun refreshNow() {
        server = null
        startPolling()
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                refreshOnce()
                delay(if (running) 2000L else 4000L)
            }
        }
    }

    private suspend fun refreshOnce() {
        val s = server ?: CarRepository.server().also { server = it }
        if (s == null) {
            renderer.update(ChatModel("OpenCode", "未接続", emptyList(), "スマホのOpenCodeアプリでPCとペアリングしてください"))
            return
        }
        try {
            var id = sessionID
            if (id == null) {
                val newest = CarRepository.sessions(s, 5).firstOrNull()
                if (newest == null) {
                    renderer.update(ChatModel("OpenCode", s.displayName, emptyList(), "セッションがありません"))
                    return
                }
                id = newest.id
                sessionID = id
                title = newest.title
            }
            if (title == null) title = runCatching { CarRepository.session(s, id).title }.getOrNull()
            val items = CarRepository.transcript(s, id)
            running = CarRepository.isActive(s, id)
            lastItems = items
            val state = if (running) "実行中" else "待機中"
            renderer.update(ChatModel(title ?: "OpenCode", "${s.displayName} · $state · ${now()}", items))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            server = null
            renderer.update(
                ChatModel(title ?: "OpenCode", "接続エラー · ${now()}", lastItems, "サーバーに接続できません（${e.javaClass.simpleName}）"),
            )
        }
    }

    private fun now(): String = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"))
}
