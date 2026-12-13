package crm.pages

import crm.*
import crm.api.*
import crm.utils.*
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.Element
import org.w3c.dom.HTMLInputElement
import kotlin.js.Date

fun renderProfile(): Element = div {
    val profile = div()
    appendChild(div("page-head") {
        appendChild(button("← Клиенты", "secondary") { returnToClients() })
    })
    appendChild(profile)

    val id = selectedClientId
    if (id == null) {
        profile.appendChild(div("panel") { textContent = "Клиент не выбран" })
        return@div
    }
    val params = mapOf("id" to id)
    profile.textContent = "Загрузка профиля…"
    runUi {
        val client = try {
            api("getClientById", params)
        } catch (error: Throwable) {
            profile.textContent = "Не удалось загрузить профиль клиента"
            throw error
        }
        profile.textContent = ""
        val company = clientValue(client.company_name)
        val isCompany = clientValue(client.client_type) == "COMPANY"
        val name = clientFullName(client)
        val title = if (isCompany) company.ifBlank { name } else name

        profile.appendChild(div("profile-head") {
            val initials = title.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1) }
            appendChild(div("avatar") { textContent = initials.uppercase() })
            appendChild(div {
                appendChild(tag("h1") { textContent = title.ifBlank { "Клиент" } })
                appendChild(clientTypeBadge(clientValue(client.client_type)))
            })
            appendChild(div {
                setAttribute("style", "display: flex; flex-wrap: wrap; gap: 8px; margin-left: auto;")
                appendChild(button("Редактировать", "secondary") { openClientEditor(client) })
                appendChild(button("Удалить клиента", "secondary") {
                    confirmClientAction("Удалить клиента «$title»?") {
                        api("deleteClient", params)
                        returnToClients()
                    }
                })
            })
        })
        profile.appendChild(div("profile-grid") {
            appendChild(div {
                appendChild(div("profile-card") {
                    appendChild(tag("h3") { textContent = "Контактная информация" })
                    appendChild(profileField(if (isCompany) "Представитель" else "Имя и фамилия", name))
                    appendChild(profileField("Телефон", clientValue(client.phone)))
                    appendChild(profileField("Email", clientValue(client.email)))
                    appendChild(profileField("Ответственный", clientValue(client.responsible_user_name)))
                    appendChild(profileField("Описание", clientValue(client.description)))
                })
                if (isCompany) appendChild(renderClientContacts(params))
            })
            appendChild(div {
                appendChild(renderClientTags(params))
                appendChild(renderClientComments(params))
            })
        })
    }
}

private fun returnToClients() {
    selectedClientId = null
    currentPage = Page.CLIENTS
    renderApp()
}

private fun profileField(label: String, value: String): Element = div("field") {
    appendChild(tag("span", "muted") { textContent = label })
    appendChild(tag("strong") {
        textContent = value.ifBlank { "—" }
        setAttribute("style", "white-space: pre-wrap; overflow-wrap: anywhere;")
    })
}

private fun loadClientSection(list: Element, operation: String, params: Map<String, String>, show: (List<dynamic>) -> Unit) {
    list.textContent = "Загрузка…"
    runUi {
        try {
            val records = items(api(operation, params))
            list.textContent = ""
            show(records)
        } catch (error: Throwable) {
            list.textContent = "Не удалось загрузить данные"
            throw error
        }
    }
}

