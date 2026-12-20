package community.goods.core.data

import android.content.Context
import community.goods.core.domain.Account
import community.goods.core.domain.AuthFailure
import community.goods.core.domain.AuthRepository
import community.goods.core.network.AuthApi
import community.goods.core.network.AuthSession
import community.goods.core.network.Credentials
import java.io.IOException
import java.net.URI
import java.security.GeneralSecurityException
import retrofit2.HttpException

class RemoteAuthRepository(context: Context, baseUrl: String) : AuthRepository {
    private val endpoint = URI(baseUrl)
    private val connection = context.getSharedPreferences("goods_connection", Context.MODE_PRIVATE)
    private val sessions = SessionStore(context)

    override var serverIp: String = connection.getString("server_ip", null) ?: endpoint.host
        private set
    private var api = apiFor(serverIp)

    override suspend fun restore(): Account? {
        if (sessions.read() == null) checkConnection(api)
        return restoreSession(api)
    }

    override suspend fun updateServerIp(ip: String): Account? {
        val host = ip.trim()
        val parts = host.split('.')
        if (parts.size != 4 || parts.any { part ->
            !part.matches(Regex("0|[1-9][0-9]{0,2}")) || part.toInt() > 255
        }) {
            throw AuthFailure(AuthFailure.Reason.InvalidServerAddress)
        }
        val candidate = apiFor(host)
        checkConnection(candidate)
        val account = restoreSession(candidate)
        api = candidate
        serverIp = host
        connection.edit().putString("server_ip", host).apply()
        return account
    }

    private fun endpointFor(host: String) =
        URI(endpoint.scheme, null, host, endpoint.port, endpoint.path, null, null).toString()

    private fun apiFor(host: String): AuthApi = AuthApi.create(endpointFor(host))

    override fun rememberedLogin() = sessions.recentLogin(endpointFor(serverIp))

    private suspend fun checkConnection(target: AuthApi) {
        val response = request(AuthFailure.Reason.Unavailable) { target.health() }
        if (!response.isSuccessful) throw AuthFailure(AuthFailure.Reason.Unavailable)
    }

    private suspend fun restoreSession(target: AuthApi): Account? {
        val token = sessions.read() ?: return null
        return try {
            request(AuthFailure.Reason.SessionExpired) { target.me("Bearer $token") }
        } catch (error: AuthFailure) {
            if (error.reason != AuthFailure.Reason.SessionExpired) throw error
            clearSession()
            null
        }
    }

    override suspend fun register(username: String, password: String): Account =
        save(request(AuthFailure.Reason.InvalidCredentials) { api.register(Credentials(username, password)) })
            .also { sessions.rememberLogin(endpointFor(serverIp), it.username, password) }

    override suspend fun login(username: String, password: String): Account =
        save(request(AuthFailure.Reason.InvalidCredentials) { api.login(Credentials(username, password)) })
            .also { sessions.rememberLogin(endpointFor(serverIp), it.username, password) }

    override suspend fun logout() {
        val token = sessions.read()
        if (token != null) {
            try {
                api.logout("Bearer $token")
            } catch (_: IOException) {
                // Removing the local session still lets the user switch accounts offline.
            }
        }
        clearSession()
    }

    private fun clearSession() {
        sessions.clear()
    }

    private fun save(session: AuthSession): Account {
        try {
            sessions.write(session.token)
        } catch (_: GeneralSecurityException) {
            throw AuthFailure(AuthFailure.Reason.Unavailable)
        }
        return session.user
    }

    private suspend fun <T> request(unauthorized: AuthFailure.Reason, call: suspend () -> T): T =
        try {
            call()
        } catch (error: HttpException) {
            throw AuthFailure(when (error.code()) {
                401 -> unauthorized
                409 -> AuthFailure.Reason.UsernameTaken
                422 -> AuthFailure.Reason.InvalidInput
                else -> AuthFailure.Reason.Unavailable
            })
        } catch (_: IOException) {
            throw AuthFailure(AuthFailure.Reason.Unavailable)
        }
}
