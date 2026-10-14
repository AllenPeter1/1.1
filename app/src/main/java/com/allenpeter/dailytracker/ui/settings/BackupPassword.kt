package com.allenpeter.dailytracker.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

@Composable
private fun PasswordField(value: String, onChange: (String) -> Unit, label: String, isError: Boolean = false, supporting: String? = null) {
    var show by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.take(64)) },
        label = { Text(label) },
        singleLine = true,
        isError = isError,
        supportingText = supporting?.let { { Text(it) } },
        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            IconButton(onClick = { show = !show }) {
                Icon(if (show) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = if (show) "Hide password" else "Show password")
            }
        },
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Turn backup protection on, change the password, or turn it off. */
@Composable
fun BackupPasswordDialog(hasPassword: Boolean, onDismiss: () -> Unit, onSave: (String?) -> Unit) {
    var pw by rememberSaveable { mutableStateOf("") }
    var again by rememberSaveable { mutableStateOf("") }
    val tooShort = pw.isNotEmpty() && pw.length < 6
    val mismatch = again.isNotEmpty() && again != pw
    val ok = pw.length >= 6 && pw == again
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (hasPassword) "Change backup password" else "Protect backups with a password") },
        text = {
            Column {
                Text(
                    "Your backups will be locked. Only someone with this password can open them — useful if your Drive is shared " +
                        "or your phone is lost. Write it down: if you forget it, the backup can't be opened by anyone, including us.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                PasswordField(pw, { pw = it }, "Password (6+ characters)", isError = tooShort, supporting = if (tooShort) "At least 6 characters" else null)
                PasswordField(again, { again = it }, "Type it again", isError = mismatch, supporting = if (mismatch) "The passwords don't match" else null)
            }
        },
        confirmButton = { TextButton(enabled = ok, onClick = { onSave(pw) }) { Text("Save") } },
        dismissButton = {
            if (hasPassword) {
                TextButton(onClick = { onSave(null) }) { Text("Remove password", color = MaterialTheme.colorScheme.error) }
            } else {
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

/** Asked when restoring a password-protected backup. */
@Composable
fun EnterBackupPasswordDialog(wrong: Boolean, onDismiss: () -> Unit, onOpen: (String) -> Unit) {
    var pw by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Enter the backup password") },
        text = {
            Column {
                Text(
                    if (wrong) "That password didn't work. Check it and try again." else "This backup is protected. Type the password you chose when you protected your backups.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (wrong) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                PasswordField(pw, { pw = it }, "Password")
            }
        },
        confirmButton = { TextButton(enabled = pw.isNotEmpty(), onClick = { onOpen(pw) }) { Text("Restore") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
