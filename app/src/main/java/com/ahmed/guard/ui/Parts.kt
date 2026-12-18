package com.ahmed.guard.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke

@Composable
fun Wordmark(text: String, size: Int = 32) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(text, color = TextMain, fontFamily = Mono, fontWeight = FontWeight.Medium, fontSize = size.sp)
        Text(".", color = Accent, fontFamily = Mono, fontWeight = FontWeight.Medium, fontSize = size.sp)
    }
}

/** Flat block: no card, no background, just padding and a hairline under it. */
@Composable
fun SectionCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        content()
    }
}

@Composable
fun FlatDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
}

/** "Apps:" style heading: large, bold, white, then a hairline. */
@Composable
fun SectionLabel(text: String) {
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 4.dp)) {
        Text(
            text = "$text:",
            color = Color.White,
            fontFamily = Sans,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            modifier = Modifier.padding(bottom = 10.dp),
        )
    }
}

@Composable
fun StatusChip(text: String, on: Boolean) {
    val fg = if (on) Good else TextDim
    Box(
        Modifier
            .background(if (on) Good.copy(alpha = 0.12f) else Surface2, RoundedCornerShape(99.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(text, color = fg, fontFamily = Mono, fontSize = 11.sp)
    }
}

@Composable
fun KeyValueRow(label: String, value: String, valueColor: Color = TextMain) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(label, color = TextDim, fontFamily = Sans, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(value, color = valueColor, fontFamily = Mono, fontSize = 13.sp, modifier = Modifier.weight(1.4f))
    }
}

/** Pill action button, like Andoff's "Apps". */
@Composable
fun SmallButton(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    val fg = if (enabled) Accent else TextDim
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(99.dp))
            .border(1.dp, if (enabled) Accent.copy(alpha = 0.6f) else Line, RoundedCornerShape(99.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = fg, fontFamily = Sans, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

/** Top bar: pale accent bar, dark title, two glyph buttons. */
@Composable
fun GuardTopBar(title: String, onLog: () -> Unit, onRules: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Bar)
            .statusBarsPadding()
            .height(56.dp)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            color = BarText,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        GlyphButton(onLog) { HistoryGlyph() }
        Spacer(Modifier.width(4.dp))
        GlyphButton(onRules) { GearGlyph() }
    }
}

@Composable
private fun GlyphButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(RoundedCornerShape(99.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun HistoryGlyph() {
    Canvas(Modifier.size(22.dp)) {
        val s = size.minDimension
        val stroke = Stroke(width = s * 0.09f)
        drawCircle(BarText, radius = s * 0.44f, center = center, style = stroke)
        drawLine(BarText, start = center, end = Offset(center.x, center.y - s * 0.24f), strokeWidth = s * 0.09f)
        drawLine(BarText, start = center, end = Offset(center.x + s * 0.20f, center.y + s * 0.10f), strokeWidth = s * 0.09f)
    }
}

@Composable
private fun GearGlyph() {
    Canvas(Modifier.size(22.dp)) {
        val s = size.minDimension
        val stroke = Stroke(width = s * 0.09f)
        drawCircle(BarText, radius = s * 0.20f, center = center, style = stroke)
        for (i in 0 until 8) {
            val a = (i * 45.0) * kotlin.math.PI / 180.0
            val r1 = s * 0.30f
            val r2 = s * 0.45f
            drawLine(
                BarText,
                start = Offset(center.x + (r1 * kotlin.math.cos(a)).toFloat(), center.y + (r1 * kotlin.math.sin(a)).toFloat()),
                end = Offset(center.x + (r2 * kotlin.math.cos(a)).toFloat(), center.y + (r2 * kotlin.math.sin(a)).toFloat()),
                strokeWidth = s * 0.09f,
            )
        }
    }
}

@Composable
fun PinField(value: String, onValueChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(it.filter { c -> c.isDigit() }.take(12)) },
        label = { Text(label) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** A free text password field: any characters, any length, with show and hide. */
@Composable
fun PasswordField(value: String, onValueChange: (String) -> Unit, label: String) {
    var visible by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value,
            onValueChange = { if (it.length <= 128) onValueChange(it) },
            label = { Text(label) },
            singleLine = true,
            visualTransformation = if (visible) {
                androidx.compose.ui.text.input.VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        TextButton(
            onClick = { visible = !visible },
            modifier = Modifier.align(Alignment.End),
        ) {
            Text(if (visible) "Hide" else "Show", fontSize = 12.sp, color = Accent)
        }
    }
}

/** Pill switch: accent when on, dark grey when off, knob slides. */
@Composable
fun PillSwitch(checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val t by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 160),
        label = "pill",
    )
    val track = androidx.compose.ui.graphics.lerp(Color(0xFF2A2A30), Accent, t)
    Box(
        Modifier
            .size(width = 48.dp, height = 28.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(if (enabled) track else track.copy(alpha = 0.4f))
            .clickable(enabled = enabled) { onChange(!checked) }
            .padding(3.dp),
    ) {
        Box(
            Modifier
                .offset(x = 20.dp * t)
                .size(22.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(if (checked) Color(0xFF07131C) else Color(0xFF9A9AA6)),
        )
    }
}

/**
 * An app's own icon, drawn at a fixed size so a row keeps its shape. A package with
 * no icon gets a plain tile of the same size rather than a hole.
 */
@Composable
fun AppIcon(pkg: String, size: androidx.compose.ui.unit.Dp = 40.dp) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val bitmap = remember(pkg) {
        runCatching {
            val drawable = ctx.packageManager.getApplicationIcon(pkg)
            val w = drawable.intrinsicWidth.takeIf { it > 0 } ?: 96
            val h = drawable.intrinsicHeight.takeIf { it > 0 } ?: 96
            val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bmp)
            drawable.setBounds(0, 0, w, h)
            drawable.draw(canvas)
            bmp.asImageBitmap()
        }.getOrNull()
    }
    val shape = RoundedCornerShape(size / 5)
    if (bitmap != null) {
        androidx.compose.foundation.Image(
            bitmap = bitmap,
            contentDescription = null,
            modifier = Modifier.size(size).clip(shape),
        )
    } else {
        Box(Modifier.size(size).clip(shape).background(Color(0xFF1B2733)))
    }
}

/** One tappable list row: title, optional state line, optional trailing control. */
@Composable
fun ListRow(
    title: String,
    subtitle: String? = null,
    titleColor: Color = Color.White,
    icon: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                AppIcon(icon)
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    title,
                    color = titleColor,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        subtitle,
                        color = TextDim,
                        fontSize = 14.sp,
                        // Long explanations wrap instead of being cut off.
                        maxLines = 4,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
            }
            trailing?.invoke()
        }
        FlatDivider()
    }
}
