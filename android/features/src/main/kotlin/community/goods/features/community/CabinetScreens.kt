package community.goods.features.community

import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import community.goods.core.community.GoodsInput
import kotlinx.coroutines.delay

@Composable
internal fun HomeScreen(
    repository: CommunityRepository, revision: Int, refresh: () -> Unit,
    query: String, search: (String) -> Unit, tag: String, select: (String) -> Unit, open: Open,
) {
    val feed by load(repository, revision, query, tag) {
        if (query.isNotBlank()) delay(250)
        repository.home(query, tag, revision)
    }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Field("搜索掌柜或标签", query, search)
            val content = (feed as? Remote.Ready)?.value
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = tag.isEmpty(), onClick = { select("") }, label = { Text("全部") })
                val tags = if (query.isBlank()) content?.tags else content?.matchingTags
                tags.orEmpty().forEach { item ->
                    FilterChip(selected = item.name == tag, onClick = { select(item.name); search("") },
                        label = { Text(item.name) })
                }
            }
            TextButton(onClick = refresh) { Text("刷新") }
        }
        RemoteContent(feed, refresh) { content ->
            if (content.cabinets.isEmpty()) {
                EmptyState(if (query.isBlank() && tag.isBlank()) "还没有公开的掌柜" else "还没有匹配的掌柜")
            } else LazyVerticalGrid(
                columns = GridCells.Fixed(2), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(content.cabinets, key = { it.ownerId }) { cabinet ->
                    Card(onClick = { open(Route.PublicCabinet(cabinet.ownerId)) }) {
                        CommunityPhoto(repository, cabinet.coverImage, cabinet.name)
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                                    androidx.compose.foundation.layout.Box(Modifier.size(24.dp),
                                        contentAlignment = Alignment.Center) {
                                        Text(cabinet.username.take(1), style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                Text(cabinet.name, style = MaterialTheme.typography.titleSmall, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis)
                            }
                            if (cabinet.caption.isNotBlank()) Text(cabinet.caption,
                                style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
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
    val action = actions()
    var confirmBlock by remember(owner) { mutableStateOf(false) }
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
                    if (cabinet.coverImage != null) CommunityPhoto(repository, cabinet.coverImage, cabinet.name, 1.78f)
                    Text(cabinet.name, style = MaterialTheme.typography.headlineSmall, color = themeColor)
                    if (cabinet.caption.isNotBlank()) Text(cabinet.caption)
                    if (cabinet.tags.isNotEmpty()) Text(cabinet.tags.joinToString(" · "), color = themeColor)
                    if (owner == currentUser) {
                        Row {
                            TextButton(onClick = { open(Route.EditCabinet) }) { Text("编辑掌柜") }
                            if (cabinet.items.isEmpty()) TextButton(onClick = { open(Route.AddGoods) }) { Text("添加第一件 Goods") }
                        }
                    } else {
                        Row {
                            ReportEntry(repository, "cabinet", owner)
                            TextButton(onClick = { confirmBlock = true }) { Text("拉黑") }
                        }
                        ActionError(action)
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
    if (confirmBlock) AlertDialog(
        onDismissRequest = { confirmBlock = false }, title = { Text("拉黑此账号？") },
        text = { Text("对方的公开内容会隐藏，双方不能继续发送私信。") },
        confirmButton = {
            TextButton(onClick = {
                confirmBlock = false
                action.run { repository.block(owner, true); refresh() }
            }) { Text("拉黑") }
        },
        dismissButton = { TextButton(onClick = { confirmBlock = false }) { Text("取消") } },
    )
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
    var image by rememberSaveable { mutableStateOf<Uri?>(null) }
    var title by rememberSaveable { mutableStateOf(existing?.title.orEmpty()) }
    var note by rememberSaveable { mutableStateOf(existing?.note.orEmpty()) }
    var work by rememberSaveable { mutableStateOf(existing?.work.orEmpty()) }
    var character by rememberSaveable { mutableStateOf(existing?.character.orEmpty()) }
    var category by rememberSaveable { mutableStateOf(existing?.category.orEmpty()) }
    var tags by rememberSaveable { mutableStateOf(existing?.tags.orEmpty().joinToString("，")) }
    val action = actions()
    FormColumn {
        if (existing != null && image == null) CommunityPhoto(repository, existing.imageId, existing.title)
        PhotoPicker(image, !action.busy) { image = it }
        Field("评语", note, { note = it }, multi = true)
        Field("名称（选填）", title, { title = it })
        Field("作品（选填）", work, { work = it })
        Field("角色（选填）", character, { character = it })
        Field("品类（选填）", category, { category = it })
        Field("标签（选填，用逗号分开）", tags, { tags = it })
        if (existing == null) Text("添加后，访客可以在掌柜里看到这件 Goods。")
        val label = if (existing == null) "添加并公开" else "保存修改"
        PrimaryAction(label, action, (image != null || existing != null) && note.isNotBlank()) {
            val selected = image
            val chosen = labels(tags)
            if (chosen.size > 5 || chosen.any { it.length > 40 }) {
                action.error("最多 5 个标签，每个标签最多 40 字。")
            } else action.run("保存失败。请检查网络、图片和填写内容。") {
                val input = GoodsInput(selected?.let { repository.photo(it) }, note.trim(), title.trim(),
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
) {
    val result by load(repository, id, revision) { repository.goods(id) }
    var message by rememberSaveable(id) { mutableStateOf("") }
    val action = actions()
    RemoteContent(result, refresh) { item ->
        FormColumn {
            CommunityPhoto(repository, item.imageId, item.title)
            if (item.title.isNotBlank()) Text(item.title, style = MaterialTheme.typography.headlineSmall)
            Text(item.note)
            val meta = listOf(item.work, item.character, item.category).filter { it.isNotBlank() }
            if (meta.isNotEmpty()) Text(meta.joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant)
            val tags = item.tags.orEmpty()
            if (tags.isNotEmpty()) Text(tags.joinToString(" · "))
            if (item.ownerId == viewer) TextButton(onClick = { open(Route.EditGoods(id)) }) { Text("编辑收藏") }
            else ReportEntry(repository, "goods", item.id)
            Text("说说", style = MaterialTheme.typography.titleLarge)
            item.comments.orEmpty().forEach { comment ->
                Column {
                    Text(comment.username, style = MaterialTheme.typography.titleSmall)
                    Text(comment.body)
                    ReportEntry(repository, "comment", comment.id.toString())
                }
            }
            Field("发表公开说说", message, { message = it })
            PrimaryAction("发表", action, message.isNotBlank()) {
                action.run { repository.comment(id, message.trim()); message = ""; refresh() }
            }
        }
    }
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
        Field("掌柜名称", name, { name = it })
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
        PrimaryAction("保存掌柜", action, name.isNotBlank()) {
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
