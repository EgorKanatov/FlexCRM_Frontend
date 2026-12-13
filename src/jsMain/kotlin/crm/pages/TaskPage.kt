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

private val repository: CrmRepository = FlexCrmApiProvider.repository

fun renderTasks(): Element = div {
    val user = currentUser ?: return@div
    val personal = user.role == UserRole.EMPLOYEE
    val listContainer = div()
    appendChild(div("demo-notice") {
        textContent = "Задачи работают в демо-режиме. Назначения и статусы сохраняются только до перезагрузки страницы."
    })

    appendChild(div("page-head") {
        appendChild(div {
            appendChild(tag("h1") { textContent = if (personal) "Мои задачи" else "Задачи команды" })
            appendChild(div("muted") { textContent = if (personal) "Ваши поручения, сроки и прогресс" else "Назначения и ход работы" })
        })
        if (!personal) appendChild(button("+ Добавить задачу", "primary") {
            MainScope().launch {
                val assignees = repository.getTaskAssignees()
                if (assignees.isEmpty()) {
                    window.alert("Нет сотрудников, которым можно назначить задачу")
                } else {
                    showAddTaskModal(assignees) {
                        renderApp()
                    }
                }
            }
        })
    })

    appendChild(listContainer)
    listContainer.textContent = "Загрузка задач..."

    MainScope().launch {
        val tasks = if (personal) user.employeeId?.let { repository.getAssignedTasks(it) }.orEmpty()
            else repository.getTasks()
        val assignees = if (personal) emptyList() else repository.getTaskAssignees()
        listContainer.innerHTML = ""

        listContainer.appendChild(div("task-summary") {
            TaskStatus.entries.forEach { status ->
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
        appendChild(tag("span", "muted") { textContent = "Срок: ${task.deadline.replace("T", " ")}" })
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
                MainScope().launch {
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

        if (personal && employeeId != null) {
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
                    MainScope().launch {
                        runCatching { repository.updateAssignedTaskStatus(employeeId, task.id, status) }
                            .onFailure { window.alert(it.message ?: "Не удалось изменить статус") }
                        refresh()
                    }
                })
            })
        } else {
            appendChild(tag("span", "badge task-state") { textContent = task.status.title })
        }
        if (!personal) appendChild(button("Удалить", "secondary") {
            if (window.confirm("Удалить задачу \"${task.title}\"?")) {
                MainScope().launch {
                    repository.deleteTask(task.id)
                    refresh()
                }
            }
        }.apply {
            setAttribute("style", "font-size: 11px; padding: 4px 8px; color: #e53e3e; border-color: #fed7d7;")
        })
    })
}

private fun showAddTaskModal(assignees: List<EmployeeDto>, onSuccess: () -> Unit) {
    val root = document.getElementById("root") ?: return

    val titleInput = (document.createElement("input") as HTMLInputElement).apply {
        className = "form-control"
        placeholder = "Название задачи"
    }

    // Date & Time picker
    val deadlineInput = (document.createElement("input") as HTMLInputElement).apply {
        className = "form-control"
        type = "datetime-local"
    }

    val assigneeSelect = (document.createElement("select") as HTMLSelectElement).apply {
        className = "form-control"
        assignees.forEach { employee ->
            val option = document.createElement("option")
            option.textContent = employee.name
            option.setAttribute("value", employee.id.toString())
            appendChild(option)
        }
    }

    val prioritySelect = (document.createElement("select") as HTMLSelectElement).apply {
        className = "form-control"
        innerHTML = """
            <option value="Высокий">Высокий</option>
            <option value="Средний">Средний</option>
            <option value="Низкий">Низкий</option>
        """.trimIndent()
    }

    lateinit var modalBackdrop: Element

    val modal = div("modal-backdrop") {
        modalBackdrop = this
        appendChild(div("modal") {
            appendChild(tag("h2") { textContent = "Новая задача" })

            appendChild(div("form-group") { appendChild(tag("label") { textContent = "Название *" }); appendChild(titleInput) })
            appendChild(div("form-group") { appendChild(tag("label") { textContent = "Дата и время выполнения *" }); appendChild(deadlineInput) })
            appendChild(div("form-group") { appendChild(tag("label") { textContent = "Исполнитель *" }); appendChild(assigneeSelect) })
            appendChild(div("form-group") { appendChild(tag("label") { textContent = "Приоритет" }); appendChild(prioritySelect) })

            appendChild(div("modal-actions") {
                appendChild(button("Отмена", "secondary") {
                    root.removeChild(modalBackdrop)
                })
                appendChild(button("Сохранить", "primary") {
                    if (titleInput.value.isBlank() || deadlineInput.value.isBlank()) {
                        window.alert("Заполните название и срок!")
                        return@button
                    }

                    val assignee = assignees.firstOrNull { it.id.toString() == assigneeSelect.value }
                        ?: return@button
                    val newTask = TaskDto(
                        id = 0,
                        title = titleInput.value,
                        deadline = deadlineInput.value,
                        priority = prioritySelect.value,
                        assignee = assignee.name,
                        assigneeId = assignee.id
                    )

                    MainScope().launch {
                        repository.addTask(newTask)
                        root.removeChild(modalBackdrop)
                        onSuccess()
                    }
                })
            })
        })
    }

    root.appendChild(modal)
}
