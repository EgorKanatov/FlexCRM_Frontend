package crm.pages

import crm.Page
import crm.api.ApiGeneralActivity
import crm.api.CrmRepository
import crm.api.FlexCrmApiProvider
import crm.api.*
import crm.currentPage
import crm.currentUser
import crm.renderApp
import crm.utils.*
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.w3c.dom.Element
import org.w3c.dom.HTMLSelectElement
import kotlinx.browser.document

private var dashboardLimit = 5

private val repository: CrmRepository = FlexCrmApiProvider.repository

fun renderDashboard(): Element = div("dashboard-page") {
    val overview = div("dashboard-content")
    appendChild(div("dashboard-hero") {
        appendChild(div("dashboard-intro") {
            appendChild(div("dashboard-eyebrow") { textContent = "ОБЗОР КОМАНДЫ" })
            val firstName = currentUser?.name?.trim()?.substringBefore(" ").orEmpty().ifBlank { "коллега" }
            appendChild(tag("h1") { textContent = "Рады видеть, $firstName" })
            appendChild(div("dashboard-subtitle") { textContent = "Состояние клиентов, сделок и задач в одном месте." })
        })
        appendChild(div("dashboard-date") {
            appendChild(div("dashboard-date-mark") { textContent = "СЕГОДНЯ" })
            appendChild(tag("strong") {
                textContent = js("new Date().toLocaleDateString('ru-RU', { day: 'numeric', month: 'long', year: 'numeric' })") as String
            })
        })
    })

    val limit=(document.createElement("select") as HTMLSelectElement).apply {
        className="form-control";setAttribute("aria-label","Количество событий и ближайших задач")
        listOf(5,10,20,50).forEach { count -> appendChild(tag("option") {setAttribute("value",count.toString());textContent="$count событий и задач"}) }
        value=dashboardLimit.toString();onchange={dashboardLimit=value.toInt();renderApp()}
    }
    appendChild(limit)
    overview.textContent = "Загружаем обзор..."
    appendChild(overview)

    crm.runUi {
        runCatching {
            val general = FlexCrmApiProvider.client.getGeneralInformation(dashboardLimit).body
            val tasks = repository.getTasks().sortedBy { it.deadline }
            val deals = repository.getDeals()
            val pipelines = items(api("getPipelines"))
            val board = items(api("getDealsBoard").pipelines)

            overview.innerHTML = ""
            overview.appendChild(div("dashboard-stats") {
                val closedDeals = deals.count { it.stageType != "OPEN" }
                appendChild(stat("Клиентская база", general.countClients.toString(), "контактов", "◉", "mint"))
                appendChild(stat("Все сделки", general.countOfAllDeals.toString(), "в воронке", "↗", "blue"))
                appendChild(stat("В работе", (general.countOfAllDeals - closedDeals).toString(), "$closedDeals закрыто", "◷", "amber"))
                appendChild(stat("Задачи", general.countTasks.toString(), "назначено команде", "✓", "coral"))
            })

            overview.appendChild(div("dashboard-columns") {
                appendChild(div("dashboard-panel dashboard-tasks") {
                    appendChild(div("dashboard-panel-head") {
                        appendChild(div {
                            appendChild(tag("h2") { textContent = "Задачи команды" })
                            appendChild(div("muted") { textContent = "Ближайшие сроки и исполнители" })
                        })
                        appendChild(button("Все задачи →", "dashboard-link") {
                            currentPage = Page.TASKS
                            renderApp()
                        })
                    })

                    if (general.tasks.isEmpty()) {
                        appendChild(div("dashboard-empty") { textContent = "Пока нет открытых задач." })
                    } else {
                        general.tasks.take(dashboardLimit).forEach { task ->
                            val details = tasks.firstOrNull { !it.summaryOnly && it.title == task.title }
                            appendChild(div("dashboard-task-row") {
                                appendChild(div("dashboard-task-check") { textContent = "•" })
                                appendChild(div("dashboard-task-main") {
                                    appendChild(tag("strong") { textContent = task.title })
                                    appendChild(div("dashboard-task-meta") {
                                        details?.let { appendChild(tag("span") { textContent = it.assignee }) }
                                        appendChild(tag("span") { textContent = task.dueAt?.replace("T", " ")?.removeSuffix("Z") ?: "Без срока" })
                                    })
                                })
                                val priorityClass = when (details?.priority) {
                                    "Высокий" -> "dashboard-priority high"
                                    "Средний" -> "dashboard-priority medium"
                                    "Низкий" -> "dashboard-priority low"
                                    else -> "dashboard-priority"
                                }
                                if (details != null) appendChild(tag("span", priorityClass) { textContent = details.priority })
                            })
                        }
                    }
                })

                appendChild(div("dashboard-panel dashboard-pipeline") {
                    appendChild(div("dashboard-panel-head") {
                        appendChild(div {
                            appendChild(tag("h2") { textContent = "Воронки" })
                            appendChild(div("muted") { textContent = "Все воронки компании" })
                        })
                        appendChild(button("Все воронки →", "dashboard-link") {
                            currentPage = Page.FUNNELS
                            renderApp()
                        })
                    })

                    if(pipelines.isEmpty()) appendChild(div("dashboard-empty") {textContent="Воронок пока нет"})
                    pipelines.forEach { pipeline ->
                        val id=pipeline.id as String
                        val data=board.firstOrNull {it.id==id}
                        val stages=items(data?.stages)
                        val count=stages.sumOf {items(it.deals).size}
                        appendChild(div("dashboard-stage") {
                            appendChild(button(pipeline.name as String,"link-btn") {
                                currentPage=Page.FUNNELS;selectFunnel(id);renderApp()
                            })
                            appendChild(div("muted") {textContent="Стадий: ${stages.size} · Сделок: $count"})
                        })
                    }
                })
            })

            overview.appendChild(div("dashboard-panel dashboard-activities") {
                appendChild(div("dashboard-panel-head") {
                    appendChild(div {
                        appendChild(tag("h2") { textContent = "Последние события" })
                        appendChild(div("muted") { textContent = "Изменения в рабочем пространстве" })
                    })
                })
                if (general.activities.isEmpty()) {
                    appendChild(div("dashboard-empty") { textContent = "Событий пока нет" })
                } else {
                    general.activities.forEach { activity -> appendChild(activityRow(activity)) }
                }
            })
        }.onFailure { error ->
            overview.innerHTML = ""
            overview.appendChild(div("dashboard-load-error") {
                appendChild(tag("strong") { textContent = "Не удалось загрузить обзор" })
                appendChild(div("muted") { textContent = error.message ?: "Попробуйте обновить страницу" })
            })
        }
    }
}

private fun stat(label: String, value: String, note: String, icon: String, tone: String) = div("dashboard-stat $tone") {
    appendChild(div("dashboard-stat-top") {
        appendChild(div("dashboard-stat-icon") { textContent = icon })
        appendChild(div("dashboard-stat-note") { textContent = note })
    })
    appendChild(div("dashboard-stat-label") { textContent = label })
    appendChild(div("dashboard-stat-value") { textContent = value })
}

private fun activityRow(activity: ApiGeneralActivity) = div("dashboard-activity-row") {
    appendChild(div("dashboard-activity-mark") { textContent = activity.action.take(1) })
    appendChild(div("dashboard-activity-main") {
        appendChild(tag("strong") { textContent = activity.actorName })
        appendChild(div("muted") {
            textContent = when (activity.action) {
                "DEAL_CREATED" -> "создал сделку"
                "STAGE_CHANGED" -> "изменил этап сделки"
                "TASK_CREATED" -> "добавил задачу"
                else -> activity.action.replace('_', ' ').lowercase()
            }
        })
    })
    appendChild(tag("span", "dashboard-activity-time") { textContent = activity.createdAt.replace("T", " ").removeSuffix("Z") })
}
