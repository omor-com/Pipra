package com.pipra.browser

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.pipra.browser.ui.theme.LocalPipraColors
import com.pipra.browser.ui.theme.PipraColors
import com.pipra.browser.ui.theme.PipraIcons
import com.pipra.browser.ui.theme.PipraPalette
import com.pipra.browser.ui.theme.PipraTheme
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

private object OfflineGameAudio {
    private val executor = Executors.newSingleThreadExecutor()

    fun play(event: GameEvent, enabled: Boolean) {
        if (!enabled) return
        val (freq, ms) = when (event) {
            GameEvent.JUMP -> 520.0 to 55
            GameEvent.DOUBLE_JUMP -> 740.0 to 65
            GameEvent.DIVE -> 300.0 to 50
            GameEvent.SUGAR_COLLECTED -> 980.0 to 70
            GameEvent.SHIELD_COLLECTED -> 880.0 to 95
            GameEvent.SHIELD_USED -> 360.0 to 110
            GameEvent.MILESTONE -> 1046.0 to 120
            GameEvent.CRASH -> 180.0 to 160
        }
        executor.execute {
            runCatching {
                val sampleRate = 22050
                val count = (sampleRate * ms / 1000).coerceAtLeast(1)
                val pcm = ShortArray(count)
                for (i in 0 until count) {
                    val env = 1.0 - (i.toDouble() / count)
                    val s = sin(2.0 * PI * i * freq / sampleRate) * env * 0.28
                    pcm[i] = (s * Short.MAX_VALUE).toInt().toShort()
                }
                val bufBytes = pcm.size * 2
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(bufBytes)
                    .build()
                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep((ms + 20).toLong())
                track.release()
            }
        }
    }
}

/**
 * Chrome-Dino-inspired 100% offline "Pipra Ant Dash" arcade runner.
 * Clean minimal paper/night canvas, instant tap-to-play start right on the horizon,
 * double-jump, crouch-dive, sugar crystals, leaf shields, skins, and retro SFX.
 */
class OfflineGameActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val store = Store(this)
        setContent {
            PipraTheme(themeMode = store.themeMode) {
                val isDark = LocalPipraColors.current.isDark
                androidx.compose.runtime.SideEffect {
                    val controller = WindowCompat.getInsetsController(window, window.decorView)
                    controller.isAppearanceLightStatusBars = !isDark
                    controller.isAppearanceLightNavigationBars = !isDark
                }
                PipraAntDashScreen(
                    initialBest = store.bestGameScore,
                    initialSoundEnabled = store.gameSoundEnabled,
                    initialSkin = AntSkin.fromKey(store.gameSkinKey),
                    onBestUpdated = { score -> store.bestGameScore = score },
                    onSoundToggled = { enabled -> store.gameSoundEnabled = enabled },
                    onSkinSelected = { skin -> store.gameSkinKey = skin.key },
                    onExit = { finish() }
                )
            }
        }
    }
}

