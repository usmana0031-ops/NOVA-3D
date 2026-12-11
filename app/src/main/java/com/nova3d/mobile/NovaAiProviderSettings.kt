package com.nova3d.mobile

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class NovaAiProviderConfig(val endpoint: String, val model: String, val encryptedKey: String)

internal fun novaChatCompletionsUrl(endpoint: String): String {
    val normalized = endpoint.trim().removeSuffix("/")
    require(normalized.startsWith("https://", ignoreCase = true)) { "Only HTTPS provider endpoints are supported." }
    return when {
        normalized.endsWith("/chat/completions") -> normalized
        normalized.endsWith("/v1") -> "$normalized/chat/completions"
        else -> "$normalized/v1/chat/completions"
    }
}

/** API credentials are encrypted with an Android Keystore AES-GCM key; only the ciphertext is stored in preferences. */
internal object NovaAiProviderVault {
    private const val PREFS = "nova_ai_provider"
    private const val ALIAS = "nova3d.ai.provider.key.v1"

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
    }

    private fun decrypt(value: String): String {
        val payload = Base64.decode(value, Base64.NO_WRAP)
        require(payload.size > 12) { "Stored provider key is invalid." }
        val iv = payload.copyOfRange(0, 12)
        val encrypted = payload.copyOfRange(12, payload.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(encrypted), Charsets.UTF_8)
    }

    fun save(context: Context, endpoint: String, model: String, apiKey: String) {
        require(endpoint.startsWith("https://", ignoreCase = true)) { "Use an HTTPS endpoint so the API key is not sent over an unencrypted connection." }
        require(model.isNotBlank()) { "Enter a model name." }
        require(apiKey.isNotBlank()) { "Enter an API key." }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("endpoint", endpoint.trim())
            .putString("model", model.trim())
            .putString("key", encrypt(apiKey.trim()))
            .apply()
    }

    fun load(context: Context): NovaAiProviderConfig? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val endpoint = prefs.getString("endpoint", null) ?: return null
        val model = prefs.getString("model", null) ?: return null
        val encrypted = prefs.getString("key", null) ?: return null
        return NovaAiProviderConfig(endpoint, model, encrypted)
    }

    fun readApiKey(context: Context): String {
        val encrypted = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("key", null) ?: error("Save an API key first.")
        return decrypt(encrypted)
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        runCatching {
            KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS)
        }
    }
}

internal suspend fun generateNovaAiText(context: Context, prompt: String): String = withContext(Dispatchers.IO) {
    require(prompt.isNotBlank()) { "Enter a prompt first." }
    val config = NovaAiProviderVault.load(context) ?: error("Save provider settings first.")
    val apiKey = NovaAiProviderVault.readApiKey(context)
    val requestUrl = novaChatCompletionsUrl(config.endpoint)
    val connection = (URL(requestUrl).openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 15000
        readTimeout = 60000
        doOutput = true
        setRequestProperty("Authorization", "Bearer $apiKey")
        setRequestProperty("Content-Type", "application/json")
        setRequestProperty("Accept", "application/json")
    }
    try {
        val body = JSONObject()
            .put("model", config.model)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
            .put("max_tokens", 900)
        connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) error("Provider returned HTTP $code: $response".take(500))
        JSONObject(response).optJSONArray("choices")?.optJSONObject(0)
            ?.optJSONObject("message")?.optString("content")
            ?.takeIf { it.isNotBlank() }
            ?: error("Provider returned no text content.")
    } finally {
        connection.disconnect()
    }
}

internal suspend fun testNovaAiProviderConnection(context: Context): String = withContext(Dispatchers.IO) {
    val config = NovaAiProviderVault.load(context) ?: error("Save provider settings first.")
    val apiKey = NovaAiProviderVault.readApiKey(context)
    val requestUrl = novaChatCompletionsUrl(config.endpoint)
    val connection = (URL(requestUrl).openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 15000
        readTimeout = 30000
        doOutput = true
        setRequestProperty("Authorization", "Bearer $apiKey")
        setRequestProperty("Content-Type", "application/json")
        setRequestProperty("Accept", "application/json")
    }
    try {
        val body = JSONObject()
            .put("model", config.model)
            .put("messages", JSONArray().put(JSONObject()
                .put("role", "user")
                .put("content", "Reply with exactly: NOVA 3D connection successful")))
            .put("max_tokens", 40)
        connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) {
            val detail = runCatching { JSONObject(response).optString("error", response) }.getOrDefault(response)
            error("Provider returned HTTP $code: $detail".take(500))
        }
        val json = JSONObject(response)
        val content = json.optJSONArray("choices")?.optJSONObject(0)
            ?.optJSONObject("message")?.optString("content").orEmpty()
        require(content.isNotBlank()) { "Provider responded, but no text content was returned. Check that this is an OpenAI-compatible chat-completions endpoint." }
        "Connected successfully • model: ${config.model} • response: ${content.take(120)}"
    } finally {
        connection.disconnect()
    }
}

