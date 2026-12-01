package ai.opencode.app.car

import ai.opencode.server.OpenCodeServer
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.SearchTemplate
import androidx.car.app.model.Template
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class CarPromptScreen(
    carContext: CarContext,
    private val server: OpenCodeServer,
    private val sessionID: String,
) : Screen(carContext) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var sending = false

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) = scope.cancel()
        })
    }

    override fun onGetTemplate(): Template {
        val callback = object : SearchTemplate.SearchCallback {
            override fun onSearchTextChanged(searchText: String) {}
            override fun onSearchSubmitted(searchText: String) = submit(searchText)
        }
        val builder = SearchTemplate.Builder(callback)
            .setHeaderAction(Action.BACK)
            .setSearchHint("OpenCodeに送るメッセージ")
            .setShowKeyboardByDefault(true)
        return if (sending) builder.setLoading(true).build() else builder.setItemList(ItemList.Builder().build()).build()
    }

    private fun submit(text: String) {
        val message = text.trim()
        if (message.isEmpty() || sending) return
        sending = true
        invalidate()
        scope.launch {
            try {
                CarRepository.send(server, sessionID, message)
                setResult(true)
                screenManager.pop()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                sending = false
                CarToast.makeText(carContext, "送信できませんでした", CarToast.LENGTH_LONG).show()
                invalidate()
            }
        }
    }
}
