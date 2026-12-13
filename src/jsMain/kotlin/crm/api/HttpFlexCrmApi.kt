package crm.api

object LocalIdentity {
    private val ids = mutableMapOf<String, Long>()
    fun employeeId(id: String): Long = ids.getOrPut(id) { ids.size.toLong() + 1 }
    fun uuid(id: Long): String = ids.entries.firstOrNull { it.value == id }?.key ?: error("Запись не найдена")
    fun clear() { ids.clear() }
}

object HttpFlexCrmApi : FlexCrmApi {
    private fun text(v: dynamic): String = v as? String ?: ""
    private fun txtPipelineId(v: dynamic): String = text(v.id)
    private fun user(v: dynamic) = ApiUser(text(v.id), text(v.first_name), text(v.last_name), text(v.email), text(v.role))
    private fun client(v: dynamic) = ApiClientListItem(text(v.id), text(v.client_type),text(v.first_name),text(v.last_name),
        v.company_name as? String,v.email as? String,v.phone as? String,v.responsible_user_name as? String)
    private fun deal(v: dynamic, client: ApiDealClient = ApiDealClient()) = ApiDeal(text(v.id),text(v.title),client,
        (v.amount as? Number)?.toDouble() ?: 0.0,v.responsible_user_name as? String,v.expected_close_at as? String,text(v.created_at))
    private suspend fun authenticated(email: String): ApiResponse<ApiAuthResult> {
        kotlinx.browser.window.sessionStorage.setItem("crm-email",email.trim())
        crm.reloadSession()
        val current = crm.currentUser ?: error("Не удалось загрузить сессию")
        return ApiResponse(ApiAuthResult(ApiUser(current.employeeId?.let { LocalIdentity.uuid(it) } ?: "", current.name.substringBefore(' '), current.name.substringAfter(' ',""),email,current.role.name)))
    }
    override suspend fun login(request: ApiLoginRequest): ApiResponse<ApiAuthResult> {
        api("login",body=obj("email" to request.email,"password" to request.password))
        return authenticated(request.email)
    }
    override suspend fun register(request: ApiRegisterRequest): ApiResponse<ApiAuthResult> {
        api("register",body=obj("company_name" to request.companyName,"email" to request.email,"password" to request.password,
            "first_name" to request.firstName,"last_name" to request.lastName))
        return authenticated(request.email)
    }
    override suspend fun logout() { api("logout"); LocalIdentity.clear() }
    override suspend fun getClients() = ApiResponse(items(api("getClients")).map { client(it) })
    override suspend fun getClientById(id: String): ApiResponse<ApiClientDetail> {
        val v=api("getClientById",mapOf("id" to id))
        return ApiResponse(ApiClientDetail(text(v.id),text(v.client_type),text(v.first_name),text(v.last_name),v.company_name as? String,
            v.email as? String,v.phone as? String,v.responsible_user_name as? String,v.description as? String,items(v.tags).map { it as String }))
    }
    override suspend fun getUsers() = ApiResponse(items(api("getUsers")).filter { it.Is_active == true }.map {
        ApiUser(text(it.ID),text(it.First_Name),text(it.Last_Name),text(it.Email),text(it.Role))
    })
    override suspend fun getPipelines() = ApiResponse(items(api("getPipelines")).map { ApiPipeline(text(it.id),text(it.name)) })
    override suspend fun getPipelineStages(pipelineId: String) = ApiResponse(items(api("getPipelineStages",mapOf("pipeline_id" to pipelineId))).map {
        ApiPipelineStage(text(it.id),text(it.name),(it.position as Number).toInt())
    })
    override suspend fun getDealsBoard() = ApiResponse(ApiDealsBoard(items(api("getDealsBoard").pipelines).map { p ->
        ApiDealsPipeline(items(p.stages).map { stage -> ApiDealsStage(text(stage.name),items(stage.deals).map { d ->
            deal(d,ApiDealClient(d.client.company_name as? String,d.client.first_name as? String,d.client.last_name as? String))
        }) },txtPipelineId(p))
    }))
    override suspend fun createDeal(request: ApiCreateDealRequest): ApiResponse<ApiDeal> {
        val response=api("createDeal",body=obj(
        "title" to request.title,"client_id" to request.clientId,"responsible_user_id" to request.responsibleUserId,
        "pipeline_id" to request.pipelineId,"stage_id" to request.stageId,"amount" to request.amount,"currency" to "RUB",
        "description" to request.description,"expected_close_at" to request.expectedCloseAt))
        ApiCrmRepository.activePipelineId=request.pipelineId
        return ApiResponse(deal(response))
    }
    override suspend fun getGeneralInformation(limit: Int): ApiResponse<ApiGeneralInformation> {
        val v=api("getGeneralInformation",mapOf("limit" to limit.toString()))
        return ApiResponse(ApiGeneralInformation((v.count_clients as Number).toInt(),(v.count_of_all_deals as Number).toInt(),
            (v.count_tasks as Number).toInt(),items(v.tasks).map { ApiGeneralTask(text(it.title),it.due_at as? String) },
            items(v.activities).map { ApiGeneralActivity(text(it.action),text(it.actor_name),text(it.created_at)) }))
    }
    suspend fun getEmployees(): List<EmployeeDto> = items(api("getUsers")).map {
        EmployeeDto(LocalIdentity.employeeId(text(it.ID)),"${text(it.First_Name)} ${text(it.Last_Name)}".trim(),text(it.Email),
            crm.UserRole.entries.firstOrNull { role -> role.name == text(it.Role) }?.title ?: text(it.Role),"—",it.Is_active==true)
    }
    suspend fun createEmployee(employee: EmployeeDto,password: String): EmployeeDto {
        require(password.isNotBlank()) { "Укажите пароль" }
        val name=employee.name.trim().replace(Regex("\\s+")," ")
        require(name.isNotBlank()) { "Укажите имя" }
        val email=employee.email.trim()
        require(items(api("getUsers")).none { text(it.Email).equals(email,true) }) { "Пользователь с таким email уже существует в компании" }
        val operation=if(name.substringAfter(' ',"").isBlank()) "createUser" else "registerUser"
        val response=api(operation,body=obj("first_name" to name.substringBefore(' '),"last_name" to name.substringAfter(' ',""),
            "email" to email,"password" to password,"role" to if(employee.role.contains("Менеджер",true)) "MANAGER" else "EMPLOYEE"))
        return employee.copy(id=LocalIdentity.employeeId(text(response.ID ?: response.id)))
    }

