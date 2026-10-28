package app.gedachtgemacht.riegel.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gedachtgemacht.riegel.Pin

/** Start: PIN setzen (erstes Mal) oder PIN eingeben. */
@Composable
fun LockScreen(
    pinIsSet: Boolean,
    onUnlock: (String) -> Pin.Result,
    onSetPin: (String) -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }

    fun go() {
        if (pinIsSet) {
            when (val r = onUnlock(pin)) {
                is Pin.Result.Ok, is Pin.Result.NotSet -> {}
                is Pin.Result.Wrong -> message = "Falsch. Noch ${r.left} Versuche."
                is Pin.Result.Wait -> message = "Zu viele Versuche. Warte ${r.minutes} Min."
            }
        } else {
            message = when {
                pin.length < 4 -> "Mindestens 4 Ziffern."
                pin != confirm -> "Die beiden PINs sind nicht gleich."
                else -> { onSetPin(pin); null }
            }
        }
    }

    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Wordmark("riegel", 44)
        Spacer(Modifier.height(12.dp))
        Text(
            if (pinIsSet) "PIN eingeben" else "PIN festlegen",
            color = TextDim, fontFamily = Sans, fontSize = 15.sp,
        )
        Spacer(Modifier.height(28.dp))

        OutlinedTextField(
            value = pin,
            onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) { pin = it; message = null } },
            label = { Text("PIN") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.NumberPassword,
                imeAction = if (pinIsSet) ImeAction.Done else ImeAction.Next,
            ),
            keyboardActions = KeyboardActions(onDone = { go() }),
            modifier = Modifier.fillMaxWidth(),
        )

        if (!pinIsSet) {
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = confirm,
                onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) { confirm = it; message = null } },
                label = { Text("PIN wiederholen") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { go() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        message?.let {
            Spacer(Modifier.height(16.dp))
            Text(it, color = Danger, fontFamily = Sans, fontSize = 14.sp)
        }

        Spacer(Modifier.height(24.dp))
        Button(
            onClick = { go() },
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Bg),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (pinIsSet) "Entsperren" else "Riegel einrichten", fontFamily = Mono)
        }
    }
}
