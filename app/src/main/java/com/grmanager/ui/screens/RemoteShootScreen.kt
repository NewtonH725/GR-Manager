package com.grmanager.ui.screens

import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.grmanager.session.CameraSessionController
import com.grmanager.ui.theme.GrAmber
import com.grmanager.ui.theme.GrBackground
import com.grmanager.ui.theme.GrOnPrimary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteShootScreen(
    controller: CameraSessionController,
    onBack: () -> Unit
) {
    val frame by controller.liveViewFrames.collectAsState()
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var showGrid by remember { mutableStateOf(true) }
    var timerSeconds by remember { mutableIntStateOf(0) }
    var countdown by remember { mutableIntStateOf(0) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }

    DisposableEffect(lifecycleOwner) {
        controller.startLiveView()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                controller.stopLiveView()
            } else if (event == Lifecycle.Event.ON_START) {
                controller.startLiveView()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            controller.stopLiveView()
        }
    }

    Scaffold(
        containerColor = GrBackground,
        topBar = {
            TopAppBar(
                title = { Text("Scatto Remoto") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Indietro")
                    }
                },
                actions = {
                    IconButton(onClick = { showGrid = !showGrid }) {
                        Icon(
                            Icons.Rounded.GridOn,
                            contentDescription = "Griglia terzi",
                            tint = if (showGrid) GrAmber else Color.Gray
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Live View 3:2 viewport
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 2f)
                    .background(Color.Black)
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            focusPoint = offset
                            val xPct = ((offset.x / size.width) * 100f).toInt().coerceIn(0, 100)
                            val yPct = ((offset.y / size.height) * 100f).toInt().coerceIn(0, 100)
                            controller.touchFocus(xPct, yPct)
                        }
                    }
            ) {
                if (frame != null) {
                    Image(
                        bitmap = frame!!,
                        contentDescription = "Live View",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = "Connessione Live View...",
                        color = Color.Gray,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (showGrid) {
                        val thirdW = size.width / 3f
                        val thirdH = size.height / 3f
                        val gridColor = Color.White.copy(alpha = 0.25f)
                        drawLine(gridColor, Offset(thirdW, 0f), Offset(thirdW, size.height))
                        drawLine(gridColor, Offset(thirdW * 2, 0f), Offset(thirdW * 2, size.height))
                        drawLine(gridColor, Offset(0f, thirdH), Offset(size.width, thirdH))
                        drawLine(gridColor, Offset(0f, thirdH * 2), Offset(size.width, thirdH * 2))
                    }

                    focusPoint?.let { pt ->
                        val r = 24f
                        drawLine(GrAmber, Offset(pt.x - r, pt.y), Offset(pt.x + r, pt.y), strokeWidth = 3f)
                        drawLine(GrAmber, Offset(pt.x, pt.y - r), Offset(pt.x, pt.y + r), strokeWidth = 3f)
                    }
                }

                if (countdown > 0) {
                    Text(
                        text = countdown.toString(),
                        fontSize = 64.sp,
                        color = GrAmber,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }

            // Timer selector + Shutter button
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Off", 2 to "2s", 10 to "10s").forEach { (sec, label) ->
                        FilterChip(
                            selected = timerSeconds == sec,
                            onClick = { timerSeconds = sec },
                            label = { Text(label) }
                        )
                    }
                }

                Button(
                    onClick = {
                        if (countdown > 0) return@Button
                        scope.launch {
                            if (timerSeconds > 0) {
                                for (i in timerSeconds downTo 1) {
                                    countdown = i
                                    delay(1000L)
                                }
                                countdown = 0
                            }
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            controller.triggerShutter(af = true)
                        }
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = GrAmber, contentColor = GrOnPrimary),
                    modifier = Modifier.size(76.dp)
                ) {
                    Text("GR", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(modifier = Modifier.height(4.dp))
            }
        }
    }
}
