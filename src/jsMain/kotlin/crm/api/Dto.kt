package crm.api

enum class TaskStatus(val title: String) {
    NEW("К выполнению"), IN_PROGRESS("В работе"), BLOCKED("Заблокирована"), DONE("Выполнена"), CANCELLED("Отменена")
}

enum class TaskPriority(val title: String) {
    LOW("Низкий"),
    MEDIUM("Средний"),
    HIGH("Высокий")
}

data class TaskInput(
    val title: String,
    val deadline: String,
    val priority: TaskPriority,
    val assigneeId: String?,
    val status: TaskStatus,
    val description: String?,
    val clientId: String?,
    val dealId: String?
)

data class TaskDto(
    val id: String,
    val title: String,
    val deadline: String,
    val priority: TaskPriority,
    val assignee: String = "Без исполнителя",
    val assigneeId: String? = null,
    val status: TaskStatus = TaskStatus.NEW,
    val description: String? = null,
    val clientId: String? = null,
    val dealId: String? = null
)

data class ApiLoginRequest(val email: String, val password: String)
data class ApiRegisterRequest(
    val companyName: String,
    val email: String,
    val password: String,
    val firstName: String,
    val lastName: String
)

data class ApiGeneralTask(val title: String, val dueAt: String? = null)
data class ApiGeneralActivity(val action: String, val actorName: String, val createdAt: String)
data class ApiGeneralInformation(
    val countClients: Int,
    val countOfAllDeals: Int,
    val countTasks: Int,
    val tasks: List<ApiGeneralTask>,
    val activities: List<ApiGeneralActivity>
)
