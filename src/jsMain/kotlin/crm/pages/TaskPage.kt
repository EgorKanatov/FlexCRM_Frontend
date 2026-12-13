package crm.pages

import crm.api.CrmRepository
import crm.api.EmployeeDto
import crm.api.FlexCrmApiProvider
import crm.api.TaskDto
import crm.api.TaskStatus
import crm.UserRole
import crm.currentUser
import crm.renderApp
import crm.utils.*
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.w3c.dom.Element
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLSelectElement
import crm.api.*
import org.w3c.dom.HTMLTextAreaElement

private val repository: CrmRepository = FlexCrmApiProvider.repository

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
                val assignees = repository.getTaskAssignees()
                showTaskEditor(null, assignees) { renderApp() }
            }
        })
    })

    appendChild(listContainer)
    listContainer.textContent = "Загрузка задач..."

    crm.runUi {
        val tasks = if (personal) user.employeeId?.let { repository.getAssignedTasks(it) }.orEmpty()
            else repository.getTasks()
        val assignees = if (personal) emptyList() else repository.getTaskAssignees()
        listContainer.innerHTML = ""

        listContainer.appendChild(div("task-summary") {
            TaskStatus.entries.filter { it != TaskStatus.CANCELLED }.forEach { status ->
                appendChild(div("panel task-summary-card") {
                    appendChild(div("muted") { textContent = status.title })
                    appendChild(tag("strong") { textContent = if(tasks.any { it.summaryOnly }) "—" else tasks.count { it.status == status }.toString() })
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
                    appendChild(taskItem(task, assignees, personal, user.employeeId) {
                        renderApp()
                    })
                }
            }
        })
    }
}

private fun taskItem(task: TaskDto, assignees: List<EmployeeDto>, personal: Boolean, employeeId: Long?, refresh: () -> Unit) = div("task-row") {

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
                option.setAttribute("value", employee.id.toString())
                appendChild(option)
            }
            value = (task.assigneeId ?: assignees.singleOrNull { it.name == task.assignee }?.id)?.toString().orEmpty()
            if (value.isBlank()) {
                val unassigned = document.createElement("option")
                unassigned.textContent = "Выберите исполнителя"
                unassigned.setAttribute("value", "")
                unassigned.setAttribute("disabled", "")
                appendChild(unassigned)
                value = ""
            }
            addEventListener("change", {
                val employee = assignees.firstOrNull { it.id.toString() == value } ?: return@addEventListener
                crm.runUi {
                    runCatching { repository.updateTask(task.copy(assignee = employee.name, assigneeId = employee.id)) }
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
            "Высокий" -> "badge orange"
            "Средний" -> "badge blue"
            else -> "badge"
        }
        appendChild(tag("span", badgeClass) { textContent = task.priority })

        if (employeeId != null) {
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
                        runCatching { repository.updateAssignedTaskStatus(employeeId, task.id, status) }
                            .onFailure { window.alert(it.message ?: "Не удалось изменить статус") }
                        refresh()
                    }
                })
            })
        } else {
            appendChild(tag("span", "badge task-state") { textContent = if(task.summaryOnly) "Статус не предоставлен" else task.status.title })
        }
        if (!personal) appendChild(button("Изменить", "secondary") {
            crm.runUi { showTaskEditor(ApiCrmRepository.getTask(task.id),repository.getTaskAssignees()) { renderApp() } }
        })
        if (!personal) appendChild(button("Удалить", "secondary") {
            if (window.confirm("Удалить задачу \"${task.title}\"?")) {
                crm.runUi {
                    repository.deleteTask(task.id)
                    refresh()
                }
            }
        }.apply {
            disabled = false
            setAttribute("style", "font-size: 11px; padding: 4px 8px; color: #e53e3e; border-color: #fed7d7;")
        })
    })
}


private suspend fun showTaskEditor(task: TaskDto?, assignees: List<EmployeeDto>, onSuccess: () -> Unit) {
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
    ownerChoices.addAll(assignees.map { it.id.toString() to it.name })
    if(task?.assigneeId!=null && assignees.none { it.id==task.assigneeId }) ownerChoices.add(task.assigneeId.toString() to task.assignee)
    val owner=select(ownerChoices,task?.assigneeId?.toString().orEmpty())
    val priority=select(listOf("Низкий","Средний","Высокий").map {it to it},task?.priority ?: "Средний")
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
                val assignee=owner.value.toLongOrNull()
                val current=task ?: TaskDto(0,"","","Средний")
                val updated=current.copy(title=title.value.trim(),deadline=due.value,priority=priority.value,
                    assigneeId=assignee,assignee=assignees.firstOrNull {it.id==assignee}?.name ?: "Без исполнителя",
                    status=TaskStatus.valueOf(status.value),description=description.value.ifBlank {null},
                    clientId=client.value.ifBlank {null},dealId=deal.value.ifBlank {null})
                if(task==null) repository.addTask(updated) else repository.updateTask(updated)
                backdrop.remove();onSuccess()
            } finally {submit.disabled=false;cancel.disabled=false}
        }
    })
    backdrop.appendChild(form);root.appendChild(backdrop);title.focus()
}
