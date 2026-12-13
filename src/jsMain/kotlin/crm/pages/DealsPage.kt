package crm.pages

import crm.*
import crm.api.*
import crm.utils.*
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.DragEvent
import org.w3c.dom.Element
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLSelectElement
import org.w3c.dom.HTMLTextAreaElement
import kotlin.js.Date

private var selectedDealsPipeline: String? = null

internal fun clearDealSelection() { selectedDealsPipeline = null }

fun renderDeals(): Element = div {
    val board = div { textContent = "Загрузка сделок…" }
    val controls = div {
        setAttribute("style", "display: flex; flex-wrap: wrap; gap: 10px; align-items: center;")
    }
    appendChild(div("page-head") {
        appendChild(tag("h1") { textContent = "Сделки" })
        appendChild(controls)
    })
    if(isAdmin) controls.appendChild(button("+ Создать воронку","secondary") {
        currentPage=Page.FUNNELS;renderApp();openNewFunnel()
    })
    appendChild(board)

    runUi {
        val pipelines = try {
            val response = api("getDealsBoard")
            items(response.pipelines)
        } catch (error: Throwable) {
            board.textContent = "Не удалось загрузить сделки"
            throw error
        }
        board.innerHTML = ""
        if (pipelines.isEmpty()) {
            board.appendChild(div("panel") {
                appendChild(tag("h3") { textContent = "Нет активных воронок" })
                if (isAdmin) appendChild(button("Настроить воронки", "primary") {
                    currentPage = Page.FUNNELS
                    renderApp()
                })
            })
            return@runUi
        }

        val pipelineSelect = dealSelect(pipelines.map { (it.id as String) to (it.name as String) })
        selectedDealsPipeline?.let { savedId ->
            if (pipelines.any { it.id == savedId }) pipelineSelect.value = savedId
        }
        pipelineSelect.setAttribute("aria-label", "Воронка")
        val add = button("+ Добавить сделку", "primary") {
            runUi { openDealForm(pipelines, pipelineSelect.value) }
        }
        controls.appendChild(pipelineSelect)
        controls.appendChild(add)

        fun drawPipeline() {
            val pipelineId = pipelineSelect.value
            selectedDealsPipeline = pipelineId
            val pipeline = pipelines.first { it.id == pipelineId }
            val stages = items(pipeline.stages)
            add.disabled = stages.isEmpty()
            board.innerHTML = ""
            if (stages.isEmpty()) {
                board.appendChild(div("panel") {
                    appendChild(tag("h3") { textContent = "В этой воронке пока нет стадий" })
                    if(isAdmin) appendChild(button("Добавить стадию", "primary") { currentPage=Page.FUNNELS;renderApp();openStageForPipeline(pipelineId) })
                })
                return
            }
            board.appendChild(div("kanban") {
                stages.forEachIndexed { index, stage ->
                    val stageId = stage.id as String
                    val deals = items(stage.deals)
                    val column = div("kanban-col") {
                        appendChild(div("col-header") {
                            appendChild(div("col-title") { textContent = stage.name as String })
                        })
                        val totals = deals.filter { it.amount != null }.groupBy { it.currency as String }
                            .map { (currency, group) -> dealAmount(group.sumOf { it.amount as Double }, currency) }
                        appendChild(div("col-meta") {
                            textContent = (listOf("Сделок: ${deals.size}") + totals).joinToString(" · ")
                        })
                        deals.forEach { deal ->
                            appendChild(renderDealCard(deal, pipelineId, stages, index, pipelines))
                        }
                        appendChild(button("+ Добавить сделку", "secondary") {
                            runUi { openDealForm(pipelines, pipelineId, stageId) }
                        }.apply { setAttribute("style", "width: 100%; margin-top: 6px;") })
                    }
                    column.addEventListener("dragover", { event ->
                        event.preventDefault()
                        column.classList.add("drag-over")
                    })
                    column.addEventListener("dragleave", { column.classList.remove("drag-over") })
                    column.addEventListener("drop", { event ->
                        event.preventDefault()
                        column.classList.remove("drag-over")
                        val data = event.unsafeCast<DragEvent>().dataTransfer?.getData("text/plain").orEmpty()
                        val (sourceId, dealId) = data.split('|', limit = 2).let {
                            it.getOrElse(0) { "" } to it.getOrElse(1) { "" }
                        }
                        if (sourceId != stageId && stages.any { source ->
                                source.id == sourceId && items(source.deals).any { it.id == dealId }
                            }) {
                            moveDeal(dealId, stageId)
                        }
                    })
                    appendChild(column)
                }
            })
        }

        pipelineSelect.addEventListener("change", { drawPipeline() })
        drawPipeline()
    }
}

