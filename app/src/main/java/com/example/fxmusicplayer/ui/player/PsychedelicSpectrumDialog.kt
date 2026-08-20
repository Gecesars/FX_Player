package com.example.fxmusicplayer.ui.player

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MicNone
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.fxmusicplayer.playback.SpectrumFrame
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private enum class SpectrumVisualStyle(val label: String) {
    AURORA("Aurora"),
    PRISM("Prisma"),
    NEON("Neon"),
    GALAXY("Galáxia"),
    PLASMA("Plasma"),
    TUNNEL("Túnel"),
    MANDALA("Mandala"),
    LASER("Laser"),
    FLAME("Chamas"),
    OCEAN("Oceano"),
}

@Composable
internal fun PsychedelicSpectrumDialog(
    frameFlow: StateFlow<SpectrumFrame>,
    title: String,
    artist: String,
    permissionGranted: Boolean,
    onRequestPermission: () -> Unit,
    onDismiss: () -> Unit,
) {
    val frame by frameFlow.collectAsStateWithLifecycle()
    val hostView = LocalView.current
    DisposableEffect(hostView) {
        val previous = hostView.keepScreenOn
        hostView.keepScreenOn = true
        onDispose { hostView.keepScreenOn = previous }
    }
    val phaseTransition = rememberInfiniteTransition(label = "spectrum-color-cycle")
    val phase by phaseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(14_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "spectrum-phase",
    )
    var selectedStyle by remember {
        mutableStateOf(SpectrumVisualStyle.AURORA)
    }
    val style = selectedStyle

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            spectrumColor(style, 0.08f, phase).copy(alpha = 0.34f),
                            Color(0xFF09051A).copy(alpha = 0.74f),
                            Color.Transparent,
                        ),
                        radius = 1_400f,
                    ),
                ),
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .semantics {
                        contentDescription = "Analisador de espectro em tempo real com 64 bandas"
                    },
            ) {
                drawPsychedelicSpectrum(frame, phase, style)
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.10f),
                    ) {
                        Icon(
                            Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.padding(11.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "FX SPECTRUM",
                            color = Color.White,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 2.sp,
                        )
                        Text(
                            "64 bandas • FFT ao vivo • offline",
                            color = Color.White.copy(alpha = 0.62f),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Fechar visualizador", tint = Color.White)
                    }
                }

                Spacer(Modifier.weight(1f))

                if (!permissionGranted) {
                    SpectrumPermissionCard(onRequestPermission)
                } else if (frame.error != null) {
                    SpectrumStatusCard(frame.error.orEmpty())
                } else if (!frame.active) {
                    SpectrumStatusCard("Conectando ao áudio do FX Player…")
                }

                Spacer(Modifier.weight(1f))

                Text(
                    title.ifBlank { "Nenhuma faixa em reprodução" },
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    artist,
                    color = Color.White.copy(alpha = 0.66f),
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    SpectrumMetric("GRAVES", frame.bass, spectrumColor(style, 0.02f, phase))
                    SpectrumMetric("MÉDIOS", frame.mids, spectrumColor(style, 0.45f, phase))
                    SpectrumMetric("AGUDOS", frame.treble, spectrumColor(style, 0.80f, phase))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SpectrumVisualStyle.entries.forEach { candidate ->
                        FilterChip(
                            selected = candidate == selectedStyle,
                            onClick = { selectedStyle = candidate },
                            label = { Text(candidate.label) },
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.White.copy(alpha = 0.08f),
                    ) {
                        Text(
                            buildString {
                                append(frame.captureSize.takeIf { it > 0 }?.let { "FFT $it" } ?: "FFT")
                                frame.samplingRateHz.takeIf { it > 0 }?.let { append(" • ${it / 1_000} kHz") }
                            },
                            color = Color.White.copy(alpha = 0.72f),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpectrumPermissionCard(onRequestPermission: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = Color(0xFF171027).copy(alpha = 0.94f),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                Icons.Rounded.MicNone,
                contentDescription = null,
                tint = Color(0xFF8EF8FF),
                modifier = Modifier.size(36.dp),
            )
            Text(
                "Permitir análise do áudio",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                "O Android chama esta autorização de microfone, mas o FX Player usa apenas a FFT " +
                    "de baixa resolução da própria sessão de reprodução. Nada é gravado ou enviado.",
                color = Color.White.copy(alpha = 0.72f),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(vertical = 10.dp),
            )
            Button(onClick = onRequestPermission) { Text("Ativar espectro") }
        }
    }
}

@Composable
private fun SpectrumStatusCard(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = Color.Black.copy(alpha = 0.58f),
    ) {
        Text(
            message,
            color = Color.White.copy(alpha = 0.82f),
            modifier = Modifier.padding(16.dp),
        )
    }
}

@Composable
private fun SpectrumMetric(label: String, value: Float, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            "${(value.coerceIn(0f, 1f) * 100).toInt()}%",
            color = color,
            fontWeight = FontWeight.Black,
            style = MaterialTheme.typography.titleLarge,
        )
        Text(label, color = Color.White.copy(alpha = 0.54f), style = MaterialTheme.typography.labelSmall)
    }
}

