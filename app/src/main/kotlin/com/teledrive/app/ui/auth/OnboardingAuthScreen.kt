package com.teledrive.app.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.teledrive.app.telegram.AuthState

@Composable
fun OnboardingAuthScreen(
  authState: AuthState,
  initialApiId: Int,
  initialApiHash: String,
  errorMessage: String? = null,
  isBusy: Boolean = false,
  onStartTelegram: (Int, String) -> Unit,
  onSubmitPhone: (String) -> Unit,
  onSubmitCode: (String) -> Unit,
  onSubmitPassword: (String) -> Unit,
  onEnterDemoMode: () -> Unit,
) {
  var apiIdText by remember(initialApiId) {
    mutableStateOf(if (initialApiId > 0) initialApiId.toString() else "")
  }
  var apiHashText by remember(initialApiHash) { mutableStateOf(initialApiHash) }
  var phoneText by remember { mutableStateOf("+") }
  var codeText by remember { mutableStateOf("") }
  var passwordText by remember { mutableStateOf("") }
  var localError by remember { mutableStateOf<String?>(null) }

  Column(
    modifier =
      Modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(24.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Icon(
      imageVector = Icons.Rounded.CloudDone,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.primary,
      modifier = Modifier.size(64.dp),
    )

    Text(
      text = "TeleDrive Vault",
      style = MaterialTheme.typography.headlineMedium,
      fontWeight = FontWeight.Bold,
    )
    Text(
      text = "Unlimited encrypted Telegram cloud drive with parent-child folders, max-speed streaming, and public/private sharing.",
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      FeatureChip(icon = Icons.Rounded.Lock, label = "AES-256-GCM", modifier = Modifier.weight(1f))
      FeatureChip(icon = Icons.Rounded.Speed, label = "No Speed Cap", modifier = Modifier.weight(1f))
    }

    Card(
      modifier = Modifier.fillMaxWidth(),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
      Column(
        modifier = Modifier.padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        if (!errorMessage.isNullOrBlank()) {
          Text(
            text = errorMessage,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
          )
        }

        when (authState) {
          is AuthState.NeedsApiKeys, is AuthState.Error -> {
            if (authState is AuthState.Error) {
              Text(
                text = authState.message,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
              )
              if (initialApiId > 0 && initialApiHash.isNotBlank()) {
                Button(
                  onClick = { onStartTelegram(initialApiId, initialApiHash) },
                  enabled = !isBusy,
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text("Retry Connection")
                }
              }
            }
            Text(
              text = "Connect Your Telegram Account",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = "Get your personal API ID & API Hash from my.telegram.org/apps. Stored encrypted inside Android Keystore.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
              value = apiIdText,
              onValueChange = { apiIdText = it.filter { ch -> ch.isDigit() } },
              label = { Text("Telegram API ID") },
              singleLine = true,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
              value = apiHashText,
              onValueChange = { apiHashText = it.trim() },
              label = { Text("Telegram API Hash") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
            localError?.let {
              Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Button(
              onClick = {
                val parsedId = apiIdText.toIntOrNull()
                if (parsedId == null || parsedId <= 0 || apiHashText.length < 16) {
                  localError = "Enter a valid numeric API ID and 32-char API Hash from my.telegram.org."
                } else {
                  localError = null
                  onStartTelegram(parsedId, apiHashText)
                }
              },
              enabled = !isBusy,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text("Continue to Telegram Login")
            }
          }

          is AuthState.Connecting -> {
            Column(
              modifier = Modifier.fillMaxWidth().padding(12.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                Text(authState.step, style = MaterialTheme.typography.bodyMedium)
              }
              OutlinedButton(
                onClick = { onStartTelegram(0, "") },
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text("Edit API Keys / Cancel")
              }
            }
          }

          AuthState.WaitPhoneNumber -> {
            Text(
              text = "Step 1: Enter Phone Number",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
            )
            OutlinedTextField(
              value = phoneText,
              onValueChange = { phoneText = it },
              label = { Text("Phone Number (e.g. +15551234567)") },
              singleLine = true,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
              modifier = Modifier.fillMaxWidth(),
            )
            Button(
              onClick = { onSubmitPhone(phoneText) },
              enabled = !isBusy && phoneText.length >= 7,
              modifier = Modifier.fillMaxWidth(),
            ) {
              if (isBusy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
              else Text("Send Verification Code")
            }
          }

          is AuthState.WaitCode -> {
            Text(
              text = "Step 2: Enter Telegram Code",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
            )
            OutlinedTextField(
              value = codeText,
              onValueChange = { codeText = it.filter { ch -> ch.isDigit() } },
              label = { Text("Login Code") },
              singleLine = true,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              modifier = Modifier.fillMaxWidth(),
            )
            Button(
              onClick = { onSubmitCode(codeText) },
              enabled = !isBusy && codeText.length >= 4,
              modifier = Modifier.fillMaxWidth(),
            ) {
              if (isBusy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
              else Text("Verify Code")
            }
          }

          is AuthState.WaitPassword -> {
            Text(
              text = "Step 3: Two-Step Verification Password",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
            )
            if (authState.hint.isNotBlank()) {
              Text("Hint: ${authState.hint}", style = MaterialTheme.typography.bodySmall)
            }
            OutlinedTextField(
              value = passwordText,
              onValueChange = { passwordText = it },
              label = { Text("Cloud Password") },
              singleLine = true,
              visualTransformation = PasswordVisualTransformation(),
              modifier = Modifier.fillMaxWidth(),
            )
            Button(
              onClick = { onSubmitPassword(passwordText) },
              enabled = !isBusy && passwordText.isNotEmpty(),
              modifier = Modifier.fillMaxWidth(),
            ) {
              if (isBusy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
              else Text("Unlock Telegram Account")
            }
          }

          is AuthState.Ready, AuthState.DemoMode -> Unit
        }
      }
    }

    Spacer(modifier = Modifier.height(4.dp))

    OutlinedButton(
      onClick = onEnterDemoMode,
      modifier = Modifier.fillMaxWidth().testTag("enter_demo_mode_btn"),
    ) {
      Text("Explore Local Vault Preview (No Login Required)")
    }
  }
}

@Composable
private fun FeatureChip(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  modifier: Modifier = Modifier,
) {
  Card(
    modifier = modifier,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
      Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(18.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        fontWeight = FontWeight.Medium,
      )
    }
  }
}
