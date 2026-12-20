package community.goods.features.community

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Badge
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import community.goods.core.community.CommunityRepository
import community.goods.core.community.Inbox
import community.goods.core.community.Contact

@Composable
internal fun ReadThrough(through: Long?, mark: suspend (Long) -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latestMark by rememberUpdatedState(mark)
    LaunchedEffect(through, lifecycle) {
        if (through == null) return@LaunchedEffect
        var marked = false
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (!marked) {
                try {
                    latestMark(through)
                    marked = true
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    // Retry when the screen returns to the foreground.
                }
            }
        }
    }
}

@Composable
internal fun UnreadBadge(count: Int) {
    if (count > 0) Badge(containerColor = MaterialTheme.colorScheme.error) { Text(if (count > 99) "99+" else count.toString()) }
}

@Composable
internal fun InboxScreen(
    repository: CommunityRepository, state: Remote<Inbox>, refresh: () -> Unit, open: Open, requestsOnly: Boolean = false,
) {
    val action = actions()
    RemoteContent(state, refresh) { inbox ->
        if (inbox.requests.isEmpty() && (requestsOnly || (inbox.goods.isEmpty() && inbox.threads.isEmpty()))) {
            EmptyState("无消息")
        } else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
            if (inbox.requests.isNotEmpty()) {
                item { InboxHeading("好友申请") }
                items(inbox.requests, key = { "request-${it.peerId}" }) { contact ->
                    Column {
                        ListItem(
                            headlineContent = { Text(contact.username) },
                            supportingContent = { Text("申请加你为好友") },
                            trailingContent = { UnreadBadge(1) },
                            leadingContent = {
                                ProfileAvatar(repository, contact.peerId, contact.avatarImage, contact.username)
                            },
                            modifier = Modifier.clickable { open(Route.PublicCabinet(contact.peerId)) },
                        )
                        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(enabled = !action.busy, onClick = {
                                action.run { repository.respondToFriend(contact.peerId, true); refresh() }
                            }) { Text("同意") }
                            TextButton(enabled = !action.busy, onClick = {
                                action.run { repository.respondToFriend(contact.peerId, false); refresh() }
                            }) { Text("拒绝") }
                        }
                        HorizontalDivider()
                    }
                }
                item { ActionError(action) }
            }
            if (!requestsOnly && inbox.goods.isNotEmpty()) {
                item { InboxHeading("谷子评论") }
                items(inbox.goods, key = { "goods-${it.goodsId}" }) { activity ->
                    ListItem(
                        headlineContent = {
                            Text(activity.title.ifBlank { activity.note }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        supportingContent = {
                            Text("${activity.username}：${activity.body}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        trailingContent = { UnreadBadge(activity.unread) },
                        modifier = Modifier.clickable { open(Route.Goods(activity.goodsId)) },
                    )
                    HorizontalDivider()
                }
            }
            if (!requestsOnly && inbox.threads.isNotEmpty()) {
                item { InboxHeading("私聊") }
                items(inbox.threads, key = { "thread-${it.peerId}" }) { thread ->
                    ListItem(
                        modifier = Modifier.clickable { open(Route.Chat(thread.peerId)) },
                        leadingContent = { ProfileAvatar(repository, thread.peerId, thread.avatarImage, thread.username) },
                        headlineContent = { Text(thread.username) },
                        supportingContent = { Text(thread.body, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingContent = { UnreadBadge(thread.unread) },
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun InboxHeading(title: String) {
    Text(title, Modifier.padding(start = 20.dp, top = 16.dp, bottom = 4.dp),
        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
internal fun FriendStrip(repository: CommunityRepository, friends: List<Contact>, open: Open) {
    Surface(tonalElevation = 1.dp) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LazyRow(
                Modifier.weight(1f),
                contentPadding = PaddingValues(start = 6.dp, top = 6.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(friends, key = { it.peerId }) { friend ->
                    Column(
                        Modifier.width(62.dp).clickable { open(Route.PublicCabinet(friend.peerId)) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        CommunityAvatar(repository, friend.avatarImage, friend.name + "的头像", 36.dp)
                        Text(friend.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            IconButton(
                onClick = { open(Route.Friends) },
                modifier = Modifier.semantics { contentDescription = "搜索用户" },
            ) {
                val color = MaterialTheme.colorScheme.onSurfaceVariant
                Canvas(Modifier.size(24.dp)) {
                    val center = Offset(size.width * .43f, size.height * .43f)
                    drawCircle(color, size.width * .25f, center, style = Stroke(2.dp.toPx()))
                    drawLine(color, Offset(size.width * .61f, size.height * .61f),
                        Offset(size.width * .83f, size.height * .83f), 2.dp.toPx(), StrokeCap.Round)
                }
            }
        }
    }
}

@Composable
internal fun FriendRequestButton(
    repository: CommunityRepository, peer: String, friendship: String?, action: Actions,
    changed: () -> Unit, open: Open, modifier: Modifier = Modifier,
) {
    val label = when (friendship) {
        "accepted" -> "已是好友"
        "outgoing" -> "已发送申请"
        "incoming" -> "查看申请"
        else -> "添加好友"
    }
    OutlinedButton(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        enabled = !action.busy && friendship != "accepted" && friendship != "outgoing",
        onClick = {
            if (friendship == "incoming") open(Route.IncomingRequests)
            else action.run("好友申请发送失败，请稍后再试。") {
                if (repository.requestFriend(peer)) changed()
                else action.error("暂时无法向该用户发送好友申请。")
            }
        },
    ) { Text(label) }
}

@Composable
internal fun PeopleSearchScreen(repository: CommunityRepository, open: Open) {
    var query by rememberSaveable { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    val refresh = { revision++; Unit }
    val action = actions()
    val result by load(repository, query, revision) {
        if (query.isNotBlank()) delay(250)
        repository.people(query.trim())
    }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            Field("搜索名称或用户名", query, { if (it.length <= 100) query = it })
            ActionError(action)
        }
        RemoteContent(result, refresh) { people ->
            if (people.isEmpty()) {
                EmptyState(if (query.isBlank()) "暂时没有可显示的用户" else "没有匹配的用户")
            } else LazyColumn(Modifier.fillMaxSize()) {
                items(people, key = { it.peerId }) { person ->
                    ListItem(
                        leadingContent = { ProfileAvatar(repository, person.peerId, person.avatarImage, person.name) },
                        headlineContent = { Text(person.name) },
                        supportingContent = if (person.name == person.username) null else { { Text(person.username) } },
                        trailingContent = {
                            FriendRequestButton(repository, person.peerId, person.friendship, action, refresh, open)
                        },
                        modifier = Modifier.clickable { open(Route.PublicCabinet(person.peerId)) },
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}
