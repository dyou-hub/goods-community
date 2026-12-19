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
import androidx.compose.material3.Button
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
import androidx.compose.ui.unit.dp
import community.goods.core.community.Chat
import community.goods.core.community.CommunityRepository
import community.goods.core.domain.Account
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.IOException

@Composable
internal fun ThreadsScreen(repository: CommunityRepository, revision: Int, refresh: () -> Unit, open: Open) {
    val result by load(repository, revision) { repository.threads() }
    RemoteContent(result, refresh) { threads ->
        if (threads.isEmpty()) {
            EmptyState("还没有私聊。可以在交易详情联系卖家。")
        } else LazyColumn {
            items(threads, key = { it.peerId }) { thread ->
                ListItem(
                    modifier = Modifier.clickable { open(Route.Chat(thread.peerId)) },
                    headlineContent = { Text(thread.username) },
                    leadingContent = { CommunityAvatar(repository, thread.avatarImage, thread.username + "的头像") },
                    supportingContent = { Text(thread.body, maxLines = 1) },
                    trailingContent = { Text(timeLabel(thread.createdAt), style = MaterialTheme.typography.labelSmall) },
                )
                HorizontalDivider()
            }
        }
    }
}

@Composable
internal fun ChatScreen(repository: CommunityRepository, peer: String, user: String, revision: Int, refresh: () -> Unit) {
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
        val list = rememberLazyListState()
        LaunchedEffect(current.items.lastOrNull()?.id) {
            if (current.items.isNotEmpty()) list.scrollToItem(current.items.lastIndex)
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                CommunityAvatar(repository, current.avatarImage, current.username + "的头像")
                Text(current.username, style = MaterialTheme.typography.titleLarge)
            }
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
                Field("输入私聊消息", message, { message = it })
                PrimaryAction("发送", action, message.isNotBlank()) {
                    action.run { repository.send(peer, message.trim()); message = ""; refresh() }
                }
            }
        }
    }
}

@Composable
internal fun AccountCenter(
    account: Account, repository: CommunityRepository, avatar: String?, open: Open, updated: (String) -> Unit,
) {
    val action = actions()
    FormColumn {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            CommunityAvatar(repository, avatar, "我的头像", 60.dp)
            Text(account.username, style = MaterialTheme.typography.headlineSmall)
        }
        PhotoPicker(
            selected = null, enabled = !action.busy,
            label = when {
                action.busy -> "正在上传…"
                avatar == null -> "上传头像"
                else -> "更换头像"
            },
        ) { uri ->
            action.run("头像上传失败，请检查网络或换一张图片。") {
                updated(repository.uploadAvatar(uri).id)
            }
        }
        ActionError(action)
        Button(onClick = { open(Route.AddGoods) }) { Text("发布谷子") }
        Button(onClick = { open(Route.Publish) }) { Text("发布出售") }
        HorizontalDivider()
        listOf(Route.Saved, Route.MyListings, Route.Settings).forEach { item ->
            ListItem(
                headlineContent = { Text(item.title) },
                trailingContent = { Text("›") },
                modifier = Modifier.clickable { open(item) },
            )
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
        var school by rememberSaveable { mutableStateOf(settings.school) }
        FormColumn {
            Field("学校（选填）", school, { school = it })
            PrimaryAction("保存学校", action) {
                action.run { repository.school(school.trim()); refresh() }
            }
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
