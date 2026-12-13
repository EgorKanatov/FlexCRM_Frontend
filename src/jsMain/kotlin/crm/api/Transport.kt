package crm.api

import kotlinx.browser.window
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.await
import kotlinx.coroutines.Deferred

class ApiError(val status: Int, val code: String, val details: dynamic, message: String) : Exception(message)

fun obj(vararg pairs: Pair<String, Any?>): dynamic {
    val result = js("({})")
    for ((name, value) in pairs) result[name] = value
    return result
}

fun items(value: dynamic): List<dynamic> =
    if (value == null) emptyList() else value.unsafeCast<Array<dynamic>>().toList()

private external fun encodeURIComponent(value: String): String

private fun urlFor(template: String, params: Map<String, String>): String {
    var path = template
    val query = mutableListOf<String>()
    for ((key, value) in params) {
        val token = "{$key}"
        if (token in path) {
            require(value.isNotBlank() && value != "." && value != "..")
            path = path.replace(token, encodeURIComponent(value))
        } else query.add(encodeURIComponent(key) + "=" + encodeURIComponent(value))
    }
    require('{' !in path) { "Не указан идентификатор объекта" }
    return if (query.isEmpty()) path else path + "?" + query.joinToString("&")
}

private val scope = MainScope()
private var refreshing: Deferred<Unit>? = null
private var sessionVersion = 0

fun requestId(): String {
    val bytes = js("new Uint8Array(16)")
    window.asDynamic().crypto.getRandomValues(bytes)
    bytes[6] = ((bytes[6] as Int) and 15) or 64
    bytes[8] = ((bytes[8] as Int) and 63) or 128
    val hex = (0..15).joinToString("") { (bytes[it] as Int).toString(16).padStart(2, '0') }
    return "${hex.take(8)}-${hex.substring(8,12)}-${hex.substring(12,16)}-${hex.substring(16,20)}-${hex.substring(20)}"
}

private suspend fun refresh(version: Int) {
    if (version != sessionVersion) return
    val pending = refreshing ?: scope.async<Unit> {
        api("refreshTokens")
        sessionVersion++
    }.also { refreshing = it }
    try {
        pending.await()
    } finally {
        if (refreshing === pending) refreshing = null
    }
}

suspend fun api(
    operation: String,
    params: Map<String, String> = emptyMap(),
    body: dynamic = null,
    key: String? = null
): dynamic {
    val (method, template) = routes.getValue(operation)
    val url = urlFor(template, params)
    val headers = obj("Accept" to "application/json")
    val options = obj("method" to method, "credentials" to "same-origin", "headers" to headers, "cache" to "no-store")
    if (body != null) {
        headers["Content-Type"] = "application/json"
        options.body = JSON.stringify(body)
    }
    if (method != "GET" && template.startsWith("/api/v1/billing/")) {
        headers["Idempotency-Key"] = key ?: requestId()
    }
    suspend fun send() = window.fetch(url, options).await()
    val version = sessionVersion
    var response = send()
    if (response.status.toInt() == 401 && operation !in setOf("register", "login", "refreshTokens", "logout")) {
        refresh(version)
        response = send()
    }
    val raw = response.text().await()
    val data = if (raw.isBlank()) null else runCatching { JSON.parse<dynamic>(raw) }.getOrNull()
    if (!response.ok) {
        val message = data?.message as? String ?: raw.takeIf { it.length in 1..220 && !it.startsWith("<") }
            ?: "Ошибка сервера (${response.status})"
        throw ApiError(response.status.toInt(), data?.code as? String ?: "", data?.details, message)
    }
    if (raw.isNotBlank() && data == null) error("Сервер вернул неожиданный ответ. Проверьте подключение к API.")
    return data
}
