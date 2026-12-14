package crm

import crm.pages.*
import crm.api.Account
import crm.api.AccountApi
import crm.utils.*
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.w3c.dom.Element

enum class Page { DASHBOARD, CLIENTS, DEALS, PROFILE, TASKS, SETTINGS, BILLING, FUNNELS }

enum class UserRole(val title: String) {
    ADMIN("Владелец (Администратор)"),
    MANAGER("Менеджер"),
    EMPLOYEE("Сотрудник")
}

var currentPage = Page.DASHBOARD
var selectedClientId: String? = null

fun getAvailablePages(role: UserRole): List<Page> {
    if (!crmAccessible) return if (role == UserRole.ADMIN) listOf(Page.BILLING, Page.SETTINGS) else listOf(Page.BILLING)
    return when (role) {
        UserRole.ADMIN -> listOf(Page.DASHBOARD, Page.CLIENTS, Page.PROFILE, Page.DEALS, Page.TASKS, Page.SETTINGS, Page.BILLING, Page.FUNNELS)
        UserRole.MANAGER -> listOf(Page.DASHBOARD, Page.CLIENTS, Page.PROFILE, Page.DEALS, Page.TASKS, Page.FUNNELS)
        UserRole.EMPLOYEE -> listOf(Page.TASKS)
    }
}

fun main() {
    document.getElementById("root")?.textContent = "Проверяем сессию…"
    MainScope().launch {
        try { reloadSession() } catch(e: Throwable) {
            clearSession(); renderApp()
            if (e !is crm.api.ApiError || e.status != 401) window.alert(e.message ?: "Не удалось подключиться к серверу")
        }
    }
}

fun renderApp() {
    val root = document.getElementById("root") ?: return
    root.innerHTML = ""

    val user = currentUser
    if (user == null) {
        root.appendChild(renderAuthScreen())
        return
    }

    val allowedPages = getAvailablePages(user.role)
    if (currentPage !in allowedPages) {
        currentPage = allowedPages.first()
    }

    val app = div("app") {
        appendChild(sidebar(user))
        appendChild(tag("main", "main") {
            appendChild(topbar(user))
            appendChild(tag("section", "content") {
                when (currentPage) {
                    Page.DASHBOARD -> appendChild(renderDashboard())
                    Page.CLIENTS -> appendChild(renderClients())
                    Page.DEALS -> appendChild(renderDeals())
                    Page.PROFILE -> appendChild(renderProfile())
                    Page.TASKS -> appendChild(renderTasks())
                    Page.SETTINGS -> appendChild(renderSettings())
                    Page.FUNNELS -> appendChild(renderFunnels())
                    Page.BILLING -> appendChild(if(isAdmin) renderBilling() else div("panel") {
                        textContent = "Обратитесь к администратору компании для продления подписки."
                        appendChild(button("Обновить", "secondary") { runUi { reloadSession() } })
                    })
                }
            })
        })
    }
    root.appendChild(app)
}

private fun sidebar(user: Account): Element = tag("aside", "sidebar") {
    val allowedPages = getAvailablePages(user.role)

    appendChild(div("brand") { textContent = "FlexCRM" })
    appendChild(tag("nav", "nav") {
        if (Page.DASHBOARD in allowedPages) appendChild(navButton("🏠  Главная", Page.DASHBOARD))
        if (Page.CLIENTS in allowedPages) appendChild(navButton("👥  Клиенты", Page.CLIENTS))
        if (Page.DEALS in allowedPages) appendChild(navButton("💼  Сделки", Page.DEALS))
        if (Page.TASKS in allowedPages) appendChild(navButton("✅  Задачи", Page.TASKS))
        if (Page.FUNNELS in allowedPages) appendChild(navButton("📊  Воронки", Page.FUNNELS))
        if (Page.BILLING in allowedPages && isAdmin) appendChild(navButton("💳  Подписка", Page.BILLING))
        if (Page.SETTINGS in allowedPages) appendChild(navButton("⚙️  Настройки", Page.SETTINGS))
    })
}

private fun navButton(label: String, page: Page): Element = button(label, "nav-item") {
    currentPage = page
    renderApp()
}.apply {
    if (page == currentPage) className += " active"
}

private fun topbar(user: Account): Element = tag("header", "topbar") {
    appendChild(div("workspace-heading") {
        appendChild(div("muted") { textContent = "Рабочее пространство" })
        appendChild(div {
            textContent = when (currentPage) {
                Page.DASHBOARD -> "Обзор"
                Page.CLIENTS -> "Клиенты"
                Page.DEALS -> "Сделки"
                Page.PROFILE -> "Карточка клиента"
                Page.TASKS -> "Задачи"
                Page.SETTINGS -> "Настройки"
                Page.BILLING -> "Подписка"
                Page.FUNNELS -> "Воронки"
            }
        })
    })
    appendChild(div("user") {
        val initials = user.name.trim().take(1).ifEmpty { "U" }.uppercase()
        appendChild(div("avatar") { textContent = initials })
        appendChild(div {
            appendChild(tag("strong") { id = "workspace-user-name"; textContent = user.name })
            appendChild(div("muted") { textContent = user.role.title })
        })
        appendChild(button("Выйти", "secondary logout") {
            runUi {
                AccountApi.logout()
                clearSession()
                renderApp()
            }
        })
    })
}
