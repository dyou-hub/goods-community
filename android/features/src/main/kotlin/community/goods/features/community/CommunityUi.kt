package community.goods.features.community

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import community.goods.core.community.CommunityRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal sealed interface Remote<out T> {
    data object Loading : Remote<Nothing>
    data class Failed(val connection: Boolean = false) : Remote<Nothing>
    data class Ready<T>(val value: T) : Remote<T>
}

internal val LocalConnectionRecovery = staticCompositionLocalOf<(() -> Unit)?> { null }

@Composable
internal fun <T> load(vararg keys: Any?, request: suspend () -> T): State<Remote<T>> =
    produceState<Remote<T>>(Remote.Loading, *keys) {
        value = try {
            Remote.Ready(request())
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            Remote.Failed(error is IOException)
        }
    }

@Composable
internal fun <T> RemoteContent(state: Remote<T>, retry: () -> Unit, content: @Composable (T) -> Unit) {
    val recover = LocalConnectionRecovery.current
    when (state) {
        Remote.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        is Remote.Failed -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("暂时无法加载，请检查网络或服务器。")
            TextButton(onClick = retry) { Text("重试") }
            if (state.connection && recover != null) TextButton(onClick = recover) { Text("修改服务器 IP") }
        }
        is Remote.Ready -> content(state.value)
    }
}

internal class Actions(private val scope: CoroutineScope) {
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun error(message: String) { error = message }

    fun run(message: String = "操作未完成，请检查网络后重试。", task: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                task()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                error = message
            } finally {
                busy = false
            }
        }
    }
}

@Composable
internal fun actions(): Actions {
    val scope = rememberCoroutineScope()
    return remember(scope) { Actions(scope) }
}

@Composable
internal fun ActionError(action: Actions) {
    action.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}

@Composable
private fun communityBitmap(repository: CommunityRepository, image: String?): State<Bitmap?> =
    produceState<Bitmap?>(null, repository, image) {
        value = null
        if (image != null) {
            value = try {
                repository.image(image)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                null
            }
        }
    }
internal data class ProfileNavigation(val viewer: String, val open: Open)
internal val LocalProfileNavigation = staticCompositionLocalOf<ProfileNavigation?> { null }

@Composable
internal fun ProfileAvatar(
    repository: CommunityRepository, owner: String, image: String?, name: String, diameter: Dp = 36.dp,
) {
    val navigation = LocalProfileNavigation.current
    val modifier = if (navigation != null && owner != navigation.viewer) {
        Modifier.clickable(onClickLabel = "打开收藏主页") { navigation.open(Route.PublicCabinet(owner)) }
    } else Modifier
    CommunityAvatar(repository, image, name + "的头像", diameter, modifier)
}

@Composable
internal fun CommunityAvatar(
    repository: CommunityRepository, image: String?, label: String, diameter: Dp = 36.dp,
    modifier: Modifier = Modifier,
) {
    val bitmap by communityBitmap(repository, image)
    val background = MaterialTheme.colorScheme.primaryContainer
    val foreground = MaterialTheme.colorScheme.onPrimaryContainer
    Box(modifier.size(diameter).clip(CircleShape).background(background)) {
        val photo = bitmap
        if (photo != null) {
            Image(photo.asImageBitmap(), label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(foreground, radius = size.width * 0.125f,
                    center = Offset(size.width * 0.5f, size.height * 0.34f))
                drawOval(foreground, topLeft = Offset(size.width * 0.25f, size.height * 0.52f),
                    size = Size(size.width * 0.50f, size.height * 0.29f))
            }
        }
    }
}

@Composable
internal fun CommunityPhoto(
    repository: CommunityRepository, image: String?, label: String, ratio: Float = 1.33f,
    modifier: Modifier = Modifier,
) {
    val bitmap by communityBitmap(repository, image)
    Box(modifier.fillMaxWidth().aspectRatio(ratio).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center) {
        val photo = bitmap
        if (photo != null) {
            Image(photo.asImageBitmap(), label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else if (image == null) {
            Text("暂无封面", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun EmptyState(message: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun FormColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

@Composable
internal fun Field(label: String, value: String, onChange: (String) -> Unit, multi: Boolean = false) {
    OutlinedTextField(value = value, onValueChange = onChange, label = { Text(label) },
        modifier = Modifier.fillMaxWidth(), singleLine = !multi, minLines = if (multi) 3 else 1)
}

@Composable
internal fun PhotoPicker(selected: Uri?, enabled: Boolean, label: String? = null, onPhoto: (Uri) -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onPhoto(uri)
    }
    Button(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        enabled = enabled) {
        Text(label ?: if (selected == null) "选择照片" else "已选择照片 · 更换")
    }
}

@Composable
internal fun PrimaryAction(label: String, action: Actions, valid: Boolean = true, run: () -> Unit) {
    ActionError(action)
    Button(onClick = run, enabled = valid && !action.busy, modifier = Modifier.fillMaxWidth()) {
        Text(if (action.busy) "正在保存…" else label)
    }
}

internal fun timeLabel(seconds: Long): String =
    Instant.ofEpochSecond(seconds).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))
