package com.grmanager.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.grmanager.session.CameraSessionController
import com.grmanager.transport.CameraPhoto
import com.grmanager.ui.components.RgbHistogramCanvas
import com.grmanager.ui.components.RgbHistogramData
import com.grmanager.ui.components.computeHistogram
import com.grmanager.ui.theme.GrAmber
import com.grmanager.ui.theme.GrBackground
import com.grmanager.ui.theme.GrSurface

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(
    photos: List<CameraPhoto>,
    initialIndex: Int,
    controller: CameraSessionController,
    onBack: () -> Unit
) {
    if (photos.isEmpty()) {
        onBack()
        return
    }

    val state by controller.uiState.collectAsState()
    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, photos.lastIndex),
        pageCount = { photos.size }
    )
    var showHistogram by remember { mutableStateOf(true) }

    val currentPhoto = photos[pagerState.currentPage]
    val isSelected = currentPhoto.id in state.selectedIds

    Scaffold(
        containerColor = GrBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "${currentPhoto.basename} (${pagerState.currentPage + 1}/${photos.size})",
                        style = MaterialTheme.typography.titleSmall
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Indietro")
                    }
                },
                actions = {
                    IconButton(onClick = { showHistogram = !showHistogram }) {
                        Icon(
                            Icons.Rounded.BarChart,
                            contentDescription = "Istogramma RGB",
                            tint = if (showHistogram) GrAmber else Color.Gray
                        )
                    }
                }
            )
        },
        bottomBar = {
            Surface(color = GrSurface) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { controller.togglePhotoSelection(currentPhoto.id) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = null,
                            tint = if (isSelected) GrAmber else Color.Gray
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isSelected) "Selezionata" else "Seleziona")
                    }

                    Button(
                        onClick = { controller.downloadSingle(currentPhoto) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Scarica ora")
                    }
                }
            }
        }
    ) { padding ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) { page ->
            val photo = photos[page]
            ViewerPage(
                photo = photo,
                controller = controller,
                showHistogram = showHistogram
            )
        }
    }
}

@Composable
private fun ViewerPage(
    photo: CameraPhoto,
    controller: CameraSessionController,
    showHistogram: Boolean
) {
    var previewBytes by remember(photo.id) { mutableStateOf<ByteArray?>(null) }
    var photoInfo by remember(photo.id) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var histogram by remember(photo.id) { mutableStateOf<RgbHistogramData?>(null) }

    var scale by remember(photo.id) { mutableFloatStateOf(1f) }
    var offset by remember(photo.id) { mutableStateOf(Offset.Zero) }

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val nextScale = (scale * zoomChange).coerceIn(1f, 4f)
        scale = nextScale
        offset = if (nextScale > 1f) offset + panChange else Offset.Zero
    }

    LaunchedEffect(photo.id) {
        previewBytes = controller.loadPreview(photo)
        photoInfo = controller.loadPhotoInfo(photo)
    }

    val bitmap = remember(previewBytes) {
        previewBytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
    }

    LaunchedEffect(bitmap, showHistogram) {
        if (bitmap != null && showHistogram) {
            histogram = computeHistogram(bitmap)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (bitmap == null) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        } else {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = photo.fileName,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(photo.id) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.05f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.5f
                                }
                            }
                        )
                    }
                    .transformable(state = transformState)
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (showHistogram && histogram != null) {
                RgbHistogramCanvas(data = histogram!!)
            }

            ExifStrip(photo = photo, info = photoInfo)
        }
    }
}

@Composable
private fun ExifStrip(photo: CameraPhoto, info: Map<String, String>) {
    val formatBadge = when {
        photo.hasJpeg && photo.hasRaw -> "JPG + DNG"
        photo.hasRaw -> "DNG"
        else -> "JPG"
    }
    val focal = info["focalLength"] ?: info["focal"] ?: "-"
    val aperture = info["av"] ?: info["fNumber"] ?: "-"
    val shutter = info["tv"] ?: info["shutterSpeed"] ?: "-"
    val iso = info["sv"] ?: info["iso"] ?: "-"
    val ev = info["xv"] ?: info["ev"] ?: "0.0"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xCC111214), MaterialTheme.shapes.small)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "$focal  f/$aperture  $shutter  ISO $iso  EV $ev",
            color = Color.White,
            fontSize = 11.sp
        )
        Text(
            text = formatBadge,
            color = GrAmber,
            fontSize = 11.sp
        )
    }
}
