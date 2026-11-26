package com.telestudy.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.telestudy.app.data.telegram.TdAuthState
import com.telestudy.app.ui.theme.StudioCard
import com.telestudy.app.ui.theme.StudioPrimaryButton
import com.telestudy.app.ui.theme.TeleStudyTheme

@Composable
fun TelegramAuthSection(
    authState: TdAuthState,
    authError: String?,
    onSubmitApiParameters: (Int, String) -> Unit,
    onSubmitPhone: (String) -> Unit,
    onSubmitCode: (String) -> Unit,
    onSubmitPassword: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = TeleStudyTheme.palette

    StudioCard(modifier = modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (authState) {
                is TdAuthState.Uninitialized,
                is TdAuthState.Closed -> {
                    Text(
                        text = "Inicializando sessão do Telegram...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textMuted
                    )
                }

                is TdAuthState.LoggingOut -> {
                    Text(
                        text = "Encerrando sessão do Telegram...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textMuted
                    )
                }

                is TdAuthState.WaitTdlibParameters -> {
                    var apiIdInput by remember { mutableStateOf("") }
                    var apiHashInput by remember { mutableStateOf("") }

                    Text(
                        text = "Configurar API do Telegram",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.textPrimary
                    )
                    Text(
                        text = "Informe seu API ID e API Hash obtidos em my.telegram.org. Eles ficam salvos apenas no dispositivo.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textMuted
                    )
                    OutlinedTextField(
                        value = apiIdInput,
                        onValueChange = { apiIdInput = it.filter(Char::isDigit) },
                        label = { Text("API ID") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = apiHashInput,
                        onValueChange = { apiHashInput = it.trim() },
                        label = { Text("API Hash") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    StudioPrimaryButton(
                        text = "Continuar",
                        icon = Icons.Rounded.Key,
                        onClick = {
                            onSubmitApiParameters(apiIdInput.toIntOrNull() ?: 0, apiHashInput)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                is TdAuthState.WaitPhoneNumber -> {
                    var phone by remember { mutableStateOf("") }
                    Text(
                        text = "Conectar conta Telegram",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.textPrimary
                    )
                    Text(
                        text = "Digite seu número com código do país (ex: +5511999999999).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textMuted
                    )
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("Telefone") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier.fillMaxWidth()
                    )
                    StudioPrimaryButton(
                        text = "Enviar código",
                        icon = Icons.Rounded.Phone,
                        onClick = { onSubmitPhone(phone) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                is TdAuthState.WaitCode -> {
                    var code by remember { mutableStateOf("") }
                    Text(
                        text = "Código de verificação",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.textPrimary
                    )
                    Text(
                        text = "Insira o código enviado para o seu aplicativo Telegram.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textMuted
                    )
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it },
                        label = { Text("Código") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    StudioPrimaryButton(
                        text = "Validar código",
                        icon = Icons.Rounded.Pin,
                        onClick = { onSubmitCode(code) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                is TdAuthState.WaitPassword -> {
                    var password by remember { mutableStateOf("") }
                    Text(
                        text = "Verificação em duas etapas",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.textPrimary
                    )
                    if (authState.hint.isNotBlank()) {
                        Text(
                            text = "Dica: ${authState.hint}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textMuted
                        )
                    }
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Senha 2FA") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    StudioPrimaryButton(
                        text = "Desbloquear conta",
                        icon = Icons.Rounded.Lock,
                        onClick = { onSubmitPassword(password) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                is TdAuthState.Ready -> {
                    Text(
                        text = "Conta Telegram conectada.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.accent
                    )
                }

                is TdAuthState.Error -> {
                    Text(
                        text = authState.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.danger
                    )
                }
            }

            if (!authError.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = authError,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.danger
                )
            }
        }
    }
}
