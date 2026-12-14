package crm.api

import kotlin.js.Date

object TaskApi {
    suspend fun list(): List<TaskDto> = items(api("listTasks")).map { taskFromJson(it) }

    suspend fun get(id: String): TaskDto =
        taskFromJson(api("getTask", mapOf("id" to id)))

    suspend fun create(task: TaskInput) {
        api("createTask", body = taskBody(task))
    }

    suspend fun update(id: String, task: TaskInput) {
        api("updateTask", mapOf("id" to id), taskBody(task))
    }

    suspend fun assign(id: String, assigneeId: String) {
        api("updateTask", mapOf("id" to id), obj("assignee_id" to assigneeId))
    }

    suspend fun changeStatus(id: String, status: TaskStatus) {
        api("updateTask", mapOf("id" to id), obj("status" to status.name))
    }

    suspend fun delete(id: String) {
        api("deleteTask", mapOf("id" to id))
    }

    private fun taskBody(task: TaskInput): dynamic = obj(
        "title" to task.title.trim(),
        "due_at" to task.deadline.takeIf(String::isNotBlank)?.let { Date(it).toISOString() },
        "priority" to task.priority.name,
        "status" to task.status.name,
        "assignee_id" to task.assigneeId,
        "description" to task.description,
        "client_id" to task.clientId,
        "deal_id" to task.dealId
    )

    private fun taskFromJson(row: dynamic): TaskDto = TaskDto(
        id = row.id as String,
        title = row.title as String,
        deadline = row.due_at as? String ?: "",
        priority = when (row.priority) {
            "HIGH" -> TaskPriority.HIGH
            "LOW" -> TaskPriority.LOW
            else -> TaskPriority.MEDIUM
        },
        assignee = row.assignee_name as? String ?: "Без исполнителя",
        assigneeId = row.assignee_id as? String,
        status = when (val status = row.status as String) {
            "OPEN" -> TaskStatus.NEW
            else -> TaskStatus.valueOf(status)
        },
        description = row.description as? String,
        clientId = row.client_id as? String,
        dealId = row.deal_id as? String
    )
}
