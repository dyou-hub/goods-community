package community.goods.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import community.goods.core.community.CommunityRepository
import community.goods.core.data.RemoteAuthRepository
import community.goods.core.update.UpdateRepository
import community.goods.features.auth.AuthRoute
import community.goods.features.community.CommunityShell
import community.goods.features.update.AppUpdates

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = RemoteAuthRepository(applicationContext, BuildConfig.API_BASE_URL)
        val updates = UpdateRepository(applicationContext, BuildConfig.API_BASE_URL, BuildConfig.VERSION_CODE.toLong())
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(
                primary = Color(0xFF2448D8),
                background = Color(0xFFF5F7FB),
                onBackground = Color(0xFF182135),
                surface = Color.White,
                onSurface = Color(0xFF182135),
                onSurfaceVariant = Color(0xFF5A657A),
            )) {
                var serverIp by remember { mutableStateOf(repository.serverIp) }
                AuthRoute(repository, onServerIp = { serverIp = it }) { account, logout, busy, changeIp ->
                    val community = remember(account.id, serverIp) {
                        CommunityRepository(applicationContext, BuildConfig.API_BASE_URL, serverIp)
                    }
                    CommunityShell(account, community, logout, busy, changeIp)
                }
                AppUpdates(updates, serverIp)
            }
        }
    }
}
