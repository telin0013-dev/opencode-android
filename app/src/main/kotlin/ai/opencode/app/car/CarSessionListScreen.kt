package ai.opencode.app.car

import ai.opencode.server.model.OpenCodeSession
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class CarSessionListScreen(carContext: CarContext) : Screen(carContext) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var sessions: List<OpenCodeSession>? = null
    private var error: String? = null

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) = scope.cancel()
        })
        scope.launch {
            try {
                val s = CarRepository.server()
                if (s == null) {
                    error = "スマホのOpenCodeアプリでPCとペアリングしてください"
                } else {
                    sessions = CarRepository.sessions(s, 30)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                error = "読み込めませんでした（${e.javaClass.simpleName}）"
            }
            invalidate()
        }
    }

    override fun onGetTemplate(): Template {
        val builder = ListTemplate.Builder()
            .setTitle("セッション")
            .setHeaderAction(Action.BACK)
        val list = sessions
        val err = error
        if (list == null && err == null) return builder.setLoading(true).build()
        val items = ItemList.Builder()
        when {
            err != null -> items.setNoItemsMessage(err)
            list.isNullOrEmpty() -> items.setNoItemsMessage("セッションがありません")
            else -> (list ?: emptyList()).forEach { s ->
                val name = s.title.ifBlank { "（無題）" }
                items.addItem(
                    Row.Builder()
                        .setTitle(name)
                        .addText(subtitle(s))
                        .setOnClickListener {
                            setResult(SessionPick(s.id, name))
                            screenManager.pop()
                        }
                        .build(),
                )
            }
        }
        return builder.setSingleList(items.build()).build()
    }

    private fun subtitle(s: OpenCodeSession): String {
        val time = s.updatedAt.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("M/d HH:mm"))
        val dir = s.directory.trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\')
        return if (dir.isBlank()) time else "$time · $dir"
    }
}
