package com.socialmediascraper.ui

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.SubcomposeAsyncImage
import com.socialmediascraper.data.Media
import com.socialmediascraper.data.MediaType

/**
 * Bir gönderinin fotoğraf ve videolarını tam ekran gösterir. Fotoğraflar iki parmakla ya da
 * çift dokunmayla yakınlaştırılır; videolar uygulama içinde oynatılır, GIF'ler döngüde sessiz oynar.
 */
@Composable
fun MediaViewerScreen(vm: MainViewModel, onBack: () -> Unit) {
    val state by vm.mediaViewer.collectAsStateWithLifecycle()
    val viewer = state ?: run {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val media = viewer.post.media
    val context = LocalContext.current
    val pager = rememberPagerState(initialPage = viewer.index.coerceIn(0, (media.size - 1).coerceAtLeast(0))) { media.size }
    var zoomed by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(
            state = pager,
            // Yakınlaştırılmış fotoğrafta sürükleme sayfa değiştirmesin.
            userScrollEnabled = !zoomed,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val item = media[page]
            val active = pager.currentPage == page
            when (item.type) {
                MediaType.PHOTO -> ZoomableImage(item, onZoomChange = { if (active) zoomed = it })
                MediaType.VIDEO, MediaType.GIF -> VideoPage(item, active)
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.45f))
                .statusBarsPadding()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.Close, "Kapat", tint = Color.White) }
            Text(
                if (media.size > 1) "${pager.currentPage + 1} / ${media.size}" else "",
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { sharePost(context, viewer.post.url) }) {
                Icon(Icons.Outlined.Share, "Paylaş", tint = Color.White)
            }
            IconButton(onClick = { openUrl(context, viewer.post.url) }) {
                Icon(Icons.AutoMirrored.Outlined.OpenInNew, "X'te aç", tint = Color.White)
            }
        }
    }
}

@Composable
private fun ZoomableImage(media: Media, onZoomChange: (Boolean) -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val transform = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 5f)
        offset = if (scale > 1f) offset + pan * scale else Offset.Zero
        onZoomChange(scale > 1f)
    }
    SubcomposeAsyncImage(
        model = media.imageUrl.toOriginalImage(),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        loading = { Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = Color.White) } },
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    val zoomIn = scale <= 1f
                    scale = if (zoomIn) 2.5f else 1f
                    offset = Offset.Zero
                    onZoomChange(zoomIn)
                })
            }
            .transformable(transform, canPan = { scale > 1f })
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
    )
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoPage(media: Media, active: Boolean) {
    val url = media.videoUrl
    if (url == null) {
        // Oynatılabilir adres yoksa önizleme görselini göster.
        ZoomableImage(media, onZoomChange = {})
        return
    }
    val context = LocalContext.current
    val gif = media.type == MediaType.GIF
    val player = remember(url) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            repeatMode = if (gif) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
            volume = if (gif) 0f else 1f
            prepare()
        }
    }
    // Yalnızca ekrandaki sayfa oynasın.
    LaunchedEffect(active) { player.playWhenReady = active }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(player, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) player.pause()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            player.release()
        }
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            PlayerView(ctx).apply {
                this.player = player
                useController = !gif
                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                setBackgroundColor(android.graphics.Color.BLACK)
            }
        },
        onRelease = { it.player = null },
    )
}

/** pbs.twimg.com görselinin en yüksek çözünürlüklü hâli. */
private fun String.toOriginalImage() =
    if (contains("pbs.twimg.com")) substringBefore('?') + "?name=orig" else this
