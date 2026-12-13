package crm.pages

import crm.currentUser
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

private val repository: CrmRepository = FlexCrmApiProvider.repository

fun renderSettings(): Element = div {
    val nameInput = (document.createElement("input") as HTMLInputElement).apply { className = "form-control" }
    val emailInput = (document.createElement("input") as HTMLInputElement).apply { className = "form-control" }
    val employeesContainer = div().apply { textContent = "Загрузка сотрудников..." }

    appendChild(div("page-head") {
        appendChild(div {
            appendChild(tag("h1") { textContent = "Настройки" })
            appendChild(div("muted") { textContent = "Конфигурация системы и управление персоналом" })
        })
        appendChild(button("Сохранить изменения", "primary") {
            val updated = SettingsDto(
                name = nameInput.value,
                email = emailInput.value
            )
            MainScope().launch {
                runCatching { repository.updateSettings(updated) }
                    .onSuccess {
                        window.alert("Изменения сохранены")
                    }
                    .onFailure { error -> window.alert(error.message ?: "Не удалось сохранить настройки") }
            }
        })
    })

    appendChild(div("settings-account panel") {
        appendChild(div("settings-section-heading") {
            appendChild(div("settings-section-icon") { textContent = "П" })
            appendChild(div {
                appendChild(tag("h3") { textContent = "Профиль аккаунта" })
                appendChild(div("muted") { textContent = "Имя и контактный адрес владельца аккаунта" })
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

    // Employee management section (visible for admin)
    if (currentUser?.role?.name == "ADMIN") {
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
            appendChild(employeesContainer)
        })
    }

    MainScope().launch {
        val settings = repository.getSettings()
        nameInput.value = settings.name
        emailInput.value = settings.email

        if (currentUser?.role?.name == "ADMIN") {
            val employees = repository.getEmployees()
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
                                    appendChild(tag("td") { textContent = emp.name })
                                    appendChild(tag("td") { textContent = emp.email })
                                    appendChild(tag("td") { textContent = emp.role })
                                    appendChild(tag("td") { textContent = emp.phone })
                                    appendChild(tag("td") {
                                        val protectedAccount = emp.role.contains("Администратор", ignoreCase = true) ||
                                            emp.role.contains("Владелец", ignoreCase = true) ||
                                            emp.email.equals(currentUser?.email, ignoreCase = true)
                                        if (protectedAccount) {
                                            appendChild(tag("span", "badge blue") { textContent = "Защищённая учётная запись" })
                                        } else {
                                            appendChild(button("Удалить", "secondary") {
                                                if (window.confirm("Удалить сотрудника ${emp.name}?")) {
                                                    MainScope().launch {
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

                    MainScope().launch {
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
