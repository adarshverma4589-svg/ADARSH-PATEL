package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.VolumeMute

import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.ui.theme.MyApplicationTheme
import com.example.zoya.ZoyaAction
import com.example.zoya.ZoyaState
import com.example.zoya.ZoyaVoiceViewModel
import kotlinx.coroutines.flow.collectLatest

class MainActivity : ComponentActivity() {

    private val viewModel: ZoyaVoiceViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                Scaffold(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF04060A))
                ) { innerPadding ->
                    ZoyaVoiceScreen(
                        viewModel = viewModel,
                        modifier = Modifier.padding(innerPadding),
                        onOpenUrl = { url ->
                            try {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                }
                                startActivity(intent)
                            } catch (e: Exception) {
                                Toast.makeText(this, "Oops! Can't open that url link.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun ZoyaVoiceScreen(
    viewModel: ZoyaVoiceViewModel,
    modifier: Modifier = Modifier,
    onOpenUrl: (String) -> Unit
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsState()
    val userText by viewModel.userSpeechText.collectAsState()
    val zoyaText by viewModel.zoyaResponseText.collectAsState()
    val amplitude by viewModel.micAmplitude.collectAsState()
    val isContinuous by viewModel.isContinuousMode.collectAsState()

    // Request permissions launcher
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            viewModel.handleMainButtonClick()
        } else {
            Toast.makeText(
                context,
                "Zoya needs access to your mic to hear your charming voice, handsome!",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    // Handles external action flows
    LaunchedEffect(Unit) {
        viewModel.actionTrigger.collectLatest { action ->
            when (action) {
                is ZoyaAction.OpenWebsite -> {
                    onOpenUrl(action.url)
                }
                is ZoyaAction.ShowToast -> {
                    Toast.makeText(context, action.message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF070B14),
                        Color(0xFF040508),
                        Color(0xFF0A0314)
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Holographic ambient glowing background orb
        GlowingOrbBackground(state = state, amplitude = amplitude)

        // Content Layout
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header panel
            ScreenHeader(
                onClearHistory = { viewModel.clearChatHistory() }
            )

            // Center Dynamic Waveform & Voice Orbs
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                VoiceVisualizerCenter(
                    state = state,
                    amplitude = amplitude
                )
            }

            // Subtitles transcript panel
            TranscriptionSection(
                state = state,
                userText = userText,
                zoyaText = zoyaText
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Main Interactive Controls Panel
            InteractiveControlPanel(
                state = state,
                isContinuous = isContinuous,
                onContinuousToggle = { viewModel.toggleContinuousMode() },
                onButtonClick = {
                    val recordPermission = Manifest.permission.RECORD_AUDIO
                    if (ContextCompat.checkSelfPermission(context, recordPermission) == PackageManager.PERMISSION_GRANTED) {
                        viewModel.handleMainButtonClick()
                    } else {
                        micPermissionLauncher.launch(recordPermission)
                    }
                }
            )
        }
    }
}

@Composable
fun GlowingOrbBackground(state: ZoyaState, amplitude: Float) {
    val infiniteTransition = rememberInfiniteTransition(label = "Background pulse")
    val alphaAnim by infiniteTransition.animateFloat(
        initialValue = 0.15f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(4000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "Bg Glow Alpha"
    )

    // Match glow color to state
    val glowColor = when (state) {
        ZoyaState.DISCONNECTED -> Color(0xFF4C00FF)
        ZoyaState.LISTENING -> Color(0xFFFF007F)
        ZoyaState.CONNECTING -> Color(0xFF00FFCC)
        ZoyaState.SPEAKING -> Color(0xFFFFCC00)
    }

    val finalScale = 1.0f + (amplitude * 0.12f)

    Box(
        modifier = Modifier
            .fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(310.dp)
                .scale(finalScale)
                .blur(90.dp)
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            glowColor.copy(alpha = alphaAnim),
                            Color.Transparent
                        )
                    ),
                    shape = CircleShape
                )
        )
    }
}

@Composable
fun ScreenHeader(onClearHistory: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(
                text = "ZOYA",
                fontSize = 28.sp,
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Black,
                letterSpacing = 4.sp,
                color = Color.White
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(Color(0xFF00FFB0), shape = CircleShape)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "VOICE ENGINE 3.1",
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF00FFB0),
                    letterSpacing = 1.sp
                )
            }
        }

        IconButton(
            onClick = onClearHistory,
            modifier = Modifier
                .shadow(4.dp, shape = CircleShape)
                .background(Color(0x1F00FFCC), shape = CircleShape)
                .border(1.dp, Color(0x3F00FFCC), shape = CircleShape)
                .testTag("clear_history_button")
        ) {
            Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = "Clear Session History",
                tint = Color(0xFF00FFCC),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun VoiceVisualizerCenter(
    state: ZoyaState,
    amplitude: Float
) {
    val infiniteTransition = rememberInfiniteTransition(label = "Radar Wave")
    val waveOffset1 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 2f * Math.PI.toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "Wave 1 offset"
    )

    val waveOffset2 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = -2f * Math.PI.toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "Wave 2 offset"
    )

    val waveOffset3 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 2f * Math.PI.toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(3100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "Wave 3 offset"
    )

    // Animated scale for the visualizer container
    val pulseScale by animateFloatAsState(
        targetValue = if (state == ZoyaState.LISTENING) 1.05f + (amplitude * 0.15f) else 1.0f,
        animationSpec = tween(150),
        label = "Pulse dynamics"
    )

    Box(
        modifier = Modifier
            .size(310.dp)
            .scale(pulseScale),
        contentAlignment = Alignment.Center
    ) {
        // Futuristic radar ring
        Box(
            modifier = Modifier
                .fillMaxSize()
                .border(2.dp, Color(0x17FFFFFF), shape = CircleShape)
        )

        // Multiple overlay animated sinus-waves
        Canvas(modifier = Modifier.fillMaxSize()) {
            val halfHeight = size.height / 2f
            val width = size.width

            when (state) {
                ZoyaState.DISCONNECTED -> {
                    // Dormant calm horizontal center line with tiny organic ripples
                    drawSassySinusWave(
                        amplitude = 0.04f,
                        color = Color(0x7F4C00FF),
                        wavesCount = 1.0f,
                        speedOffset = waveOffset1,
                        strokeWidth = 3f
                    )
                }

                ZoyaState.LISTENING -> {
                    // Extreme bouncing multi-frequency soundwaves driving active voice feed
                    val driveVal = amplitude.coerceAtLeast(0.08f)
                    drawSassySinusWave(
                        amplitude = driveVal * 0.7f,
                        color = Color(0xFFFF007F),     // Glowing hot pink
                        wavesCount = 2.2f,
                        speedOffset = waveOffset1,
                        strokeWidth = 7f
                    )
                    drawSassySinusWave(
                        amplitude = driveVal * 0.5f,
                        color = Color(0x9FFFC107),     // Soft neon amber
                        wavesCount = 3.5f,
                        speedOffset = waveOffset2,
                        strokeWidth = 4f
                    )
                    drawSassySinusWave(
                        amplitude = driveVal * 0.42f,
                        color = Color(0x7F00E5FF),     // Transparent cyan
                        wavesCount = 1.4f,
                        speedOffset = waveOffset3,
                        strokeWidth = 4f
                    )
                }

                ZoyaState.CONNECTING -> {
                    // Concentric analytical waveform representing AI thinking loops
                    drawSassySinusWave(
                        amplitude = 0.22f,
                        color = Color(0xFF00FFB0),     // Neon teal
                        wavesCount = 4.0f,
                        speedOffset = waveOffset2,
                        strokeWidth = 5f
                    )
                    drawSassySinusWave(
                        amplitude = 0.15f,
                        color = Color(0x7F18FFFF),     // Hot cyan overlay
                        wavesCount = 5.5f,
                        speedOffset = waveOffset1,
                        strokeWidth = 3f
                    )
                }

                ZoyaState.SPEAKING -> {
                    // Harmonious wide curves representing continuous natural spoken playback
                    val speakLevel = (amplitude * 0.9f).coerceAtLeast(0.18f)
                    drawSassySinusWave(
                        amplitude = speakLevel * 0.8f,
                        color = Color(0xFFE040FB),     // Vibrant magenta-purple
                        wavesCount = 1.5f,
                        speedOffset = waveOffset3,
                        strokeWidth = 6f
                    )
                    drawSassySinusWave(
                        amplitude = speakLevel * 0.5f,
                        color = Color(0x9FC5FFF3),     // Mint neon glow
                        wavesCount = 2.0f,
                        speedOffset = waveOffset2,
                        strokeWidth = 4f
                    )
                }
            }
        }

        // Concentric decorative core rings
        Box(
            modifier = Modifier
                .size(175.dp)
                .border(1.dp, Color(0x1F00FFCC), shape = CircleShape)
        )
        Box(
            modifier = Modifier
                .size(110.dp)
                .border(1.5.dp, Color(0x3FFF007F), shape = CircleShape)
        )
    }
}

fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSassySinusWave(
    amplitude: Float,
    color: Color,
    wavesCount: Float,
    speedOffset: Float,
    strokeWidth: Float
) {
    val path = Path()
    val halfHeight = size.height / 2f
    val width = size.width
    path.moveTo(0f, halfHeight)

    for (x in 0..width.toInt() step 4) {
        val xFloat = x.toFloat()
        val ratio = xFloat / width
        // Edge dampener so the sinus wave starts and ends smoothly at 0px scale height
        val dampener = Math.sin(ratio.toDouble() * Math.PI).toFloat()
        val angle = (ratio * 2f * Math.PI.toFloat() * wavesCount) + speedOffset
        val y = halfHeight + (Math.sin(angle.toDouble()).toFloat() * amplitude * 180f * dampener)
        path.lineTo(xFloat, y)
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
    )
}

@Composable
fun TranscriptionSection(
    state: ZoyaState,
    userText: String,
    zoyaText: String
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(130.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color(0x15FFFFFF)
        ),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, Color(0x0FFFFFFF))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                // Interactive Status Badge
                StatusLabel(state = state)

                Spacer(modifier = Modifier.height(8.dp))

                // Multi-state dialogue feedback
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        state == ZoyaState.LISTENING && userText.isNotBlank() -> {
                            Text(
                                text = "\"$userText\"",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFFE2E4E9),
                                textAlign = TextAlign.Center,
                                maxLines = 3
                            )
                        }
                        state == ZoyaState.SPEAKING && zoyaText.isNotBlank() -> {
                            Text(
                                text = zoyaText,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFFFCC00), // Glowing gold sass
                                textAlign = TextAlign.Center,
                                maxLines = 3
                            )
                        }
                        state == ZoyaState.CONNECTING -> {
                            Text(
                                text = "Whispering code to satellites...",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFF9095A1),
                                modifier = Modifier.blur(0.2.dp)
                            )
                        }
                        else -> {
                            Text(
                                text = "Zoya: \"Touch that glowing orb below to wake me up, superstar!\"",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(0x9FFFFFFF),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StatusLabel(state: ZoyaState) {
    val (label, badgeColor) = when (state) {
        ZoyaState.DISCONNECTED -> "STANDBY" to Color(0xFF888888)
        ZoyaState.LISTENING -> "LISTENING TO YOU" to Color(0xFFFF007F)
        ZoyaState.CONNECTING -> "ZOYA THINKING..." to Color(0xFF00FFCC)
        ZoyaState.SPEAKING -> "ZOYA TALKING..." to Color(0xFFF1C40F)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(badgeColor, shape = CircleShape)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = badgeColor,
            letterSpacing = 1.5.sp
        )
    }
}

@Composable
fun InteractiveControlPanel(
    state: ZoyaState,
    isContinuous: Boolean,
    onContinuousToggle: () -> Unit,
    onButtonClick: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "Primary Button Pulse")
    val buttonPulseScale by infiniteTransition.animateFloat(
        initialValue =if (state == ZoyaState.LISTENING) 1.0f else 0.98f,
        targetValue = if (state == ZoyaState.LISTENING) 1.12f else 1.02f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "Orb Pulse Scaler"
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Centered Big Circular Mic Trigger
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(130.dp)
        ) {
            // Hot halo pulse around button
            Box(
                modifier = Modifier
                    .size(105.dp)
                    .scale(buttonPulseScale)
                    .blur(12.dp)
                    .background(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                when (state) {
                                    ZoyaState.LISTENING -> Color(0x60FF007F)
                                    ZoyaState.SPEAKING -> Color(0x60F1C40F)
                                    else -> Color(0x306200EE)
                                },
                                Color.Transparent
                            )
                        ),
                        shape = CircleShape
                    )
            )

            // Physical glass core touch button
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .shadow(12.dp, shape = CircleShape)
                    .clip(CircleShape)
                    .background(
                        brush = Brush.verticalGradient(
                            colors = when (state) {
                                ZoyaState.LISTENING -> listOf(Color(0xFFFF007F), Color(0xFFD8005F))
                                ZoyaState.CONNECTING -> listOf(Color(0xFF00FFCC), Color(0xFF00B09B))
                                ZoyaState.SPEAKING -> listOf(Color(0xFFF1C40F), Color(0xFFD68910))
                                else -> listOf(Color(0xFF6B11FF), Color(0xFF3300AA))
                            }
                        )
                    )
                    .clickable { onButtonClick() }
                    .testTag("center_mic_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when (state) {
                        ZoyaState.LISTENING -> Icons.Default.MicOff
                        else -> Icons.Default.Mic
                    },
                    contentDescription = "Trigger Assistant Microphone",
                    tint = Color.White,
                    modifier = Modifier.size(34.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Toggle Continuous session mode option
        Row(
            modifier = Modifier
                .fillMaxWidth(0.85f)
                .border(1.dp, Color(0x1F00FFCC), shape = RoundedCornerShape(16.dp))
                .background(Color(0x0A00FFCC), shape = RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (isContinuous) Icons.Default.VolumeUp else Icons.Default.VolumeMute,
                    contentDescription = "Speaker feedback indicator",
                    tint = Color(0xFF00FFCC),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "COMMUNICATION FLOW",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = if (isContinuous) "Continuous Session Mode Enabled" else "Push To Talk Mode Enabled",
                        fontSize = 9.sp,
                        color = Color(0xB2FFFFFF)
                    )
                }
            }

            Switch(
                checked = isContinuous,
                onCheckedChange = { onContinuousToggle() },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFF00FFCC),
                    checkedTrackColor = Color(0x2A00FFCC),
                    uncheckedThumbColor = Color(0xFF717D8C),
                    uncheckedTrackColor = Color(0x0CFFFFFF)
                ),
                modifier = Modifier.testTag("continuous_mode_switch")
            )
        }
    }
}

// Alternative custom border stroke to avoid dependency inconsistencies
@Composable
fun BorderStrokeAlternative(width: androidx.compose.ui.unit.Dp, color: Color): Modifier {
    return Modifier.border(width, color, RoundedCornerShape(20.dp))
}
