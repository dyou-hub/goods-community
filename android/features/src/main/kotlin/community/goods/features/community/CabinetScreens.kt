package community.goods.features.community

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.FloatingActionButton
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import community.goods.core.community.Cabinet
import community.goods.core.community.CabinetEdit
import community.goods.core.community.CommunityRepository
import community.goods.core.community.Goods
import community.goods.core.community.HomeFeed
import community.goods.core.community.GoodsInput

@Composable
internal fun HomeScreen(
    repository: CommunityRepository, feed: Remote<HomeFeed>, retry: () -> Unit,
    query: String, search: (String) -> Unit, tag: String, select: (String) -> Unit,
    sort: String, selectSort: (String) -> Unit, open: Open,
) {
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    fun chooseSort(value: String) {
        gridState.requestScrollToItem(0)
        selectSort(value)
    }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Field("搜索谷子或标签", query, search)
            val content = (feed as? Remote.Ready)?.value
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = tag.isEmpty(), onClick = { select("") }, label = { Text("全部") })
                val tags = if (query.isBlank()) content?.tags else content?.matchingTags
                tags.orEmpty().forEach { item ->
                    FilterChip(selected = item.name == tag, onClick = { select(item.name); search("") },
                        label = { Text(item.name) })
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text("谷子动态", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(sort == "latest", { chooseSort("latest") }, { Text("最新动态") })
                    FilterChip(sort == "popular", { chooseSort("popular") }, { Text("热度最高") })
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            RemoteContent(feed, retry) { content ->
                val posts = remember(content, sort) {
                    if (sort == "popular" && content.sort != sort) content.goods.sortedByDescending { it.likeCount }
                    else content.goods
                }
                if (posts.isEmpty()) {
                    EmptyState(if (query.isBlank() && tag.isBlank()) "还没有公开的谷子" else "还没有匹配的谷子")
                } else LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 80.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(posts, key = { it.id }) { item ->
                        Card(
                            onClick = { open(Route.Goods(item.id)) },
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                        ) {
                            CommunityPhoto(repository, item.imageId, item.title.ifBlank { "谷子图片" }, ratio = 1.05f)
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                if (item.title.isNotBlank()) Text(item.title,
                                    style = MaterialTheme.typography.titleSmall, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis)
                                Text(item.note, style = MaterialTheme.typography.bodySmall, maxLines = 2,
                                    overflow = TextOverflow.Ellipsis)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    ProfileAvatar(repository, item.ownerId, item.avatarImage, item.username, 24.dp)
                                    Text(item.username, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("♡ ${item.likeCount}", color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }
            if (feed is Remote.Ready &&
                (gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0)
            ) {
                FloatingActionButton(
                    onClick = { scope.launch { gridState.animateScrollToItem(0) } },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
                        .semantics { contentDescription = "回到顶部" },
                ) { Text("↑", style = MaterialTheme.typography.titleLarge) }
            }
        }
    }
}

@Composable
internal fun CabinetScreen(
    repository: CommunityRepository, owner: String, currentUser: String,
    revision: Int, refresh: () -> Unit, open: Open,
) {
    val result by load(repository, owner, revision) { repository.cabinet(owner) }
    val coverAction = actions()
    val friendAction = actions()
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && owner == currentUser) {
            coverAction.run("封面上传失败，请检查网络或换一张照片。") {
                if (repository.cabinetCover(uri)) refresh()
                else coverAction.error("暂时无法上传封面，请稍后再试。")
            }
        }
    }
    RemoteContent(result, refresh) { cabinet ->
        val pinned = cabinet.items.firstOrNull { it.id == cabinet.pinnedId }
        val themeColor = if (cabinet.theme == "purple") androidx.compose.ui.graphics.Color(0xFF53428F)
            else MaterialTheme.colorScheme.primary
        LazyVerticalGrid(
            columns = GridCells.Fixed(2), contentPadding = PaddingValues(20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (owner == currentUser) {
                        Box(Modifier.fillMaxWidth().clickable(enabled = !coverAction.busy,
                            onClickLabel = "更换封面", role = Role.Button) {
                            coverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }) {
                            if (cabinet.coverImage != null) {
                                CommunityPhoto(repository, cabinet.coverImage, cabinet.name, 1.78f)
                            } else {
                                Box(Modifier.fillMaxWidth().aspectRatio(1.78f)
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center) { Text("上传封面") }
                            }
                        }
                        ActionError(coverAction)
                    } else if (cabinet.coverImage != null) {
                        CommunityPhoto(repository, cabinet.coverImage, cabinet.name, 1.78f)
                    }
                    if (cabinet.caption.isNotBlank()) Text(cabinet.caption)
                    if (cabinet.tags.isNotEmpty()) Text(cabinet.tags.joinToString(" · "), color = themeColor)
                    if (owner != currentUser) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Button(
                                onClick = { open(Route.Chat(owner)) },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                shape = RoundedCornerShape(16.dp),
                            ) { Text("发消息") }
                            FriendRequestButton(repository, owner, cabinet.friendship, friendAction, refresh, open,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp))
                        }
                        ActionError(friendAction)
                    }
                }
            }
            if (pinned != null) item(span = { GridItemSpan(maxLineSpan) }) {
                Card(onClick = { open(Route.Goods(pinned.id)) }) {
                    CommunityPhoto(repository, pinned.imageId, pinned.title, 1.65f)
                    Text(pinned.title.ifBlank { pinned.note }, Modifier.padding(12.dp), maxLines = 2,
                        overflow = TextOverflow.Ellipsis)
                }
            }
            items(cabinet.items.filter { it.id != pinned?.id }, key = { it.id }) { goods ->
                Card(onClick = { open(Route.Goods(goods.id)) }) {
                    CommunityPhoto(repository, goods.imageId, goods.title)
                    Text(goods.title.ifBlank { goods.note }, Modifier.padding(10.dp), maxLines = 2,
                        overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
internal fun AddGoods(repository: CommunityRepository, open: (String) -> Unit) {
    GoodsForm(repository, null, open)
}

@Composable
internal fun EditGoods(repository: CommunityRepository, id: String, revision: Int, refresh: () -> Unit, saved: () -> Unit) {
    val result by load(repository, id, revision) { repository.goods(id) }
    RemoteContent(result, refresh) { GoodsForm(repository, it) { saved() } }
}

private fun labels(text: String) =
    text.split(',', '，').map(String::trim).filter(String::isNotBlank).distinctBy { it.lowercase() }

@Composable
private fun GoodsForm(repository: CommunityRepository, existing: Goods?, complete: (String) -> Unit) {
    var images by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var title by rememberSaveable { mutableStateOf(existing?.title.orEmpty()) }
    var note by rememberSaveable { mutableStateOf(existing?.note.orEmpty()) }
    var work by rememberSaveable { mutableStateOf(existing?.work.orEmpty()) }
    var character by rememberSaveable { mutableStateOf(existing?.character.orEmpty()) }
    var category by rememberSaveable { mutableStateOf(existing?.category.orEmpty()) }
    var tags by rememberSaveable { mutableStateOf(existing?.tags.orEmpty().joinToString("，")) }
    val action = actions()
    FormColumn {
        if (existing != null && images.isEmpty()) {
            CommunityPhotoGallery(repository, existing.imageIds.orEmpty().ifEmpty { listOf(existing.imageId) },
                existing.title.ifBlank { "藏品图片" })
        }
        CommunityPhotoPicker(repository, if (existing == null) "藏品图片" else "替换藏品图片",
            images.map(Uri::parse), !action.busy) { selected ->
            images = ArrayList(selected.map(Uri::toString))
        }
        if (existing != null && images.isNotEmpty()) Text("保存后将替换原有图片。")
        Field("评语", note, { note = it }, multi = true)
        Field("名称（选填）", title, { title = it })
        Field("作品（选填）", work, { work = it })
        Field("角色（选填）", character, { character = it })
        Field("品类（选填）", category, { category = it })
        Field("标签（选填，用逗号分开）", tags, { tags = it })
        if (existing == null) Text("发布后，这件谷子会出现在首页和你的收藏主页。")
        val label = if (existing == null) "发布谷子" else "保存修改"
        PrimaryAction(label, action, (images.isNotEmpty() || existing != null) && note.isNotBlank()) {
            val selected = images.map(Uri::parse)
            val chosen = labels(tags)
            if (chosen.size > 5 || chosen.any { it.length > 40 }) {
                action.error("最多 5 个标签，每个标签最多 40 字。")
            } else action.run("保存失败。请检查网络、图片和填写内容。") {
                val photos = selected.takeIf { it.isNotEmpty() }?.map { repository.photo(it) }
                val input = GoodsInput(photos, note.trim(), title.trim(),
                    work.trim(), character.trim(), category.trim(), chosen)
                if (existing == null) complete(repository.addGoods(input).id)
                else {
                    repository.editGoods(existing.id, input)
                    complete(existing.id)
                }
            }
        }
    }
}

@Composable
internal fun GoodsScreen(
    repository: CommunityRepository, id: String, viewer: String, revision: Int, refresh: () -> Unit, open: Open,
    deleted: () -> Unit, inboxChanged: () -> Unit, onTitle: (String) -> Unit,
) {
    val result by load(repository, id, revision) { repository.goods(id) }
    var message by rememberSaveable(id) { mutableStateOf("") }
    var confirmDelete by remember(id) { mutableStateOf(false) }
    val deleteAction = actions()
    val likeAction = actions()
    val action = actions()
    RemoteContent(result, refresh) { item ->
        LaunchedEffect(item.title) { onTitle(item.title) }
        if (item.ownerId == viewer) {
            ReadThrough(item.comments.orEmpty().lastOrNull { it.authorId != viewer }?.id) { through ->
                repository.readGoodsComments(id, through)
                inboxChanged()
            }
        }
        FormColumn {
            CommunityPhotoGallery(repository, item.imageIds.orEmpty().ifEmpty { listOf(item.imageId) },
                item.title.ifBlank { "藏品图片" }, openFullScreen = true)
            if (item.ownerId != viewer) {
                val author by load(repository, item.ownerId, revision) { repository.cabinet(item.ownerId) }
                val profile = (author as? Remote.Ready)?.value
                val username = profile?.username ?: item.username ?: "发布者"
                Surface(
                    onClick = { open(Route.PublicCabinet(item.ownerId)) },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Row(Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        CommunityAvatar(repository, profile?.avatarImage, username + "的头像", 36.dp)
                        Text(username, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (item.title.isNotBlank()) Text(item.title, style = MaterialTheme.typography.headlineSmall)
            Text(item.note)
            val meta = listOf(item.work, item.character, item.category).filter { it.isNotBlank() }
            if (meta.isNotEmpty()) Text(meta.joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant)
            val tags = item.tags.orEmpty()
            if (tags.isNotEmpty()) Text(tags.joinToString(" · "))
            FilledTonalButton(
                onClick = { likeAction.run { repository.likeGoods(id, item.liked == 0); refresh() } },
                enabled = !likeAction.busy,
            ) {
                Text(if (item.liked != 0) "♥  已点赞 · ${item.likeCount}" else "♡  点赞 · ${item.likeCount}")
            }
            ActionError(likeAction)
            if (item.ownerId == viewer) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { open(Route.EditGoods(id)) }) { Text("编辑谷子") }
                TextButton(onClick = { confirmDelete = true }) {
                    Text("删除谷子", color = MaterialTheme.colorScheme.error)
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            val comments = item.comments.orEmpty()
            Text("评论 · ${comments.size}", style = MaterialTheme.typography.titleLarge)
            if (comments.isEmpty()) {
                Text("还没有评论", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            comments.forEach { comment ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            ProfileAvatar(repository, comment.authorId, comment.avatarImage, comment.username, 28.dp)
                            Text(comment.username, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            if (comment.authorId != viewer) ReportEntry(repository, "comment", comment.id.toString())
                        }
                        Text(comment.body, Modifier.padding(start = 36.dp, bottom = 6.dp),
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Field("写评论", message, { message = it }, multi = true)
            ActionError(action)
            Button(
                modifier = Modifier.align(Alignment.End),
                enabled = message.isNotBlank() && !action.busy,
                onClick = { action.run { repository.comment(id, message.trim()); message = ""; refresh() } },
            ) { Text(if (action.busy) "正在发送…" else "发表评论") }

        }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { if (!deleteAction.busy) confirmDelete = false },
        title = { Text("删除这件谷子？") },
        text = {
            Column {
                Text("这条发布及其图片和评论将从首页和收藏主页移除，删除后无法恢复。")
                ActionError(deleteAction)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !deleteAction.busy,
                onClick = { deleteAction.run("删除失败，请重试。") { repository.deleteGoods(id); deleted() } },
            ) { Text("删除", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = {
            TextButton(enabled = !deleteAction.busy, onClick = { confirmDelete = false }) { Text("取消") }
        },
    )
}

@Composable
internal fun EditCabinet(repository: CommunityRepository, owner: String, revision: Int, refresh: () -> Unit, saved: () -> Unit) {
    val state by load(repository, owner, revision) { repository.cabinet(owner) }
    RemoteContent(state, refresh) { EditCabinetForm(it, repository, saved) }
}

@Composable
private fun EditCabinetForm(cabinet: Cabinet, repository: CommunityRepository, saved: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(cabinet.name) }
    var caption by rememberSaveable { mutableStateOf(cabinet.caption) }
    var tags by rememberSaveable { mutableStateOf(cabinet.tags.joinToString("，")) }
    var theme by rememberSaveable { mutableStateOf(cabinet.theme) }
    var pinned by rememberSaveable { mutableStateOf(cabinet.pinnedId) }
    var cover by rememberSaveable {
        mutableStateOf(cabinet.items.firstOrNull { it.imageId == cabinet.coverImage }?.id)
    }
    var ordered by remember { mutableStateOf(cabinet.items) }
    val action = actions()
    FormColumn {
        Field("主页名称", name, { name = it })
        Field("简介（选填）", caption, { caption = it }, multi = true)
        Field("标签（用逗号分开，最多 5 个）", tags, { tags = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = theme == "blue", onClick = { theme = "blue" }, label = { Text("钴蓝") })
            FilterChip(selected = theme == "purple", onClick = { theme = "purple" }, label = { Text("雾紫") })
        }
        ordered.forEachIndexed { index, item ->
            Text(item.title.ifBlank { item.note }, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                TextButton(onClick = { cover = item.id }) { Text(if (cover == item.id) "当前封面" else "设封面") }
                TextButton(onClick = { pinned = if (pinned == item.id) null else item.id }) {
                    Text(if (pinned == item.id) "取消置顶" else "置顶")
                }
                TextButton(onClick = { ordered = ordered.toMutableList().apply { add(index - 1, removeAt(index)) } },
                    enabled = index > 0) { Text("上移") }
                TextButton(onClick = { ordered = ordered.toMutableList().apply { add(index + 1, removeAt(index)) } },
                    enabled = index < ordered.lastIndex) { Text("下移") }
            }
        }
        PrimaryAction("保存主页", action, name.isNotBlank()) {
            val labels = labels(tags)
            if (labels.size > 5) {
                action.error("最多可添加 5 个标签。")
            } else action.run {
                repository.editCabinet(CabinetEdit(name.trim(), caption.trim(), theme, labels, cover, pinned,
                    ordered.map { it.id }))
                saved()
            }
        }
    }
}