private fun renderClientContacts(params: Map<String, String>): Element = div("profile-card") {
    appendChild(profileSectionHead("Контакты") {
        appendChild(button("+ Контакт", "secondary") { openContactEditor(params) })
    })
    val list = div()
    appendChild(list)
    loadClientSection(list, "getClientContacts", params) { contacts ->
        if (contacts.isEmpty()) list.appendChild(div("muted") { textContent = "Нет контактов" })
        contacts.forEach { contact ->
            val name = clientFullName(contact)
            val contactParams = params + ("contact_id" to clientValue(contact.id))
            list.appendChild(div("field") {
                setAttribute("style", "margin: 12px 0;")
                appendChild(tag("strong") { textContent = name })
                if (contact.is_primary == true) {
                    appendChild(tag("span", "badge blue") { textContent = "Основной контакт" })
                }
                listOf(clientValue(contact.position), clientValue(contact.phone), clientValue(contact.email))
                    .filter { it.isNotBlank() }
                    .forEach { value -> appendChild(div("muted") { textContent = value }) }
                appendChild(div {
                    appendChild(button("Редактировать", "link-btn") { openContactEditor(params, contact) })
                    appendChild(button("Удалить", "link-btn") {
                        confirmClientAction("Удалить контакт «$name»?") {
                            api("deleteClientContacts", contactParams)
                            renderApp()
                        }
                    })
                })
            })
        }
    }
}

private fun openContactEditor(params: Map<String, String>, contact: dynamic = null) {
    val contactId = clientValue(contact?.id)
    val first = clientInput(clientValue(contact?.first_name), 100).apply { required = true }
    val last = clientInput(clientValue(contact?.last_name), 100)
    val position = clientInput(clientValue(contact?.position), 150)
    val email = clientInput(clientValue(contact?.email), 255, type = "email")
    val phone = clientInput(clientValue(contact?.phone), 50, type = "tel")
    val primary = profileCheckbox(contact?.is_primary == true)
    last.required = primary.checked
    primary.onchange = { last.required = primary.checked }
    clientModal(if (contactId.isBlank()) "Новый контакт" else "Редактировать контакт", {
        appendChild(clientFormField("Имя", first))
        appendChild(clientFormField("Фамилия", last))
        appendChild(clientFormField("Должность", position))
        appendChild(clientFormField("Телефон", phone))
        appendChild(clientFormField("Email", email))
        appendChild(profileCheckboxLabel("Основной контакт", primary))
    }) {
        val firstName = first.value.trim()
        val lastName = last.value.trim()
        require(firstName.isNotEmpty()) { "Укажите имя контакта" }
        require(!primary.checked || lastName.isNotEmpty()) { "Укажите фамилию основного контакта" }
        val body = obj(
            "first_name" to firstName,
            "last_name" to lastName.ifBlank { null },
            "position" to position.value.trim().ifBlank { null },
            "email" to email.value.trim().ifBlank { null },
            "phone" to phone.value.trim().ifBlank { null },
            "is_primary" to primary.checked
        )
        if (contactId.isBlank()) {
            api("createClientContacts", params, body)
        } else {
            api("updateClientContacts", params + ("contact_id" to contactId), body)
        }
        renderApp()
    }
}

private fun renderClientComments(params: Map<String, String>): Element = div("profile-card") {
    appendChild(tag("h3") { textContent = "Комментарии" })
    val list = div()
    appendChild(list)
    loadClientSection(list, "getClientComments", params) { comments ->
        if (comments.isEmpty()) list.appendChild(div("muted") { textContent = "Пока нет комментариев" })
        comments.forEach { comment ->
            val commentParams = params + ("comment_id" to clientValue(comment.id))
            list.appendChild(div {
                setAttribute("style", "padding: 8px 0; border-bottom: 1px solid #f0f0f0;")
                appendChild(tag("strong") { textContent = clientValue(comment.author_name) })
                appendChild(tag("p") {
                    textContent = clientValue(comment.text)
                    setAttribute("style", "margin: 4px 0; white-space: pre-wrap; overflow-wrap: anywhere;")
                })
                appendChild(tag("span", "muted") {
                    textContent = clientValue(comment.created_at).takeIf { it.isNotBlank() }?.let { Date(it).toLocaleString() }
                })
                appendChild(div {
                    appendChild(button("Редактировать", "link-btn") {
                        val input = clientTextArea(clientValue(comment.text), 10000).apply { required = true }
                        clientModal("Редактировать комментарий", {
                            appendChild(clientFormField("Комментарий", input))
                        }) {
                            val value = input.value.trim()
                            require(value.isNotEmpty()) { "Введите текст комментария" }
                            api("updateClientComments", commentParams, obj("text" to value))
                            renderApp()
                        }
                    })
                    appendChild(button("Удалить", "link-btn") {
                        confirmClientAction("Удалить комментарий?") {
                            api("deleteClientComments", commentParams)
                            renderApp()
                        }
                    })
                })
            })
        }
    }
    val input = clientTextArea("", 10000).apply { placeholder = "Написать комментарий…" }
    appendChild(div {
        setAttribute("style", "margin-top: 12px;")
        appendChild(clientFormField("Новый комментарий", input))
        val submit = button("Отправить", "primary") {}
        submit.onclick = {
            val value = input.value.trim()
            if (value.isNotEmpty() && !submit.disabled) {
                submit.disabled = true
                runUi {
                    try {
                        api("createClientComments", params, obj("text" to value))
                        renderApp()
                    } finally {
                        submit.disabled = false
                    }
                }
            }
        }
        appendChild(submit)
    })
}

