package community.goods.features.community

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import community.goods.core.community.CommunityRepository

private const val MaxCommunityPhotos = 5

@Composable
internal fun CommunityPhotoPicker(
    repository: CommunityRepository,
    label: String,
    photos: List<Uri>,
    enabled: Boolean,
    onChange: (List<Uri>) -> Unit,
) {
    val remaining = MaxCommunityPhotos - photos.size
    val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
    val single = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onChange((photos + uri).distinct().take(MaxCommunityPhotos))
    }
    val multiple = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(remaining.coerceAtLeast(2)),
    ) { selected ->
        onChange((photos + selected).distinct().take(MaxCommunityPhotos))
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("$label ${photos.size}/$MaxCommunityPhotos", style = MaterialTheme.typography.titleMedium)
        if (photos.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(photos, key = { _, uri -> uri.toString() }) { index, uri ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        val preview by load(repository, uri) { repository.preview(uri) }
                        Box(
                            Modifier.size(96.dp).background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            when (val result = preview) {
                                is Remote.Ready -> Image(
                                    result.value.asImageBitmap(),
                                    if (index == 0) "封面" else "第 ${index + 1} 张照片",
                                    Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop,
                                )
                                is Remote.Failed -> Text("无法预览")
                                Remote.Loading -> Text("加载中")
                            }
                        }
                        TextButton(onClick = { onChange(photos - uri) }, enabled = enabled) {
                            Text(if (index == 0) "移除封面" else "移除")
                        }
                    }
                }
            }
        }
        Button(onClick = {
            if (remaining == 1) single.launch(request) else multiple.launch(request)
        }, enabled = enabled && remaining > 0) { Text("选择照片") }
    }
}

@Composable
internal fun CommunityPhotoGallery(
    repository: CommunityRepository, photos: List<String>, label: String, openFullScreen: Boolean = false,
) {
    if (photos.isEmpty()) return
    var selected by rememberSaveable(photos) { mutableIntStateOf(-1) }
    val pager = rememberPagerState { photos.size }
    if (photos.size == 1) {
        CommunityPhoto(repository, photos.first(), label, modifier = if (openFullScreen) {
            Modifier.clickable(onClickLabel = "查看大图") { selected = 0 }
        } else Modifier)
    } else {
        HorizontalPager(state = pager, key = { photos[it] }) { index ->
            CommunityPhoto(repository, photos[index], "$label，第 ${index + 1} 张",
                modifier = if (openFullScreen) {
                    Modifier.clickable(onClickLabel = "查看大图") { selected = index }
                } else Modifier)
        }
        Text("${pager.currentPage + 1} / ${photos.size}",
            Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    }
    if (selected in photos.indices) {
        FullPhotoViewer(repository, photos, label, selected) { selected = -1 }
    }
}

@Composable
private fun FullPhotoViewer(
    repository: CommunityRepository, photos: List<String>, label: String, firstPage: Int, dismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val pager = rememberPagerState(initialPage = firstPage) { photos.size }
        Column(Modifier.fillMaxSize().background(Color.Black).windowInsetsPadding(WindowInsets.safeDrawing)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${pager.currentPage + 1} / ${photos.size}", color = Color.White)
                TextButton(onClick = dismiss) { Text("关闭", color = Color.White) }
            }
            HorizontalPager(state = pager, modifier = Modifier.weight(1f), key = { photos[it] }) { index ->
                ZoomablePhoto(repository, photos[index], "$label，第 ${index + 1} 张")
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ZoomablePhoto(repository: CommunityRepository, id: String, label: String) {
    var retry by remember(id) { mutableIntStateOf(0) }
    val result by load(repository, id, retry) { repository.image(id) }
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.Center) {
        val bitmap = (result as? Remote.Ready)?.value
        if (bitmap == null) {
            if (result == Remote.Loading) CircularProgressIndicator(color = Color.White)
            else TextButton(onClick = { retry++ }) { Text("图片加载失败，点此重试", color = Color.White) }
        } else {
            var scale by remember(id) { mutableFloatStateOf(1f) }
            var offset by remember(id, maxWidth, maxHeight) { mutableStateOf(Offset.Zero) }
            val width = with(LocalDensity.current) { maxWidth.toPx() }
            val height = with(LocalDensity.current) { maxHeight.toPx() }
            val fit = minOf(width / bitmap.width, height / bitmap.height)
            val zoom = rememberTransformableState { change, pan, _ ->
                val next = (scale * change).coerceIn(1f, 5f)
                val limitX = ((bitmap.width * fit * next - width) / 2f).coerceAtLeast(0f)
                val limitY = ((bitmap.height * fit * next - height) / 2f).coerceAtLeast(0f)
                offset = Offset(
                    (offset.x + pan.x).coerceIn(-limitX, limitX),
                    (offset.y + pan.y).coerceIn(-limitY, limitY),
                )
                scale = next
            }
            Box(Modifier.fillMaxSize().transformable(zoom, canPan = { scale > 1f })) {
                Image(bitmap.asImageBitmap(), label, Modifier.fillMaxSize().graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                }, contentScale = ContentScale.Fit)
            }
        }
    }
}
