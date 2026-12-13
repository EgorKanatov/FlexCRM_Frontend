package crm.pages

import crm.*
import crm.api.*
import crm.utils.*
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.Element
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLSelectElement
import org.w3c.dom.HTMLTextAreaElement

private var selectedFunnel: String? = null
private val funnelDescriptions = mutableMapOf<String, String?>()
private val stageTypes = mapOf("OPEN" to "Открыта", "WON" to "Успешна", "LOST" to "Проиграна")

internal fun clearFunnelSelection() {
    selectedFunnel = null
    funnelDescriptions.clear()
}

fun renderFunnels(): Element = div {
    val stagePanel = div { textContent = "Загрузка воронок…" }
    val controls = div {
        setAttribute("style", "display: flex; flex-wrap: wrap; gap: 10px; align-items: center;")
    }
    appendChild(div("page-head") {
        appendChild(tag("h1") { textContent = "Воронки продаж" })
        appendChild(controls)
    })
    appendChild(stagePanel)

    if (isAdmin) {
        controls.appendChild(button("+ Новая воронка", "primary") { openFunnelForm() })
    }

    runUi {
        val pipelines = try {
            items(api("getPipelines"))
        } catch (error: Throwable) {
            stagePanel.textContent = "Не удалось загрузить воронки"
            throw error
        }
        pipelines.forEach { funnelDescriptions[it.id as String] = it.description as? String }
        if (pipelines.isEmpty()) {
            stagePanel.innerHTML = ""
            stagePanel.appendChild(div("panel") { textContent = "Нет активных воронок" })
            return@runUi
        }

        val select = funnelSelect(pipelines.map { (it.id as String) to (it.name as String) })
        if (pipelines.any { it.id == selectedFunnel }) select.value = selectedFunnel.orEmpty()
        select.setAttribute("aria-label", "Воронка")
        controls.insertBefore(select, controls.firstChild)
        var request = 0

        suspend fun loadStages() {
            val currentRequest = ++request
            val pipelineId = select.value
            val pipeline = pipelines.first { it.id == pipelineId }
            val pipelineName = pipeline.name as String
            selectedFunnel = pipelineId
            stagePanel.textContent = "Загрузка стадий…"
            val stages = try {
                items(api("getPipelineStages", mapOf("pipeline_id" to pipelineId)))
            } catch (error: Throwable) {
                if (currentRequest != request) return
                stagePanel.textContent = "Не удалось загрузить стадии"
                throw error
            }
            if (currentRequest != request) return
            stagePanel.innerHTML = ""
            stagePanel.appendChild(div("panel") {
                appendChild(div("page-head") {
                    appendChild(tag("h3") { textContent = pipelineName })
                    if (isAdmin) {
                        appendChild(div {
                            setAttribute("style", "display: flex; flex-wrap: wrap; gap: 8px;")
                            appendChild(button("Изменить", "secondary") { openFunnelForm(pipeline) })
                            appendChild(button("Удалить", "secondary") {
                                if (window.confirm("Удалить воронку «$pipelineName» и её стадии?")) {
                                    runUi {
                                        api("deletePipeline", mapOf("pipeline_id" to pipelineId))
                                        funnelDescriptions.remove(pipelineId)
                                        renderApp()
                                    }
                                }
                            })
                            appendChild(button("+ Новая стадия", "primary") { openStageForm(pipelineId, stages.size) })
                        })
                    }
                })
                funnelDescriptions[pipelineId]?.takeIf { it.isNotBlank() }?.let { description ->
                    appendChild(div("muted") { textContent = description })
                }
                if (stages.isEmpty()) {
                    appendChild(div("muted") { textContent = "В этой воронке пока нет стадий" })
                }
                stages.forEachIndexed { index, stage ->
                    appendChild(renderFunnelStage(pipelineId, stage, index, stages.size))
                }
            })
        }

        select.addEventListener("change", { runUi { loadStages() } })
        loadStages()
    }
}

private fun renderFunnelStage(pipelineId: String, stage: dynamic, index: Int, stageCount: Int): Element = div("field") {
    val stageId = stage.id as String
    val name = stage.name as String
    val type = stage.stage_type as String
    setAttribute("style", "display: flex; justify-content: space-between; align-items: center; gap: 12px; padding: 12px; background: #f9f9f9; margin-bottom: 8px; border-radius: 4px; border-left: 4px solid #0052cc;")
    appendChild(div {
        appendChild(tag("strong") { textContent = "${index + 1}. $name" })
        appendChild(div("muted") { textContent = stageTypes[type] ?: type })
    })
    if (isAdmin) {
        appendChild(div("card-actions") {
            val params = mapOf("pipeline_id" to pipelineId, "stage_id" to stageId)
            listOf(-1 to "↑", 1 to "↓").forEach { (delta, caption) ->
                val position = index + delta
                if (position in 0 until stageCount) {
                    appendChild(button(caption, "card-btn") {
                        runUi {
                            api("updateStage", params, obj("position" to position))
                            renderApp()
                        }
                    }.apply { title = if (delta < 0) "Выше" else "Ниже" })
                }
            }
            appendChild(button("Изменить", "secondary") { openStageForm(pipelineId, stageCount, stage, index) })
            appendChild(button("Удалить", "secondary") {
                if (window.confirm("Удалить стадию «$name»?")) {
                    runUi {
                        api("deleteStage", params)
                        renderApp()
                    }
                }
            })
        })
    }
}