private fun renderClientTags(params: Map<String, String>): Element = div("profile-card") {
    appendChild(profileSectionHead("Теги") {
        appendChild(button("Изменить теги", "secondary") { openTagsEditor(params) })
        appendChild(button("+ Создать тег", "secondary") {
            val name = clientInput("", 100).apply { required = true }
            clientModal("Новый тег компании", { appendChild(clientFormField("Название тега", name)) }) {
                val value = name.value.trim()
                require(value.isNotEmpty()) { "Введите название тега" }
                api("createCompanyTag", body = obj("name" to value))
                openTagsEditor(params)
            }
        })
    })
    val list = div("tags")
    appendChild(list)
    loadClientSection(list, "getClientTags", params) { tags ->
        if (tags.isEmpty()) list.appendChild(tag("span", "muted") { textContent = "Нет тегов" })
        tags.forEach { item ->
            list.appendChild(tag("span", "tag blue") { textContent = clientValue(item.name) })
        }
    }
}

private fun openTagsEditor(params: Map<String, String>) {
    runUi {
        val companyTags = items(api("getCompanyTags"))
        val assigned = items(api("getClientTags", params)).map { item -> clientValue(item.id) }.toSet()
        val choices = companyTags.map { item ->
            val id = clientValue(item.id)
            Triple(id, clientValue(item.name), profileCheckbox(id in assigned))
        }
        clientModal("Теги клиента", {
            if (choices.isEmpty()) appendChild(div("muted") { textContent = "В компании пока нет тегов" })
            choices.forEach { (_, label, checkbox) -> appendChild(profileCheckboxLabel(label, checkbox)) }
        }) {
            val ids = choices.filter { it.third.checked }.map { it.first }
            require(ids.size <= 100) { "Можно выбрать не более 100 тегов" }
            api("setClientTags", params, obj("tag_ids" to ids.toTypedArray()))
            renderApp()
        }
    }
}

private fun profileSectionHead(title: String, actions: Element.() -> Unit): Element = div {
    setAttribute("style", "display: flex; flex-wrap: wrap; justify-content: space-between; align-items: baseline; gap: 8px;")
    appendChild(tag("h3") { textContent = title })
    appendChild(div {
        setAttribute("style", "display: flex; flex-wrap: wrap; gap: 6px;")
        actions()
    })
}

private fun profileCheckbox(selected: Boolean): HTMLInputElement =
    (document.createElement("input") as HTMLInputElement).apply {
        type = "checkbox"
        checked = selected
    }

private fun profileCheckboxLabel(label: String, checkbox: HTMLInputElement): Element = tag("label") {
    setAttribute("style", "display: flex; align-items: center; gap: 8px; margin: 8px 0;")
    appendChild(checkbox)
    appendChild(tag("span") { textContent = label })
}

private fun confirmClientAction(message: String, action: suspend () -> Unit) {
    if (window.confirm(message)) runUi(action)
}