private fun DrawScope.drawPsychedelicSpectrum(
    frame: SpectrumFrame,
    phase: Float,
    style: SpectrumVisualStyle,
) {
    val bands = frame.bands.ifEmpty { List(SpectrumFrame.DEFAULT_BAND_COUNT) { 0f } }
    val center = Offset(size.width / 2f, size.height * 0.39f)
    val minimumDimension = min(size.width, size.height)
    when (style) {
        SpectrumVisualStyle.AURORA -> drawAurora(bands, center, minimumDimension, phase, frame)
        SpectrumVisualStyle.PRISM -> drawPrism(bands, center, minimumDimension, phase)
        SpectrumVisualStyle.NEON -> drawNeonMirror(bands, center, minimumDimension, phase)
        SpectrumVisualStyle.GALAXY -> drawGalaxy(bands, center, minimumDimension, phase)
        SpectrumVisualStyle.PLASMA -> drawPlasma(bands, center, minimumDimension, phase)
        SpectrumVisualStyle.TUNNEL -> drawTunnel(bands, center, minimumDimension, phase)
        SpectrumVisualStyle.MANDALA -> drawMandala(bands, center, minimumDimension, phase)
        SpectrumVisualStyle.LASER -> drawLasers(bands, center, minimumDimension, phase)
        SpectrumVisualStyle.FLAME -> drawFlames(bands, center, minimumDimension, phase)
        SpectrumVisualStyle.OCEAN -> drawOcean(bands, center, minimumDimension, phase)
    }
    drawLinearSpectrum(bands, phase, style)
}

private fun DrawScope.drawLinearSpectrum(
    bands: List<Float>,
    phase: Float,
    style: SpectrumVisualStyle,
) {
    val barAreaTop = size.height * 0.66f
    val barAreaHeight = size.height * 0.14f
    val gap = 2.2f
    val barWidth = (size.width - gap * (bands.size + 1)) / bands.size
    bands.forEachIndexed { index, level ->
        val height = 2f + level * barAreaHeight
        val left = gap + index * (barWidth + gap)
        val top = barAreaTop + barAreaHeight - height
        val color = spectrumColor(style, index / bands.size.toFloat(), phase)
        drawRoundRect(
            color = color.copy(alpha = 0.14f + level * 0.20f),
            topLeft = Offset(left - 1.5f, top - 4f),
            size = Size(barWidth + 3f, height + 8f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth, barWidth),
        )
        drawRoundRect(
            brush = Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.9f), color, color.copy(alpha = 0.25f)),
                startY = top,
                endY = top + height,
            ),
            topLeft = Offset(left, top),
            size = Size(max(1f, barWidth), height),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth, barWidth),
        )
    }
}

