package community.goods.features.community

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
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
internal fun CommunityPhotoGallery(repository: CommunityRepository, photos: List<String>, label: String) {
    if (photos.size == 1) {
        CommunityPhoto(repository, photos.first(), label)
    } else {
        val pager = rememberPagerState { photos.size }
        HorizontalPager(state = pager) { index ->
            CommunityPhoto(repository, photos[index], "$label，第 ${index + 1} 张")
        }
        Text("${pager.currentPage + 1} / ${photos.size}",
            Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    }
}
