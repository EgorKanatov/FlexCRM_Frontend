package crm.pages

import crm.*
import crm.api.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import crm.api.CrmRepository
import crm.api.EmployeeDto
import crm.api.FlexCrmApiProvider
import crm.api.SettingsDto
import crm.renderApp
import crm.utils.*
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.w3c.dom.Element
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLSelectElement

private var includeInactive = false
private val accountSaveMutex = Mutex()

private val repository: CrmRepository = FlexCrmApiProvider.repository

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

    fun saveAccount(body:dynamic) {
        if(!ready) return
        val actor=currentUser?.employeeId?.let {LocalIdentity.uuid(it)} ?: return
        runUi {
            accountSaveMutex.withLock {
                val currentActor=currentUser?.employeeId?.let {LocalIdentity.uuid(it)}
                if(currentActor==actor) {
                    val saved=api("updateMe",body=body)
                    val stillCurrent=currentUser?.employeeId?.let {LocalIdentity.uuid(it)}
                    if(stillCurrent==actor) {
                        val nextName="${saved.First_Name} ${saved.Last_Name ?: ""}".trim()
                        currentUser=currentUser?.copy(name=nextName,email=saved.Email as String)
                        window.sessionStorage.setItem("crm-email",saved.Email as String)
                        document.querySelector(".topbar .user strong")?.textContent=nextName
                    }
                }
            }
        }
    }
    nameInput.onchange={
        val parts=nameInput.value.trim().split(Regex("\\s+"),limit=2)
        if(parts.firstOrNull().isNullOrBlank()) window.alert("Укажите имя")
        else saveAccount(obj("first_name" to parts[0],"last_name" to parts.getOrElse(1){""}))
    }
    emailInput.onchange={
        if(emailInput.value.isBlank()||!emailInput.checkValidity()) emailInput.reportValidity()
        else saveAccount(obj("email" to emailInput.value.trim()))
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
        val settings = repository.getSettings()
        nameInput.value = settings.name
        emailInput.value = settings.email
        ready = true
        nameInput.disabled = false
        emailInput.disabled = false

        if (isAdmin && crmAccessible) {
            val employees = repository.getEmployees().filter { includeInactive || it.active }
            employeesContainer.innerHTML = ""

            if (employees.isEmpty()) {
                employeesContainer.appendChild(div("muted") { textContent = "Нет зарегистрированных сотрудников" })
            } else {
                employeesContainer.appendChild(div("table-wrap") {
                    appendChild(tag("table") {
                        appendChild(tag("thead") {
                            appendChild(tag("tr") {
                                listOf("Имя", "Email", "Должность", "Телефон", "Действия").forEach {
                                    appendChild(tag("th") { textContent = it })
                                }
                            })
                        })
                        appendChild(tag("tbody") {
                            employees.forEach { emp ->
                                appendChild(tag("tr") {
                                    appendChild(tag("td") { appendChild(button(emp.name,"link-btn") { runUi { openEmployeeEditor(api("getUserById",mapOf("id" to LocalIdentity.uuid(emp.id)))) } }) })
                                    appendChild(tag("td") { textContent = emp.email })
                                    appendChild(tag("td") { textContent = emp.role + if(emp.active) "" else " · Отключён" })
                                    appendChild(tag("td") { textContent = emp.phone })
                                    appendChild(tag("td") {
                                        val protectedAccount = emp.role.contains("Администратор", ignoreCase = true) ||
                                            emp.role.contains("Владелец", ignoreCase = true) ||
                                            emp.email.equals(currentUser?.email, ignoreCase = true)
                                        if (protectedAccount) {
                                            appendChild(tag("span", "badge blue") { textContent = "Защищённая учётная запись" })
                                        } else {
                                            appendChild(button("Удалить", "secondary") {
                                                if (window.confirm("Отключить сотрудника ${emp.name}? Данные сотрудника будут сохранены.")) {
                                                    crm.runUi {
                                                        repository.deleteEmployee(emp.id)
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
    val phoneInput = (document.createElement("input") as HTMLInputElement).apply { className = "form-control"; placeholder = "+7 999 000-00-00" }
    val roleSelect = (document.createElement("select") as HTMLSelectElement).apply {
        className = "form-control"
        innerHTML = """
            <option value="Менеджер">Менеджер</option>
            <option value="Сотрудник">Сотрудник</option>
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

                    val newEmp = EmployeeDto(
                        id = 0,
                        name = nameInput.value,
                        email = emailInput.value,
                        role = roleSelect.value,
                        phone = phoneInput.value.ifBlank { "-" }
                    )

                    crm.runUi {
                        runCatching { repository.addEmployee(newEmp, passwordInput.value) }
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

private fun openEmployeeEditor(user: dynamic) {
    val creating = user == null
    val locked = user?.Role == "ADMIN"
    val modal = div("modal-backdrop")
    modal.appendChild(div("modal") {
        appendChild(tag("h2") { textContent = if (creating) "Новый сотрудник" else "Карточка сотрудника" })
        fun input(title: String, value: String, kind: String = "text"): HTMLInputElement {
            val control = (document.createElement("input") as HTMLInputElement).apply {
                className = "form-control"
                type = kind
                this.value = value
                disabled = !isAdmin || (!creating && kind == "email")
            }
            appendChild(tag("label","form-group") { textContent = title; appendChild(control) })
            return control
        }
        val first = input("Имя", user?.First_Name ?: "")
        val last = input("Фамилия", user?.Last_Name ?: "")
        val email = input("Email", user?.Email ?: "", "email")
        val pass = if (creating) input("Пароль · от 8 символов", "", "password") else null
        val role = (document.createElement("select") as HTMLSelectElement).apply {
            className = "form-control"
            for (code in if (locked) listOf("ADMIN") else listOf("EMPLOYEE", "MANAGER")) {
                appendChild(tag("option") { setAttribute("value", code); textContent = userRoleTitle(code) })
            }
            value = user?.Role ?: "EMPLOYEE"
            disabled = !isAdmin || locked
        }
        appendChild(tag("label","form-group") { textContent = "Роль"; appendChild(role) })
        val active = (document.createElement("input") as HTMLInputElement).apply {
            type = "checkbox"; checked = user?.Is_active != false; disabled = !isAdmin || locked
        }
        if (!creating) appendChild(tag("label") { appendChild(active); appendChild(document.createTextNode(" Активен")) })
        appendChild(div("modal-actions") {
            appendChild(button("Закрыть","secondary") { modal.remove() })
            if (isAdmin) appendChild(button("Сохранить","primary") {
                runUi {
                    require(first.value.isNotBlank()) { "Введите имя" }
                    if (creating) {
                        require(email.value.isNotBlank() && email.checkValidity()) { "Проверьте email" }
                        val body = obj("first_name" to first.value.trim(), "last_name" to last.value.trim(),
                            "email" to email.value.trim(), "password" to pass!!.value, "role" to role.value)
                        // /register/user требует фамилию, /users допускает её отсутствие.
                        api(if (last.value.isBlank()) "createUser" else "registerUser", body = body)
                    } else {
                        val body = obj("firstName" to first.value.trim(), "lastName" to last.value.trim())
                        if (!locked) { body.role = role.value; body.isActive = active.checked }
                        api("updateUser", mapOf("id" to (user.ID as String)), body)
                    }
                    modal.remove()
                    reloadSession()
                }
            })
        })
    })
    document.getElementById("root")?.appendChild(modal)
}

private fun userRoleTitle(role:String)=UserRole.entries.firstOrNull { it.name==role }?.title ?: role
