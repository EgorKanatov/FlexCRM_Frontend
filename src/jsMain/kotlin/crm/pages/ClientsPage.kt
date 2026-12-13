package crm.pages

import crm.*
import crm.api.*
import crm.utils.*
import kotlinx.browser.document
import org.w3c.dom.Element
import org.w3c.dom.HTMLFormElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLOptionElement
import org.w3c.dom.HTMLSelectElement
import org.w3c.dom.HTMLTextAreaElement

private val clientTypes = listOf("PERSON" to "Физическое лицо", "COMPANY" to "Компания")

fun renderClients(): Element = div {
    val table = div { textContent = "Загрузка списка клиентов…" }

    appendChild(div("page-head") {
        appendChild(tag("h1") { textContent = "Клиенты" })
        appendChild(button("+ Добавить клиента", "primary") { openClientEditor() })
    })
    appendChild(table)
    runUi {
        try {
            val clients = items(api("getClients"))
            table.textContent = ""
            table.appendChild(renderClientTable(clients))
        } catch (error: Throwable) {
            table.textContent = "Не удалось загрузить список клиентов"
            throw error
        }
    }
}

private fun renderClientTable(clients: List<dynamic>): Element = div("table-wrap") {
    appendChild(tag("table") {
        appendChild(tag("thead") {
            appendChild(tag("tr") {
                listOf("Имя", "Компания", "Телефон", "Email", "Тип", "Ответственный").forEach { heading ->
                    appendChild(tag("th") { textContent = heading })
                }
            })
        })
        appendChild(tag("tbody") {
            if (clients.isEmpty()) {
                appendChild(tag("tr") {
                    appendChild(tag("td", "muted") {
                        setAttribute("colspan", "6")
                        textContent = "Клиенты не найдены"
                    })
                })
            }
            clients.forEach { client ->
                appendChild(tag("tr") {
                    val id = clientValue(client.id)
                    val company = clientValue(client.company_name)
                    val name = clientFullName(client).ifBlank { company.ifBlank { "Клиент" } }
                    appendChild(tag("td") {
                        appendChild(button(name, "link-btn") {
                            selectedClientId = id
                            currentPage = Page.PROFILE
                            renderApp()
                        })
                    })
                    appendChild(tag("td") { textContent = company.ifBlank { "—" } })
                    appendChild(tag("td") { textContent = clientValue(client.phone).ifBlank { "—" } })
                    appendChild(tag("td") { textContent = clientValue(client.email).ifBlank { "—" } })
                    appendChild(tag("td") { appendChild(clientTypeBadge(clientValue(client.client_type))) })
                    appendChild(tag("td") { textContent = clientValue(client.responsible_user_name).ifBlank { "—" } })
                })
            }
        })
    })
}

internal fun openClientEditor(client: dynamic = null) {
    runUi {
        val users = items(api("getUserOptions"))
        val id = clientValue(client?.id)
        val type = clientSelect(clientTypes, clientValue(client?.client_type).ifBlank { "PERSON" })
        val firstName = clientInput(clientValue(client?.first_name), 100).apply { required = true }
        val lastName = clientInput(clientValue(client?.last_name), 100).apply { required = true }
        val middleName = clientInput(clientValue(client?.middle_name), 100)
        val company = clientInput(clientValue(client?.company_name), 255)
        val companyField = clientFormField("Название компании", company)
        val email = clientInput(clientValue(client?.email), 255, type = "email")
        val phone = clientInput(clientValue(client?.phone), 50, type = "tel")
        val description = clientTextArea(clientValue(client?.description), 10000)
        val responsibleName = clientValue(client?.responsible_user_name)
        val responsibleId = clientValue(client?.responsible_user_id).ifBlank {
            val matching = users.filter { user -> clientFullName(user) == responsibleName }
            if (matching.size == 1 && responsibleName.isNotBlank()) {
                // Проверяем назначение по ID, чтобы не выбрать активного однофамильца
                // вместо отключённого сотрудника, которого нет в списке options.
                val candidate = clientValue(matching.single().id)
                val owned = items(api("getClients", mapOf("responsible_user_id" to candidate)))
                if (owned.any { it.id == id }) candidate else ""
            } else ""
        }
        val responsible = clientSelect(listOf("" to "Без ответственного") + users.map { user ->
            clientValue(user.id) to clientFullName(user)
        }, responsibleId)
        if ((responsibleId.isNotBlank() && responsible.selectedIndex < 0) ||
            (responsibleId.isBlank() && responsibleName.isNotBlank())
        ) {
            if(responsibleId.isNotBlank()) {
                addClientOption(responsible,responsibleId,"${responsibleName.ifBlank { "Текущий ответственный" }} (отключён)")
                responsible.value=responsibleId
            } else {
                addClientOption(responsible, "unresolved", "${responsibleName.ifBlank { "Ответственный" }} (выберите сотрудника)")
                responsible.value = "unresolved"
            }
        }

        fun updateCompanyField() {
            val companyClient = type.value == "COMPANY"
            if (companyClient) companyField.removeAttribute("hidden") else companyField.setAttribute("hidden", "")
            company.required = companyClient
            companyField.asDynamic().style.display = if(companyClient) "" else "none"
        }
        type.onchange = { updateCompanyField() }
        updateCompanyField()

        clientModal(if (id.isBlank()) "Новый клиент" else "Редактировать клиента", {
            appendChild(clientFormField("Тип клиента", type))
            appendChild(clientFormField("Имя", firstName))
            appendChild(clientFormField("Фамилия", lastName))
            appendChild(clientFormField("Отчество", middleName))
            appendChild(companyField)
            appendChild(clientFormField("Телефон", phone))
            appendChild(clientFormField("Email", email))
            appendChild(clientFormField("Ответственный", responsible))
            appendChild(clientFormField("Описание", description))
        }) {
            val first = firstName.value.trim()
            val last = lastName.value.trim()
            val companyName = company.value.trim()
            require(first.isNotEmpty() && last.isNotEmpty()) { "Укажите имя и фамилию" }
            require(type.value != "COMPANY" || companyName.isNotEmpty()) { "Укажите название компании" }
            require(responsible.value != "unresolved") { "Выберите ответственного или снимите назначение" }
            val body = obj(
                "client_type" to type.value,
                "first_name" to first,
                "last_name" to last,
                "middle_name" to middleName.value.trim().ifBlank { null },
                "company_name" to if (type.value == "COMPANY") companyName else null,
                "email" to email.value.trim().ifBlank { null },
                "phone" to phone.value.trim().ifBlank { null },
                "responsible_user_id" to responsible.value.ifBlank { null },
                "description" to description.value.trim().ifBlank { null },
            )
            if (id.isBlank()) api("createClient", body = body) else api("updateClient", mapOf("id" to id), body)
            renderApp()
        }
    }
}

