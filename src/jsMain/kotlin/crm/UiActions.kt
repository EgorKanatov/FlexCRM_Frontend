package crm

import crm.api.ApiError
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.w3c.dom.HTMLButtonElement

private val uiScope = MainScope()
private val subscriptionErrors = setOf("SUBSCRIPTION_REQUIRED", "SUBSCRIPTION_EXPIRED")

fun runUi(block: suspend () -> Unit) {
    val button = (document.activeElement as? HTMLButtonElement)?.takeUnless { it.disabled }
    button?.disabled = true

    uiScope.launch {
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            when {
                error is ApiError && error.status == 401 -> {
                    clearSession()
                    renderApp()
                }
                error is ApiError && error.code in subscriptionErrors -> runUi { reloadSession() }
                else -> window.alert(error.message ?: "Не удалось выполнить запрос")
            }
        } finally {
            button?.disabled = false
        }
    }
}
