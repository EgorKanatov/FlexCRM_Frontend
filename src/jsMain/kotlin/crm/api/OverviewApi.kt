package crm.api

object OverviewApi {
    private fun txt(value: dynamic) = value as? String ?: ""

    suspend fun getGeneralInformation(limit: Int): ApiGeneralInformation {
        val v=api("getGeneralInformation",mapOf("limit" to limit.toString()))
        return ApiGeneralInformation((v.count_clients as Number).toInt(),(v.count_of_all_deals as Number).toInt(),
            (v.count_tasks as Number).toInt(),items(v.tasks).map { ApiGeneralTask(txt(it.title),it.due_at as? String) },
            items(v.activities).map { ApiGeneralActivity(txt(it.action),txt(it.actor_name),txt(it.created_at)) })
    }

    suspend fun countClosedDeals(board: List<dynamic>): Int {
        var count = 0
        for (pipeline in board) {
            val stages = items(api("getPipelineStages", mapOf("pipeline_id" to txt(pipeline.id))))
            val closedStageIds = stages.filter { it.stage_type == "WON" || it.stage_type == "LOST" }
                .map { txt(it.id) }.toSet()
            count += items(pipeline.stages).filter { txt(it.id) in closedStageIds }
                .sumOf { items(it.deals).size }
        }
        return count
    }
}
