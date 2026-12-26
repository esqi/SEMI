package id.aktiadi.semi.core.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import id.aktiadi.semi.core.model.isoDateToUtcPickerMillis
import id.aktiadi.semi.core.model.utcPickerMillisToIsoDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SemiDatePickerField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    clearable: Boolean = true,
    enabled: Boolean = true,
) {
    var showDialog by rememberSaveable { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }

    LaunchedEffect(interactionSource, enabled) {
        if (!enabled) return@LaunchedEffect
        interactionSource.interactions.collect { interaction ->
            if (interaction is PressInteraction.Release) {
                showDialog = true
            }
        }
    }

    OutlinedTextField(
        value = value,
        onValueChange = {},
        readOnly = true,
        singleLine = true,
        enabled = enabled,
        label = { Text(label) },
        interactionSource = interactionSource,
        trailingIcon = {
            Row {
                if (clearable && value.isNotBlank() && enabled) {
                    IconButton(onClick = { onValueChange("") }) {
                        Icon(Icons.Filled.Close, contentDescription = "Clear $label")
                    }
                }
                IconButton(
                    onClick = { if (enabled) showDialog = true },
                    enabled = enabled,
                ) {
                    Icon(Icons.Filled.DateRange, contentDescription = "Pick $label")
                }
            }
        },
        modifier = modifier.semantics {
            role = Role.Button
            onClick(label = "Pick $label") {
                if (enabled) {
                    showDialog = true
                    true
                } else {
                    false
                }
            }
        },
    )

    if (showDialog && enabled) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = isoDateToUtcPickerMillis(value),
        )
        DatePickerDialog(
            onDismissRequest = { showDialog = false },
            confirmButton = {
                TextButton(
                    enabled = datePickerState.selectedDateMillis != null,
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            onValueChange(utcPickerMillisToIsoDate(millis))
                        }
                        showDialog = false
                    },
                ) {
                    Text("Select")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) {
                    Text("Cancel")
                }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }
}
