package community.goods.features.community

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import community.goods.core.community.CommunityRepository
import community.goods.core.community.ListingInput
import java.math.BigDecimal
import kotlinx.coroutines.delay

private fun priceLabel(cents: Long?) = cents?.let { "¥" + BigDecimal.valueOf(it, 2).toPlainString() } ?: "私聊议价"

@Composable
internal fun ListingGrid(
    repository: CommunityRepository, scope: String, revision: Int, refresh: () -> Unit,
    query: String, search: (String) -> Unit, campus: Boolean, selectCampus: (Boolean) -> Unit, open: Open,
) {
    var archived by rememberSaveable { mutableStateOf(false) }
    val result by load(repository, scope, revision, query, campus) {
        if (query.isNotBlank()) delay(250)
        repository.listings(scope, query, campus)
    }
    Column(Modifier.fillMaxSize()) {
        if (scope == "public") Column(Modifier.padding(horizontal = 20.dp)) {
            Field("搜索出售商品", query, search)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !campus, onClick = { selectCampus(false) }, label = { Text("全部") })
                FilterChip(selected = campus, onClick = { selectCampus(true) }, label = { Text("同校") })
                TextButton(onClick = refresh) { Text("刷新") }
            }
        }
        if (scope == "mine") Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!archived, { archived = false }, { Text("在售") })
            FilterChip(archived, { archived = true }, { Text("已下架") })
        }
        RemoteContent(result, refresh) { rows ->
            val listings = if (scope == "mine") rows.filter { (it.archived != 0) == archived } else rows
            if (listings.isEmpty()) {
                EmptyState(when {
                    scope == "saved" -> "还没有收藏商品"
                    campus -> "没有匹配的同校商品，可在设置填写学校"
                    else -> "没有匹配的商品"
                })
            } else LazyVerticalGrid(
                columns = GridCells.Fixed(2), contentPadding = PaddingValues(20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(listings, key = { it.id }) { item ->
                    Card(onClick = { open(Route.Listing(item.id)) }) {
                        CommunityPhoto(repository, item.imageId, item.title)
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (item.archived == 0) priceLabel(item.priceCents) else "已下架",
                                color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PublishListing(repository: CommunityRepository, open: (String) -> Unit) {
    var images by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var title by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var price by rememberSaveable { mutableStateOf("") }
    var negotiable by rememberSaveable { mutableStateOf(false) }
    val action = actions()
    FormColumn {
        CommunityPhotoPicker(repository, "商品图片", images.map(Uri::parse), !action.busy) { selected ->
            images = ArrayList(selected.map(Uri::toString))
        }
        Field("商品名称", title, { title = it })
        Field("商品信息", note, { note = it }, multi = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !negotiable, onClick = { negotiable = false }, label = { Text("固定价格") })
            FilterChip(selected = negotiable, onClick = { negotiable = true }, label = { Text("私聊议价") })
        }
        if (!negotiable) Field("价格（元）", price, { price = it })
        PrimaryAction("发布出售", action, images.isNotEmpty() && title.isNotBlank() && note.isNotBlank()) {
            val selected = images.map(Uri::parse)
            val amount = if (negotiable) null else runCatching {
                BigDecimal(price.trim()).movePointRight(2).longValueExact()
            }.getOrNull()
            if (!negotiable && (amount == null || amount !in 1L..100_000_000L)) {
                action.error("请输入有效价格，最多两位小数。")
            } else action.run {
                open(repository.publish(ListingInput(selected.map { repository.photo(it) }, title.trim(), note.trim(), amount)).id)
            }
        }
    }
}

@Composable
internal fun ListingScreen(
    repository: CommunityRepository, id: String, user: String, revision: Int, refresh: () -> Unit, open: Open,
) {
    val result by load(repository, id, revision) { repository.listing(id) }
    var confirm by remember(id) { mutableStateOf(false) }
    val action = actions()
    RemoteContent(result, refresh) { item ->
        FormColumn {
            CommunityPhotoGallery(repository, item.imageIds.orEmpty().ifEmpty { listOf(item.imageId) }, item.title)
            Text(item.title, style = MaterialTheme.typography.headlineSmall)
            Text(priceLabel(item.priceCents), color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.titleLarge)
            if (item.archived != 0) Text("已下架", color = MaterialTheme.colorScheme.error)
            Text(item.note)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                ProfileAvatar(repository, item.sellerId, item.avatarImage, item.seller)
                Text("卖家　" + item.seller + item.school.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty())
            }
            if (item.sellerId == user) {
                if (item.archived == 0) Button(onClick = { confirm = true }, enabled = !action.busy) { Text("下架商品") }
            } else {
                Row {
                    Button(onClick = { open(Route.Chat(item.sellerId)) }) { Text("私聊卖家") }
                    if (item.archived == 0 || item.saved != 0) TextButton(onClick = {
                        action.run { repository.favorite(id, item.saved == 0); refresh() }
                    }, enabled = !action.busy) { Text(if (item.saved != 0) "取消收藏" else "收藏") }
                    ReportEntry(repository, "listing", item.id)
                }
            }
            ActionError(action)
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("下架商品？") },
        text = { Text("商品会从交易列表移除，个人交易和已有收藏仍可回看。") },
        confirmButton = {
            TextButton(onClick = { confirm = false; action.run { repository.archive(id); refresh() } }) { Text("下架") }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("取消") } },
    )
}
