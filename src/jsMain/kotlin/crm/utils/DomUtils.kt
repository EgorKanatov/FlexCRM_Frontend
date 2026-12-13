package crm.utils

import kotlinx.browser.document
import org.w3c.dom.Element
import org.w3c.dom.HTMLButtonElement

fun div(cssClass: String = "", block: Element.() -> Unit = {}): Element = tag("div", cssClass, block)

fun tag(name: String, cssClass: String = "", block: Element.() -> Unit = {}): Element =
    document.createElement(name).apply {
        if (cssClass.isNotEmpty()) className = cssClass
        block()
    }

fun button(text: String, cssClass: String = "", onClick: () -> Unit): HTMLButtonElement =
    (document.createElement("button") as HTMLButtonElement).apply {
        if (cssClass.isNotEmpty()) className = cssClass
        textContent = text
        val unavailable = crm.api.BackendCapabilities.unavailableAction(text)
        if (unavailable != null) {
            disabled = true
            title = unavailable
            setAttribute("aria-label", "$text — $unavailable")
        } else {
            onclick = { onClick() }
        }
    }

fun money(value: Number): String {
    val amount = value.toDouble()
    val whole = amount.toLong().toString().reversed().chunked(3).joinToString(" ").reversed()
    val fraction = (kotlin.math.round(kotlin.math.abs(amount) * 100).toLong() % 100).toInt()
    return if (fraction == 0) "$whole ₽" else "$whole,${fraction.toString().padStart(2, '0')} ₽"
}