internal fun clientValue(value: dynamic): String = value as? String ?: ""

internal fun clientFullName(value: dynamic): String =
    listOf(clientValue(value.first_name), clientValue(value.last_name)).filter { it.isNotBlank() }.joinToString(" ")

internal fun clientTypeBadge(type: String): Element =
    tag("span", if (type == "COMPANY") "badge blue" else "badge") {
        textContent = clientTypes.firstOrNull { it.first == type }?.second ?: type
    }

internal fun clientInput(value: String, limit: Int, hint: String = "", type: String = "text"): HTMLInputElement =
    (document.createElement("input") as HTMLInputElement).apply {
        className = "form-control"
        this.type = type
        this.value = value
        maxLength = limit
        placeholder = hint
    }

internal fun clientTextArea(value: String, limit: Int): HTMLTextAreaElement =
    (document.createElement("textarea") as HTMLTextAreaElement).apply {
        className = "form-control"
        this.value = value
        maxLength = limit
        rows = 3
    }

private fun addClientOption(select: HTMLSelectElement, value: String, label: String) {
    select.appendChild((document.createElement("option") as HTMLOptionElement).apply {
        this.value = value
        textContent = label
    })
}

private fun clientSelect(options: List<Pair<String, String>>, selected: String = ""): HTMLSelectElement =
    (document.createElement("select") as HTMLSelectElement).apply {
        className = "form-control"
        options.forEach { (value, label) -> addClientOption(this, value, label) }
        value = selected
    }

internal fun clientFormField(label: String, control: Element): Element = div("form-group") {
    appendChild(tag("label") {
        appendChild(tag("span") { textContent = label })
        appendChild(control)
    })
}

internal fun clientModal(title: String, fields: Element.() -> Unit, save: suspend () -> Unit) {
    val root = document.getElementById("root") ?: return
    val backdrop = div("modal-backdrop")
    val form = (document.createElement("form") as HTMLFormElement).apply {
        className = "modal"
        setAttribute("role", "dialog")
        setAttribute("aria-modal", "true")
        setAttribute("aria-label", title)
        setAttribute("style", "max-height: calc(100dvh - 32px); overflow: auto;")
        appendChild(tag("h2") { textContent = title })
        fields()
    }
    val cancel = button("Отмена", "secondary") { backdrop.remove() }.apply { type = "button" }
    val submit = button("Сохранить", "primary") {}
    form.appendChild(div("modal-actions") {
        appendChild(cancel)
        appendChild(submit)
    })
    form.addEventListener("submit", { event ->
        event.preventDefault()
        if (!submit.disabled) {
            submit.disabled = true
            cancel.disabled = true
            runUi {
                try {
                    save()
                    backdrop.remove()
                } finally {
                    submit.disabled = false
                    cancel.disabled = false
                }
            }
        }
    })
    backdrop.appendChild(form)
    root.appendChild(backdrop)
}
