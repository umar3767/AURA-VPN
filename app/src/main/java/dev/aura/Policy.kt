package dev.aura

enum class Phase(val title: String) {
    IDLE("Отключено"), SEARCH("Поиск сервера"), CONNECTING("Подключение"),
    ONLINE("Подключено"), RETRY("Переподключение"), ERROR("Нет подключения")
}

data class Status(val phase: Phase, val detail: String = "", val server: String = "") {
    val running get() = phase != Phase.IDLE && phase != Phase.ERROR
}

val packages = listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill",
    "com.zhiliaoapp.musically.go", "com.ss.android.ugc.tiktok.lite")

fun routeTarget(requested: String, installed: (String) -> Boolean): String? {
    if (requested == "all") return null
    require(requested in packages && installed(requested))
    return requested
}

class Session {
    var protected = false
    var tunnel = false
    var online = false
        private set
    var stopped = false
        private set

    fun state(message: String) {
        check(!stopped)
        val fields = message.split(',')
        when (fields.getOrNull(1)) {
            "CONNECTED" -> {
                check(protected && tunnel && fields.getOrNull(2) == "SUCCESS")
                online = true
            }
            "EXITING", "RECONNECTING", "AUTH_FAILED" -> stop()
            else -> if (online) stop()
        }
    }

    fun stop() {
        online = false
        stopped = true
    }
}

data class Probe(val server: Server, val millis: Long, val successes: Int, val failures: Int)
fun rank(results: List<Probe>) = results.filter { it.millis >= 0 }
    .sortedBy { it.millis + 500L * it.failures - 150L * it.successes.coerceAtMost(3) }

const val MAX_ATTEMPTS = 5
fun backoff(attempt: Int) = 1000L shl attempt.coerceIn(0, 3)
fun fresh(age: Long) = age in 0 until 900_000L
