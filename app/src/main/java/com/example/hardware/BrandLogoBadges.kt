package com.example.hardware

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ManufacturerLogoBadge(
    vendorName: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp
) {
    val norm = vendorName.lowercase()
    val brandStyle = when {
        norm.contains("google") || norm.contains("pixel") || norm.contains("tensor") ->
            BrandBadgeStyle(Color(0xFF4285F4), Color(0xFF34A853), "G", BrandShape.RING)
        norm.contains("qualcomm") || norm.contains("snapdragon") || norm.contains("adreno") ->
            BrandBadgeStyle(Color(0xFFCC1F2F), Color(0xFFFF6D00), "Q", BrandShape.WAVE)
        norm.contains("samsung") || norm.contains("exynos") ->
            BrandBadgeStyle(Color(0xFF1428A0), Color(0xFF4C6EF5), "S", BrandShape.ORBIT)
        norm.contains("mediatek") || norm.contains("dimensity") || norm.contains("helio") ->
            BrandBadgeStyle(Color(0xFFF58220), Color(0xFFFFB74D), "M", BrandShape.PRISM)
        norm.contains("xiaomi") || norm.contains("redmi") || norm.contains("poco") ->
            BrandBadgeStyle(Color(0xFFFF6900), Color(0xFFFFAB40), "mi", BrandShape.SQUIRCLE)
        norm.contains("sony") || norm.contains("xperia") ->
            BrandBadgeStyle(Color(0xFF1E293B), Color(0xFF64748B), "SN", BrandShape.DIAMOND)
        norm.contains("asus") || norm.contains("rog") ->
            BrandBadgeStyle(Color(0xFF00539B), Color(0xFF38BDF8), "A", BrandShape.PRISM)
        norm.contains("oneplus") || norm.contains("oppo") || norm.contains("realme") ->
            BrandBadgeStyle(Color(0xFFEB0028), Color(0xFFFF5252), "1+", BrandShape.SQUIRCLE)
        norm.contains("motorola") || norm.contains("lenovo") ->
            BrandBadgeStyle(Color(0xFF0067B8), Color(0xFF38BDF8), "M", BrandShape.WAVE)
        norm.contains("nothing") ->
            BrandBadgeStyle(Color(0xFF111111), Color(0xFFD71921), "N", BrandShape.DOTS)
        norm.contains("arm") || norm.contains("mali") ->
            BrandBadgeStyle(Color(0xFF0091BD), Color(0xFF22D3EE), "ARM", BrandShape.RING)
        else ->
            BrandBadgeStyle(Color(0xFF0B57D0), Color(0xFF006A6A), vendorName.take(2).uppercase().ifBlank { "HW" }, BrandShape.SQUIRCLE)
    }

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = this.size.width
            val h = this.size.height
            when (brandStyle.shape) {
                BrandShape.RING -> {
                    drawCircle(color = brandStyle.primary.copy(alpha = 0.16f))
                    drawCircle(
                        color = brandStyle.primary,
                        radius = w * 0.42f,
                        style = Stroke(width = w * 0.11f, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = brandStyle.accent,
                        startAngle = -45f,
                        sweepAngle = 110f,
                        useCenter = false,
                        topLeft = Offset(w * 0.08f, h * 0.08f),
                        size = Size(w * 0.84f, h * 0.84f),
                        style = Stroke(width = w * 0.11f, cap = StrokeCap.Round)
                    )
                }
                BrandShape.WAVE -> {
                    drawRoundRect(
                        color = brandStyle.primary,
                        cornerRadius = CornerRadius(w * 0.3f, w * 0.3f)
                    )
                    val path = Path().apply {
                        moveTo(w * 0.2f, h * 0.6f)
                        quadraticTo(w * 0.42f, h * 0.25f, w * 0.6f, h * 0.55f)
                        quadraticTo(w * 0.72f, h * 0.72f, w * 0.82f, h * 0.42f)
                    }
                    drawPath(path, color = Color.White.copy(alpha = 0.35f), style = Stroke(width = w * 0.08f, cap = StrokeCap.Round))
                }
                BrandShape.ORBIT -> {
                    drawOval(
                        color = brandStyle.primary,
                        topLeft = Offset(w * 0.06f, h * 0.18f),
                        size = Size(w * 0.88f, h * 0.64f)
                    )
                }
                BrandShape.PRISM -> {
                    val p = Path().apply {
                        moveTo(w * 0.5f, h * 0.06f)
                        lineTo(w * 0.94f, h * 0.32f)
                        lineTo(w * 0.94f, h * 0.68f)
                        lineTo(w * 0.5f, h * 0.94f)
                        lineTo(w * 0.06f, h * 0.68f)
                        lineTo(w * 0.06f, h * 0.32f)
                        close()
                    }
                    drawPath(p, color = brandStyle.primary)
                }
                BrandShape.DIAMOND -> {
                    val p = Path().apply {
                        moveTo(w * 0.5f, h * 0.05f)
                        lineTo(w * 0.95f, h * 0.5f)
                        lineTo(w * 0.5f, h * 0.95f)
                        lineTo(w * 0.05f, h * 0.5f)
                        close()
                    }
                    drawPath(p, color = brandStyle.primary)
                }
                BrandShape.DOTS -> {
                    drawRoundRect(
                        color = brandStyle.primary,
                        cornerRadius = CornerRadius(w * 0.35f, w * 0.35f)
                    )
                    drawCircle(color = brandStyle.accent, radius = w * 0.09f, center = Offset(w * 0.75f, h * 0.28f))
                }
                BrandShape.SQUIRCLE -> {
                    drawRoundRect(
                        color = brandStyle.primary,
                        cornerRadius = CornerRadius(w * 0.34f, w * 0.34f)
                    )
                }
            }
        }
        Text(
            text = brandStyle.monogram,
            color = if (brandStyle.shape == BrandShape.RING) MaterialTheme.colorScheme.onSurface else Color.White,
            fontSize = if (brandStyle.monogram.length >= 3) 10.sp else 13.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

private enum class BrandShape { RING, WAVE, ORBIT, PRISM, DIAMOND, DOTS, SQUIRCLE }

private data class BrandBadgeStyle(
    val primary: Color,
    val accent: Color,
    val monogram: String,
    val shape: BrandShape
)
