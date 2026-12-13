package crm.pages

import crm.*
import crm.api.*
import crm.utils.*
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.Element
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLSelectElement
import kotlin.js.Date

fun renderBilling(): Element = if (isAdmin) BillingPage().render() else div()

private val resources = listOf("users" to "Сотрудники", "clients" to "Клиенты и контакты", "pipelines" to "Воронки")
private val addOns = listOf(
    Triple("extra_users", "extra_user", "Дополнительные сотрудники"),
    Triple("client_packs", "extra_1000_clients", "Пакеты по 1 000 записей"),
    Triple("extra_pipelines", "extra_pipeline", "Дополнительные воронки")
)

private class BillingPage {
    private var subscription: dynamic = null
    private var plans = emptyList<dynamic>()
    private val status: String get() = billingText(subscription?.access?.status)
    private val summary = div()
    private val catalog = div()
    private val checkout = div()
    private val orderDetails = div()
    private val payments = div()
    private var pageSize = 20
    private val orderId = input("text").apply { placeholder = "UUID заказа" }

    fun render(): Element = div("billing-page") {
        appendChild(div("page-head billing-heading") {
            appendChild(tag("h1") { textContent = "Подписка" })
        })
        appendChild(div {
            setAttribute("style", "display:grid;gap:16px;min-width:0")
            appendChild(summary)
            appendChild(catalog)
            appendChild(checkout)
            appendChild(section("Проверка заказа") {
                appendChild(billingField("Идентификатор заказа", orderId))
                appendChild(action("Найти заказ") { loadOrder(orderId.value.trim()) })
                appendChild(orderDetails)
            })
            appendChild(payments)
        })
        summary.appendChild(section("Состояние подписки") {
            appendChild(div("muted") { textContent = "Загрузка подписки…" })
        })
        runUi {
            try {
                reload()
            } catch (error: Exception) {
                if (subscription == null) {
                    summary.replace(section("Состояние подписки") {
                        appendChild(action("Повторить загрузку") { reload() })
                    })
                }
                throw error
            }
        }
    }

    private suspend fun reload() {
        subscription = api("getSubscription")
        showSummary()
        plans = items(api("listBillingPlans"))
        showSummary()
        showPlans()
        showCheckout()
        showPayments()
    }

    private fun showSummary() {
        val current = subscription.current_or_last
        val prepaid = subscription.prepaid
        val scheduled = subscription.scheduled
        val state = status
        summary.replace(section("Состояние подписки") {
            val stateLabel = when (state) {
                "NO_SUBSCRIPTION" -> "Подписка не оформлена"
                "TRIAL" -> "Пробный период"
                "ACTIVE" -> "Подписка активна"
                "GRACE_PERIOD" -> "Ожидается продление"
                "EXPIRED" -> "Срок подписки истёк"
                else -> state
            }
            val badge = if (state in listOf("NO_SUBSCRIPTION", "GRACE_PERIOD", "EXPIRED")) "badge orange" else "badge"
            appendChild(tag("span", badge) { textContent = stateLabel })
            if (subscription.test_payments == true) {
                appendChild(div("muted") { textContent = "Тестовая оплата — деньги не списываются." })

            }
            if (current != null) {
                appendChild(periodDetails(if (state == "EXPIRED") "Последний период" else "Текущий период", current))
            }
            if (prepaid != null) appendChild(periodDetails("Оплаченный будущий период", prepaid))
            if (subscription.recurring != null) appendChild(billingLine("Стоимость подписки", billingMoney(subscription.recurring)))
            if (subscription.grace_ends_at != null) appendChild(billingLine("Продлите до", billingDate(subscription.grace_ends_at)))
            if (subscription.delete_after != null) appendChild(billingLine("Дата удаления данных без подписки", billingDate(subscription.delete_after)))
            val usage = subscription.usage
            if (usage != null) {
                appendChild(tag("h3") { textContent = "Использование"; setAttribute("style", "margin-top:16px") })
                resources.forEach { (key, label) ->
                    val entry = usage[key]
                    val excess = billingInt(entry.over_limit)
                    val help = if (excess > 0) "сверх лимита $excess" else "доступно ${billingInt(entry.available)}"
                    appendChild(billingLine(label, "${billingInt(entry.used)} / ${billingInt(entry.total_limit)} · $help"))
                }
            }
            if (scheduled != null) {
                appendChild(billingLine("Отложенное изменение", "${targetLabel(scheduled.quote.target)} с ${billingDate(scheduled.quote.effective_at)}"))
                appendChild(action("Открыть отложенный заказ") { loadOrder(billingText(scheduled.id), scroll = true) })
            }
            if (state == "NO_SUBSCRIPTION" && subscription.trial_used != true) {
                appendChild(action("Активировать TEAM на 14 дней", "primary") {
                    api("startTrial")
                    reloadSession()
                })
            }
            if (state == "ACTIVE" || prepaid != null) {
                val enabled = subscription.auto_renew == true
                appendChild(billingLine("Автопродление", if (enabled) "Включено" else "Выключено"))
                val label = if (enabled) "Выключить автопродление" else "Включить автопродление"
                appendChild(action(label) {
                    if (window.confirm("$label?")) {
                        val updated = api("setBillingAutoRenew", body = obj("auto_renew" to !enabled))
                        subscription.auto_renew = updated.auto_renew
                        showSummary()
                    }
                })
            }
        })
    }

