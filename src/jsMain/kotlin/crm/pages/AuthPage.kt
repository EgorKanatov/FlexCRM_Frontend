package crm.pages

import crm.api.AccountApi
import crm.api.ApiLoginRequest
import crm.api.ApiRegisterRequest
import crm.reloadSession
import crm.renderApp
import crm.runUi
import crm.utils.*
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.Element
import org.w3c.dom.HTMLInputElement

private var registrationMode = false

internal fun renderAuthScreen(): Element {
    val companyInput = (document.createElement("input") as HTMLInputElement).apply {
        className = "form-control"
        placeholder = "ООО Ромашка"
    }
    val firstNameInput = (document.createElement("input") as HTMLInputElement).apply {
        className = "form-control"
        placeholder = "Имя"
    }
    val lastNameInput = (document.createElement("input") as HTMLInputElement).apply {
        className = "form-control"
        placeholder = "Фамилия"
    }
    val emailInput = (document.createElement("input") as HTMLInputElement).apply {
        className = "form-control"
        placeholder = "Email"
        type = "email"
        autocomplete = "username"
    }
    val passwordInput = (document.createElement("input") as HTMLInputElement).apply {
        className = "form-control"
        type = "password"
        placeholder = "Пароль"
        autocomplete = if (registrationMode) "new-password" else "current-password"
    }

    return div("auth-wrapper") {
        appendChild(div("auth-card") {
            appendChild(tag("h2") { textContent = if (registrationMode) "Новая компания" else "FlexCRM" })
            appendChild(div("subtitle") {
                textContent = if (registrationMode) "Создайте компанию и аккаунт администратора" else "Войдите в рабочее пространство"
            })
            appendChild(div("demo-notice") {
                textContent = "Локальный сервер · создайте компанию для первого входа"
            })

            if (registrationMode) {
                appendChild(div("form-group") {
                    appendChild(tag("label") { textContent = "Название компании *" })
                    appendChild(companyInput)
                })
                appendChild(div("form-group") {
                    appendChild(tag("label") { textContent = "Имя администратора *" })
                    appendChild(firstNameInput)
                })
                appendChild(div("form-group") {
                    appendChild(tag("label") { textContent = "Фамилия администратора *" })
                    appendChild(lastNameInput)
                })
            }

            appendChild(div("form-group") {
                appendChild(tag("label") { textContent = "Email *" })
                appendChild(emailInput)
            })
            appendChild(div("form-group") {
                appendChild(tag("label") { textContent = "Пароль *" })
                appendChild(passwordInput)
            })

            appendChild(button(if (registrationMode) "Создать компанию" else "Войти", "primary") {
                runUi {
                    runCatching {
                        if (registrationMode) {
                            AccountApi.register(ApiRegisterRequest(
                                companyName = companyInput.value,
                                email = emailInput.value,
                                password = passwordInput.value,
                                firstName = firstNameInput.value,
                                lastName = lastNameInput.value
                            ))
                        } else {
                            AccountApi.login(ApiLoginRequest(emailInput.value, passwordInput.value))
                        }
                        registrationMode = false
                        reloadSession()
                    }.onFailure { error ->
                        window.alert(error.message ?: "Не удалось выполнить запрос")
                    }
                }
            }.apply {
                setAttribute("style", "width: 100%; margin-top: 4px; padding: 12px; font-size: 14px;")
            })

            appendChild(button(
                if (registrationMode) "Уже есть аккаунт? Войти" else "Создать новую компанию",
                "auth-mode-toggle"
            ) {
                registrationMode = !registrationMode
                renderApp()
            })
        })
    }
}
