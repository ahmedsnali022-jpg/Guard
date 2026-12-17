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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.background

@Composable
fun Wordmark(text: String, size: Int = 32) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(text, color = TextMain, fontFamily = Mono, fontWeight = FontWeight.Medium, fontSize = size.sp)
        Text(".", color = Accent, fontFamily = Mono, fontWeight = FontWeight.Medium, fontSize = size.sp)
    }
}

@Composable
fun SectionCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = Surface1,
        border = androidx.compose.foundation.BorderStroke(1.dp, Line),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            content()
        }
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

@Composable
fun SmallButton(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    TextButton(onClick = onClick, enabled = enabled) {
        Text(text, fontFamily = Mono, fontSize = 13.sp, color = if (enabled) Accent else TextDim)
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
