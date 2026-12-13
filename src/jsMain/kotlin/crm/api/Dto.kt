package crm.api

import kotlinx.serialization.Serializable

@Serializable
data class ClientDto(
    val id: Long,
    val name: String,
    val company: String,
    val phone: String,
    val email: String,
    val status: String,
    val responsibleUser: String,
    val position: String = "—",
    val source: String = "—",
    val tags: List<String> = emptyList(),
    val backendId: String = "",
    val description: String = "",
    val clientType: String = "COMPANY"
)

@Serializable
data class ApiClientDto(
    val id: String,
    val clientType: String,
    val firstName: String? = null,
    val lastName: String? = null,
    val companyName: String? = null,
    val email: String? = null,
    val phone: String? = null,
    val responsible: ApiResponsibleDto? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null
)

@Serializable
data class ApiResponsibleDto(
    val id: String,
    val firstName: String,
    val lastName: String
)

@Serializable
data class CommentDto(
    val id: Long,
    val clientId: Long,
    val author: String,
    val text: String,
    val date: String
)

@Serializable
data class DealDto(
    val id: Long,
    val title: String,
    val company: String,
    val amount: Double,
    val responsibleUser: String,
    val stage: String,
    val date: String,
    val pipelineId: String = "",
    val stageId: String = "",
    val stageType: String = "OPEN",
    val currency: String = "RUB"
)

@Serializable
enum class TaskStatus(val title: String) {
    NEW("К выполнению"), IN_PROGRESS("В работе"), BLOCKED("Заблокирована"), DONE("Выполнена"), CANCELLED("Отменена")
}

@Serializable
data class TaskDto(
    val id: Long,
    val title: String,
    val deadline: String,
    val priority: String,
    val assignee: String = "Егор",
    val assigneeId: Long? = null,
    val status: TaskStatus = TaskStatus.NEW,
    val summaryOnly: Boolean = false,
    val description: String? = null,
    val clientId: String? = null,
    val dealId: String? = null
)

@Serializable
data class EmployeeDto(
    val id: Long,
    val name: String,
    val email: String,
    val role: String,
    val phone: String,
    val active: Boolean = true
)

@Serializable
data class SettingsDto(
    val name: String,
    val email: String
)
