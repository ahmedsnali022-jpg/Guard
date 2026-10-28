package app.gedachtgemacht.riegel.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Wortmarke "riegel." mit farbigem Punkt. */
@Composable
fun Wordmark(text: String, size: Int = 34) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            text = text,
            color = TextMain,
            fontFamily = Mono,
            fontWeight = FontWeight.Medium,
            fontSize = size.sp,
        )
        Text(
            text = ".",
            color = Accent,
            fontFamily = Mono,
            fontWeight = FontWeight.Medium,
            fontSize = size.sp,
        )
    }
}

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = Surface1,
        border = BorderStroke(1.dp, Line),
    ) {
        Column(Modifier.padding(16.dp), content = { content() })
    }
}

@Composable
fun SectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        color = TextDim,
        fontFamily = Mono,
        fontSize = 11.sp,
        letterSpacing = 2.sp,
    )
}

/** Kleiner Status-Chip (an/aus). */
@Composable
fun StatusChip(text: String, on: Boolean) {
    val fg = if (on) Good else TextDim
    Box(
        Modifier
            .background(if (on) Good.copy(alpha = 0.12f) else Surface2, RoundedCornerShape(99.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(text, color = fg, fontFamily = Mono, fontSize = 12.sp)
    }
}

@Composable
fun KeyValueRow(label: String, value: String, valueColor: androidx.compose.ui.graphics.Color = TextMain) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = TextDim, fontFamily = Sans, fontSize = 14.sp)
        Text(value, color = valueColor, fontFamily = Mono, fontSize = 14.sp)
    }
}
