package community.goods.features.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import community.goods.core.domain.Account
import community.goods.core.domain.AuthRepository
import community.goods.core.domain.RememberedLogin

@Composable
fun AuthRoute(
    repository: AuthRepository,
    onServerIp: (String) -> Unit = {},
    signedIn: @Composable (Account, () -> Unit, Boolean, () -> Unit) -> Unit,
) {
    val factory = remember(repository) { viewModelFactory { initializer { AuthViewModel(repository) } } }
    val model: AuthViewModel = viewModel(factory = factory)
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.serverIp) { onServerIp(state.serverIp) }
    val account = state.account
    if (account != null) {
        signedIn(account, model::logout, state.busy, model::editServer)
    } else {
        Surface(color = MaterialTheme.colorScheme.background) {
            Box(
                modifier = Modifier.fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets.ime))
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 40.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                val recent = remember(state.serverIp, state.registering) {
                    if (state.registering) null else model.rememberedLogin()
                }
                CredentialsScreen(state, recent, model::changeMode, model::clearError, model::submit, model::editServer)
            }
        }
    }
    if (state.editingServer) {
        ServerIpDialog(state, model::closeServerEditor, model::saveServer)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CredentialsScreen(
    state: AuthState,
    recent: RememberedLogin?,
    changeMode: () -> Unit,
    clearError: () -> Unit,
    submit: (String, String) -> Unit,
    editServer: () -> Unit,
) {
    var username by rememberSaveable(state.serverIp, state.registering) { mutableStateOf(recent?.username.orEmpty()) }
    var password by remember(state.serverIp, state.registering) { mutableStateOf(recent?.password.orEmpty()) }
    var showHistory by remember(state.serverIp, state.registering) { mutableStateOf(false) }
    val history = recent?.usernames.orEmpty()
    val focus = LocalFocusManager.current
    val action = if (state.registering) "注册账号" else "登录"
    val send = {
        val entered = password
        if (!state.busy && username.isNotBlank() && entered.isNotEmpty()) {
            focus.clearFocus()
            submit(username, entered)
        }
    }
    Column(Modifier.widthIn(max = 420.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Text("谷子掌柜", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(20.dp),
        ) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(action, style = MaterialTheme.typography.titleLarge)
                ExposedDropdownMenuBox(
                    expanded = showHistory,
                    onExpandedChange = { showHistory = it && history.isNotEmpty() && !state.busy },
                ) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = {
                            if (it != username && password == recent?.password) password = ""
                            username = it
                            showHistory = false
                            clearError()
                        },
                        label = { Text("用户名") },
                        modifier = Modifier.fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryEditable, enabled = history.isNotEmpty()),
                        trailingIcon = if (history.isEmpty()) null else {
                            { ExposedDropdownMenuDefaults.TrailingIcon(expanded = showHistory) }
                        },
                        singleLine = true,
                        enabled = !state.busy,
                        isError = state.error?.contains("已被使用") == true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    )
                    ExposedDropdownMenu(expanded = showHistory, onDismissRequest = { showHistory = false }) {
                        history.forEach { name ->
                            DropdownMenuItem(
                                text = { Text(name) },
                                onClick = {
                                    username = name
                                    password = recent?.takeIf { it.username == name }?.password.orEmpty()
                                    showHistory = false
                                    clearError()
                                },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; clearError() },
                    label = { Text("密码") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !state.busy,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { send() }),
                )
                state.error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                if (state.connectionFailed) {
                    TextButton(onClick = editServer, enabled = !state.busy) { Text("修改服务器 IP") }
                }
                Button(
                    onClick = send,
                    enabled = !state.busy && username.isNotBlank() && password.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(14.dp),
                ) { Text(if (state.busy) "正在连接…" else action) }
                TextButton(onClick = changeMode, enabled = !state.busy) {
                    Text(if (state.registering) "已有账号，去登录" else "注册账号")
                }
            }
        }
    }
}


@Composable
private fun ServerIpDialog(state: AuthState, dismiss: () -> Unit, save: (String) -> Unit) {
    var ip by rememberSaveable { mutableStateOf(state.serverIp) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("修改服务器 IP") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("输入 Mac 终端启动日志里的 IP 地址。")
                OutlinedTextField(
                    value = ip,
                    onValueChange = { ip = it },
                    label = { Text("IPv4 地址") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !state.busy,
                    isError = state.serverError != null,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = {
                        if (!state.busy && ip.isNotBlank()) save(ip)
                    }),
                )
                state.serverError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { save(ip) }, enabled = !state.busy && ip.isNotBlank()) {
                Text(if (state.busy) "正在连接…" else "保存并重连")
            }
        },
        dismissButton = { TextButton(onClick = dismiss, enabled = !state.busy) { Text("取消") } },
    )
}