private fun openFunnelForm(pipeline: dynamic = null) {
    val editing = pipeline != null
    val id = if (editing) pipeline.id as String else ""
    val currentDescription = pipeline?.description as? String ?: funnelDescriptions[id]
    val name = funnelNameInput(if (editing) pipeline.name as String else "")
    val description = (document.createElement("textarea") as HTMLTextAreaElement).apply {
        className = "form-control"
        value = currentDescription.orEmpty()
        rows = 3
        if (editing && !funnelDescriptions.containsKey(id)) placeholder = "Введите новое описание"
    }
    val clear = (document.createElement("input") as HTMLInputElement).apply { type = "checkbox" }
    clear.addEventListener("change", { description.disabled = clear.checked })

    val fields = mutableListOf(funnelField("Название", name), funnelField("Описание", description))
    if (editing) fields.add(funnelField("Очистить описание", clear))
    showFunnelForm(if (editing) "Изменить воронку" else "Новая воронка", fields, name) {
        val nextName = name.value.trim()
        val nextDescription = description.value.trim()
        val body = obj("name" to nextName)
        if (clear.checked || nextDescription != currentDescription.orEmpty()) {
            body.description = if (clear.checked) "" else nextDescription
        }
        val result = if (editing) {
            api("updatePipeline", mapOf("pipeline_id" to id), body)
        } else {
            api("createPipeline", body = body)
        }
        val savedId = result.id as String
        funnelDescriptions[savedId] = result.description as? String
        selectedFunnel = savedId
    }
}

private fun openStageForm(pipelineId: String, stageCount: Int, stage: dynamic = null, index: Int = stageCount) {
    val editing = stage != null
    val name = funnelNameInput(if (editing) stage.name as String else "")
    val maxPosition = if (editing) stageCount - 1 else stageCount
    val position = funnelSelect((0..maxPosition).map { it.toString() to (it + 1).toString() })
    position.value = index.toString()
    val type = funnelSelect(stageTypes.toList())
    if (editing && stageTypes.containsKey(stage.stage_type as String)) type.value = stage.stage_type as String

    showFunnelForm(
        if (editing) "Изменить стадию" else "Новая стадия",
        listOf(funnelField("Название", name), funnelField("Позиция", position), funnelField("Тип", type)),
        name
    ) {
        val body = obj(
            "name" to name.value.trim(),
            "position" to position.value.toInt(),
            "stage_type" to type.value
        )
        val params = mapOf("pipeline_id" to pipelineId)
        if (editing) {
            api("updateStage", params + ("stage_id" to (stage.id as String)), body)
        } else {
            api("createStage", params, body)
        }
        selectedFunnel = pipelineId
    }
}

private fun showFunnelForm(
    heading: String,
    fields: List<Element>,
    name: HTMLInputElement,
    save: suspend () -> Unit
) {
    val root = document.getElementById("root") ?: return
    val backdrop = div("modal-backdrop")
    backdrop.appendChild(div("modal") {
        setAttribute("role", "dialog")
        setAttribute("aria-modal", "true")
        appendChild(tag("h2") { textContent = heading })
        fields.forEach { appendChild(it) }
        appendChild(div("modal-actions") {
            val cancel = button("Отмена", "secondary") { backdrop.parentNode?.removeChild(backdrop) }
            lateinit var submit: HTMLButtonElement
            submit = button("Сохранить", "primary") {
                if (name.value.isBlank()) {
                    window.alert("Укажите название")
                    return@button
                }
                submit.disabled = true
                cancel.disabled = true
                runUi {
                    try {
                        save()
                        renderApp()
                    } finally {
                        submit.disabled = false
                        cancel.disabled = false
                    }
                }
            }
            appendChild(cancel)
            appendChild(submit)
        })
    })
    root.appendChild(backdrop)
    name.focus()
}

private fun funnelNameInput(value: String): HTMLInputElement =
    (document.createElement("input") as HTMLInputElement).apply {
        className = "form-control"
        maxLength = 150
        this.value = value
    }

private fun funnelSelect(options: List<Pair<String, String>>): HTMLSelectElement =
    (document.createElement("select") as HTMLSelectElement).apply {
        className = "form-control"
        options.forEach { (id, name) ->
            appendChild(tag("option") {
                setAttribute("value", id)
                textContent = name
            })
        }
    }

private fun funnelField(label: String, field: Element): Element = div("form-group") {
    appendChild(tag("label") {
        appendChild(tag("span") { textContent = label })
        appendChild(field)
    })
}

internal fun openNewFunnel() { openFunnelForm() }
internal fun openStageForPipeline(id: String) { runUi { val stages=items(api("getPipelineStages",mapOf("pipeline_id" to id)));openStageForm(id,stages.size) } }

internal fun selectFunnel(id:String) { selectedFunnel=id }
