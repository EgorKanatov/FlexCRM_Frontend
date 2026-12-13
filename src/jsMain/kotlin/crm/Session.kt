package crm

import crm.api.*
import crm.pages.*
import kotlinx.browser.window
import kotlinx.browser.document
import org.w3c.dom.HTMLButtonElement
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

private var subscriptionStatus: String? = null
val isAdmin get() = currentUser?.role == UserRole.ADMIN
val crmAccessible get() = subscriptionStatus in setOf("TRIAL","ACTIVE","GRACE_PERIOD")
fun clearSession() {
    currentUser=null
    selectedClientId=null
    subscriptionStatus=null
    currentPage=Page.DASHBOARD
    LocalIdentity.clear()
    ApiCrmRepository.clear()
    clearDealSelection()
    clearFunnelSelection()
    window.sessionStorage.removeItem("crm-email")
}
fun runUi(block:suspend ()->Unit) {
    val button=document.activeElement as? HTMLButtonElement
    val wasDisabled=button?.disabled ?: true
    if(!wasDisabled) button?.disabled=true
    MainScope().launch {
        try { block() } catch(e:Throwable) {
            if(e is ApiError && e.status==401) {
                clearSession();renderApp()
            } else if(e is ApiError && e.code in setOf("SUBSCRIPTION_REQUIRED","SUBSCRIPTION_EXPIRED")) {
                runUi { reloadSession() }
            } else window.alert(e.message ?: "Не удалось выполнить запрос")
        } finally {
            if(!wasDisabled) button?.disabled=false
        }
    }
}
suspend fun reloadSession() {
    val account=api("getMe")
    val access=api("getBillingAccess")
    subscriptionStatus=access.status as String
    val email=account.Email as String
    window.sessionStorage.setItem("crm-email",email)
    currentUser=User("${account.First_Name} ${account.Last_Name ?: ""}".trim(),email,
        UserRole.valueOf(account.Role as String),LocalIdentity.employeeId(account.ID as String))
    if(!crmAccessible && currentPage!=Page.SETTINGS) currentPage=Page.BILLING
    renderApp()
}
