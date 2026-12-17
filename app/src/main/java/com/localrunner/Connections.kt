package com.localrunner

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Connect flow state, kept outside the screen so a sign-in survives leaving it. */
object Connections {
    var working by mutableStateOf<String?>(null)          // name of the connector being connected
    var error by mutableStateOf<Pair<String, String>?>(null)  // name to message
    var needsToken by mutableStateOf<Connector?>(null)     // sign-in impossible: ask for a token instead
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** One tap: works directly, or opens the service's sign-in page through [open]. */
    fun start(name: String, url: String, signIn: Boolean, open: (String) -> Unit) = run(name, url) {
        Oauth.connect(name, url, signIn) { u -> scope.launch { open(u) } }
    }

    /** Token or personal link: saved only once the server answers with its tools. */
    fun check(s: Server) = run(s.name, s.url) { s.also { Mcp(it).tools() } }

    fun cancel() {
        working = null
        Oauth.cancel()
    }

    fun remove(name: String) {
        App.servers.removeAll { it.name == name }
        App.save()
        Tools.resetMcp()
    }

    private fun run(name: String, url: String, connect: () -> Server) {
        if (working != null) Oauth.cancel()
        working = name
        error = null
        scope.launch {
            try {
                val s = withContext(Dispatchers.IO) { connect() }
                App.servers.removeAll { it.name == s.name }
                App.servers += s
                App.save()
                Tools.resetMcp()
            } catch (e: NeedsToken) {
                needsToken = CONNECTORS.find { it.name == name } ?: Connector(name, "", url, Auth.TOKEN)
            } catch (e: Exception) {
                if (working == name) error = name to "Couldn't connect. ${e.message ?: ""}".trim()
            } finally {
                if (working == name) working = null
            }
        }
    }
}
