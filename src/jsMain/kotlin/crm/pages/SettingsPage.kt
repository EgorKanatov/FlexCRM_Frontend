package crm.pages

import crm.*
import crm.api.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import crm.renderApp
import crm.utils.*
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.Element
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLSelectElement

private var includeInactive = false
private val accountSaveMutex = Mutex()

fun renderSettings(): Element = div {
    val nameInput = (document.createElement("input") as HTMLInputElement).apply { className = "form-control" }
    val emailInput = (document.createElement("input") as HTMLInputElement).apply { className = "form-control";type="email" }
    nameInput.disabled = true
    emailInput.disabled = true
    var ready = false
    val employeesContainer = div().apply { textContent = "Загрузка сотрудников..." }

    appendChild(div("page-head") {
        appendChild(div {
            appendChild(tag("h1") { textContent = "Настройки" })
            appendChild(div("muted") { textContent = "Конфигурация системы и управление персоналом" })
        })

    })

    appendChild(div("settings-account panel") {
        appendChild(div("settings-section-heading") {
            appendChild(div("settings-section-icon") { textContent = "П" })
            appendChild(div {
                appendChild(tag("h3") { textContent = "Профиль аккаунта" })
                appendChild(div("muted") { textContent = "Имя и email сохраняются автоматически после изменения поля" })
            })
        })

        appendChild(div("settings-fields") {
            appendChild(div("form-group") {
                appendChild(tag("label") { textContent = "Имя" })
                appendChild(nameInput)
            })
            appendChild(div("form-group") {
                appendChild(tag("label") { textContent = "Email" })
                appendChild(emailInput)
            })
        })
    })

    fun saveAccount(update: suspend () -> Account) {
        if (!ready) return
        val actor = currentUser ?: return
        runUi {
            accountSaveMutex.withLock {
                if (currentUser?.id != actor.id) return@withLock
                val saved = update()
                if (currentUser?.id == actor.id) applyAccountUpdate(saved)
            }
        }
    }

    nameInput.onchange = {
        val parts = nameInput.value.trim().split(Regex("\\s+"), limit = 2)
        if (parts.first().isBlank()) window.alert("Укажите имя")
        else saveAccount { AccountApi.updateName(parts.first(), parts.getOrElse(1) { "" }) }
    }
    emailInput.onchange = {
        val email = emailInput.value.trim()
        if (email.isBlank() || !emailInput.checkValidity()) emailInput.reportValidity()
        else saveAccount { AccountApi.updateEmail(email) }
    }

    // Employee management section (visible for admin)
    if (isAdmin && crmAccessible) {
        appendChild(div("settings-team") {
            appendChild(div("settings-team-heading") {
                appendChild(div("settings-section-heading") {
                    appendChild(div("settings-section-icon team-icon") { textContent = "К" })
                    appendChild(div {
                        appendChild(tag("h3") { textContent = "Команда" })
                        appendChild(div("muted") { textContent = "Сотрудники, менеджеры и их доступ к системе" })
                    })
                })
                appendChild(button("+ Добавить сотрудника", "primary") {
                    showAddEmployeeModal {
                        renderApp()
                    }
                })
            })
            val showInactive=(document.createElement("input") as HTMLInputElement).apply {
                type="checkbox";checked=includeInactive
                onchange={includeInactive=checked;renderApp()}
            }
            appendChild(tag("label") { appendChild(showInactive);appendChild(document.createTextNode(" Показывать отключённых")) })
            appendChild(employeesContainer)
        })
    }

    crm.runUi {
        val settings = AccountApi.current()
        nameInput.value = settings.name
        emailInput.value = settings.email
        ready = true
        nameInput.disabled = false
        emailInput.disabled = false

        if (isAdmin && crmAccessible) {
            val employees = TeamApi.list().filter { includeInactive || it.active }
            employeesContainer.innerHTML = ""

            if (employees.isEmpty()) {
                employeesContainer.appendChild(div("muted") { textContent = "Нет зарегистрированных сотрудников" })
            } else {
                employeesContainer.appendChild(div("table-wrap") {
                    appendChild(tag("table") {
                        appendChild(tag("thead") {
                            appendChild(tag("tr") {
                                listOf("Имя", "Email", "Должность", "Действия").forEach {
                                    appendChild(tag("th") { textContent = it })
                                }
                            })
                        })
                        appendChild(tag("tbody") {
                            employees.forEach { emp ->
                                appendChild(tag("tr") {
                                    appendChild(tag("td") { appendChild(button(emp.name,"link-btn") { runUi { openEmployeeEditor(TeamApi.get(emp.id)) } }) })
                                    appendChild(tag("td") { textContent = emp.email })
                                    appendChild(tag("td") { textContent = emp.role.title + if(emp.active) "" else " · Отключён" })
                                    appendChild(tag("td") {
                                        val protectedAccount = emp.role == UserRole.ADMIN || emp.id == currentUser?.id
                                        if (protectedAccount) {
                                            appendChild(tag("span", "badge blue") { textContent = "Защищённая учётная запись" })
                                        } else {
                                            appendChild(button("Удалить", "secondary") {
                                                if (window.confirm("Отключить сотрудника ${emp.name}? Данные сотрудника будут сохранены.")) {
                                                    crm.runUi {
                                                        TeamApi.deactivate(emp)
                                                        renderApp()
                                                    }
                                                }
                                            }.apply {
                                                setAttribute("style", "font-size: 11px; padding: 4px 8px; color: #e53e3e; border-color: #fed7d7;")
                                            })
                                        }
                                    })
                                })
                            }
                        })
                    })
                })
            }
        }
    }
}

