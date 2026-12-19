package community.goods.features.update

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import community.goods.core.update.AndroidRelease
import community.goods.core.update.UpdateRepository
import java.io.File
import kotlinx.coroutines.CancellationException

private sealed interface UpdateState {
    data object Idle : UpdateState
    data class Downloading(val release: AndroidRelease) : UpdateState
    data class Ready(val release: AndroidRelease, val apk: File) : UpdateState
    data class Failed(val release: AndroidRelease) : UpdateState
}

@Composable
fun AppUpdates(repository: UpdateRepository, serverIp: String) {
    val context = LocalContext.current
    var status by remember(serverIp) { mutableStateOf<UpdateState>(UpdateState.Idle) }
    var retry by remember(serverIp) { mutableIntStateOf(0) }
    var postponed by remember(serverIp) { mutableStateOf(false) }
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    var launchError by remember(serverIp) { mutableStateOf(false) }
    var installationAllowed by remember {
        mutableStateOf(context.packageManager.canRequestPackageInstalls())
    }

    fun install(update: UpdateState.Ready) {
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", update.apk)
            context.startActivity(Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            launchError = false
        } catch (_: RuntimeException) {
            launchError = true
        }
    }

    var installerOpened by remember(status) { mutableStateOf(false) }
    val requestPermission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        installationAllowed = context.packageManager.canRequestPackageInstalls()
        val ready = status as? UpdateState.Ready
        if (installationAllowed && ready != null && !installerOpened) {
            installerOpened = true
            install(ready)
        }
    }

    LaunchedEffect(repository, serverIp, retry, postponed) {
        if (postponed) return@LaunchedEffect
        val release = try {
            repository.latest(serverIp)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            null
        }
        if (release == null) {
            status = UpdateState.Idle
            return@LaunchedEffect
        }
        status = UpdateState.Downloading(release)
        status = try {
            UpdateState.Ready(release, repository.download(serverIp, release))
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            UpdateState.Failed(release)
        }
    }

    val current = status
    LaunchedEffect(current, lifecycleState) {
        if (current is UpdateState.Ready && !installerOpened &&
            lifecycleState.isAtLeast(Lifecycle.State.RESUMED) &&
            context.packageManager.canRequestPackageInstalls()
        ) {
            installerOpened = true
            install(current)
        }
    }

    when (current) {
        UpdateState.Idle -> Unit
        is UpdateState.Downloading -> AlertDialog(
            onDismissRequest = { postponed = true; status = UpdateState.Idle },
            title = { Text("正在下载 ${current.release.name}") },
            text = { Text("下载完成后将校验安装包。") },
            confirmButton = {
                TextButton(onClick = { postponed = true; status = UpdateState.Idle }) { Text("稍后") }
            },
        )
        is UpdateState.Ready -> AlertDialog(
            onDismissRequest = { status = UpdateState.Idle },
            title = { Text("${current.release.name} 已下载") },
            text = {
                Text(when {
                    launchError -> "无法打开系统安装界面，请稍后重试。"
                    installationAllowed -> "请在系统安装界面确认更新。"
                    else -> "首次更新时，请允许谷子掌柜安装应用，然后在系统安装界面确认。"
                })
            },
            confirmButton = {
                TextButton(onClick = {
                    installationAllowed = context.packageManager.canRequestPackageInstalls()
                    if (installationAllowed) {
                        installerOpened = true
                        install(current)
                    } else {
                        try {
                            requestPermission.launch(Intent(
                                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:${context.packageName}"),
                            ))
                        } catch (_: RuntimeException) {
                            launchError = true
                        }
                    }
                }) { Text(if (installationAllowed) "安装更新" else "允许安装更新") }
            },
            dismissButton = { TextButton(onClick = { status = UpdateState.Idle }) { Text("稍后") } },
        )
        is UpdateState.Failed -> AlertDialog(
            onDismissRequest = { status = UpdateState.Idle },
            title = { Text("更新未完成") },
            text = { Text("下载或校验未完成，请重试。") },
            confirmButton = { TextButton(onClick = { retry++ }) { Text("重试") } },
            dismissButton = { TextButton(onClick = { status = UpdateState.Idle }) { Text("稍后") } },
        )
    }
}
