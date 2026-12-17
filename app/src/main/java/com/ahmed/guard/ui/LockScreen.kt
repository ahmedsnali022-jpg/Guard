package com.ahmed.guard.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ahmed.guard.Pin
import com.ahmed.guard.R

/** Asks for the PIN before anything inside Guard can be seen or changed. */
@Composable
fun LockScreen(onUnlock: (String) -> Pin.Result) {
    var pin by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Wordmark(stringResource(R.string.app_name))
        Column(Modifier.fillMaxWidth().padding(top = 24.dp)) {
            PinField(pin, { pin = it }, stringResource(R.string.enter_pin))
            message?.let {
                Text(it, color = Danger, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            }
            TextButton(
                onClick = {
                    when (val result = onUnlock(pin)) {
                        is Pin.Result.Ok -> message = null
                        is Pin.Result.Wrong -> message = "Wrong PIN. ${result.left} tries left."
                        is Pin.Result.Wait -> message = "Wait ${result.minutes} minutes."
                        is Pin.Result.NotSet -> message = null
                    }
                    pin = ""
                },
                modifier = Modifier.align(Alignment.End),
            ) {
                Text(stringResource(R.string.pin_save), fontFamily = Mono, fontSize = 14.sp, color = Accent)
            }
        }
    }
}
