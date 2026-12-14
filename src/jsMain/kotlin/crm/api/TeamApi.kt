package crm.api

import crm.UserRole

object TeamApi {
    suspend fun list(): List<Account> = items(api("getUsers")).map { accountFromJson(it) }

    suspend fun get(id: String): Account = accountFromJson(api("getUserById", mapOf("id" to id)))

    suspend fun create(name: String, email: String, password: String, role: UserRole) {
        val parts = name.trim().split(Regex("\\s+"), limit = 2)
        require(parts.first().isNotBlank()) { "Укажите имя" }
        require(password.isNotBlank()) { "Укажите пароль" }
        val cleanEmail = email.trim()
        require(list().none { it.email.equals(cleanEmail, ignoreCase = true) }) {
            "Пользователь с таким email уже существует в компании"
        }
        val lastName = parts.getOrElse(1) { "" }
        val operation = if (lastName.isBlank()) "createUser" else "registerUser"
        api(operation, body = obj(
            "first_name" to parts.first(),
            "last_name" to lastName,
            "email" to cleanEmail,
            "password" to password,
            "role" to role.name
        ))
    }

    suspend fun update(account: Account, firstName: String, lastName: String, role: UserRole, active: Boolean) {
        val body = obj("firstName" to firstName, "lastName" to lastName)
        if (account.role != UserRole.ADMIN) {
            body.role = role.name
            body.isActive = active
        }
        api("updateUser", mapOf("id" to account.id), body)
    }

    suspend fun deactivate(account: Account) {
        require(account.role != UserRole.ADMIN) { "Учётная запись администратора защищена" }
        api("updateUser", mapOf("id" to account.id), obj("isActive" to false))
    }
}