    private fun showPlans() {
        catalog.replace(section("Тарифы") {
            appendChild(div("billing-plans") {
                plans.forEach { plan ->
                    appendChild(div("profile-card billing-plan") {
                        appendChild(tag("h3") { textContent = planName(billingText(plan.code)) })
                        appendChild(billingLine("За месяц", billingMoney(plan.monthly.base)))
                        appendChild(billingLine("За год", billingMoney(plan.yearly.base)))
                        resources.forEach { (key, label) -> appendChild(billingLine(label, billingText(plan.limits[key]))) }
                        appendChild(tag("details") {
                            appendChild(tag("summary") { textContent = "Стоимость пакетов" })
                            addOns.forEach { (_, key, label) ->
                                appendChild(billingLine(label, "${billingMoney(plan.monthly[key])} / мес. · ${billingMoney(plan.yearly[key])} / год"))
                            }
                        })
                    })
                }
            })
        })
    }

    private fun showCheckout() {
        checkout.textContent = ""
        val state = status
        val kind = when (state) {
            "NO_SUBSCRIPTION", "TRIAL" -> "PURCHASE"
            "GRACE_PERIOD", "EXPIRED" -> "RENEW"
            "ACTIVE" -> "CHANGE"
            else -> return
        }
        if (subscription.prepaid != null || (kind == "CHANGE" && subscription.scheduled != null)) return
        if (plans.isEmpty()) return
        val initial = if (kind == "RENEW" && subscription.scheduled != null) {
            subscription.scheduled.quote.target
        } else {
            subscription.current_or_last
        }
        val planId = select(plans.map { billingText(it.id) to planName(billingText(it.code)) })
        if (initial != null) {
            val id = billingText(initial.plan_id)
            if (plans.any { billingText(it.id) == id }) planId.value = id
        }
        val cycle = select(listOf("MONTHLY" to "Месяц", "YEARLY" to "Год"))
        if (initial?.cycle == "YEARLY") cycle.value = "YEARLY"
        val packageInputs = addOns.associate { (key, _, _) ->
            key to input("number").apply {
                min = "0"
                step = "1"
                disabled = state == "TRIAL"
                value = if (disabled || initial == null) "0" else billingInt(initial.packages[key]).toString()
            }
        }
        val message = div("muted").apply { setAttribute("role", "status") }
        val seatFields = div()
        val result = div()
        val seatInputs = linkedMapOf<String, HTMLInputElement>()
        var seatsRequired = 0
        var version = 0

        fun invalidate() {
            version++
            seatsRequired = 0
            seatInputs.clear()
            seatFields.textContent = ""
            message.textContent = ""
            result.textContent = ""
        }

        fun showSeats(error: ApiError) {
            result.textContent = ""
            val previouslyChecked = seatInputs.filterValues { it.checked }.keys.toSet()
            seatInputs.clear()
            seatsRequired = billingInt(error.details?.required_deactivations)
            message.textContent = error.message
            seatFields.textContent = ""
            if (seatsRequired == 0) return
            seatFields.appendChild(tag("fieldset", "form-group") {
                appendChild(tag("legend") { textContent = "Выберите сотрудников для отключения ($seatsRequired)" })
                items(error.details?.seat_options).forEach { employee ->
                    val id = billingText(employee.id)
                    val check = input("checkbox").apply {
                        className = ""
                        checked = id in previouslyChecked
                    }
                    check.addEventListener("change", {
                        version++
                        message.textContent = ""
                        result.textContent = ""
                    })
                    seatInputs[id] = check
                    appendChild(tag("label") {
                        appendChild(check)
                        appendChild(document.createTextNode(" ${billingText(employee.name).ifBlank { id }}"))
                    })
                }
            })
        }

        suspend fun calculate() {
            val values = packageInputs.mapValues { (_, control) -> control.value.toIntOrNull() }
            if (values.values.any { it == null || it < 0 }) {
                message.textContent = "Укажите целое неотрицательное количество каждого пакета."
                return
            }
            val selected = seatInputs.filterValues { it.checked }.keys.toTypedArray()
            if (selected.size != seatsRequired) {
                message.textContent = "Отметьте нужное число сотрудников ($seatsRequired)."
                return
            }
            message.textContent = ""
            result.textContent = ""
            val requestVersion = ++version
            val target = obj(
                "plan_id" to planId.value,
                "cycle" to cycle.value,
                "packages" to obj(*values.toList().toTypedArray()),
                "deactivate_user_ids" to selected
            )
            val quote: dynamic = try {
                api("quoteSubscription", body = obj("kind" to kind, "target" to target))
            } catch (error: ApiError) {
                if (requestVersion != version) return
                if (error.code == "PLAN_DOWNGRADE_CONFLICT") {
                    showSeats(error)
                    return
                }
                throw error
            }
            if (requestVersion != version) return
            val recommendation = quote.recommended_target
            var confirmKey: String? = null
            result.replace(section("Расчёт") {
                appendChild(quoteDetails(quote, showDeadline = true))
                if (selected.isNotEmpty()) {
                    appendChild(billingLine("Сотрудников к отключению", selected.size.toString()))
                }
                if (recommendation != null) {
                    appendChild(billingLine("Рекомендуемый вариант", "${targetLabel(recommendation)} · ${billingMoney(quote.recommended_cost)}"))
                    appendChild(action("Рассчитать рекомендуемый вариант") {
                        planId.value = billingText(recommendation.plan_id)
                        cycle.value = billingText(recommendation.cycle)
                        packageInputs.forEach { (key, control) -> control.value = billingInt(recommendation.packages[key]).toString() }
                        invalidate()
                        calculate()
                    })
                }
                val confirmLabel = if (billingNumber(quote.due_now) == 0.0) "Подтвердить изменение" else if (subscription.test_payments == true) "Оплатить (тест)" else "Подтвердить заказ"
                appendChild(action(confirmLabel, "primary") confirm@{
                    if (requestVersion != version) return@confirm
                    val key = confirmKey ?: (window.asDynamic().crypto.randomUUID() as String).also { confirmKey = it }
                    val order: dynamic = try {
                        api("confirmBillingQuote", body = obj("quote_id" to billingText(quote.id)), key = key)
                    } catch (error: ApiError) {
                        when (error.code) {
                            "PLAN_DOWNGRADE_CONFLICT" -> showSeats(error)
                            "QUOTE_STALE" -> {
                                result.textContent = ""
                                message.textContent = "Срок или условия расчёта изменились. Выполните расчёт ещё раз."
                            }
                            else -> throw error
                        }
                        return@confirm
                    }
                    if (subscription.test_payments == true && order.payment_id != null) window.alert("Тестовая оплата прошла успешно. Деньги не списывались.")
                    showOrder(order)
                    if (order.state == "APPLIED" && state in listOf("NO_SUBSCRIPTION", "EXPIRED")) {
                        reloadSession()
                    } else {
                        reload()
                        orderDetails.asDynamic().scrollIntoView()
                    }
                })
            })
        }

        planId.addEventListener("change", { invalidate() })
        cycle.addEventListener("change", { invalidate() })
        packageInputs.values.forEach { it.addEventListener("input", { invalidate() }) }
        val heading = when (kind) {
            "RENEW" -> "Продление подписки"
            "CHANGE" -> "Изменение подписки"
            else -> "Оформление подписки"
        }
        checkout.appendChild(section(heading) {
            appendChild(div("settings-fields") {
                appendChild(billingField("Тариф", planId))
                appendChild(billingField("Период оплаты", cycle))
                if (state != "TRIAL") {
                    addOns.forEach { (key, _, label) -> appendChild(billingField(label, packageInputs.getValue(key))) }
                }
            })
            if (state == "TRIAL") appendChild(div("muted") { textContent = "Дополнительные пакеты доступны после начала оплаченного периода." })
            appendChild(seatFields)
            appendChild(action("Рассчитать стоимость", "primary") { calculate() }.apply {
                setAttribute("style", "margin-top:12px")
            })
            appendChild(message)
            appendChild(result)
        })
    }

