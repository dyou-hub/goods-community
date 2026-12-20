package community.goods.features.community

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.remember
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import community.goods.core.community.Chat
import community.goods.core.community.CommunityRepository
import community.goods.core.domain.Account
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.IOException

@Composable
internal fun ChatScreen(
    repository: CommunityRepository, peer: String, user: String, revision: Int,
    refresh: () -> Unit, inboxChanged: () -> Unit, onHeader: (String, String?) -> Unit,
) {
    val chat by produceState<Remote<Chat>>(Remote.Loading, repository, peer, revision) {
        while (true) {
            try {
                value = Remote.Ready(repository.chat(peer))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                if (value == Remote.Loading) value = Remote.Failed(error is IOException)
            }
            delay(3500)
        }
    }
    var message by rememberSaveable(peer) { mutableStateOf("") }
    val action = actions()
    RemoteContent(chat, refresh) { current ->
        LaunchedEffect(current.username, current.avatarImage) { onHeader(current.username, current.avatarImage) }
        ReadThrough(current.items.lastOrNull { it.senderId == peer }?.id) { through ->
            repository.readThread(peer, through)
            inboxChanged()
        }
        val list = rememberLazyListState()
        LaunchedEffect(current.items.lastOrNull()?.id) {
            if (current.items.isNotEmpty()) list.scrollToItem(current.items.lastIndex)
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            LazyColumn(Modifier.weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(current.items, key = { it.id }) { item ->
                    val mine = item.senderId == user
                    Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
                        Surface(
                            color = if (mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(0.82f),
                        ) {
                            Text(item.body, Modifier.padding(12.dp))
                        }
                    }
                }
            }
            Column(Modifier.padding(vertical = 10.dp)) {
                OutlinedTextField(message, { message = it },
                    Modifier.fillMaxWidth().semantics { contentDescription = "私信内容" }, singleLine = true)
                PrimaryAction("发送", action, message.isNotBlank()) {
                    action.run { repository.send(peer, message.trim()); message = ""; refresh() }
                }
            }
        }
    }
}

@Composable
internal fun AccountCenter(
    account: Account, repository: CommunityRepository, avatar: String?, displayName: String?, open: Open,
) {
    FormColumn {
        Surface(
            modifier = Modifier.fillMaxWidth().clickable { open(Route.AccountSettings) },
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
        ) {
            ListItem(
                leadingContent = { CommunityAvatar(repository, avatar, "我的头像", 60.dp) },
                headlineContent = { Text(displayName ?: account.username, style = MaterialTheme.typography.titleLarge) },
                supportingContent = { Text("账号设置") },
                trailingContent = { Text("›") },
                colors = androidx.compose.material3.ListItemDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
            )
        }
        Surface(shape = RoundedCornerShape(20.dp), tonalElevation = 1.dp) {
            Column {
                listOf(Route.AddGoods, Route.EditCabinet, Route.Publish, Route.Saved, Route.MyListings, Route.Settings)
                    .forEachIndexed { index, item ->
                        if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                        ListItem(
                            headlineContent = { Text(item.title) },
                            trailingContent = { Text("›") },
                            modifier = Modifier.clickable { open(item) },
                        )
                    }
            }
        }
    }
}

@Composable
internal fun AccountSettingsScreen(
    account: Account, repository: CommunityRepository, revision: Int, refresh: () -> Unit,
    updated: (String) -> Unit,
) {
    val result by load(repository, revision) { repository.settings() }
    val profileAction = actions()
    val passwordAction = actions()
    RemoteContent(result, refresh) { settings ->
        var name by rememberSaveable(settings.displayName) {
            mutableStateOf(settings.displayName ?: account.username)
        }
        var school by rememberSaveable(settings.school) { mutableStateOf(settings.school) }
        var current by remember { mutableStateOf("") }
        var replacement by remember { mutableStateOf("") }
        var passwordSaved by remember { mutableStateOf(false) }
        FormColumn {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                CommunityAvatar(repository, settings.avatarImage, "我的头像", 60.dp)
                PhotoPicker(null, !profileAction.busy, "更换头像") { uri ->
                    profileAction.run("头像上传失败，请检查网络或换一张图片。") {
                        updated(repository.uploadAvatar(uri).id)
                    }
                }
            }
            Text("登录账号  ${account.username}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Field("名称", name, { name = it })
            Field("学校（选填）", school, { school = it })
            PrimaryAction("保存资料", profileAction, name.trim().length in 1..40 && school.trim().length <= 100) {
                profileAction.run {
                    if (name.trim() != (settings.displayName ?: account.username)) repository.displayName(name.trim())
                    if (school.trim() != settings.school) repository.school(school.trim())
                    refresh()
                }
            }
            HorizontalDivider()
            Text("修改密码", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(current, { current = it; passwordSaved = false }, Modifier.fillMaxWidth(),
                label = { Text("当前密码") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
            OutlinedTextField(replacement, { replacement = it; passwordSaved = false }, Modifier.fillMaxWidth(),
                label = { Text("新密码") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
            if (passwordSaved) Text("密码已更新", color = MaterialTheme.colorScheme.primary)
            PrimaryAction("修改密码", passwordAction,
                current.length in 1..256 && replacement.length in 1..256 && current != replacement) {
                passwordAction.run("修改失败，请检查当前密码或网络连接。") {
                    repository.changePassword(account.username, current, replacement)
                    current = ""
                    replacement = ""
                    passwordSaved = true
                }
            }
        }
    }
}

@Composable
internal fun SettingsScreen(
    repository: CommunityRepository, revision: Int, refresh: () -> Unit, logout: () -> Unit, authBusy: Boolean,
) {
    val result by load(repository, revision) { repository.settings() }
    val action = actions()
    RemoteContent(result, refresh) { settings ->
        FormColumn {
            Text("已拉黑账号", style = MaterialTheme.typography.titleMedium)
            if (settings.blocked.isEmpty()) Text("暂无拉黑账号")
            settings.blocked.forEach { account ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(account.username)
                    TextButton(onClick = { action.run { repository.block(account.peerId, false); refresh() } },
                        enabled = !action.busy) { Text("解除拉黑") }
                }
            }
            HorizontalDivider()
            TextButton(onClick = logout, enabled = !authBusy) { Text("退出登录 / 切换账号") }
        }
    }
}