@Composable
internal fun NovaAiProviderSettingsScreen(onGenerateScene: (String) -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved = remember { NovaAiProviderVault.load(context) }
    var endpoint by remember { mutableStateOf(saved?.endpoint ?: "https://api.openai.com/v1/chat/completions") }
    var model by remember { mutableStateOf(saved?.model ?: "") }
    var apiKey by remember { mutableStateOf("") }
    var hasSavedKey by remember { mutableStateOf(saved != null) }
    var status by remember { mutableStateOf(if (saved != null) "Encrypted provider settings found. Enter the API key again only if you want to replace it." else "No remote provider configured. Offline scene generation remains available.") }
    var busy by remember { mutableStateOf(false) }
    var prompt by remember { mutableStateOf("Return one concise 3D scene-generation prompt under 200 characters, with a clear subject, environment and mood. No explanation. Create a futuristic city at night.") }
    var generatedText by remember { mutableStateOf("") }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("REMOTE AI PROVIDER", style = MaterialTheme.typography.titleLarge)
        Text("Configure an OpenAI-compatible chat-completions service. Credentials are encrypted using Android Keystore on this device.", style = MaterialTheme.typography.bodySmall)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(endpoint, { endpoint = it }, Modifier.fillMaxWidth(), label = { Text("HTTPS API endpoint") }, singleLine = true)
                OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), label = { Text("Model name") }, singleLine = true)
                OutlinedTextField(apiKey, { apiKey = it }, Modifier.fillMaxWidth(), label = { Text(if (hasSavedKey) "New API key (leave blank to keep saved key)" else "API key") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = !busy && endpoint.startsWith("https://", true) && model.isNotBlank() && (apiKey.isNotBlank() || hasSavedKey),
                        onClick = {
                            runCatching {
                                if (apiKey.isNotBlank()) NovaAiProviderVault.save(context, endpoint, model, apiKey)
                                else {
                                    val old = NovaAiProviderVault.load(context) ?: error("Enter an API key.")
                                    NovaAiProviderVault.save(context, endpoint, model, NovaAiProviderVault.readApiKey(context))
                                }
                            }.onSuccess {
                                apiKey = ""
                                hasSavedKey = true
                                status = "Provider settings saved securely on this device."
                            }.onFailure { status = "Save failed: ${it.message}" }
                        }
                    ) { Text("Save securely") }
                    OutlinedButton(
                        enabled = !busy && hasSavedKey,
                        onClick = {
                            busy = true
                            status = "Testing provider connection…"
                            scope.launch {
                                status = runCatching { testNovaAiProviderConnection(context) }
                                    .getOrElse { "Connection failed: ${it.message}" }
                                busy = false
                            }
                        }
                    ) { Text(if (busy) "Testing…" else "Test connection") }
                }
                OutlinedButton(
                    enabled = !busy && hasSavedKey,
                    onClick = {
                        NovaAiProviderVault.clear(context)
                        endpoint = "https://api.openai.com/v1/chat/completions"
                        model = ""
                        apiKey = ""
                        hasSavedKey = false
                        status = "Saved provider credentials cleared from this device."
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Remove saved credentials") }
            }
        }
        Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("AI SCENE BRIEF", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(prompt, { prompt = it }, Modifier.fillMaxWidth(), label = { Text("Prompt") }, minLines = 3)
                Button(
                    enabled = !busy && hasSavedKey && prompt.isNotBlank(),
                    onClick = {
                        busy = true
                        generatedText = ""
                        status = "Generating text with the configured provider…"
                        scope.launch {
                            runCatching { generateNovaAiText(context, prompt) }
                                .onSuccess { generatedText = it; status = "AI text generation completed." }
                                .onFailure { status = "Generation failed: ${it.message}" }
                            busy = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (busy) "Working…" else "Generate scene brief") }
                if (generatedText.isNotBlank()) {
                    Text(generatedText, style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(
                        onClick = { onGenerateScene(generatedText.take(240)) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Use brief • Generate offline 3D scene") }
                }
            }
        }
        Text("This connector currently supports OpenAI-compatible text generation only. It does not claim image-to-3D, text-to-3D mesh generation, rigging or video generation unless a separate compatible provider is implemented.", style = MaterialTheme.typography.bodySmall)
    }
}
