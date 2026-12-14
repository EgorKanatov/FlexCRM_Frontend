package crm.pages

import crm.UserRole
import crm.api.*
import crm.currentUser
import crm.renderApp
import crm.utils.*
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.Element
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLSelectElement
import org.w3c.dom.HTMLTextAreaElement

fun renderTasks(): Element = div {
    val user = currentUser ?: return@div
    val personal = user.role == UserRole.EMPLOYEE
    val listContainer = div()

    appendChild(div("page-head") {
        appendChild(div {
            appendChild(tag("h1") { textContent = if (personal) "Мои задачи" else "Задачи команды" })
            appendChild(div("muted") { textContent = if (personal) "Ваши поручения, сроки и прогресс" else "Назначения и ход работы" })
        })
        if (!personal) appendChild(button("+ Добавить задачу", "primary") {
            crm.runUi {
                val assignees = TeamApi.list().filter { it.active }
                showTaskEditor(null, assignees) { renderApp() }
            }
        })
    })

    appendChild(listContainer)
    listContainer.textContent = "Загрузка задач..."

    crm.runUi {
        val tasks = TaskApi.list()
        val assignees = if (personal) emptyList() else TeamApi.list().filter { it.active }
        listContainer.innerHTML = ""

        listContainer.appendChild(div("task-summary") {
            TaskStatus.entries.filter { it != TaskStatus.CANCELLED }.forEach { status ->
                appendChild(div("panel task-summary-card") {
                    appendChild(div("muted") { textContent = status.title })
                    appendChild(tag("strong") { textContent = tasks.count { it.status == status }.toString() })
                })
            }
        })
        listContainer.appendChild(div("panel") {
            if (tasks.isEmpty()) {
                appendChild(div {
                    setAttribute("style", "padding: 16px; text-align: center; color: #888;")
                    textContent = if (personal) "Вам пока не назначены задачи" else "Задач пока нет"
                })
            } else {
                tasks.sortedWith(compareBy<TaskDto> { it.status == TaskStatus.DONE }.thenBy { it.deadline }).forEach { task ->
                    appendChild(taskItem(task, assignees, personal) {
                        renderApp()
                    })
                }
            }
        })
    }
}

private fun taskItem(task: TaskDto, assignees: List<Account>, personal: Boolean, refresh: () -> Unit) = div("task-row") {

    appendChild(div {
        appendChild(tag("strong") { textContent = task.title })
        appendChild(tag("br"))
        appendChild(tag("span", "muted") { textContent = "Срок: " + if(task.deadline.isBlank()) "Без срока" else kotlin.js.Date(task.deadline).toLocaleString("ru-RU") })
        if (!personal) {
            val assigneeSelect = (document.createElement("select") as HTMLSelectElement).apply {
                className = "form-control task-assignee"
                title = "Переназначить ответственного"
                assignees.forEach { employee ->
                    val option = document.createElement("option")
                    option.textContent = employee.name
                    option.setAttribute("value", employee.id)
                    appendChild(option)
                }
                value = task.assigneeId.orEmpty()
                if (value.isBlank()) {
                    val unassigned = document.createElement("option")
                    unassigned.textContent = "Выберите исполнителя"
                    unassigned.setAttribute("value", "")
                    unassigned.setAttribute("disabled", "")
                    appendChild(unassigned)
                    value = ""
                }
                addEventListener("change", {
                    val employee = assignees.firstOrNull { it.id == value } ?: return@addEventListener
                    crm.runUi {
                        runCatching { TaskApi.assign(task.id, employee.id) }
                            .onFailure { window.alert(it.message ?: "Не удалось назначить исполнителя") }
                        refresh()
                    }
                })
            }
            appendChild(div("task-assignee-control") {
                appendChild(tag("span", "muted") { textContent = "Ответственный" })
                appendChild(assigneeSelect)
            })
        }
    })

    appendChild(div("task-actions") {
        val badgeClass = when (task.priority) {
            TaskPriority.HIGH -> "badge orange"
            TaskPriority.MEDIUM -> "badge blue"
            else -> "badge"
        }
        appendChild(tag("span", badgeClass) { textContent = task.priority.title })

        if (personal) {
            appendChild((document.createElement("select") as HTMLSelectElement).apply {
                className = "form-control task-status"
                setAttribute("aria-label", "Статус задачи «${task.title}»")
                TaskStatus.entries.forEach { status ->
                    appendChild(tag("option") {
                        setAttribute("value", status.name)
                        textContent = status.title
                    })
                }
                value = task.status.name
                addEventListener("change", {
                    val status = TaskStatus.valueOf(value)
                    disabled = true
                    crm.runUi {
                        runCatching { TaskApi.changeStatus(task.id, status) }
                            .onFailure { window.alert(it.message ?: "Не удалось изменить статус") }
                        refresh()
                    }
                })
            })
        } else {
            appendChild(tag("span", "badge task-state") { textContent = task.status.title })
        }
        if (!personal) appendChild(button("Изменить", "secondary") {
            crm.runUi { showTaskEditor(TaskApi.get(task.id),TeamApi.list().filter { it.active }) { renderApp() } }
        })
        if (!personal) appendChild(button("Удалить", "secondary") {
            if (window.confirm("Удалить задачу \"${task.title}\"?")) {
                crm.runUi {
                    TaskApi.delete(task.id)
                    refresh()
                }
            }
        }.apply {
            disabled = false
            setAttribute("style", "font-size: 11px; padding: 4px 8px; color: #e53e3e; border-color: #fed7d7;")
        })
    })
}


