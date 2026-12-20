package community.goods.features.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import community.goods.core.domain.Account
import community.goods.core.domain.AuthFailure
import community.goods.core.domain.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AuthState(
    val account: Account? = null,
    val registering: Boolean = false,
    val busy: Boolean = false,
    val error: String? = null,
    val connectionFailed: Boolean = false,
    val editingServer: Boolean = false,
    val serverIp: String,
    val serverError: String? = null,
)

class AuthViewModel(private val repository: AuthRepository) : ViewModel() {
    private val mutableState = MutableStateFlow(AuthState(serverIp = repository.serverIp))
    val state = mutableState.asStateFlow()

    init {
        runRequest { repository.restore() }
    }

    fun changeMode() {
        if (!state.value.busy) {
            mutableState.update {
                it.copy(registering = !it.registering, error = if (it.connectionFailed) it.error else null)
            }
        }
    }

    fun clearError() {
        mutableState.update { if (it.connectionFailed) it else it.copy(error = null) }
    }

    fun editServer() {
        if (state.value.busy) return
        mutableState.update { it.copy(editingServer = true, serverError = null) }
    }

    fun closeServerEditor() {
        if (state.value.busy) return
        mutableState.update { it.copy(editingServer = false, serverError = null) }
    }

    fun saveServer(ip: String) {
        if (state.value.busy) return
        mutableState.update { it.copy(busy = true, serverError = null) }
        viewModelScope.launch {
            try {
                val account = repository.updateServerIp(ip)
                mutableState.update { it.copy(
                    account = account,
                    serverIp = repository.serverIp,
                    editingServer = false,
                    connectionFailed = false,
                    error = null,
                ) }
            } catch (failure: AuthFailure) {
                val message = if (failure.reason == AuthFailure.Reason.InvalidServerAddress) {
                    "请输入有效的 IPv4 地址，例如 192.168.1.20。"
                } else {
                    "连不上这个地址。请确认手机和 Mac 在同一网络，且 Mac 终端中的服务器正在运行。"
                }
                mutableState.update { it.copy(serverError = message) }
            } finally {
                mutableState.update { it.copy(busy = false) }
            }
        }
    }

    fun submit(username: String, password: String) {
        if (state.value.busy) return
        if (username.isBlank() || password.isEmpty() || username.length > 64 || password.length > 256) {
            mutableState.update { it.copy(error = "请输入有效的用户名和密码。") }
            return
        }
        val registering = state.value.registering
        runRequest {
            if (registering) repository.register(username, password)
            else repository.login(username, password)
        }
    }

    fun rememberedLogin() = repository.rememberedLogin()

    fun logout() {
        runRequest {
            repository.logout()
            null
        }
    }

    private fun runRequest(request: suspend () -> Account?) {
        if (state.value.busy) return
        mutableState.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                val account = request()
                mutableState.update { it.copy(account = account, registering = false, connectionFailed = false) }
            } catch (failure: AuthFailure) {
                val message = when (failure.reason) {
                    AuthFailure.Reason.UsernameTaken -> "这个用户名已被使用，请换一个名字。"
                    AuthFailure.Reason.InvalidCredentials -> "用户名或密码不正确。"
                    AuthFailure.Reason.InvalidInput -> "请检查用户名和密码。"
                    AuthFailure.Reason.SessionExpired -> "登录已过期，请重新登录。"
                    AuthFailure.Reason.InvalidServerAddress -> "服务器 IP 格式错误。"
                    AuthFailure.Reason.Unavailable -> "无法连接服务器。请检查网络，或修改服务器 IP。"
                }
                mutableState.update { it.copy(
                    error = message,
                    connectionFailed = failure.reason == AuthFailure.Reason.Unavailable,
                ) }
            } finally {
                mutableState.update { it.copy(busy = false) }
            }
        }
    }
}
