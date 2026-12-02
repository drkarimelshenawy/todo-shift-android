package com.exmore.app.cloud

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

@Composable
internal fun <T> CloudChoice(title: String, value: T, values: List<T>, label: (T) -> String, onChange: (T) -> Unit, enabled: Boolean = true) {
    var open by remember { mutableStateOf(false) }
    Text(title, style = MaterialTheme.typography.labelLarge)
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { open = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            Text(label(value))
            Spacer(Modifier.weight(1f))
            Text("▾")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            values.forEach { option ->
                DropdownMenuItem(text = { Text(label(option)) }, onClick = { open = false; onChange(option) })
            }
        }
    }
}
