package com.example.rainroute.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

// Opened from the profile, the saved routes or when saving a route. Never required: Back leaves it.
@Composable
fun LoginScreen(
    errorMessage: String?,
    isLoading: Boolean,
    onLogin: (String, String) -> Unit,
    onRegister: (String, String) -> Unit,
    onBack: () -> Unit,
    showDemoHint: Boolean = false,
    modifier: Modifier = Modifier
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var signingUp by remember { mutableStateOf(false) }
    // An empty username means "not logged in" in the rest of the app, so it cannot be used.
    val canSubmit = !isLoading && username.isNotBlank() && password.isNotBlank()

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        BackButton(onBack)
        Spacer(Modifier.height(12.dp))
        Surface(Modifier.size(52.dp), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primaryContainer) {
            Box(contentAlignment = Alignment.Center) { Umbrella(true) }
        }
        Text(if (signingUp) "Create an account" else "Welcome back", style = MaterialTheme.typography.headlineSmall)
        Text("An account is optional. Log in to save routes and keep your rain setting. You can always search without one.",
            style = MaterialTheme.typography.bodyMedium)
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
            Row(Modifier.fillMaxWidth().padding(3.dp)) {
                listOf("Log in", "Sign up").forEachIndexed { index, title ->
                    val active = signingUp == (index == 1)
                    Surface(selected = active, onClick = { signingUp = index == 1 }, enabled = !isLoading,
                        modifier = Modifier.weight(1f), shape = CircleShape,
                        color = if (active) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.primaryContainer) {
                        Box(Modifier.padding(8.dp), contentAlignment = Alignment.Center) { Text(title) }
                    }
                }
            }
        }

        val fieldColors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
        )
        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("ID") },
            placeholder = { Text("Your ID") },
            shape = RoundedCornerShape(14.dp), colors = fieldColors,
            singleLine = true,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Password") },
            shape = RoundedCornerShape(14.dp), colors = fieldColors,
            visualTransformation = PasswordVisualTransformation(),
            // A password field for the keyboard too, so it does not learn or suggest passwords.
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done
            ),
            modifier = Modifier.fillMaxWidth()
        )

        if (errorMessage != null) {
            Text(errorMessage, color = MaterialTheme.colorScheme.error)
        }

        Button(
            onClick = { if (signingUp) onRegister(username, password) else onLogin(username, password) },
            enabled = canSubmit, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)
        ) {
            Text(if (isLoading) "Please wait…" else if (signingUp) "Create account" else "Log in")
        }
        Text("Your account stays on this phone. Passwords are stored only as a one-way hash, never as plain text.",
            style = MaterialTheme.typography.bodySmall)
        if (showDemoHint) Text("Demo account (sample data only): demo / 1234", style = MaterialTheme.typography.bodySmall)
    }
}