    suspend fun setClientTags(id: String, names: List<String>) {
        val catalog=items(api("getCompanyTags"))
        val tags=names.distinct().map { name ->
            val existing=catalog.firstOrNull { text(it.name).equals(name,true) }
            text(existing?.id ?: api("createCompanyTag",body=obj("name" to name)).id)
        }
        api("setClientTags",mapOf("id" to id),obj("tag_ids" to tags.distinct().toTypedArray()))
    }
    suspend fun getComments(id: String, clientId: Long): List<CommentDto> = items(api("getClientComments",mapOf("id" to id))).map {
        CommentDto(LocalIdentity.employeeId(text(it.id)),clientId,text(it.author_name),text(it.text),text(it.created_at))
    }
    suspend fun createComment(id: String, comment: CommentDto): CommentDto {
        val result=api("createClientComments",mapOf("id" to id),obj("text" to comment.text))
        return CommentDto(LocalIdentity.employeeId(text(result.id)),comment.clientId,text(result.author_name),text(result.text),text(result.created_at))
    }
    suspend fun createClientRaw(client: ClientDto): dynamic {
        val users=getUsers().body
        val current=crm.currentUser?.employeeId?.let { LocalIdentity.uuid(it) }
        val owner=users.singleOrNull { it.id==current }
        val company=client.company.trim() !in setOf("", "-", "—", "Частное лицо")
        val parts=client.name.trim().split(Regex("\\s+"),limit=2)
        require(parts.size==2 && parts.all(String::isNotBlank)) { "Укажите имя и фамилию" }
        val body=obj("client_type" to if(company) "COMPANY" else "PERSON",
            "first_name" to parts[0],"last_name" to parts[1],
            "company_name" to if(company) client.company else null,"email" to client.email.takeIf { it.isNotBlank() && it!="-" && it!="—" },
            "phone" to client.phone.takeIf { it.isNotBlank() && it!="-" && it!="—" },"responsible_user_id" to owner?.id)
        val response=api("createClient",body=body)
        return response
    }
}

// The existing UI uses this hook. Capabilities that are available retain their original handlers.
object BackendCapabilities {
    fun unavailableAction(label: String): String? =
        null
}
