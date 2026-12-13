package crm.api

import crm.*
import kotlinx.browser.window

interface CrmRepository {
    suspend fun getClients(): List<ClientDto>
    suspend fun addClient(client: ClientDto): ClientDto
    suspend fun getClientById(id: Long): ClientDto?
    suspend fun updateClient(client: ClientDto)
    suspend fun setClientTags(clientId: Long, tags: List<String>)
    suspend fun getDeals(): List<DealDto>
    suspend fun getDashboardStats(): DashboardStatsDto
    suspend fun addDeal(deal: DealDto): DealDto
    suspend fun getTasks(): List<TaskDto>
    suspend fun getAssignedTasks(employeeId: Long): List<TaskDto>
    suspend fun updateAssignedTaskStatus(employeeId: Long, taskId: Long, status: TaskStatus)
    suspend fun addTask(task: TaskDto): TaskDto
    suspend fun updateTask(task: TaskDto)
    suspend fun getFunnelStages(): List<String>
    suspend fun addFunnelStage(stage: String): String
    suspend fun deleteFunnelStage(stage: String)
    suspend fun updateDealStage(dealId: Long, newStage: String)
    suspend fun deleteDeal(dealId: Long)
    suspend fun getSettings(): SettingsDto
    suspend fun updateSettings(settings: SettingsDto): SettingsDto
    suspend fun getClientComments(clientId: Long): List<CommentDto>
    suspend fun addComment(comment: CommentDto): CommentDto
    suspend fun deleteTask(taskId: Long)
    suspend fun getEmployees(): List<EmployeeDto>
    suspend fun getTaskAssignees(): List<EmployeeDto>
    suspend fun addEmployee(employee: EmployeeDto, password: String = ""): EmployeeDto
    suspend fun deleteEmployee(employeeId: Long)
}

data class DashboardStatsDto(
    val clientsCount: Int,
    val dealsCount: Int,
    val activeDealsCount: Int,
    val tasksTodayCount: Int
)