    private suspend fun loadOrder(id: String, scroll: Boolean = false) {
        if (id.isBlank()) {
            orderDetails.textContent = "Введите идентификатор заказа."
            return
        }
        showOrder(api("getBillingOrder", mapOf("id" to id)))
        if (scroll) orderDetails.asDynamic().scrollIntoView()
    }

    private fun showOrder(order: dynamic) {
        val id = billingText(order.id)
        orderId.value = id
        orderDetails.replace(div {
            appendChild(billingLine("Статус заказа", stateName(billingText(order.state))))
            if (order.payment_id != null) appendChild(billingLine("Платёж", billingText(order.payment_id)))
            appendChild(quoteDetails(order.quote, showDeadline = order.state == "QUOTED"))
            if (order.state == "SCHEDULED" && status != "EXPIRED") {
                appendChild(action("Отменить отложенное изменение") {
                    if (window.confirm("Отменить отложенное изменение подписки?")) {
                        showOrder(api("cancelScheduledChange", mapOf("id" to id)))
                        reload()
                    }
                })
            }
        })
    }

    private suspend fun showPayments() {
        payments.textContent = ""
        if (status == "EXPIRED") return
        val paymentSection = section("История платежей") {}
        val size=select(listOf("20" to "20 платежей", "50" to "50 платежей", "100" to "100 платежей"))
        size.value=pageSize.toString()
        size.onchange={pageSize=size.value.toInt();runUi {showPayments()}}
        paymentSection.appendChild(billingField("На странице",size))
        val rows = tag("tbody")
        val table = div("table-wrap") {
            appendChild(tag("table") {
                setAttribute("style", "min-width:490px")
                appendChild(tag("thead") {
                    appendChild(tag("tr") {
                        listOf("Дата", "Сумма", "Статус", "Заказ").forEach { label -> appendChild(tag("th") { textContent = label }) }
                    })
                })
                appendChild(rows)
            })
        }
        val controls = div()
        val empty = div("muted").apply { textContent = "Платежей пока нет." }
        paymentSection.appendChild(table)
        paymentSection.appendChild(empty)
        paymentSection.appendChild(controls)
        payments.appendChild(paymentSection)
        table.setAttribute("hidden", "")
        empty.setAttribute("hidden", "")

        suspend fun loadPage(cursor: String) {
            val params = mapOf("limit" to pageSize.toString()) + if (cursor.isEmpty()) emptyMap() else mapOf("cursor" to cursor)
            val response = api("listPayments", params)
            val entries = items(response.items)
            entries.forEach { payment ->
                rows.appendChild(tag("tr") {
                    appendChild(tag("td") { textContent = billingDate(payment.paid_at ?: payment.created_at) })
                    appendChild(tag("td") { textContent = billingMoney(payment.amount) })
                    appendChild(tag("td") { textContent = stateName(billingText(payment.state)) })
                    appendChild(tag("td") {
                        appendChild(action("Открыть", "link-btn") { loadOrder(billingText(payment.order_id), scroll = true) })
                    })
                })
            }
            if (rows.hasChildNodes()) table.removeAttribute("hidden") else empty.removeAttribute("hidden")
            controls.textContent = ""
            val next = billingText(response.next_cursor)
            if (next.isNotEmpty()) controls.appendChild(action("Показать ещё") { loadPage(next) })
        }

        try {
            loadPage("")
        } catch (error: Exception) {
            controls.appendChild(action("Повторить загрузку") { loadPage("") })
            throw error
        }
    }