private suspend fun showTaskEditor(task: TaskDto?, assignees: List<Account>, onSuccess: () -> Unit) {
    val root=document.getElementById("root") ?: return
    val clients=items(api("getClients"))
    val deals=items(api("getDealsBoard").pipelines).flatMap { p -> items(p.stages).flatMap { stage -> items(stage.deals) } }
    fun field(value:String,kind:String="text")=(document.createElement("input") as HTMLInputElement).apply {
        className="form-control";type=kind;this.value=value
    }
    fun select(options:List<Pair<String,String>>,value:String)=(document.createElement("select") as HTMLSelectElement).apply {
        className="form-control"
        options.forEach { (id,label) -> appendChild(tag("option") {setAttribute("value",id);textContent=label}) }
        this.value=value
    }
    val title=field(task?.title.orEmpty()).apply {required=true;maxLength=255}
    val due=field(task?.deadline?.takeIf { it.isNotBlank() }?.let {
        val d=kotlin.js.Date(it);kotlin.js.Date(d.getTime()-d.getTimezoneOffset()*60000).toISOString().take(16)
    }.orEmpty(),"datetime-local")
    val ownerChoices=mutableListOf("" to "Без исполнителя")
    ownerChoices.addAll(assignees.map { it.id to it.name })
    if(task?.assigneeId!=null && assignees.none { it.id==task.assigneeId }) ownerChoices.add(task.assigneeId to task.assignee)
    val owner=select(ownerChoices,task?.assigneeId.orEmpty())
    val priority=select(TaskPriority.entries.map { it.name to it.title }, task?.priority?.name ?: TaskPriority.MEDIUM.name)
    val status=select(TaskStatus.entries.map {it.name to it.title},task?.status?.name ?: "NEW")
    val description=(document.createElement("textarea") as HTMLTextAreaElement).apply {className="form-control";rows=3;maxLength=10000;value=task?.description.orEmpty()}
    val client=select(listOf("" to "Без клиента")+clients.map { (it.id as String) to (it.company_name as? String ?: "${it.first_name} ${it.last_name}") },task?.clientId.orEmpty())
    val deal=select(emptyList(),"")
    fun loadDeals(preferred:String?=null) {
        deal.textContent=""
        deal.appendChild(tag("option") {setAttribute("value","");textContent="Без сделки"})
        deals.filter {client.value.isBlank() || it.client.id==client.value}.forEach {d ->
            deal.appendChild(tag("option") {setAttribute("value",d.id as String);textContent=d.title})
        }
        if(preferred!=null && preferred.isNotBlank()) {
            if(deals.none { it.id==preferred }) deal.appendChild(tag("option") {setAttribute("value",preferred);textContent="Текущая связанная сделка"})
            deal.value=preferred
        }
    }
    loadDeals(task?.dealId)
    client.onchange={loadDeals()}
    val backdrop=div("modal-backdrop")
    val form=document.createElement("form").apply {
        className="modal";setAttribute("role","dialog");setAttribute("aria-modal","true")
        appendChild(tag("h2") {textContent=if(task==null) "Новая задача" else "Редактировать задачу"})
        fun add(label:String,control:Element) {appendChild(tag("label","form-group") {textContent=label;appendChild(control)})}
        add("Название *",title);add("Дата и время выполнения",due);add("Исполнитель",owner);add("Приоритет",priority)
        add("Статус",status);add("Описание",description);add("Клиент",client);add("Сделка",deal)
    }
    val cancel=button("Отмена","secondary") {backdrop.remove()}.apply {type="button"}
    val submit=button("Сохранить","primary") {}.apply {type="submit"}
    form.appendChild(div("modal-actions") {appendChild(cancel);appendChild(submit)})
    form.addEventListener("submit",{event ->
        event.preventDefault()
        if(!submit.disabled) crm.runUi {
            submit.disabled=true;cancel.disabled=true
            try {
                require(title.value.trim().isNotEmpty()) {"Укажите название"}
                val input = TaskInput(
                    title = title.value.trim(),
                    deadline = due.value,
                    priority = TaskPriority.valueOf(priority.value),
                    assigneeId = owner.value.ifBlank { null },
                    status = TaskStatus.valueOf(status.value),
                    description = description.value.ifBlank { null },
                    clientId = client.value.ifBlank { null },
                    dealId = deal.value.ifBlank { null }
                )
                if (task == null) TaskApi.create(input) else TaskApi.update(task.id, input)
                backdrop.remove()
                onSuccess()
            } finally {submit.disabled=false;cancel.disabled=false}
        }
    })
    backdrop.appendChild(form);root.appendChild(backdrop);title.focus()
}
