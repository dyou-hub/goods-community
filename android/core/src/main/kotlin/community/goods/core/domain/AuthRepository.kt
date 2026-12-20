package community.goods.core.domain

data class Account(val id: String, val username: String)

class AuthFailure(val reason: Reason) : RuntimeException() {
    enum class Reason { UsernameTaken, InvalidCredentials, InvalidInput, SessionExpired, InvalidServerAddress, Unavailable }
}

class RememberedLogin(val username: String, val password: String, val usernames: List<String>)

interface AuthRepository {
    val serverIp: String
    fun rememberedLogin(): RememberedLogin?
    suspend fun updateServerIp(ip: String): Account?
    suspend fun restore(): Account?
    suspend fun register(username: String, password: String): Account
    suspend fun login(username: String, password: String): Account
    suspend fun logout()
}