    private fun targetLabel(target: dynamic): String {
        val id = billingText(target.plan_id)
        val plan = plans.firstOrNull { billingText(it.id) == id }
        val packLabels = addOns.mapNotNull { (key, _, label) ->
            val count = billingInt(target.packages[key])
            if (count > 0) "$label × $count" else null
        }
        return (listOf(planName(billingText(plan?.code).ifBlank { "Тариф" }), cycleName(billingText(target.cycle))) + packLabels)
            .joinToString(" · ")
    }

    private fun quoteDetails(quote: dynamic, showDeadline: Boolean): Element = div {
        appendChild(billingLine("Конфигурация", targetLabel(quote.target)))
        appendChild(billingLine("К оплате сейчас", billingMoney(quote.due_now)))
        appendChild(billingLine("Стоимость за период", billingMoney(quote.recurring)))
        if (billingNumber(quote.unused_credit) > 0) appendChild(billingLine("Зачтённый остаток", billingMoney(quote.unused_credit)))
        if (billingNumber(quote.target_remainder) > 0) appendChild(billingLine("Стоимость оставшегося периода", billingMoney(quote.target_remainder)))
        appendChild(billingLine("Начало периода", billingDate(quote.effective_at)))
        appendChild(billingLine("Конец периода", billingDate(quote.ends_at)))
        if (showDeadline) {
            appendChild(billingLine("Расчёт действителен до", billingDate(quote.confirm_before)))
        }
    }
}

