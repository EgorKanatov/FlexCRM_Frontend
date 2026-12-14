package crm

import crm.api.Account
import crm.api.AccountApi
import crm.pages.clearDealSelection
import crm.pages.clearFunnelSelection
import kotlinx.browser.document

private var subscriptionStatus: String? = null
private val accessibleStatuses = setOf("TRIAL", "ACTIVE", "GRACE_PERIOD")

var currentUser: Account? = null
    private set

val isAdmin: Boolean get() = currentUser?.role == UserRole.ADMIN
val crmAccessible: Boolean get() = subscriptionStatus in accessibleStatuses

fun clearSession() {
    currentUser = null
    subscriptionStatus = null
    currentPage = Page.DASHBOARD
    selectedClientId = null
    clearDealSelection()
    clearFunnelSelection()
}

fun applyAccountUpdate(account: Account) {
    if (currentUser?.id != account.id) return
    currentUser = account
    document.getElementById("workspace-user-name")?.textContent = account.name
}

suspend fun reloadSession() {
    val account = AccountApi.current()
    val billingStatus = AccountApi.billingStatus()

    currentUser = account
    subscriptionStatus = billingStatus
    if (!crmAccessible && currentPage != Page.SETTINGS) currentPage = Page.BILLING
    renderApp()
}