private fun renderDealCard(
    deal: dynamic,
    pipelineId: String,
    stages: List<dynamic>,
    stageIndex: Int,
    pipelines: List<dynamic>
): Element = div("deal-card") {
    val id = deal.id as String
    val title = deal.title as String
    val stageId = stages[stageIndex].id as String
    setAttribute("draggable", "true")
    addEventListener("dragstart", { event ->
        event.unsafeCast<DragEvent>().dataTransfer?.setData("text/plain", "$stageId|$id")
    })
    appendChild(tag("strong") { textContent = title })
    appendChild(div("deal-meta") { textContent = dealClientName(deal.client) })
    appendChild(div {
        textContent = (deal.amount as? Double)?.let { dealAmount(it, deal.currency as String) } ?: "Без суммы"
    })
    val responsible = deal.responsible_user_name as? String
    val closeDate = deal.expected_close_at as? String
    appendChild(div("deal-meta") {
        appendChild(tag("span") { textContent = responsible ?: "Ответственный не назначен" })
        if (closeDate != null) {
            appendChild(tag("br"))
            appendChild(tag("span") { textContent = "Закрытие: ${Date(closeDate).toLocaleDateString()}" })
        }
    })
    appendChild(div("deal-card-footer") {
        appendChild(div("card-actions") {
            listOf(-1 to "←", 1 to "→").forEach { (delta, arrow) ->
                val stage = stages.getOrNull(stageIndex + delta)
                if (stage != null) {
                    appendChild(button(arrow, "card-btn") {
                        moveDeal(id, stage.id as String)
                    }.apply { this.title = "Переместить в «${stage.name}»" })
                }
            }
        })
        appendChild(div("card-actions") {
            appendChild(button("✎", "card-btn") {
                runUi { openDealForm(pipelines, pipelineId, stageId, deal) }
            }.apply { this.title = "Редактировать сделку" })
            appendChild(button("🗑️", "card-btn danger") {
                if (window.confirm("Удалить сделку «$title»?")) {
                    runUi {
                        api("deleteDeal", mapOf("id" to id))
                        renderApp()
                    }
                }
            }.apply { this.title = "Удалить сделку" })
        })
    })
}

private fun moveDeal(dealId: String, stageId: String) {
    runUi {
        api("moveDealStage", mapOf("id" to dealId), obj("stage_id" to stageId))
        renderApp()
    }
}