object ApiCrmRepository : CrmRepository {
    var activePipelineId: String?
        get() = window.sessionStorage.getItem("crm-pipeline")
        set(value) { if(value==null) window.sessionStorage.removeItem("crm-pipeline") else window.sessionStorage.setItem("crm-pipeline",value) }
    private var stageIds = emptyList<String>()
    private var stagePipelines = emptyList<String>()
    fun stagePipelineAt(index: Int): String = stagePipelines.getOrNull(index) ?: error("Воронка не найдена")
    fun stageIdAt(index: Int): String = stageIds.getOrNull(index) ?: error("Стадия не найдена")
    fun clear() { activePipelineId = null; stageIds = emptyList(); stagePipelines = emptyList() }
    private fun txt(value: dynamic) = value as? String ?: ""
    private fun client(v: dynamic): ClientDto {
        val id=LocalIdentity.employeeId(txt(v.id))
        val result=ClientDto(id,listOf(txt(v.first_name),txt(v.last_name)).filter(String::isNotBlank).joinToString(" "),
            v.company_name as? String ?: "Частное лицо",v.phone as? String ?: "—",v.email as? String ?: "—",
            if(v.client_type=="COMPANY") "Компания" else "Физ. лицо",v.responsible_user_name as? String ?: "—",
            tags=items(v.tags).map { it as String },backendId=txt(v.id),description=txt(v.description),clientType=txt(v.client_type))
        return result
    }
    override suspend fun getClients() = items(api("getClients")).map { client(it) }
    override suspend fun getClientById(id: Long): ClientDto? = try {
        client(api("getClientById",mapOf("id" to LocalIdentity.uuid(id))))
    } catch(e: ApiError) { if(e.status==404) null else throw e }
    override suspend fun addClient(input: ClientDto): ClientDto = client(HttpFlexCrmApi.createClientRaw(input))
    override suspend fun updateClient(input: ClientDto) {
        val current=api("getClientById",mapOf("id" to LocalIdentity.uuid(input.id)))
        val parts=input.name.trim().split(Regex("\\s+"),limit=2)
        require(parts.size==2 && parts.all(String::isNotBlank)) { "Укажите имя и фамилию" }
        var owner: String? = current.responsible_user_id as? String
        if(owner==null && !txt(current.responsible_user_name).isBlank()) {
            val candidates=items(api("getUsers")).filter { "${txt(it.First_Name)} ${txt(it.Last_Name)}".trim()==txt(current.responsible_user_name) }
            for(candidate in candidates) {
                val owned=items(api("getClients",mapOf("responsible_user_id" to txt(candidate.ID))))
                if(owned.any { it.id==current.id }) {owner=txt(candidate.ID);break}
            }
            require(owner!=null) { "Не удалось определить ID текущего ответственного. Изменения не сохранены, чтобы не снять назначение." }
        }
        require(js("Object.prototype.hasOwnProperty.call(current, 'middle_name')") == true) {
            "Для безопасного сохранения обновите backend: в карточке отсутствует поле middle_name"
        }
        val company=input.company.trim().takeUnless { it in setOf("", "-", "—", "Частное лицо") }
        api("updateClient",mapOf("id" to LocalIdentity.uuid(input.id)),obj("client_type" to if(company==null) "PERSON" else "COMPANY",
            "first_name" to parts[0],"last_name" to parts[1],"middle_name" to (current.middle_name as? String),
            "company_name" to company,"email" to input.email.takeUnless { it in setOf("", "-", "—") },
            "phone" to input.phone.takeUnless { it in setOf("", "-", "—") },"description" to current.description,
            "responsible_user_id" to owner))
    }
    override suspend fun setClientTags(clientId: Long,tags: List<String>) = HttpFlexCrmApi.setClientTags(LocalIdentity.uuid(clientId),tags)
    override suspend fun getClientComments(clientId: Long) = HttpFlexCrmApi.getComments(LocalIdentity.uuid(clientId),clientId)
    override suspend fun addComment(comment: CommentDto) = HttpFlexCrmApi.createComment(LocalIdentity.uuid(comment.clientId),comment)
    private suspend fun pipeline(): String {
        val list=items(api("getPipelines"))
        val selected=activePipelineId?.takeIf { id -> list.any { it.id==id } } ?: list.firstOrNull()?.id as? String
        require(selected!=null) { "Нет доступной воронки. Сначала создайте воронку через API." }
        activePipelineId=selected
        return selected
    }
    override suspend fun getFunnelStages(): List<String> {
        val pipelines=items(api("getPipelines"))
        val ids=mutableListOf<String>()
        val owners=mutableListOf<String>()
        val labels=mutableListOf<String>()
        for(p in pipelines) {
            for(stage in items(api("getPipelineStages",mapOf("pipeline_id" to txt(p.id))))) {
                ids.add(txt(stage.id)); owners.add(txt(p.id))
                labels.add(if(pipelines.size>1) "${txt(p.name)} · ${txt(stage.name)}" else txt(stage.name))
            }
        }
        stageIds=ids;stagePipelines=owners
        return labels
    }
    override suspend fun addFunnelStage(stage: String): String {
        require(isAdmin) { "Добавлять стадии может только администратор" }
        val saved=api("createStage",mapOf("pipeline_id" to pipeline()),obj("name" to stage.trim()))
        return txt(saved.name)
    }
    override suspend fun deleteFunnelStage(stage: String) {
        require(isAdmin) { "Удалять стадии может только администратор" }
        val id=pipeline()
        val matches=items(api("getPipelineStages",mapOf("pipeline_id" to id))).filter { it.name==stage }
        require(matches.size==1) { "Нельзя однозначно определить стадию по названию" }
        api("deleteStage",mapOf("pipeline_id" to id,"stage_id" to txt(matches.single().id)))
    }
    override suspend fun getDeals(): List<DealDto> {
        val board=items(api("getDealsBoard").pipelines)
        val results=mutableListOf<DealDto>()
        for(p in board) {
            val types=items(api("getPipelineStages",mapOf("pipeline_id" to txt(p.id)))).associate { txt(it.id) to txt(it.stage_type) }
            for(st in items(p.stages)) for(d in items(st.deals)) {
                val c=d.client
                results.add(DealDto(LocalIdentity.employeeId(txt(d.id)),txt(d.title),c.company_name as? String ?: "${txt(c.first_name)} ${txt(c.last_name)}".trim(),
                    (d.amount as? Number)?.toDouble() ?: 0.0,d.responsible_user_name as? String ?: "—",txt(st.name),
                    d.expected_close_at as? String ?: "—",txt(p.id),txt(st.id),types[txt(st.id)] ?: "OPEN",txt(d.currency)))
            }
        }
        return results
    }
    override suspend fun updateDealStage(dealId: Long,newStage: String) {
        val source=(getDeals()).firstOrNull { it.id==dealId } ?: error("Сделка не найдена")
        val matches=items(api("getPipelineStages",mapOf("pipeline_id" to source.pipelineId))).filter { it.name==newStage }
        require(matches.size==1) { "Нельзя однозначно определить целевую стадию" }
        api("moveDealStage",mapOf("id" to LocalIdentity.uuid(dealId)),obj("stage_id" to txt(matches.single().id)))
    }
    suspend fun moveDealToStageId(dealId: Long, stageId: String) {
        val source=getDeals().firstOrNull { it.id==dealId } ?: error("Сделка не найдена")
        val index=stageIds.indexOf(stageId)
        require(index>=0 && stagePipelines[index]==source.pipelineId) { "Перемещение возможно только между стадиями одной воронки" }
        api("moveDealStage",mapOf("id" to LocalIdentity.uuid(dealId)),obj("stage_id" to stageId))
    }
    suspend fun deleteStageById(stageId: String) {
        require(isAdmin) { "Удалять стадии может только администратор" }
        val index=stageIds.indexOf(stageId)
        require(index>=0) { "Стадия не найдена" }
        api("deleteStage",mapOf("pipeline_id" to stagePipelines[index],"stage_id" to stageId))
    }
    override suspend fun deleteDeal(dealId: Long) { api("deleteDeal",mapOf("id" to LocalIdentity.uuid(dealId))) }
    override suspend fun addDeal(deal: DealDto): DealDto = error("Используйте существующую форму создания сделки")
    override suspend fun getDashboardStats(): DashboardStatsDto {
        val data=HttpFlexCrmApi.getGeneralInformation().body
        val deals=getDeals()
        return DashboardStatsDto(data.countClients,data.countOfAllDeals,deals.count { it.stageType=="OPEN" },data.countTasks)
    }
    private fun task(row: dynamic): TaskDto {
        val assignee=row.assignee_id as? String
        return TaskDto(LocalIdentity.employeeId(txt(row.id)),txt(row.title),row.due_at as? String ?: "",
            when(row.priority){"HIGH"->"Высокий";"LOW"->"Низкий";else->"Средний"},
            row.assignee_name as? String ?: "Без исполнителя",assignee?.let { LocalIdentity.employeeId(it) },when (val status = txt(row.status)) {
                "OPEN" -> TaskStatus.NEW
                else -> TaskStatus.valueOf(status)
            },description=row.description as? String,clientId=row.client_id as? String,dealId=row.deal_id as? String)
    }
    private fun deadline(value: String): String? = value.takeIf(String::isNotBlank)?.let { kotlin.js.Date(it).toISOString() }
    private fun priority(value: String) = when(value){"Высокий"->"HIGH";"Низкий"->"LOW";else->"MEDIUM"}
    override suspend fun getTasks() = items(api("listTasks")).map { task(it) }
    suspend fun getTask(id:Long) = task(api("getTask",mapOf("id" to LocalIdentity.uuid(id))))
    override suspend fun getAssignedTasks(employeeId: Long): List<TaskDto> {
        require(employeeId==currentUser?.employeeId) { "Нельзя просматривать задачи другого сотрудника" }
        return getTasks()
    }
    override suspend fun addTask(input: TaskDto): TaskDto = task(api("createTask",body=obj("title" to input.title.trim(),
        "due_at" to deadline(input.deadline),"priority" to priority(input.priority),"status" to input.status.name,
        "assignee_id" to input.assigneeId?.let { LocalIdentity.uuid(it) },"description" to input.description,"client_id" to input.clientId,"deal_id" to input.dealId)))
    override suspend fun updateTask(input: TaskDto) {
        api("updateTask",mapOf("id" to LocalIdentity.uuid(input.id)),obj("title" to input.title.trim(),
            "due_at" to deadline(input.deadline),"priority" to priority(input.priority),"status" to input.status.name,
            "assignee_id" to input.assigneeId?.let { LocalIdentity.uuid(it) },"description" to input.description,"client_id" to input.clientId,"deal_id" to input.dealId))
    }
    override suspend fun updateAssignedTaskStatus(employeeId: Long,taskId: Long,status: TaskStatus) {
        require(employeeId==currentUser?.employeeId) { "Нельзя менять статус за другого сотрудника" }
        api("updateTask",mapOf("id" to LocalIdentity.uuid(taskId)),obj("status" to status.name))
    }
    override suspend fun deleteTask(taskId: Long) { api("deleteTask",mapOf("id" to LocalIdentity.uuid(taskId))) }
    override suspend fun getEmployees() = HttpFlexCrmApi.getEmployees()
    override suspend fun getTaskAssignees() = getEmployees().filter { it.active }
    override suspend fun addEmployee(employee: EmployeeDto,password: String) = HttpFlexCrmApi.createEmployee(employee,password)
    override suspend fun deleteEmployee(employeeId: Long) {
        require(isAdmin) { "Отключать сотрудников может только администратор" }
        val id=LocalIdentity.uuid(employeeId)
        val user=api("getUserById",mapOf("id" to id))
        require(user.Role!="ADMIN") { "Учётная запись администратора защищена" }
        api("updateUser",mapOf("id" to id),obj("isActive" to false))
    }
    override suspend fun getSettings(): SettingsDto {
        val me=api("getMe")
        return SettingsDto("${txt(me.First_Name)} ${txt(me.Last_Name)}".trim(),txt(me.Email))
    }
    override suspend fun updateSettings(settings: SettingsDto): SettingsDto {
        val parts=settings.name.trim().split(Regex("\\s+"),limit=2)
        require(parts.first().isNotBlank()) { "Укажите имя" }
        api("updateMe",body=obj("first_name" to parts[0],"last_name" to parts.getOrElse(1){""},"email" to settings.email.trim()))
        reloadSession()
        return getSettings()
    }
}
