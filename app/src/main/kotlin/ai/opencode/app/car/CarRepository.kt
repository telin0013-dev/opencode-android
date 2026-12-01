package ai.opencode.app.car

import ai.opencode.core.dependencies.dependency
import ai.opencode.core.sharing.shared
import ai.opencode.server.OpenCodeClient
import ai.opencode.server.OpenCodeServer
import ai.opencode.server.ServerSharedKeys
import ai.opencode.server.model.OpenCodeSession
import ai.opencode.server.model.OpenCodeSessionPageRequest
import ai.opencode.server.model.OpenCodeTranscriptItem
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object CarRepository {
    private const val PREFS = "opencode_aa"
    private const val KEY_SESSION = "session_id"

    suspend fun server(): OpenCodeServer? = withContext(Dispatchers.IO) {
        shared(ServerSharedKeys.savedServer).value
            ?: shared(ServerSharedKeys.savedServers).value.firstOrNull()
    }

    suspend fun sessions(server: OpenCodeServer, limit: Int = 30): List<OpenCodeSession> = withContext(Dispatchers.IO) {
        val client = dependency(OpenCodeClient)
        val page = runCatching { client.sessionPage(server, OpenCodeSessionPageRequest.Search(""), limit).sessions }
            .getOrDefault(emptyList())
        val list = page.ifEmpty { client.searchSessions(server, "", limit) }
        list.sortedByDescending { it.updatedAt }
    }

    suspend fun session(server: OpenCodeServer, sessionID: String): OpenCodeSession = withContext(Dispatchers.IO) {
        dependency(OpenCodeClient).getSession(server, sessionID)
    }

    suspend fun transcript(server: OpenCodeServer, sessionID: String, limit: Int = 80): List<OpenCodeTranscriptItem> =
        withContext(Dispatchers.IO) { dependency(OpenCodeClient).transcript(server, sessionID, limit) }

    suspend fun isActive(server: OpenCodeServer, sessionID: String): Boolean = withContext(Dispatchers.IO) {
        runCatching { dependency(OpenCodeClient).isSessionActive(server, sessionID) }.getOrDefault(false)
    }

    suspend fun send(server: OpenCodeServer, sessionID: String, text: String) = withContext(Dispatchers.IO) {
        dependency(OpenCodeClient).sendDeliveredPrompt(server, sessionID, text, null)
    }

    fun savedSessionID(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_SESSION, null)

    fun saveSessionID(context: Context, id: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_SESSION, id).apply()
    }
}