@Composable
private fun PipraAntDashScreen(
    initialBest: Int,
    initialSoundEnabled: Boolean,
    initialSkin: AntSkin,
    onBestUpdated: (Int) -> Unit,
    onSoundToggled: (Boolean) -> Unit,
    onSkinSelected: (AntSkin) -> Unit,
    onExit: () -> Unit
) {
    val palette = LocalPipraColors.current
    val haptic = LocalHapticFeedback.current
    val engine = remember(initialBest) { OfflineGameEngine(initialBest) }
    var frameTick by remember { mutableIntStateOf(0) }
    var soundEnabled by remember { mutableStateOf(initialSoundEnabled) }
    var currentSkin by remember { mutableStateOf(initialSkin) }

    fun handleEvents(events: List<GameEvent>) {
        for (ev in events) {
            OfflineGameAudio.play(ev, soundEnabled)
            when (ev) {
                GameEvent.JUMP, GameEvent.DOUBLE_JUMP, GameEvent.SUGAR_COLLECTED, GameEvent.SHIELD_COLLECTED ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                GameEvent.SHIELD_USED, GameEvent.CRASH ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                else -> Unit
            }
        }
    }

    fun triggerStartOrJump() {
        val wasStarted = engine.hasStarted
        val events = engine.startOrJump()
        if (!wasStarted && engine.hasStarted) {
            // Mirror Chrome Dino: first tap starts running AND performs the opening hop!
            handleEvents(engine.startOrJump())
        } else {
            handleEvents(events)
        }
        frameTick++
    }

    @Suppress("UNUSED_EXPRESSION")
    frameTick
    val isLoopActive = engine.hasStarted && !engine.isPaused && !engine.isGameOver

    LaunchedEffect(engine, isLoopActive) {
        if (!isLoopActive) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos == 0L) {
                    lastNanos = now
                    return@withFrameNanos
                }
                val dt = (now - lastNanos) / 1_000_000_000f
                lastNanos = now
                if (engine.hasStarted && !engine.isPaused && !engine.isGameOver) {
                    val ev = engine.step(dt, onNewBest = onBestUpdated)
                    handleEvents(ev)
                    frameTick++
                }
            }
        }
    }

    val isMilestoneActive = engine.callouts.any { it.text.endsWith("m!") }
    val scoreScale by animateFloatAsState(targetValue = if (isMilestoneActive) 1.12f else 1f, label = "scorePulse")
    val skyNightBlend = ((engine.score / 300) % 2 == 1)
    val effectiveNight = if (palette.isDark) !skyNightBlend else skyNightBlend

    val hiScoreText = remember(engine.bestScore) {
        "HI ${engine.bestScore.toString().padStart(5, '0')}"
    }
    val curScoreText = remember(engine.score) {
        engine.score.toString().padStart(5, '0')
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = PipraColors.MatteBlack,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            // 1. Clean Single-Line Top Bar (zero text wrapping, Chrome-Dino style HI + Score)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onExit,
                    modifier = Modifier.testTag("game_exit_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Exit Game",
                        tint = PipraColors.SilverPrimary
                    )
                }

                Text(
                    text = "Pipra Ant",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = PipraColors.SilverPrimary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Text(
                    text = hiScoreText,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PipraColors.SilverMuted,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(end = 8.dp)
                )

                Text(
                    text = curScoreText,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = PipraColors.SilverPrimary,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .scale(scoreScale)
                        .padding(end = 2.dp)
                        .testTag("game_score_text")
                )

                IconButton(
                    onClick = {
                        soundEnabled = !soundEnabled
                        onSoundToggled(soundEnabled)
                    },
                    modifier = Modifier.testTag("game_sound_button")
                ) {
                    Icon(
                        imageVector = if (soundEnabled) PipraIcons.VolumeUp else PipraIcons.VolumeOff,
                        contentDescription = if (soundEnabled) "Mute SFX" else "Unmute SFX",
                        tint = if (soundEnabled) PipraColors.ElectricBlueLight else PipraColors.SilverMuted
                    )
                }

                IconButton(
                    onClick = {
                        if (engine.hasStarted && !engine.isGameOver) {
                            engine.isPaused = !engine.isPaused
                            frameTick++
                        }
                    },
                    modifier = Modifier.testTag("game_pause_button")
                ) {
                    Icon(
                        imageVector = if (engine.isPaused) Icons.Default.PlayArrow else PipraIcons.Pause,
                        contentDescription = if (engine.isPaused) "Resume" else "Pause",
                        tint = PipraColors.SilverPrimary
                    )
                }

                IconButton(
                    onClick = {
                        engine.restart()
                        frameTick++
                    },
                    modifier = Modifier.testTag("game_restart_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Restart",
                        tint = PipraColors.SilverPrimary
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            // 2. Single-Line Scrollable Status Strip (guarantees 1.0x and badges never wrap vertically)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = PipraColors.Charcoal,
                    border = BorderStroke(1.dp, PipraColors.SilverBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "Jumps",
                            style = MaterialTheme.typography.labelMedium,
                            color = PipraColors.SilverMuted,
                            maxLines = 1,
                            softWrap = false
                        )
                        val remainingJumps = (2 - engine.jumpsUsed).coerceIn(0, 2)
                        repeat(2) { idx ->
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (idx < remainingJumps) PipraColors.ElectricBlue else PipraColors.SilverBorder
                                    )
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (engine.hasShield) PipraColors.Success.copy(alpha = 0.16f) else PipraColors.Charcoal,
                    border = BorderStroke(1.dp, if (engine.hasShield) PipraColors.Success else PipraColors.SilverBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = PipraIcons.Shield,
                            contentDescription = "Leaf Shield Status",
                            tint = if (engine.hasShield) PipraColors.Success else PipraColors.SilverMuted,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (engine.hasShield) "Shield Ready" else "No Shield",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (engine.hasShield) PipraColors.Success else PipraColors.SilverMuted,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = PipraColors.Charcoal,
                    border = BorderStroke(1.dp, Color(currentSkin.accentHex)),
                    onClick = {
                        val all = AntSkin.entries
                        val next = all[(all.indexOf(currentSkin) + 1) % all.size]
                        currentSkin = next
                        onSkinSelected(next)
                    },
                    modifier = Modifier.testTag("game_skin_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color(currentSkin.accentHex))
                        )
                        Text(
                            text = currentSkin.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(currentSkin.accentHex),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = PipraColors.Charcoal,
                    border = BorderStroke(1.dp, PipraColors.SilverBorder)
                ) {
                    Text(
                        text = "Sugar ${engine.sugarCollectedCount}",
                        style = MaterialTheme.typography.labelMedium,
                        color = PipraColors.ElectricBlueLight,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = PipraColors.Charcoal,
                    border = BorderStroke(1.dp, PipraColors.SilverBorder)
                ) {
                    Text(
                        text = String.format(Locale.US, "%.1fx", engine.speedMultiplier),
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        color = PipraColors.SilverPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // 3. Open Chrome-Dino-Inspired Playfield (zero blocking startup modal)
            val canvasBorder = if (effectiveNight) Color(0xFF283044) else PipraColors.SilverBorder
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("game_canvas"),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, canvasBorder),
                color = if (effectiveNight) Color(0xFF111520) else Color.White
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(engine) {
                            detectTapGestures(onTap = {
                                if (engine.isGameOver) {
                                    engine.restart()
                                    frameTick++
                                } else if (engine.isPaused) {
                                    engine.isPaused = false
                                    frameTick++
                                } else {
                                    triggerStartOrJump()
                                }
                            })
                        }
                        .pointerInput(engine) {
                            var dragAccum = 0f
                            detectVerticalDragGestures(
                                onDragStart = { dragAccum = 0f },
                                onVerticalDrag = { _, dragAmount ->
                                    dragAccum += dragAmount
                                    if (dragAccum > 28f) {
                                        handleEvents(engine.fastDive())
                                        dragAccum = 0f
                                        frameTick++
                                    }
                                }
                            )
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        @Suppress("UNUSED_EXPRESSION")
                        frameTick
                        drawGameWorld(
                            engine = engine,
                            palette = palette,
                            nightSky = effectiveNight,
                            skin = currentSkin
                        )
                    }

                    // Milestone & pickup callouts
                    engine.callouts.forEach { callout ->
                        val alpha = (callout.life / 1.0f).coerceIn(0f, 1f)
                        Surface(
                            color = (if (callout.isAccent) PipraColors.ElectricBlue else PipraColors.Success).copy(alpha = 0.92f * alpha),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 16.dp)
                        ) {
                            Text(
                                text = callout.text,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White.copy(alpha = alpha),
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    val inkColor = if (effectiveNight) Color(0xFFE5E7EB) else Color(0xFF202124)
                    val mutedInk = if (effectiveNight) Color(0xFF9CA3AF) else Color(0xFF5F6368)

                    if (!engine.hasStarted && !engine.isGameOver) {
                        // Clean Chrome-style inline call-to-action right above the ant & horizon
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 36.dp, start = 24.dp, end = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Tap the ant to play",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = inkColor,
                                maxLines = 1,
                                softWrap = false
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Tap anywhere to double-jump · Swipe ↓ to duck",
                                style = MaterialTheme.typography.bodySmall,
                                color = mutedInk
                            )
                        }
                    } else if (engine.isPaused && !engine.isGameOver) {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (effectiveNight) Color(0xFF1A2030).copy(alpha = 0.94f) else Color.White.copy(alpha = 0.95f)
                            ),
                            border = BorderStroke(1.dp, canvasBorder),
                            modifier = Modifier.align(Alignment.Center)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "P A U S E D",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    color = inkColor
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = {
                                            engine.isPaused = false
                                            frameTick++
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = PipraColors.ElectricBlue)
                                    ) { Text("Resume") }
                                    OutlinedButton(onClick = onExit) {
                                        Text("Exit", color = inkColor)
                                    }
                                }
                            }
                        }
                    } else if (engine.isGameOver) {
                        // Chrome-style inline Game Over centered cleanly in the sky
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 34.dp, start = 20.dp, end = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = if (engine.newBestAchieved) "N E W  H I G H  S C O R E" else "G A M E  O V E R",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (engine.newBestAchieved) PipraColors.ElectricBlue else inkColor,
                                maxLines = 1,
                                softWrap = false
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Score ${engine.score} · Sugar ${engine.sugarCollectedCount} · Best ${engine.bestScore}",
                                style = MaterialTheme.typography.bodySmall,
                                color = mutedInk
                            )
                            Spacer(Modifier.height(14.dp))
                            Surface(
                                shape = CircleShape,
                                color = if (effectiveNight) Color(0xFF1F273B) else Color(0xFFF1F3F4),
                                border = BorderStroke(1.dp, canvasBorder),
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        engine.restart()
                                        frameTick++
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Play Again",
                                        tint = inkColor,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            TextButton(onClick = onExit) {
                                Text("Back to Browser", color = mutedInk)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // 4. Clean Bottom Action Bar (>=48dp touch targets, single-line labels)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        handleEvents(engine.fastDive())
                        frameTick++
                    },
                    border = BorderStroke(1.dp, PipraColors.SilverBorder),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("game_dive_button")
                ) {
                    Icon(
                        imageVector = PipraIcons.ArrowDownward,
                        contentDescription = "Duck or Fast Dive",
                        tint = PipraColors.SilverPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Dive", color = PipraColors.SilverPrimary, maxLines = 1, softWrap = false)
                }

                Button(
                    onClick = {
                        if (engine.isGameOver) {
                            engine.restart()
                            frameTick++
                        } else {
                            triggerStartOrJump()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PipraColors.ElectricBlue),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("game_jump_button")
                ) {
                    Icon(
                        imageVector = PipraIcons.ArrowUpward,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = when {
                            engine.isGameOver -> "Play Again"
                            !engine.hasStarted -> "Start / Jump"
                            else -> "Jump (2x)"
                        },
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawGameWorld(
    engine: OfflineGameEngine,
    palette: PipraPalette,
    nightSky: Boolean,
    skin: AntSkin
) {
    val groundY = size.height * 0.78f
    val densityPx = density

    // 1. Clean Chrome-Dino-style canvas backdrop (crisp white paper vs starry midnight)
    val canvasBg = if (nightSky) Color(0xFF111520) else Color(0xFFFFFFFF)
    val inkMain = if (nightSky) Color(0xFFE2E8F0) else Color(0xFF535353)
    val horizonSubtle = if (nightSky) Color(0xFF334155) else Color(0xFF9AA0A6)

    drawRect(color = canvasBg, size = size)

    // 2. Minimalist Night Stars/Crescent OR Crisp Drifting Pixel Clouds
    if (nightSky) {
        drawCircle(
            color = Color(0xFFE2E8F0).copy(alpha = 0.88f),
            radius = 12f * densityPx,
            center = Offset(size.width * 0.82f, size.height * 0.16f)
        )
        drawCircle(
            color = canvasBg,
            radius = 10f * densityPx,
            center = Offset(size.width * 0.82f + 5f * densityPx, size.height * 0.16f - 2f * densityPx)
        )
        val starOffset = engine.distanceAcc * 2.5f * densityPx
        for (i in 0 until 12) {
            val sx = (((i * 97f + 35f) * densityPx - starOffset) % size.width + size.width) % size.width
            val sy = (0.10f + (i % 4) * 0.11f) * groundY
            val twinkle = 0.35f + 0.65f * abs(sin(engine.legPhase * 0.2f + i))
            drawRect(
                color = Color.White.copy(alpha = twinkle * 0.75f),
                topLeft = Offset(sx, sy),
                size = Size(2.5f * densityPx, 2.5f * densityPx)
            )
        }
    } else {
        val cloudShift = engine.distanceAcc * 4f * densityPx
        for (c in 0 until 3) {
            val cx = (((c * 190f + 60f) * densityPx - cloudShift) % (size.width + 130f * densityPx) + (size.width + 130f * densityPx)) % (size.width + 130f * densityPx) - 65f * densityPx
            val cy = (0.16f + c * 0.11f) * groundY
            val cloudColor = Color(0xFFE5E9F0)
            drawRoundRect(
                color = cloudColor,
                topLeft = Offset(cx, cy),
                size = Size(44f * densityPx, 10f * densityPx),
                cornerRadius = CornerRadius(5f * densityPx, 5f * densityPx)
            )
            drawRoundRect(
                color = cloudColor,
                topLeft = Offset(cx + 10f * densityPx, cy - 8f * densityPx),
                size = Size(22f * densityPx, 10f * densityPx),
                cornerRadius = CornerRadius(5f * densityPx, 5f * densityPx)
            )
        }
    }

    // 3. Clean Dashed Horizon Line + Chrome-style Scrolling Ground Ticks
    drawLine(
        color = inkMain.copy(alpha = 0.78f),
        start = Offset(0f, groundY),
        end = Offset(size.width, groundY),
        strokeWidth = 2.2f * densityPx
    )

    val stride = 56f * densityPx
    val groundOffset = (engine.distanceAcc * 15f * densityPx) % stride
    var tx = -groundOffset
    while (tx < size.width) {
        drawLine(
            color = horizonSubtle.copy(alpha = 0.7f),
            start = Offset(tx, groundY + 9f * densityPx),
            end = Offset(tx + 14f * densityPx, groundY + 9f * densityPx),
            strokeWidth = 1.8f * densityPx,
            cap = StrokeCap.Round
        )
        drawRect(
            color = horizonSubtle.copy(alpha = 0.55f),
            topLeft = Offset(tx + 32f * densityPx, groundY + 17f * densityPx),
            size = Size(4f * densityPx, 2f * densityPx)
        )
        tx += stride
    }

    // 4. Collectibles (Blue Sugar Crystals & Green Leaf Shields)
    for (p in engine.pickups) {
        val cx = p.xNorm * size.width
        val bob = sin(p.bobPhase) * 4f * densityPx
        val cy = groundY - p.elevationDp * densityPx + bob
        when (p.kind) {
            PickupKind.SUGAR_DROP -> {
                drawCircle(
                    color = palette.accent.copy(alpha = 0.16f),
                    radius = 14f * densityPx,
                    center = Offset(cx, cy)
                )
                val diamond = Path().apply {
                    moveTo(cx, cy - 9f * densityPx)
                    lineTo(cx + 7f * densityPx, cy)
                    lineTo(cx, cy + 9f * densityPx)
                    lineTo(cx - 7f * densityPx, cy)
                    close()
                }
                drawPath(diamond, color = palette.accent)
            }
            PickupKind.LEAF_SHIELD -> {
                drawCircle(
                    color = palette.success.copy(alpha = 0.18f),
                    radius = 15f * densityPx,
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = palette.success,
                    radius = 9f * densityPx,
                    center = Offset(cx, cy),
                    style = Stroke(width = 2.4f * densityPx)
                )
                drawLine(
                    color = palette.success,
                    start = Offset(cx - 4f * densityPx, cy + 3f * densityPx),
                    end = Offset(cx + 4f * densityPx, cy - 4f * densityPx),
                    strokeWidth = 2.2f * densityPx,
                    cap = StrokeCap.Round
                )
            }
        }
    }

    // 5. Crisp Chrome-inspired Obstacles (Cacti/Thorns, Burrs, Winged Beetles)
    for (ob in engine.obstacles) {
        val obW = ob.widthDp * densityPx
        val obH = ob.heightDp * densityPx
        val cx = ob.xNorm * size.width
        val bottom = groundY - ob.bottomElevationDp * densityPx
        val cactusColor = if (nightSky) Color(0xFF94A3B8) else Color(0xFF535353)
        when (ob.kind) {
            ObstacleKind.SPIKY_BURR -> {
                val r = minOf(obW, obH) * 0.40f
                val cy = bottom - r - 2f * densityPx
                for (a in 0 until 8) {
                    val ang = a * (PI / 4.0)
                    drawLine(
                        color = palette.danger,
                        start = Offset(cx, cy),
                        end = Offset(
                            cx + (kotlin.math.cos(ang) * (r + 5f * densityPx)).toFloat(),
                            cy + (sin(ang) * (r + 5f * densityPx)).toFloat()
                        ),
                        strokeWidth = 2.6f * densityPx,
                        cap = StrokeCap.Round
                    )
                }
                drawCircle(palette.danger, radius = r, center = Offset(cx, cy))
            }
            ObstacleKind.TALL_TWIG -> {
                drawRoundRect(
                    color = cactusColor,
                    topLeft = Offset(cx - obW * 0.24f, bottom - obH),
                    size = Size(obW * 0.48f, obH),
                    cornerRadius = CornerRadius(3f * densityPx, 3f * densityPx)
                )
                drawRoundRect(
                    color = cactusColor,
                    topLeft = Offset(cx - obW * 0.50f, bottom - obH * 0.68f),
                    size = Size(obW * 0.28f, obH * 0.20f),
                    cornerRadius = CornerRadius(3f * densityPx, 3f * densityPx)
                )
                drawRoundRect(
                    color = cactusColor,
                    topLeft = Offset(cx + obW * 0.22f, bottom - obH * 0.52f),
                    size = Size(obW * 0.28f, obH * 0.18f),
                    cornerRadius = CornerRadius(3f * densityPx, 3f * densityPx)
                )
            }
            ObstacleKind.SWOOPING_BEETLE -> {
                val cy = bottom - obH * 0.5f
                val wingFlap = sin(ob.wingPhase) * 7f * densityPx
                drawOval(
                    color = inkMain.copy(alpha = 0.65f),
                    topLeft = Offset(cx - 4f * densityPx, cy - 12f * densityPx - wingFlap * 0.4f),
                    size = Size(13f * densityPx, 7f * densityPx)
                )
                drawOval(
                    color = palette.warning,
                    topLeft = Offset(cx - obW * 0.44f, cy - obH * 0.36f),
                    size = Size(obW * 0.88f, obH * 0.72f)
                )
                drawCircle(
                    color = canvasBg,
                    radius = 2.4f * densityPx,
                    center = Offset(cx - obW * 0.26f, cy - 2f * densityPx)
                )
            }
        }
    }

    // 6. Particles
    for (pt in engine.particles) {
        val alpha = (pt.life / pt.maxLife).coerceIn(0f, 1f)
        val c = when (pt.kind) {
            1 -> palette.accent.copy(alpha = alpha)
            2 -> palette.success.copy(alpha = alpha)
            3 -> palette.danger.copy(alpha = alpha)
            else -> horizonSubtle.copy(alpha = alpha * 0.7f)
        }
        drawCircle(
            color = c,
            radius = pt.sizeDp * densityPx,
            center = Offset(pt.xNorm * size.width, groundY - pt.yDp * densityPx)
        )
    }

    // 7. Pipra Ant Mascot (Chrome-Dino inspired bold silhouette + crouch pose on fast dive)
    val visibleThisFrame = engine.invulnSeconds <= 0f || ((engine.invulnSeconds * 14f).toInt() % 2 == 0)
    if (visibleThisFrame) {
        val antX = size.width * 0.17f
        val antBottomY = groundY - (engine.playerY * densityPx)
        if (engine.hasShield) {
            drawCircle(
                color = palette.success.copy(alpha = 0.16f),
                radius = 28f * densityPx,
                center = Offset(antX, antBottomY - 13f * densityPx)
            )
            drawCircle(
                color = palette.success.copy(alpha = 0.75f),
                radius = 28f * densityPx,
                center = Offset(antX, antBottomY - 13f * densityPx),
                style = Stroke(width = 2.2f * densityPx)
            )
        }
        val isDiving = engine.velocityY < -140f && engine.playerY > 1f
        val tiltDegrees = (-engine.velocityY * 0.022f).coerceIn(-16f, 18f)
        rotate(degrees = tiltDegrees, pivot = Offset(antX, antBottomY - 12f * densityPx)) {
            val effectiveBody = if (skin == AntSkin.CLASSIC) {
                if (nightSky) Color(0xFFE2E8F0) else Color(0xFF424242)
            } else {
                Color(skin.bodyHex)
            }
            val effectiveAccent = Color(skin.accentHex)
            drawPipraAnt(
                centerX = antX,
                bottomY = antBottomY,
                densityPx = densityPx,
                legPhase = engine.legPhase,
                airborne = engine.playerY > 1f,
                diving = isDiving,
                bodyColor = effectiveBody,
                accentColor = effectiveAccent
            )
        }
    }
}

private fun DrawScope.drawPipraAnt(
    centerX: Float,
    bottomY: Float,
    densityPx: Float,
    legPhase: Float,
    airborne: Boolean,
    diving: Boolean,
    bodyColor: Color,
    accentColor: Color
) {
    val heightOffset = if (diving) 9f else 12f
    val bodyY = bottomY - heightOffset * densityPx
    val stride = if (airborne) 0f else sin(legPhase) * 5.2f * densityPx

    for (i in -1..1) {
        val baseOff = i * 8f * densityPx
        val swing = if (i % 2 == 0) stride else -stride
        drawLine(
            color = bodyColor,
            start = Offset(centerX + baseOff, bodyY + 2f * densityPx),
            end = Offset(centerX + baseOff + swing - 3f * densityPx, bottomY),
            strokeWidth = 2.5f * densityPx,
            cap = StrokeCap.Round
        )
    }

    drawOval(
        color = bodyColor,
        topLeft = Offset(centerX - 18f * densityPx, bodyY - 8f * densityPx),
        size = Size(14f * densityPx, 11f * densityPx)
    )
    drawCircle(
        color = bodyColor,
        radius = 5.2f * densityPx,
        center = Offset(centerX, bodyY - 2f * densityPx)
    )
    drawCircle(
        color = bodyColor,
        radius = 6f * densityPx,
        center = Offset(centerX + 11f * densityPx, bodyY - 5f * densityPx)
    )
    drawCircle(
        color = accentColor,
        radius = 2.2f * densityPx,
        center = Offset(centerX + 13.5f * densityPx, bodyY - 6f * densityPx)
    )
    drawLine(
        color = bodyColor,
        start = Offset(centerX + 14f * densityPx, bodyY - 10f * densityPx),
        end = Offset(centerX + 20f * densityPx, bodyY - 16f * densityPx),
        strokeWidth = 2f * densityPx,
        cap = StrokeCap.Round
    )
}