private fun showAddEmployeeModal(onSuccess: () -> Unit) {
    val root = document.getElementById("root") ?: return

    val nameInput = (document.createElement("input") as HTMLInputElement).apply { className = "form-control"; placeholder = "Иван Иванов" }
    val emailInput = (document.createElement("input") as HTMLInputElement).apply { className = "form-control"; placeholder = "login@flexcrm.ru" }
    emailInput.type = "email"
    val passwordInput = (document.createElement("input") as HTMLInputElement).apply {
        className = "form-control"
        type = "password"
        placeholder = "Пароль для входа"
        autocomplete = "new-password"
        setAttribute("aria-label", "Пароль сотрудника")
    }
    val roleSelect = (document.createElement("select") as HTMLSelectElement).apply {
        className = "form-control"
        innerHTML = """
            <option value="MANAGER">Менеджер</option>
            <option value="EMPLOYEE">Сотрудник</option>
        """.trimIndent()
    }

    lateinit var modalBackdrop: Element

    val modal = div("modal-backdrop") {
        modalBackdrop = this
        appendChild(div("modal") {
            appendChild(tag("h2") { textContent = "Добавить сотрудника" })

            appendChild(div("form-group") { appendChild(tag("label") { textContent = "Имя *" }); appendChild(nameInput) })
            appendChild(div("form-group") { appendChild(tag("label") { textContent = "Логин (Email) *" }); appendChild(emailInput) })
            appendChild(div("form-group") { appendChild(tag("label") { textContent = "Пароль *" }); appendChild(passwordInput) })
            appendChild(div("muted") { textContent = "Передайте сотруднику email и пароль для первого входа." })
            appendChild(div("form-group") { appendChild(tag("label") { textContent = "Роль / Должность" }); appendChild(roleSelect) })

            appendChild(div("modal-actions") {
                appendChild(button("Отмена", "secondary") {
                    root.removeChild(modalBackdrop)
                })
                appendChild(button("Создать", "primary") {
                    if (nameInput.value.isBlank() || !emailInput.checkValidity() || emailInput.value.isBlank() || passwordInput.value.isBlank()) {
                        window.alert("Укажите имя, корректный email и пароль")
                        return@button
                    }
                    val password = passwordInput.value
                    if ((js("Array.from(password).length") as Int) < 8 || password.encodeToByteArray().size > 72) {
                        window.alert("Пароль должен содержать минимум 8 символов и занимать до 72 байт UTF-8")
                        return@button
                    }

                    val role = UserRole.valueOf(roleSelect.value)
                    crm.runUi {
                        runCatching { TeamApi.create(nameInput.value, emailInput.value, password, role) }
                            .onSuccess {
                                root.removeChild(modalBackdrop)
                                onSuccess()
                            }
                            .onFailure { error ->
                                window.alert(error.message ?: "Не удалось создать сотрудника")
                            }
                    }
                })
            })
        })
    }

    root.appendChild(modal)
}

private fun openEmployeeEditor(account: Account) {
    val locked = account.role == UserRole.ADMIN
    val modal = div("modal-backdrop")
    modal.appendChild(div("modal") {
        appendChild(tag("h2") { textContent = "Карточка сотрудника" })

        fun input(title: String, value: String, kind: String = "text"): HTMLInputElement {
            val control = (document.createElement("input") as HTMLInputElement).apply {
                className = "form-control"
                type = kind
                this.value = value
                disabled = !isAdmin || kind == "email"
            }
            appendChild(tag("label", "form-group") { textContent = title; appendChild(control) })
            return control
        }

        val first = input("Имя", account.firstName)
        val last = input("Фамилия", account.lastName)
        input("Email", account.email, "email")

        val roles = if (locked) listOf(UserRole.ADMIN) else listOf(UserRole.EMPLOYEE, UserRole.MANAGER)
        val role = (document.createElement("select") as HTMLSelectElement).apply {
            className = "form-control"
            roles.forEach { option ->
                appendChild(tag("option") { setAttribute("value", option.name); textContent = option.title })
            }
            value = account.role.name
            disabled = !isAdmin || locked
        }
        appendChild(tag("label", "form-group") { textContent = "Роль"; appendChild(role) })

        val active = (document.createElement("input") as HTMLInputElement).apply {
            type = "checkbox"
            checked = account.active
            disabled = !isAdmin || locked
        }
        appendChild(tag("label") { appendChild(active); appendChild(document.createTextNode(" Активен")) })

        appendChild(div("modal-actions") {
            appendChild(button("Закрыть", "secondary") { modal.remove() })
            if (isAdmin) appendChild(button("Сохранить", "primary") {
                runUi {
                    val firstName = first.value.trim()
                    require(firstName.isNotBlank()) { "Введите имя" }
                    TeamApi.update(account, firstName, last.value.trim(), UserRole.valueOf(role.value), active.checked)
                    modal.remove()
                    reloadSession()
                }
            })
        })
    })
    document.getElementById("root")?.appendChild(modal)
}
