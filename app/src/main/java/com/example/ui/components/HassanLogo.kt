package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CharcoalSurfaceVariant
import com.example.ui.theme.CyanHighlight
import com.example.ui.theme.DeepNavyBg
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.OutlineGlow
import com.example.ui.theme.SoftGray
import com.example.ui.theme.VioletAccent

@Composable
fun HassanAiLogo(
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(if (compact) 36.dp else 44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    Brush.linearGradient(
                        listOf(DeepNavyBg, CharcoalSurfaceVariant)
                    )
                )
                .border(
                    width = 1.2.dp,
                    brush = Brush.linearGradient(listOf(CyanHighlight, ElectricBlue, VioletAccent)),
                    shape = RoundedCornerShape(12.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(if (compact) 22.dp else 28.dp)) {
                val w = size.width
                val h = size.height
                // Outer futuristic hex ring
                val hex = Path().apply {
                    moveTo(w * 0.5f, h * 0.04f)
                    lineTo(w * 0.94f, h * 0.27f)
                    lineTo(w * 0.94f, h * 0.73f)
                    lineTo(w * 0.5f, h * 0.96f)
                    lineTo(w * 0.06f, h * 0.73f)
                    lineTo(w * 0.06f, h * 0.27f)
                    close()
                }
                drawPath(
                    path = hex,
                    brush = Brush.linearGradient(listOf(CyanHighlight, VioletAccent)),
                    style = Stroke(width = 2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                // Inner play prism
                val play = Path().apply {
                    moveTo(w * 0.37f, h * 0.28f)
                    lineTo(w * 0.72f, h * 0.5f)
                    lineTo(w * 0.37f, h * 0.72f)
                    close()
                }
                drawPath(
                    path = play,
                    brush = Brush.linearGradient(listOf(CyanHighlight, ElectricBlue))
                )
                // Neural node dots
                drawCircle(CyanHighlight, radius = 2.2f, center = Offset(w * 0.5f, h * 0.04f))
                drawCircle(VioletAccent, radius = 2.2f, center = Offset(w * 0.94f, h * 0.73f))
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "HASSAN ",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = if (compact) 16.sp else 19.sp,
                        letterSpacing = 1.2.sp
                    ),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "AI",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = if (compact) 16.sp else 19.sp,
                        letterSpacing = 1.2.sp
                    ),
                    color = CyanHighlight
                )
            }
            if (!compact) {
                Text(
                    text = "YOUTUBE AUTOMATION STUDIO",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.5.sp,
                        letterSpacing = 1.4.sp
                    ),
                    color = SoftGray
                )
            }
        }
    }
}

@Composable
fun GlowSurfaceCard(
    modifier: Modifier = Modifier,
    accentColor: Color = OutlineGlow,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        CharcoalSurfaceVariant.copy(alpha = 0.95f),
                        DeepNavyBg.copy(alpha = 0.92f)
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(accentColor.copy(alpha = 0.65f), OutlineGlow.copy(alpha = 0.4f))
                ),
                shape = RoundedCornerShape(18.dp)
            )
            .padding(16.dp)
    ) {
        content()
    }
}

@Composable
fun StatusPill(
    label: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.55f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = color
        )
    }
}