private fun DrawScope.drawAurora(
    bands: List<Float>,
    center: Offset,
    scale: Float,
    phase: Float,
    frame: SpectrumFrame,
) {
    val coreRadius = scale * (0.105f + frame.bass * 0.035f)
    repeat(5) { ring ->
        drawCircle(
            color = spectrumColor(SpectrumVisualStyle.AURORA, ring / 4f, phase)
                .copy(alpha = 0.10f - ring * 0.012f),
            radius = coreRadius * (1.15f + ring * 0.33f + frame.bass * 0.18f),
            center = center,
            style = Stroke(width = max(1f, 4f - ring * 0.6f)),
        )
    }
    val path = Path()
    bands.forEachIndexed { index, level ->
        val angle = -PI / 2.0 + PI * 2.0 * index / bands.size
        val innerRadius = coreRadius * 1.12f
        val outerRadius = innerRadius + scale * (0.025f + level * 0.20f)
        val start = polar(center, angle, innerRadius)
        val end = polar(center, angle, outerRadius)
        val color = spectrumColor(SpectrumVisualStyle.AURORA, index / bands.size.toFloat(), phase)
        drawLine(color.copy(alpha = 0.24f), start, end, 13f, StrokeCap.Round)
        drawLine(color, start, end, 3.2f, StrokeCap.Round)
        if (index % 4 == 0) {
            drawCircle(color.copy(alpha = 0.7f), 2f + level * 3f, polar(center, angle, outerRadius + 16f))
        }
        val point = polar(center, angle, innerRadius + level * scale * 0.16f)
        if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
    }
    path.close()
    drawPath(
        path,
        Brush.sweepGradient(
            listOf(
                spectrumColor(SpectrumVisualStyle.AURORA, 0f, phase),
                spectrumColor(SpectrumVisualStyle.AURORA, 0.5f, phase),
                spectrumColor(SpectrumVisualStyle.AURORA, 1f, phase),
            ),
            center,
        ),
        style = Stroke(2.4f),
    )
}