private suspend fun openDealForm(pipelines: List<dynamic>, pipelineId: String, stageId: String? = null, deal: dynamic = null) {
    val root = document.getElementById("root") ?: return
    val currentPageContent = root.firstChild
    val clients = items(api("getClients"))
    val users = items(api("getUserOptions"))
    if (root.firstChild != currentPageContent) return

    val editing = deal != null
    if (!editing && (clients.isEmpty() || users.isEmpty())) {
        error("Для создания сделки нужен клиент и активный ответственный сотрудник")
    }

    val clientOptions = clients.map { (it.id as String) to dealClientName(it) }.toMutableList()
    val currentClient: dynamic = if (editing) deal.client else null
    if (currentClient != null && clientOptions.none { it.first == currentClient.id }) {
        clientOptions.add((currentClient.id as String) to dealClientName(currentClient))
    }
    val clientSelect = dealSelect(clientOptions)
    if (currentClient != null) clientSelect.value = currentClient.id as String

    val preserveOwner = "preserve"
    val ownerOptions = mutableListOf<Pair<String, String>>()
    if (editing) {
        val ownerName = deal.responsible_user_name as? String
        ownerOptions.add(preserveOwner to (ownerName?.let { "$it (текущий)" } ?: "Без изменений"))
        ownerOptions.add("" to "Без ответственного")
    }
    ownerOptions.addAll(users.map { (it.id as String) to dealPersonName(it) })
    val ownerSelect = dealSelect(ownerOptions)
    val pipelineSelect = dealSelect(pipelines.map { (it.id as String) to (it.name as String) })
    pipelineSelect.value = pipelineId
    val stageSelect = dealSelect(emptyList())
    fun updateStages() {
        val pipeline = pipelines.first { it.id == pipelineSelect.value }
        stageSelect.innerHTML = ""
        items(pipeline.stages).forEach { stage ->
            stageSelect.appendChild(dealOption(stage.id as String, stage.name as String))
        }
    }
    updateStages()
    if (stageId != null) stageSelect.value = stageId
    pipelineSelect.addEventListener("change", { updateStages() })

    val titleInput = dealInput(value = if (editing) deal.title as String else "").apply { maxLength = 255 }
    val amountInput = dealInput("number", if (editing) (deal.amount as? Double)?.toString().orEmpty() else "").apply {
        min = "0"
        max = "9999999999999.99"
        step = "0.01"
    }
    val currencyInput = dealInput(value = if (editing) deal.currency as String else "RUB").apply {
        maxLength = 3
        setAttribute("autocapitalize", "characters")
    }
    val description = (document.createElement("textarea") as HTMLTextAreaElement).apply {
        className = "form-control"
        rows = 3
        if (editing) value = (deal.description as? String).orEmpty()
    }
    val initialClose = if (editing) (deal.expected_close_at as? String)?.let(::dealLocalDate).orEmpty() else ""
    val closeInput = dealInput("datetime-local", initialClose)
    val backdrop = div("modal-backdrop")
    backdrop.appendChild(div("modal") {
        setAttribute("role", "dialog")
        setAttribute("aria-modal", "true")
        appendChild(tag("h2") { textContent = if (editing) "Редактировать сделку" else "Новая сделка" })
        appendChild(dealField("Название сделки", titleInput))
        appendChild(dealField("Клиент", clientSelect))
        appendChild(dealField("Сумма", amountInput))
        appendChild(dealField("Валюта", currencyInput))
        appendChild(dealField("Ответственный", ownerSelect))
        if (!editing) {
            appendChild(dealField("Воронка", pipelineSelect))
            appendChild(dealField("Стадия", stageSelect))
        }
        appendChild(dealField("Описание", description))
        appendChild(dealField("Ожидаемая дата закрытия", closeInput))

        appendChild(div("modal-actions") {
            val cancel = button("Отмена", "secondary") { backdrop.parentNode?.removeChild(backdrop) }
            lateinit var save: HTMLButtonElement
            save = button("Сохранить", "primary") {
                val title = titleInput.value.trim()
                val amount = amountInput.value.toDoubleOrNull()
                val currency = currencyInput.value.trim().uppercase()
                if (title.isBlank() || clientSelect.value.isBlank() || !currency.matches(Regex("[A-Z]{3}"))) {
                    window.alert("Укажите название сделки, клиента и трёхбуквенный код валюты")
                    return@button
                }
                if ((!editing && amount == null) || !amountInput.checkValidity()) {
                    window.alert("Укажите неотрицательную сумму с точностью до двух знаков после запятой")
                    return@button
                }
                if (!editing && (stageSelect.value.isBlank() || ownerSelect.value.isBlank())) {
                    window.alert("Выберите стадию и ответственного")
                    return@button
                }

                val fields = mutableListOf<Pair<String, Any?>>()
                if (!editing || titleInput.value != deal.title) fields.add("title" to title)
                if (!editing || clientSelect.value != deal.client.id) fields.add("client_id" to clientSelect.value)
                if (!editing || amount != (deal.amount as? Double)) fields.add("amount" to amount)
                if (!editing || currency != deal.currency) fields.add("currency" to currency)
                if (!editing || description.value != (deal.description as? String).orEmpty()) {
                    fields.add("description" to description.value.trim().ifEmpty { null })
                }
                if (!editing || closeInput.value != initialClose) {
                    fields.add("expected_close_at" to closeInput.value.takeIf { it.isNotBlank() }?.let { Date(it).toISOString() })
                }
                if (ownerSelect.value != preserveOwner) {
                    fields.add("responsible_user_id" to ownerSelect.value.ifEmpty { null })
                }
                if (!editing) {
                    fields.add("pipeline_id" to pipelineSelect.value)
                    fields.add("stage_id" to stageSelect.value)
                }
                if (fields.isEmpty()) {
                    backdrop.parentNode?.removeChild(backdrop)
                    return@button
                }

                save.disabled = true
                cancel.disabled = true
                runUi {
                    try {
                        val body = obj(*fields.toTypedArray())
                        if (editing) {
                            api("updateDeal", mapOf("id" to (deal.id as String)), body)
                        } else {
                            api("createDeal", body = body)
                            selectedDealsPipeline = pipelineSelect.value
                        }
                        renderApp()
                    } finally {
                        save.disabled = false
                        cancel.disabled = false
                    }
                }
            }
            appendChild(cancel)
            appendChild(save)
        })
    })
    root.appendChild(backdrop)
    titleInput.focus()
}

private fun dealClientName(client: dynamic): String =
    (client.company_name as? String)?.takeIf { client.client_type == "COMPANY" && it.isNotBlank() }
        ?: dealPersonName(client)

private fun dealPersonName(person: dynamic): String =
    listOfNotNull(person.first_name as? String, person.last_name as? String)
        .joinToString(" ").trim().ifEmpty { person.id as String }

private fun dealAmount(amount: Double, currency: String): String =
    if (currency == "RUB") money(amount) else "${money(amount).removeSuffix(" ₽")} $currency"

private fun dealInput(type: String = "text", value: String = ""): HTMLInputElement =
    (document.createElement("input") as HTMLInputElement).apply {
        className = "form-control"
        this.type = type
        this.value = value
    }

private fun dealField(label: String, field: Element): Element = div("form-group") {
    appendChild(tag("label") {
        appendChild(tag("span") { textContent = label })
        appendChild(field)
    })
}

private fun dealSelect(options: List<Pair<String, String>>): HTMLSelectElement =
    (document.createElement("select") as HTMLSelectElement).apply {
        className = "form-control"
        options.forEach { (id, name) -> appendChild(dealOption(id, name)) }
    }

private fun dealOption(id: String, name: String): Element = tag("option") {
    setAttribute("value", id)
    textContent = name
}

private fun dealLocalDate(value: String): String {
    val date = Date(value)
    fun two(value: Int) = value.toString().padStart(2, '0')
    return "${date.getFullYear()}-${two(date.getMonth() + 1)}-${two(date.getDate())}T${two(date.getHours())}:${two(date.getMinutes())}"
}
