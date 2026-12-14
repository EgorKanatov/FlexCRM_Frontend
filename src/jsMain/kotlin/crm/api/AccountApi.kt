package crm.api

import crm.UserRole

data class Account(
    val id: String,
    val firstName: String,
    val lastName: String,
    val email: String,
    val role: UserRole,
    val active: Boolean
) {
    val name: String get() = "$firstName $lastName".trim()
}

internal fun accountFromJson(row: dynamic): Account = Account(
    id = row.ID as String,
    firstName = row.First_Name as String,
    lastName = row.Last_Name as? String ?: "",
    email = row.Email as String,
    role = UserRole.valueOf(row.Role as String),
    active = row.Is_active == true
)

object AccountApi {
    suspend fun login(request: ApiLoginRequest) {
        api("login", body = obj("email" to request.email, "password" to request.password))
    }

    suspend fun register(request: ApiRegisterRequest) {
        api("register", body = obj(
            "company_name" to request.companyName,
            "email" to request.email,
            "password" to request.password,
            "first_name" to request.firstName,
            "last_name" to request.lastName
        ))
    }

    suspend fun logout() { api("logout") }

    suspend fun current(): Account = accountFromJson(api("getMe"))

    suspend fun billingStatus(): String = api("getBillingAccess").status as String

    suspend fun updateName(firstName: String, lastName: String): Account =
        update("first_name" to firstName, "last_name" to lastName)

    suspend fun updateEmail(email: String): Account = update("email" to email)

    private suspend fun update(vararg fields: Pair<String, String>): Account =
        accountFromJson(api("updateMe", body = obj(*fields)))
}
