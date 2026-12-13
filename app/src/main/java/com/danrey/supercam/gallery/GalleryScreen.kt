package com.danrey.supercam.gallery

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.LruCache
import android.util.Size
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.MediaController
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danrey.supercam.glass.GlassButton
import com.danrey.supercam.glass.liquidGlass
import com.danrey.supercam.metadata.MediaInfo
import com.danrey.supercam.ui.SuperYellow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val thumbCache = object : LruCache<String, Bitmap>(32 * 1024) {
    override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
}

@Composable
private fun Thumb(uri: Uri, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bmp by produceState<Bitmap?>(thumbCache.get(uri.toString()), uri) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.loadThumbnail(uri, Size(320, 320), null) }.getOrNull()
            }?.also { thumbCache.put(uri.toString(), it) }
        }
    }
    Box(modifier.background(Color.White.copy(alpha = 0.06f))) {
        bmp?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        }
    }
}

@Composable
fun GalleryScreen(vm: GalleryViewModel, onClose: () -> Unit) {
    val items by vm.visible.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val favs by vm.favorites.collectAsStateWithLifecycle()
    var viewer by remember { mutableStateOf<Int?>(null) }
    val context = LocalContext.current

    BackHandler(enabled = viewer != null) { viewer = null }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                GlassButton(onClick = onClose, size = 44.dp) {
                    Icon(Icons.Filled.Close, "Tutup galeri", tint = Color.White)
                }
                Text("Galeri · ${items.size}", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Box(Modifier.size(44.dp))
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GalleryFilter.values().forEach { f ->
                    Text(
                        f.label,
                        color = if (f == filter) SuperYellow else Color.White,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .liquidGlass(RoundedCornerShape(50), if (f == filter) 0.3f else 0.14f)
                            .clickable { vm.setFilter(f) }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
            if (items.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Belum ada media", color = Color.White.copy(alpha = 0.6f))
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    itemsIndexed(items, key = { _, it -> it.id }) { index, item ->
                        Box(Modifier.aspectRatio(1f).clickable { viewer = index }) {
                            Thumb(item.uri, Modifier.fillMaxSize())
                            if (item.isVideo) {
                                Icon(
                                    Icons.Filled.PlayArrow, null, tint = Color.White,
                                    modifier = Modifier.align(Alignment.BottomStart).padding(4.dp).size(20.dp)
                                )
                            }
                            if (item.isLive) {
                                Text(
                                    "LIVE", color = Color.White, fontSize = 9.sp,
                                    modifier = Modifier.align(Alignment.TopStart).padding(4.dp)
                                        .liquidGlass(RoundedCornerShape(50))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            if (item.key in favs) {
                                Icon(
                                    Icons.Filled.Favorite, null, tint = SuperYellow,
                                    modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        viewer?.let { start ->
            Viewer(
                items = items,
                start = start.coerceIn(0, (items.size - 1).coerceAtLeast(0)),
                favorites = favs,
                onClose = { viewer = null },
                onFavorite = { vm.toggleFavorite(it) },
                onDelete = { item ->
                    vm.delete(item) { ok ->
                        if (!ok) Toast.makeText(context, "Gagal menghapus", Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }
    }
}

@Composable
private fun Viewer(
    items: List<MediaItem>,
    start: Int,
    favorites: Set<String>,
    onClose: () -> Unit,
    onFavorite: (MediaItem) -> Unit,
    onDelete: (MediaItem) -> Unit
) {
    if (items.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val context = LocalContext.current
    val pager = rememberPagerState(initialPage = start) { items.size }
    val item = items[pager.currentPage.coerceIn(0, items.size - 1)]
    var showInfo by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            key = { page -> items[page.coerceIn(0, items.size - 1)].id }
        ) { page ->
            val it = items[page.coerceIn(0, items.size - 1)]
            when {
                it.isVideo -> VideoPlayer(it.uri, autoPlay = false, showControls = true, onCompleted = {}, modifier = Modifier.fillMaxSize())
                it.isLive -> LivePhotoPage(it)
                else -> PhotoPage(it) {}
            }
        }

        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .windowInsetsPadding(WindowInsets.systemBars).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            GlassButton(onClick = onClose, size = 44.dp) { Icon(Icons.Filled.Close, "Tutup", tint = Color.White) }
            Text("${pager.currentPage + 1} / ${items.size}", color = Color.White, fontSize = 14.sp)
            Box(Modifier.size(44.dp))
        }

        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .windowInsetsPadding(WindowInsets.systemBars).padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (showInfo) InfoPanel(item)
            Row(
                Modifier.liquidGlass(RoundedCornerShape(50)).padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val fav = item.key in favorites
                GlassButton(onClick = { onFavorite(item) }, size = 46.dp, selected = fav) {
                    Icon(
                        if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        "Favorit", tint = if (fav) SuperYellow else Color.White
                    )
                }
                GlassButton(onClick = { shareItem(context, item) }, size = 46.dp) {
                    Icon(Icons.Filled.Share, "Bagikan", tint = Color.White)
                }
                GlassButton(onClick = { showInfo = !showInfo }, size = 46.dp, selected = showInfo) {
                    Icon(Icons.Filled.Info, "Info", tint = Color.White)
                }
                GlassButton(onClick = { confirmDelete = true }, size = 46.dp) {
                    Icon(Icons.Filled.Delete, "Hapus", tint = Color.White)
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Hapus media ini?") },
            text = { Text("Berkas akan dihapus permanen dari perangkat.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete(item) }) { Text("Hapus") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Batal") }
            }
        )
    }
}

@Composable
private fun InfoPanel(item: MediaItem) {
    val context = LocalContext.current
    val rows by produceState(emptyList<Pair<String, String>>(), item.uri) {
        value = withContext(Dispatchers.IO) { MediaInfo.read(context, item) }
    }
    Column(
        Modifier.fillMaxWidth(0.94f).liquidGlass(RoundedCornerShape(20.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        rows.forEach { (k, v) ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(k, color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
                Text(v, color = Color.White, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun PhotoPage(item: MediaItem, onLongPress: () -> Unit) {
    val context = LocalContext.current
    val bmp by produceState<Bitmap?>(null, item.uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, item.uri)) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val m = maxOf(info.size.width, info.size.height)
                    if (m > 2560) {
                        val r = 2560f / m
                        decoder.setTargetSize(
                            (info.size.width * r).toInt().coerceAtLeast(1),
                            (info.size.height * r).toInt().coerceAtLeast(1)
                        )
                    }
                }
            }.getOrNull() ?: runCatching {
                context.contentResolver.loadThumbnail(item.uri, Size(1600, 1600), null)
            }.getOrNull()
        }
    }
    Box(
        Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onLongPress = { onLongPress() }) },
        contentAlignment = Alignment.Center
    ) {
        bmp?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = item.name,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit
            )
        }
    }
}

/** Foto + putar klip Live (tombol LIVE atau tekan lama). */
@Composable
private fun LivePhotoPage(item: MediaItem) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var clip by remember { mutableStateOf<Uri?>(null) }

    val play: () -> Unit = {
        scope.launch {
            val f = withContext(Dispatchers.IO) { MotionPhotoReader.extractClip(context, item.uri) }
            if (f != null) clip = Uri.fromFile(f)
            else Toast.makeText(context, "Klip Live tidak ditemukan di berkas ini", Toast.LENGTH_SHORT).show()
        }
    }

    Box(Modifier.fillMaxSize()) {
        PhotoPage(item, onLongPress = play)
        val c = clip
        if (c != null) {
            VideoPlayer(c, autoPlay = true, showControls = false, onCompleted = { clip = null }, modifier = Modifier.fillMaxSize())
        }
        Row(
            Modifier.align(Alignment.TopStart)
                .windowInsetsPadding(WindowInsets.systemBars)
                .padding(start = 16.dp, top = 72.dp)
                .liquidGlass(RoundedCornerShape(50))
                .clickable(onClick = play)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.PlayArrow, null, tint = SuperYellow, modifier = Modifier.size(16.dp))
            Text("LIVE", color = SuperYellow, fontSize = 12.sp)
        }
    }
}

@Composable
private fun VideoPlayer(
    uri: Uri,
    autoPlay: Boolean,
    showControls: Boolean,
    onCompleted: () -> Unit,
    modifier: Modifier = Modifier
) {
    AndroidView(
        factory = { ctx ->
            val frame = FrameLayout(ctx)
            val video = VideoView(ctx)
            frame.addView(
                video,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER
                )
            )
            if (showControls) {
                val mc = MediaController(ctx)
                mc.setAnchorView(video)
                video.setMediaController(mc)
            }
            video.setVideoURI(uri)
            video.setOnPreparedListener { if (autoPlay) video.start() }
            video.setOnCompletionListener { onCompleted() }
            frame
        },
        modifier = modifier
    )
}

private fun shareItem(context: Context, item: MediaItem) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = item.mime
        putExtra(Intent.EXTRA_STREAM, item.uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(chooser)
}