private fun action(label: String, css: String = "secondary", block: suspend () -> Unit): HTMLButtonElement {
    val control = button(label, css) {}
    control.onclick = {
        control.disabled = true
        runUi {
            try {
                block()
            } finally {
                control.disabled = false
            }
        }
    }
    return control
}

private fun Element.replace(content: Element) {
    textContent = ""
    appendChild(content)
}

private fun section(title: String, body: Element.() -> Unit): Element = div("panel") {
    appendChild(tag("h3") { textContent = title })
    body()
}

private fun input(kind: String): HTMLInputElement = (document.createElement("input") as HTMLInputElement).apply {
    type = kind
    className = "form-control"
}

private fun select(options: List<Pair<String, String>>): HTMLSelectElement = (document.createElement("select") as HTMLSelectElement).apply {
    className = "form-control"
    options.forEach { (value, label) ->
        appendChild(tag("option") {
            setAttribute("value", value)
            textContent = label
        })
    }
}

private fun billingField(label: String, control: Element): Element = div("form-group") {
    appendChild(tag("label") {
        appendChild(tag("span") {
            textContent = label
            setAttribute("style", "display:block;margin-bottom:7px")
        })
        appendChild(control)
    })
}

private fun billingLine(label: String, value: String): Element = div("field") {
    appendChild(tag("span", "muted") { textContent = label })
    appendChild(tag("strong") { textContent = value })
}

private fun periodDetails(label: String, period: dynamic): Element = billingLine(
    label, "${planName(billingText(period.plan))} · ${cycleName(billingText(period.cycle))} · ${billingDate(period.starts_at)} — ${billingDate(period.ends_at)}"
)

private fun planName(code: String): String = when (code) {
    "START" -> "Старт"
    "TEAM" -> "Команда"
    "BUSINESS" -> "Бизнес"
    else -> code
}

private fun cycleName(code: String): String = when (code) {
    "TRIAL" -> "Пробный период"
    "MONTHLY" -> "Месяц"
    "YEARLY" -> "Год"
    else -> code
}

private fun stateName(code: String): String = when (code) {
    "QUOTED" -> "Ожидает подтверждения"
    "PENDING" -> "В обработке"
    "SCHEDULED" -> "Запланирован"
    "APPLIED" -> "Подтверждён"
    "SUCCEEDED" -> "Оплачен"
    "CANCELED" -> "Отменён"
    "FAILED" -> "Не выполнен"
    "REVIEW" -> "На проверке"
    else -> code
}

private fun billingText(value: dynamic): String = value?.toString() ?: ""
private fun billingNumber(value: dynamic): Double = (value as? Number)?.toDouble() ?: 0.0
private fun billingInt(value: dynamic): Int = billingNumber(value).toInt()
private fun billingMoney(value: dynamic): String = money(billingNumber(value) / 100)
private fun billingDate(value: dynamic): String = Date(billingText(value)).asDynamic()
    .toLocaleString("ru-RU", obj("dateStyle" to "medium", "timeStyle" to "short")) as String