private fun DrawScope.drawPrism(bands: List<Float>, center: Offset, scale: Float, phase: Float) {
    repeat(7) { layer ->
        val sides = if (layer % 2 == 0) 3 else 6
        val path = Path()
        repeat(sides) { side ->
            val band = bands[(side * bands.size / sides + layer * 5) % bands.size]
            val angle = -PI / 2 + PI * 2 * side / sides + layer * 0.09 + phase / 1_800f
            val radius = scale * (0.08f + layer * 0.027f + band * 0.09f)
            val point = polar(center, angle, radius)
            if (side == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
        }
        path.close()
        val color = spectrumColor(SpectrumVisualStyle.PRISM, layer / 7f, phase)
        drawPath(path, color.copy(alpha = 0.10f), style = Stroke(12f - layer))
        drawPath(path, color.copy(alpha = 0.86f), style = Stroke(2.2f))
    }
}

private fun DrawScope.drawNeonMirror(bands: List<Float>, center: Offset, scale: Float, phase: Float) {
    val availableWidth = scale * 0.72f
    val step = availableWidth / (bands.size / 2)
    bands.take(bands.size / 2).forEachIndexed { index, level ->
        val x = center.x - availableWidth / 2f + index * step
        val height = scale * (0.018f + level * 0.19f)
        val color = spectrumColor(SpectrumVisualStyle.NEON, index / (bands.size / 2f), phase)
        drawLine(color.copy(alpha = 0.18f), Offset(x, center.y - height), Offset(x, center.y + height), 15f)
        drawLine(color, Offset(x, center.y - height), Offset(x, center.y + height), 3f, StrokeCap.Round)
    }
    drawLine(Color.White.copy(alpha = 0.65f), Offset(center.x - availableWidth / 2, center.y), Offset(center.x + availableWidth / 2, center.y), 1.5f)
}

private fun DrawScope.drawGalaxy(bands: List<Float>, center: Offset, scale: Float, phase: Float) {
    bands.forEachIndexed { index, level ->
        val progress = index / bands.lastIndex.toFloat()
        val angle = progress * PI * 7.0 + phase / 90f
        val radius = scale * (0.025f + progress * 0.26f + level * 0.035f)
        val point = polar(center, angle, radius)
        val color = spectrumColor(SpectrumVisualStyle.GALAXY, progress, phase)
        drawCircle(color.copy(alpha = 0.18f), 7f + level * 11f, point)
        drawCircle(color, 1.8f + level * 4.5f, point)
        if (index % 3 == 0) drawLine(color.copy(alpha = 0.35f), center, point, 1f)
    }
    drawCircle(
        Brush.radialGradient(listOf(Color.White.copy(alpha = 0.7f), Color(0xFF7A3CFF).copy(alpha = 0.25f), Color.Transparent), center, scale * 0.12f),
        scale * 0.12f,
        center,
    )
}

private fun DrawScope.drawPlasma(bands: List<Float>, center: Offset, scale: Float, phase: Float) {
    repeat(6) { layer ->
        val path = Path()
        bands.forEachIndexed { index, level ->
            val angle = PI * 2.0 * index / bands.size
            val pulse = sin(angle * (2 + layer) + phase / 45f).toFloat() * scale * 0.012f
            val radius = scale * (0.07f + layer * 0.027f + level * 0.075f) + pulse
            val point = polar(center, angle, radius)
            if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
        }
        path.close()
        val color = spectrumColor(SpectrumVisualStyle.PLASMA, layer / 6f, phase)
        drawPath(path, color.copy(alpha = 0.045f + layer * 0.012f))
        drawPath(path, color.copy(alpha = 0.72f), style = Stroke(1.8f + layer * 0.25f))
    }
}

private fun DrawScope.drawTunnel(bands: List<Float>, center: Offset, scale: Float, phase: Float) {
    repeat(10) { ring ->
        val path = Path()
        val offset = ((phase / 12f).toInt() + ring * 4) % bands.size
        bands.indices.step(2).forEachIndexed { pointIndex, index ->
            val level = bands[(index + offset) % bands.size]
            val angle = PI * 2.0 * pointIndex / (bands.size / 2)
            val radius = scale * (0.035f + ring * 0.025f + level * 0.025f)
            val point = polar(center, angle, radius)
            if (pointIndex == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
        }
        path.close()
        val color = spectrumColor(SpectrumVisualStyle.TUNNEL, ring / 10f, phase)
        drawPath(path, color.copy(alpha = 0.22f + ring * 0.045f), style = Stroke(1.5f + ring * 0.18f))
    }
}

private fun DrawScope.drawMandala(bands: List<Float>, center: Offset, scale: Float, phase: Float) {
    repeat(24) { petal ->
        val angle = PI * 2.0 * petal / 24 + phase / 2_400f
        val level = bands[(petal * bands.size / 24) % bands.size]
        val inner = polar(center, angle - 0.09, scale * 0.07f)
        val tip = polar(center, angle, scale * (0.14f + level * 0.16f))
        val outer = polar(center, angle + 0.09, scale * 0.07f)
        val path = Path().apply {
            moveTo(inner.x, inner.y)
            lineTo(tip.x, tip.y)
            lineTo(outer.x, outer.y)
            close()
        }
        val color = spectrumColor(SpectrumVisualStyle.MANDALA, petal / 24f, phase)
        drawPath(path, color.copy(alpha = 0.08f + level * 0.20f))
        drawPath(path, color.copy(alpha = 0.75f), style = Stroke(2f))
    }
    drawCircle(Color.White.copy(alpha = 0.52f), scale * 0.055f, center, style = Stroke(2f))
}

private fun DrawScope.drawLasers(bands: List<Float>, center: Offset, scale: Float, phase: Float) {
    val origin = Offset(center.x, center.y + scale * 0.22f)
    bands.indices.step(3).forEachIndexed { beam, index ->
        val level = bands[index]
        val angle = -PI * 0.92 + PI * 0.84 * beam / (bands.size / 3f) + sin(phase / 100f + beam) * 0.04
        val end = polar(origin, angle, scale * (0.26f + level * 0.22f))
        val color = spectrumColor(SpectrumVisualStyle.LASER, index / bands.size.toFloat(), phase)
        drawLine(color.copy(alpha = 0.12f), origin, end, 17f)
        drawLine(color.copy(alpha = 0.92f), origin, end, 2.4f)
        drawCircle(Color.White.copy(alpha = level), 2f + level * 4f, end)
    }
}

private fun DrawScope.drawFlames(bands: List<Float>, center: Offset, scale: Float, phase: Float) {
    val width = scale * 0.68f
    bands.indices.step(2).forEachIndexed { flame, index ->
        val level = bands[index]
        val x = center.x - width / 2f + flame * width / (bands.size / 2f)
        val base = center.y + scale * 0.20f
        val height = scale * (0.04f + level * 0.34f)
        val path = Path().apply {
            moveTo(x, base)
            lineTo(x - 6f - level * 6f, base - height * 0.45f)
            lineTo(x + sin(phase / 32f + flame).toFloat() * 12f, base - height)
            lineTo(x + 7f + level * 5f, base - height * 0.42f)
            close()
        }
        val color = spectrumColor(SpectrumVisualStyle.FLAME, index / bands.size.toFloat(), phase)
        drawPath(path, color.copy(alpha = 0.24f + level * 0.58f))
        drawPath(path, Color(0xFFFFE8A3).copy(alpha = 0.30f + level * 0.55f), style = Stroke(1.3f))
    }
}

private fun DrawScope.drawOcean(bands: List<Float>, center: Offset, scale: Float, phase: Float) {
    repeat(7) { wave ->
        val path = Path()
        bands.forEachIndexed { index, level ->
            val x = center.x - scale * 0.38f + index / bands.lastIndex.toFloat() * scale * 0.76f
            val oscillation = sin(index * 0.38 + phase / 38f + wave).toFloat()
            val y = center.y - scale * 0.13f + wave * scale * 0.042f +
                oscillation * scale * (0.008f + level * 0.055f)
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val color = spectrumColor(SpectrumVisualStyle.OCEAN, wave / 7f, phase)
        drawPath(path, color.copy(alpha = 0.13f), style = Stroke(13f, cap = StrokeCap.Round))
        drawPath(path, color.copy(alpha = 0.86f), style = Stroke(2.2f, cap = StrokeCap.Round))
    }
}

private fun polar(center: Offset, angle: Double, radius: Float) = Offset(
    center.x + cos(angle).toFloat() * radius,
    center.y + sin(angle).toFloat() * radius,
)

private fun spectrumColor(style: SpectrumVisualStyle, position: Float, phase: Float): Color {
    val hue = when (style) {
        SpectrumVisualStyle.AURORA -> 155f + position * 155f + phase * 0.28f
        SpectrumVisualStyle.PRISM -> position * 360f + phase
        SpectrumVisualStyle.NEON -> 285f + position * 85f + phase * 0.16f
        SpectrumVisualStyle.GALAXY -> 220f + position * 115f + phase * 0.22f
        SpectrumVisualStyle.PLASMA -> 315f + position * 95f + phase * 0.35f
        SpectrumVisualStyle.TUNNEL -> 135f + position * 120f + phase * 0.20f
        SpectrumVisualStyle.MANDALA -> 35f + position * 285f + phase * 0.16f
        SpectrumVisualStyle.LASER -> position * 360f + phase * 0.45f
        SpectrumVisualStyle.FLAME -> 4f + position * 54f + phase * 0.04f
        SpectrumVisualStyle.OCEAN -> 178f + position * 70f + phase * 0.12f
    } % 360f
    val saturation = when (style) {
        SpectrumVisualStyle.AURORA -> 0.74f
        SpectrumVisualStyle.PRISM -> 0.92f
        SpectrumVisualStyle.NEON -> 0.96f
        SpectrumVisualStyle.GALAXY -> 0.78f
        SpectrumVisualStyle.PLASMA -> 0.90f
        SpectrumVisualStyle.TUNNEL -> 0.82f
        SpectrumVisualStyle.MANDALA -> 0.88f
        SpectrumVisualStyle.LASER -> 0.98f
        SpectrumVisualStyle.FLAME -> 0.92f
        SpectrumVisualStyle.OCEAN -> 0.72f
    }
    return Color.hsv(hue, saturation, 1f)
}
