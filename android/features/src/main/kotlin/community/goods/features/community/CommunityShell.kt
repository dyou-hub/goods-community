package community.goods.features.community

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import community.goods.core.community.CommunityRepository
import community.goods.core.domain.Account

internal enum class Tab(val label: String, val symbol: String) {
    Home("首页", "⌂"), Trade("交易", "◇"), Messages("消息", "≡"), Cabinet("谷子", "▦"),
}

internal sealed class Route(val title: String) {
    data object AccountCenter : Route("账号中心")
    data object AddGoods : Route("发布谷子")
    data object EditCabinet : Route("编辑收藏主页")
    data object Publish : Route("发布出售")
    data object Saved : Route("交易收藏")
    data object MyListings : Route("个人交易")
    data object Settings : Route("设置")
    data class PublicCabinet(val owner: String) : Route("谷子收藏")
    data class Goods(val id: String) : Route("谷子详情")
    data class EditGoods(val id: String) : Route("编辑谷子")
    data class Listing(val id: String) : Route("出售详情")
    data class Chat(val peer: String) : Route("私聊")
}
internal typealias Open = (Route) -> Unit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommunityShell(
    account: Account, repository: CommunityRepository, logout: () -> Unit, authBusy: Boolean,
    changeIp: () -> Unit,
) {
    var tab by remember(account.id) { mutableStateOf(Tab.Home) }
    val stack = remember(account.id) { mutableStateListOf<Route>() }
    var revision by remember { mutableIntStateOf(0) }
    val profile by load(repository, account.id) { repository.settings() }
    var updatedAvatar by remember(repository, account.id) { mutableStateOf<String?>(null) }
    val avatar = updatedAvatar ?: (profile as? Remote.Ready)?.value?.avatarImage
    var query by remember { mutableStateOf("") }
    var tag by remember { mutableStateOf("") }
    var tradeQuery by remember { mutableStateOf("") }
    var campus by remember { mutableStateOf(false) }
    val holder = rememberSaveableStateHolder()
    val route = stack.lastOrNull()
    val open: Open = { stack.add(it) }
    val refresh = { revision++; Unit }
    val back: () -> Unit = { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex); Unit }
    val saved: () -> Unit = { refresh(); back() }

    BackHandler(route != null || tab != Tab.Home) {
        if (route != null) back() else tab = Tab.Home
    }
    CompositionLocalProvider(LocalConnectionRecovery provides changeIp) {
        Scaffold(
            modifier = Modifier.imePadding(),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = { Text(route?.title ?: tab.label) },
                    navigationIcon = {
                        if (route != null) TextButton(onClick = back) { Text("返回") }
                    },
                    actions = {
                        if (route == null) IconButton(
                            onClick = { open(Route.AccountCenter) },
                            modifier = Modifier.semantics { contentDescription = "账号中心" },
                        ) {
                            CommunityAvatar(repository, avatar, "我的头像")
                        }
                    },
                )
            },
            bottomBar = {
                if (route == null) NavigationBar {
                    Tab.entries.forEach { entry ->
                        NavigationBarItem(
                            selected = tab == entry, onClick = { tab = entry },
                            icon = { Text(entry.symbol) }, label = { Text(entry.label) },
                        )
                    }
                }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                key(route ?: tab) {
                    when (route) {
                        null -> holder.SaveableStateProvider(tab.name) { when (tab) {
                            Tab.Home -> HomeScreen(repository, revision, refresh, query, { query = it }, tag, { tag = it }, open)
                            Tab.Trade -> ListingGrid(repository, "public", revision, refresh, tradeQuery, { tradeQuery = it },
                                campus, { campus = it }, open)
                            Tab.Messages -> ThreadsScreen(repository, revision, refresh, open)
                            Tab.Cabinet -> CabinetScreen(repository, account.id, account.id, revision, refresh, open)
                        } }
                        Route.AccountCenter -> AccountCenter(account, repository, avatar, open) { image ->
                            updatedAvatar = image
                            refresh()
                        }
                        Route.AddGoods -> AddGoods(repository, open = { refresh(); back(); open(Route.Goods(it)) })
                        Route.EditCabinet -> EditCabinet(repository, account.id, revision, refresh, saved)
                        Route.Publish -> PublishListing(repository, open = { refresh(); back(); open(Route.Listing(it)) })
                        Route.Saved -> ListingGrid(repository, "saved", revision, refresh, "", {}, false, {}, open)
                        Route.MyListings -> ListingGrid(repository, "mine", revision, refresh, "", {}, false, {}, open)
                        Route.Settings -> SettingsScreen(repository, revision, refresh, logout, authBusy)
                        is Route.PublicCabinet -> CabinetScreen(repository, route.owner, account.id, revision, refresh, open)
                        is Route.Goods -> GoodsScreen(repository, route.id, account.id, revision, refresh, open, saved)
                        is Route.EditGoods -> EditGoods(repository, route.id, revision, refresh, saved)
                        is Route.Listing -> ListingScreen(repository, route.id, account.id, revision, refresh, open)
                        is Route.Chat -> ChatScreen(repository, route.peer, account.id, revision, refresh)
                    }
                }
            }
        }
    }
}

@Composable
internal fun ReportEntry(repository: CommunityRepository, kind: String, id: String, label: String = "举报") {
    var show by remember(id) { mutableStateOf(false) }
    var reason by remember(id) { mutableStateOf("") }
    var sent by remember(id) { mutableStateOf(false) }
    val action = actions()
    TextButton(onClick = { show = true }, enabled = !sent) { Text(if (sent) "已举报" else label) }
    if (show) AlertDialog(
        onDismissRequest = { if (!action.busy) show = false },
        title = { Text("举报") },
        text = {
            androidx.compose.foundation.layout.Column {
                Field("原因", reason, { reason = it }, multi = true)
                ActionError(action)
            }
        },
        confirmButton = {
            TextButton(onClick = { action.run { repository.report(kind, id, reason.trim()); sent = true; show = false } },
                enabled = reason.isNotBlank() && !action.busy) { Text("提交") }
        },
        dismissButton = { TextButton(onClick = { show = false }, enabled = !action.busy) { Text("取消") } },
    )
}
