package crm.api

/**
 * Контракт, который использует UI.  Этот файл был потерян из рабочей копии,
 * из-за чего проект не мог даже скомпилироваться. Пока внешний API недоступен,
 * реализация ниже даёт приложению полностью рабочий локальный набор данных.
 */
data class ApiResponse<T>(val body: T)

data class ApiLoginRequest(val email: String, val password: String)
data class ApiRegisterRequest(
    val companyName: String,
    val email: String,
    val password: String,
    val firstName: String,
    val lastName: String
)

data class ApiUser(val id: String, val firstName: String, val lastName: String, val email: String, val role: String)
data class ApiAuthResult(val user: ApiUser)

data class ApiClientListItem(
    val id: String,
    val clientType: String,
    val firstName: String = "",
    val lastName: String = "",
    val companyName: String? = null,
    val email: String? = null,
    val phone: String? = null,
    val responsibleUserName: String? = null
)

data class ApiClientDetail(
    val id: String,
    val clientType: String,
    val firstName: String = "",
    val lastName: String = "",
    val companyName: String? = null,
    val email: String? = null,
    val phone: String? = null,
    val responsibleUserName: String? = null,
    val description: String? = null,
    val tags: List<String> = emptyList()
)

data class ApiPipeline(val id: String, val name: String)
data class ApiPipelineStage(val id: String, val name: String, val position: Int)
data class ApiDealClient(val companyName: String? = null, val firstName: String? = null, val lastName: String? = null)
data class ApiDeal(
    val id: String,
    val title: String,
    val client: ApiDealClient,
    val amount: Double = 0.0,
    val responsibleUserName: String? = null,
    val expectedCloseAt: String? = null,
    val createdAt: String = "2026-10-14T00:00:00Z"
)
data class ApiDealsStage(val name: String, val deals: List<ApiDeal>)
data class ApiDealsPipeline(val stages: List<ApiDealsStage>, val id: String = "")
data class ApiDealsBoard(val pipelines: List<ApiDealsPipeline>)
data class ApiCreateDealRequest(
    val title: String,
    val clientId: String,
    val responsibleUserId: String,
    val pipelineId: String,
    val stageId: String,
    val amount: Double,
    val description: String? = null,
    val expectedCloseAt: String? = null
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

interface FlexCrmApi {
    suspend fun login(request: ApiLoginRequest): ApiResponse<ApiAuthResult>
    suspend fun register(request: ApiRegisterRequest): ApiResponse<ApiAuthResult>
    suspend fun logout()
    suspend fun getClients(): ApiResponse<List<ApiClientListItem>>
    suspend fun getClientById(id: String): ApiResponse<ApiClientDetail>
    suspend fun getUsers(): ApiResponse<List<ApiUser>>
    suspend fun getPipelines(): ApiResponse<List<ApiPipeline>>
    suspend fun getPipelineStages(pipelineId: String): ApiResponse<List<ApiPipelineStage>>
    suspend fun getDealsBoard(): ApiResponse<ApiDealsBoard>
    suspend fun createDeal(request: ApiCreateDealRequest): ApiResponse<ApiDeal>
    suspend fun getGeneralInformation(limit: Int = 10): ApiResponse<ApiGeneralInformation>
}

object FlexCrmApiProvider {
    val client: FlexCrmApi = HttpFlexCrmApi
    val repository: CrmRepository = ApiCrmRepository
}
