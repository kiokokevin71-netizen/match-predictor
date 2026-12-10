package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.domain.stats.CalibrationBin
import com.example.ui.theme.AmberSurface
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CharcoalPanel
import com.example.ui.theme.CrimsonNegative
import com.example.ui.theme.CrimsonSurface
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueSoft
import com.example.ui.theme.ElevatedGlass
import com.example.ui.theme.EmeraldPositive
import com.example.ui.theme.EmeraldSurface
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.abs

@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    highlightBorder: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val borderBrush = if (highlightBorder != null) {
        Brush.linearGradient(listOf(highlightBorder, highlightBorder.copy(alpha = 0.45f)))
    } else {
        Brush.linearGradient(listOf(CyanAccent.copy(alpha = 0.42f), SubtleBorder, ElectricBlue.copy(alpha = 0.35f)))
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = CharcoalPanel.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, borderBrush),
        tonalElevation = 4.dp
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        listOf(ElevatedGlass.copy(alpha = 0.50f), ObsidianSurface.copy(alpha = 0.85f))
                    )
                )
                .padding(16.dp),
            content = content
        )
    }
}

@Composable
fun TerminalKpiCard(
    icon: ImageVector,
    iconTint: Color,
    value: String,
    label: String,
    sublabel: String? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = CharcoalPanel,
        border = BorderStroke(
            1.dp,
            Brush.linearGradient(listOf(iconTint.copy(alpha = 0.55f), SubtleBorder))
        )
    ) {
        Row(
            modifier = Modifier
                .background(Brush.horizontalGradient(listOf(ElevatedGlass.copy(alpha = 0.45f), ObsidianSurface)))
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(iconTint.copy(alpha = 0.14f))
                    .border(1.dp, iconTint.copy(alpha = 0.4f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = label, tint = iconTint, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!sublabel.isNullOrBlank()) {
                    Text(
                        text = sublabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = iconTint,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun MetricTile(
    label: String,
    value: String,
    sublabel: String? = null,
    accentColor: Color = CyanAccent,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                color = accentColor,
                maxLines = 1
            )
            if (!sublabel.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = sublabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun TeamCrestBadge(teamName: String, size: Dp = 36.dp) {
    val palette = listOf(
        Color(0xFFEF4444),
        Color(0xFF2979FF),
        Color(0xFF00E5FF),
        Color(0xFF10E88A),
        Color(0xFFF59E0B),
        Color(0xFFEC4899)
    )
    val idx = abs(teamName.hashCode()) % palette.size
    val ringColor = palette[idx]
    val initials = teamName.split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercaseChar().toString() }
        .ifBlank { "FC" }

    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(ElevatedGlass)
            .border(1.5.dp, ringColor, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initials,
            style = MaterialTheme.typography.labelSmall,
            color = TextPrimary,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun FormBadgePill(resultChar: Char) {
    val (bg, fg) = when (resultChar) {
        'W' -> EmeraldPositive to Color(0xFF041A11)
        'D' -> AmberWarning to Color(0xFF1F1403)
        else -> CrimsonNegative to TextPrimary
    }
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = resultChar.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun StatusBadge(status: String, modifier: Modifier = Modifier) {
    val displayLabel = when (status.uppercase()) {
        "STRONG CANDIDATE" -> "STRONG"
        "VALUE CANDIDATE" -> "VALUE"
        else -> status
    }
    val (bg, fg) = when (status.uppercase()) {
        "STRONG CANDIDATE", "STRONG", "WON", "CORROBORATED", "COMPLETED", "CONFIRMED" -> EmeraldSurface to EmeraldPositive
        "VALUE CANDIDATE", "VALUE", "VERIFIED", "MODEL_READY", "HALF_WON" -> Color(0xFF0B2C3D) to CyanAccent
        "LOW CONFIDENCE", "PARTIAL", "PUSH", "PENDING", "REVIEW OCR" -> AmberSurface to AmberWarning
        "INSUFFICIENT DATA", "NO BET", "UNAVAILABLE", "FAILED", "LOST", "HALF_LOST" -> CrimsonSurface to CrimsonNegative
        else -> ElevatedGlass to TextSecondary
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, fg.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = displayLabel,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
fun CircularProbabilityGauge(
    label: String,
    probability: Double,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val pct = (probability * 100.0).coerceIn(0.0, 100.0)
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(86.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
                val stroke = Stroke(width = 12f, cap = StrokeCap.Round)
                drawArc(
                    color = SubtleBorder.copy(alpha = 0.55f),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = stroke
                )
                drawArc(
                    brush = Brush.sweepGradient(listOf(accentColor, CyanAccent, accentColor)),
                    startAngle = -90f,
                    sweepAngle = (pct / 100.0).toFloat() * 360f,
                    useCenter = false,
                    style = stroke
                )
            }
            Text(
                text = "${"%.1f".format(Locale.US, pct)}%",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
    }
}

@Composable
fun DualPerformanceLineChart(
    accuracySeries: List<Double>,
    roiSeries: List<Double>,
    labels: List<String>,
    modifier: Modifier = Modifier
) {
    if (accuracySeries.isEmpty()) return
    Column(modifier = modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LegendDot(color = ElectricBlue, label = "Accuracy")
            LegendDot(color = EmeraldPositive, label = "ROI")
        }
        Spacer(Modifier.height(8.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(ObsidianSurface)
                .padding(14.dp)
        ) {
            val w = size.width
            val h = size.height
            listOf(0.25f, 0.50f, 0.75f).forEach { frac ->
                val y = h * (1f - frac)
                drawLine(SubtleBorder, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
            }
            val n = accuracySeries.size
            fun drawSeries(values: List<Double>, color: Color) {
                if (values.size == 1) {
                    val y = h - values[0].toFloat().coerceIn(0f, 1f) * h
                    drawCircle(color, radius = 6f, center = Offset(w / 2f, y))
                    return
                }
                val path = Path()
                values.forEachIndexed { idx, v ->
                    val x = (idx.toFloat() / (n - 1).coerceAtLeast(1)) * w
                    val y = h - v.toFloat().coerceIn(0f, 1f) * h
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    drawCircle(color, radius = 5f, center = Offset(x, y))
                }
                drawPath(path, color, style = Stroke(width = 3.5f, cap = StrokeCap.Round))
            }
            drawSeries(accuracySeries, ElectricBlue)
            drawSeries(roiSeries, EmeraldPositive)
        }
        if (labels.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                labels.take(5).forEach { lbl ->
                    Text(lbl, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
            }
        }
    }
}

@Composable
fun ProbabilityVsImpliedChart(
    labels: List<String>,
    modelProbs: List<Double>,
    impliedProbs: List<Double?>,
    modifier: Modifier = Modifier
) {
    if (labels.isEmpty()) return
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LegendDot(color = CyanAccent, label = "Model Prob")
            LegendDot(color = ElectricBlue, label = "Bookie Implied")
        }
        Spacer(Modifier.height(10.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(136.dp)
        ) {
            val count = labels.size
            val groupWidth = size.width / count
            val barWidth = (groupWidth * 0.28f).coerceIn(10f, 34f)
            val chartHeight = size.height - 14f

            listOf(0.25f, 0.50f, 0.75f).forEach { frac ->
                val y = chartHeight * (1f - frac)
                drawLine(color = SubtleBorder, start = Offset(0f, y), end = Offset(size.width, y), strokeWidth = 1f)
            }

            for (i in 0 until count) {
                val cx = i * groupWidth + groupWidth / 2f
                val mp = modelProbs.getOrNull(i)?.toFloat()?.coerceIn(0f, 1f) ?: 0f
                val mHeight = chartHeight * mp
                drawRect(
                    brush = Brush.verticalGradient(listOf(CyanAccent, ElectricBlueSoft)),
                    topLeft = Offset(cx - barWidth - 3f, chartHeight - mHeight),
                    size = Size(barWidth, mHeight)
                )

                val ip = impliedProbs.getOrNull(i)?.toFloat()?.coerceIn(0f, 1f)
                if (ip != null) {
                    val iHeight = chartHeight * ip
                    drawRect(
                        color = ElectricBlue.copy(alpha = 0.75f),
                        topLeft = Offset(cx + 3f, chartHeight - iHeight),
                        size = Size(barWidth, iHeight)
                    )
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            labels.forEachIndexed { idx, lbl ->
                val mp = modelProbs.getOrNull(idx) ?: 0.0
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(lbl, style = MaterialTheme.typography.labelSmall, color = TextPrimary, maxLines = 1)
                    Text("${"%.1f".format(Locale.US, mp * 100)}%", style = MaterialTheme.typography.labelSmall, color = CyanAccent)
                }
            }
        }
    }
}

@Composable
fun ScorelineHeatmapChart(
    matrix: Array<DoubleArray>,
    homeTeam: String,
    awayTeam: String,
    modifier: Modifier = Modifier
) {
    val maxDisplay = minOf(6, matrix.size)
    val maxProb = matrix.flatMap { it.take(maxDisplay) }.maxOrNull()?.coerceAtLeast(0.01) ?: 0.15

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "Dixon-Coles Scoreline Matrix ($homeTeam rows × $awayTeam cols)",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary
        )
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(modifier = Modifier.width(24.dp))
            for (a in 0 until maxDisplay) {
                Text(text = "$a", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = TextMuted)
            }
        }
        Spacer(Modifier.height(4.dp))
        for (h in 0 until maxDisplay) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "$h", modifier = Modifier.width(24.dp), style = MaterialTheme.typography.labelSmall, color = TextMuted)
                for (a in 0 until maxDisplay) {
                    val p = matrix[h][a]
                    val intensity = (p / maxProb).toFloat().coerceIn(0.05f, 1f)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(CyanAccent.copy(alpha = 0.08f + intensity * 0.60f))
                            .border(0.5.dp, SubtleBorder, RoundedCornerShape(6.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${"%.1f".format(Locale.US, p * 100)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (intensity > 0.55f) Color(0xFF041018) else TextPrimary,
                            fontWeight = if (intensity > 0.55f) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CalibrationCurveChart(
    bins: List<CalibrationBin>,
    modifier: Modifier = Modifier
) {
    if (bins.isEmpty()) return
    Column(modifier = modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LegendDot(color = TextMuted, label = "Perfect Calibration (y=x)")
            LegendDot(color = CyanAccent, label = "Observed Frequency")
        }
        Spacer(Modifier.height(10.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .background(ObsidianSurface, RoundedCornerShape(12.dp))
                .padding(12.dp)
        ) {
            val w = size.width
            val h = size.height
            drawLine(
                color = TextMuted.copy(alpha = 0.6f),
                start = Offset(0f, h),
                end = Offset(w, 0f),
                strokeWidth = 2f
            )
            val validBins = bins.filter { it.count > 0 }.sortedBy { it.avgPredicted }
            if (validBins.isNotEmpty()) {
                val path = Path()
                validBins.forEachIndexed { idx, bin ->
                    val x = (bin.avgPredicted.toFloat().coerceIn(0f, 1f)) * w
                    val y = h - (bin.actualRate.toFloat().coerceIn(0f, 1f)) * h
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    drawCircle(color = CyanAccent, radius = 7f, center = Offset(x, y))
                }
                drawPath(path = path, color = CyanAccent, style = Stroke(width = 3f))
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            bins.forEach { b ->
                Text("${b.binLabel}\n(${b.count})", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(color))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
    }
}
