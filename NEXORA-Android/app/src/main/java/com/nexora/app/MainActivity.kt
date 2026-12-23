package com.nexora.app

import android.os.Bundle
import android.net.wifi.WifiManager
import android.content.Context
import java.net.ServerSocket
import java.net.Socket
import java.net.InetAddress
import java.net.URL
import java.net.HttpURLConnection
import java.util.UUID
import android.os.Handler
import android.os.Looper
import com.google.firebase.messaging.FirebaseMessaging
import com.google.android.gms.tasks.Tasks
import kotlin.concurrent.thread
import android.Manifest
import android.os.Build
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import coil.compose.rememberAsyncImagePainter
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import org.json.JSONArray
import org.json.JSONObject
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer


private fun postNexoraJson(baseUrl: String, route: String, payload: JSONObject): JSONObject {
    require(baseUrl.startsWith("https://", ignoreCase = true)) { "Сервер входа должен использовать HTTPS." }
    val connection = (URL(baseUrl.trimEnd('/') + route).openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 12_000
        readTimeout = 12_000
        doOutput = true
        setRequestProperty("Content-Type", "application/json")
    }
    return try {
        connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        val responseCode = connection.responseCode
        val stream = if (responseCode in 200..299) connection.inputStream else connection.errorStream
        val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        val json = runCatching { JSONObject(response) }.getOrElse { JSONObject() }
        if (responseCode !in 200..299) {
            throw IllegalStateException(when (json.optString("error")) {
                "otp_rate_limited" -> "Слишком часто. Подожди минуту и попробуй снова."
                "push_device_not_registered" -> "Push-токен устройства ещё не зарегистрирован."
                "push_delivery_not_configured", "otp_service_not_configured" -> "Сервер push-входа ещё не настроен."
                "code_invalid_or_expired" -> "Код неверный, уже использован или истёк. Запроси новый."
                else -> "Ошибка сервера входа ($responseCode)."
            })
        }
        json
    } finally {
        connection.disconnect()
    }
}

private val Bg = Color(0xFF0D0F12)
private val Panel = Color(0xFF171B20)
private val Muted = Color(0xFF929AA3)
private val Purple = Color(0xFFC6FF3D)
private val Cyan = Color(0xFF9BE7B0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { NexoraApp() }
    }
}


@Composable
private fun PhoneLoginScreen(
    phone: String, onPhoneChange: (String) -> Unit, step: String,
    code: String, onCodeChange: (String) -> Unit, localCode: String,
    error: String, pushCode: Boolean, onRequestCode: () -> Unit, onVerify: () -> Unit
) {
    Box(Modifier.fillMaxSize().background(Bg).padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Image(painter = painterResource(id = R.drawable.nexora_profile_avatar), contentDescription = "NEXORA", modifier = Modifier.size(112.dp))
            Text("NEXORA", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
            Text("ОБЩАЙСЯ БЕЗ ГРАНИЦ", color = Muted, fontSize = 10.sp, letterSpacing = 1.5.sp)
            Spacer(Modifier.height(18.dp))
            if (step == "phone") {
                Text("Введи номер телефона", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text("Номер будет показан в твоём профиле.", color = Muted, fontSize = 13.sp)
                OutlinedTextField(
                    value = phone, onValueChange = onPhoneChange, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Номер телефона", color = Color(0xFFB8C2D8)) },
                    placeholder = { Text("+49 123 456789", color = Color(0xFF8994AA)) }, singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                        cursorColor = Purple, focusedBorderColor = Purple, unfocusedBorderColor = Color(0xFF39445D),
                        focusedLabelColor = Color(0xFFD4B7FF), unfocusedLabelColor = Color(0xFFB8C2D8),
                        focusedContainerColor = Panel, unfocusedContainerColor = Panel
                    )
                )
                Button(onClick = onRequestCode, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Purple)) { Text("Получить код") }
            } else {
                Text("Подтверждение номера", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                if (pushCode) {
                    Text("Одноразовый код отправлен push-уведомлением на это устройство.", color = Color(0xFF55E6B5), fontSize = 13.sp)
                    Text("Код действует 30 минут и может быть использован только один раз.", color = Muted, fontSize = 11.sp)
                } else {
                    Text("Локальный демонстрационный код:", color = Muted, fontSize = 13.sp)
                    Text(localCode, color = Color(0xFFD4B7FF), fontSize = 34.sp, fontWeight = FontWeight.Black, letterSpacing = 8.sp)
                    Text("Демо-режим: настоящий push-вход ещё не настроен.", color = Muted, fontSize = 11.sp)
                }
                OutlinedTextField(
                    value = code, onValueChange = onCodeChange, modifier = Modifier.fillMaxWidth(),
                    label = { Text("6-значный код", color = Color(0xFFB8C2D8)) }, singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                        cursorColor = Purple, focusedBorderColor = Purple, unfocusedBorderColor = Color(0xFF39445D),
                        focusedLabelColor = Color(0xFFD4B7FF), unfocusedLabelColor = Color(0xFFB8C2D8),
                        focusedContainerColor = Panel, unfocusedContainerColor = Panel
                    )
                )
                Button(onClick = onVerify, modifier = Modifier.fillMaxWidth(), enabled = code.length == 6, colors = ButtonDefaults.buttonColors(containerColor = Purple)) { Text("Подтвердить номер") }
                TextButton(onClick = onRequestCode) { Text("Создать новый код", color = Color(0xFFD4B7FF)) }
            }
            if (error.isNotBlank()) Text(error, color = Color(0xFFFF6B82), fontSize = 12.sp)
        }
    }
}

private enum class ChatKind(val title: String) { PERSONAL("Личные"), GROUP("Группы"), CHANNEL("Каналы") }
private data class Conversation(val title: String, val preview: String, val time: String, val kind: ChatKind, val favorite: Boolean = false)
private data class LanPeer(val phone: String, val ip: String, val lastSeen: Long)

@Composable
fun NexoraApp() {
    var page by rememberSaveable { mutableStateOf("Обзор") }
    var openedConversation by remember { mutableStateOf<Conversation?>(null) }
    var filter by rememberSaveable { mutableStateOf("Все") }
    var search by rememberSaveable { mutableStateOf("") }
    var accentIndex by rememberSaveable { mutableIntStateOf(0) }
    var displayName by rememberSaveable { mutableStateOf("Мой профиль") }
    var username by rememberSaveable { mutableStateOf("@nexora_user") }
    var bio by rememberSaveable { mutableStateOf("В NEXORA — общайся без границ!") }
    var notifications by rememberSaveable { mutableStateOf(true) }
    var sounds by rememberSaveable { mutableStateOf(true) }
    var vibration by rememberSaveable { mutableStateOf(true) }
    var privateProfile by rememberSaveable { mutableStateOf(false) }
    var avatarUri by rememberSaveable { mutableStateOf("") }
    var createDialog by remember { mutableStateOf(false) }
    var createKind by remember { mutableStateOf(ChatKind.GROUP) }
    var editDialog by remember { mutableStateOf(false) }
    var addContactDialog by remember { mutableStateOf(false) }
    var newTitle by remember { mutableStateOf("") }
    var newContact by remember { mutableStateOf("") }
    var contactError by remember { mutableStateOf("") }
    var clearChatDialog by remember { mutableStateOf(false) }
    var conversations by remember { mutableStateOf(emptyList<Conversation>()) }
    var messageDraft by rememberSaveable { mutableStateOf("") }
    var queuedMessages by remember { mutableStateOf(emptyList<String>()) }
    var lanPort by rememberSaveable { mutableStateOf("8765") }
    var peerIp by rememberSaveable { mutableStateOf("") }
    var peerPort by rememberSaveable { mutableStateOf("8765") }
    var lanStatus by rememberSaveable { mutableStateOf("Сервер выключен") }
    var peerStatus by rememberSaveable { mutableStateOf("Не подключено") }
    var lanRunning by remember { mutableStateOf(false) }
    var lanPeers by remember { mutableStateOf(emptyList<LanPeer>()) }
    var preferencesLoaded by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("nexora_local", Context.MODE_PRIVATE) }
    var phoneNumber by rememberSaveable { mutableStateOf(prefs.getString("phone_number", "") ?: "") }
    var phoneVerified by rememberSaveable { mutableStateOf(prefs.getBoolean("phone_verified", false)) }
    var authStep by rememberSaveable { mutableStateOf(if (prefs.getBoolean("phone_verified", false)) "done" else "phone") }
    var localVerificationCode by rememberSaveable { mutableStateOf("") }
    var enteredVerificationCode by rememberSaveable { mutableStateOf("") }
    var authError by rememberSaveable { mutableStateOf("") }
    var authChallengeId by rememberSaveable { mutableStateOf("") }
    var pushCode by rememberSaveable { mutableStateOf(false) }
    var studioImageUri by rememberSaveable { mutableStateOf("") }
    var vaultItems by remember { mutableStateOf(emptyList<String>()) }
    var toolNotice by rememberSaveable { mutableStateOf("") }

    val localIp = remember { getLocalIpv4(context) }
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            avatarUri = uri.toString()
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    val studioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            studioImageUri = uri.toString()
            toolNotice = "Изображение открыто в Studio."
        }
    }

    val vaultPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val item = uri.toString()
            if (item !in vaultItems) vaultItems = vaultItems + item
            toolNotice = "Файл добавлен в локальный список Vault."
        }
    }

    val qrPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val result = runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val bitmap = android.graphics.BitmapFactory.decodeStream(stream)
                        ?: error("Не удалось открыть изображение.")
                    val pixels = IntArray(bitmap.width * bitmap.height)
                    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                    val source = RGBLuminanceSource(bitmap.width, bitmap.height, pixels)
                    MultiFormatReader().decode(com.google.zxing.BinaryBitmap(HybridBinarizer(source))).text
                } ?: error("Не удалось прочитать файл.")
            }
            toolNotice = result.fold(
                onSuccess = { "QR: $it" },
                onFailure = { "QR не распознан: проверь изображение и попробуй снова." }
            )
        }
    }
    LaunchedEffect(Unit) {
        runCatching {
            displayName = prefs.getString("profile_name", displayName) ?: displayName
            username = prefs.getString("profile_username", username) ?: username
            bio = prefs.getString("profile_bio", bio) ?: bio
            accentIndex = prefs.getInt("accent", accentIndex).coerceIn(0, 4)
            notifications = prefs.getBoolean("notifications", notifications)
            sounds = prefs.getBoolean("sounds", sounds)
            vibration = prefs.getBoolean("vibration", vibration)
            privateProfile = prefs.getBoolean("private_profile", privateProfile)
            avatarUri = prefs.getString("avatar_uri", avatarUri) ?: avatarUri
            lanPort = prefs.getString("lan_port", lanPort) ?: lanPort
            peerIp = prefs.getString("peer_ip", peerIp) ?: peerIp
            peerPort = prefs.getString("peer_port", peerPort) ?: peerPort
            val saved = JSONArray(prefs.getString("conversations", "[]"))
            conversations = (0 until saved.length()).mapNotNull { i -> saved.optJSONObject(i)?.let { obj ->
                Conversation(obj.optString("title"), obj.optString("preview"), obj.optString("time"), ChatKind.values().firstOrNull { it.name == obj.optString("kind") } ?: ChatKind.GROUP, obj.optBoolean("favorite"))
            } }
            studioImageUri = prefs.getString("studio_image_uri", studioImageUri) ?: studioImageUri
            val savedVault = JSONArray(prefs.getString("vault_items", "[]"))
            vaultItems = (0 until savedVault.length()).map { savedVault.optString(it) }
            val outbox = JSONArray(prefs.getString("outbox", "[]"))
            queuedMessages = (0 until outbox.length()).map { outbox.optString(it) }
        }
        preferencesLoaded = true
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(conversations, displayName, username, bio, accentIndex, notifications, sounds, vibration, privateProfile, avatarUri, queuedMessages, lanPort, peerIp, peerPort, studioImageUri, vaultItems, preferencesLoaded) {
        if (!preferencesLoaded) return@LaunchedEffect
        val chats = JSONArray()
        conversations.forEach { chat -> chats.put(JSONObject().put("title", chat.title).put("preview", chat.preview).put("time", chat.time).put("kind", chat.kind.name).put("favorite", chat.favorite)) }
        val outbox = JSONArray(); queuedMessages.forEach { outbox.put(it) }
        prefs.edit().putString("conversations", chats.toString()).putString("outbox", outbox.toString())
            .putString("profile_name", displayName).putString("profile_username", username).putString("profile_bio", bio)
            .putInt("accent", accentIndex).putBoolean("notifications", notifications).putBoolean("sounds", sounds)
            .putBoolean("vibration", vibration).putBoolean("private_profile", privateProfile).putString("avatar_uri", avatarUri)
            .putString("lan_port", lanPort).putString("peer_ip", peerIp).putString("peer_port", peerPort)
            .putString("studio_image_uri", studioImageUri).putString("vault_items", JSONArray(vaultItems).toString()).apply()
    }

    LaunchedEffect(phoneNumber, phoneVerified) {
        prefs.edit().putString("phone_number", phoneNumber).putBoolean("phone_verified", phoneVerified).apply()
    }
    LaunchedEffect(lanRunning) {
        while (lanRunning) {
            lanPeers = LocalNexoraServer.getPeers()
            kotlinx.coroutines.delay(3000)
        }
    }
    LaunchedEffect(lanRunning, phoneNumber) {
        while (lanRunning && phoneNumber.isNotBlank()) {
            val result = runCatching {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val url = URL("http://127.0.0.1:$lanPort/inbox?phone=" + java.net.URLEncoder.encode(phoneNumber, "UTF-8"))
                    val conn = url.openConnection() as HttpURLConnection
                    conn.connectTimeout = 3000; conn.readTimeout = 3000
                    val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                    conn.disconnect()
                    json
                }
            }.getOrNull()
            val messages = result?.optJSONArray("messages") ?: JSONArray()
            for (i in 0 until messages.length()) {
                val item = messages.optJSONObject(i) ?: continue
                val from = item.optString("from").ifBlank { "LAN контакт" }
                val body = item.optString("text")
                if (body.isNotBlank()) {
                    val row = "IN|$from|~|$body"
                    if (row !in queuedMessages) queuedMessages = queuedMessages + row
                }
            }
            kotlinx.coroutines.delay(2500)
        }
    }

    if (!phoneVerified) {
        PhoneLoginScreen(
            phone = phoneNumber,
            onPhoneChange = { phoneNumber = it.filter { ch -> ch.isDigit() || ch == '+' }.take(18); authError = "" },
            step = authStep, code = enteredVerificationCode,
            onCodeChange = { enteredVerificationCode = it.filter(Char::isDigit).take(6); authError = "" },
            localCode = localVerificationCode, error = authError, pushCode = pushCode,
            onRequestCode = {
                if (phoneNumber.count { it.isDigit() } < 7) {
                    authError = "Введи корректный номер телефона"
                } else if (BuildConfig.NEXORA_CLOUD_URL.isNotBlank()) {
                    authError = ""
                    thread {
                        try {
                            val pushToken = Tasks.await(FirebaseMessaging.getInstance().token)
                            val deviceId = prefs.getString("nexora_device_id", null)
                                ?: ("android_" + UUID.randomUUID().toString().replace("-", "")).also {
                                    prefs.edit().putString("nexora_device_id", it).apply()
                                }
                            postNexoraJson(BuildConfig.NEXORA_CLOUD_URL, "/v1/auth/push-token",
                                JSONObject().put("phone", phoneNumber).put("deviceId", deviceId).put("pushToken", pushToken))
                            val response = postNexoraJson(BuildConfig.NEXORA_CLOUD_URL, "/v1/auth/code/request",
                                JSONObject().put("phone", phoneNumber).put("deviceId", deviceId))
                            Handler(Looper.getMainLooper()).post {
                                authChallengeId = response.optString("challengeId")
                                pushCode = authChallengeId.isNotBlank()
                                enteredVerificationCode = ""
                                authStep = "code"
                                authError = if (pushCode) "" else "Не удалось создать push-код."
                            }
                        } catch (error: Exception) {
                            Handler(Looper.getMainLooper()).post {
                                authError = error.message ?: "Не удалось отправить push-код."
                            }
                        }
                    }
                } else {
                    localVerificationCode = "%06d".format(kotlin.random.Random.nextInt(1_000_000))
                    pushCode = false
                    enteredVerificationCode = ""; authStep = "code"
                    authError = ""
                }
            },
            onVerify = {
                if (pushCode) {
                    thread {
                        try {
                            val result = postNexoraJson(BuildConfig.NEXORA_CLOUD_URL, "/v1/auth/code/verify",
                                JSONObject().put("phone", phoneNumber).put("challengeId", authChallengeId).put("code", enteredVerificationCode))
                            Handler(Looper.getMainLooper()).post {
                                if (result.optBoolean("verified")) {
                                    phoneVerified = true; authStep = "done"; authError = ""
                                } else authError = "Не удалось подтвердить номер."
                            }
                        } catch (error: Exception) {
                            Handler(Looper.getMainLooper()).post {
                                authError = error.message ?: "Код не принят."
                            }
                        }
                    }
                } else if (enteredVerificationCode == localVerificationCode && localVerificationCode.length == 6) {
                    phoneVerified = true; authStep = "done"; authError = ""
                } else authError = "Неверный код. Попробуй ещё раз."
            }
        )
        return
    }

    val accents = listOf(Purple, Cyan, Color(0xFF00C98D), Color(0xFFFF5680), Color(0xFFFFA52F))
    val accent = accents[accentIndex]
    val visible = conversations.filter {
        (filter == "Все" || (filter == "Избранное" && it.favorite) || it.kind.title == filter) &&
            (search.isBlank() || it.title.contains(search, true) || it.preview.contains(search, true))
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = accent, onPrimary = Color(0xFF11150A), background = Bg, surface = Panel, onSurface = Color(0xFFF3F5F2))) {
        Scaffold(
            containerColor = Bg,
            bottomBar = {
                NavigationBar(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = Panel,
                    contentColor = Muted,
                    windowInsets = WindowInsets.navigationBars
                ) {
                    listOf(
                        "Обзор" to Icons.Default.Dashboard,
                        "Сообщения" to Icons.Default.ChatBubble,
                        "Контакты" to Icons.Default.People,
                        "Настройки" to Icons.Default.Settings,
                        "Профиль" to Icons.Default.Person,
                        "Инструменты" to Icons.Default.Apps
                    ).forEach { (name, icon) ->
                        NavigationBarItem(
                            selected = page == name,
                            onClick = { page = name },
                            icon = { Icon(icon, null) },
                            label = { Text(name, fontSize = 9.sp, maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(selectedIconColor = accent, selectedTextColor = accent, indicatorColor = accent.copy(alpha = .16f))
                        )
                    }
                }
            },
            floatingActionButton = {
                if (page == "Сообщения" || page == "Обзор") FloatingActionButton(
                    onClick = { createKind = ChatKind.GROUP; newTitle = ""; createDialog = true },
                    containerColor = accent, contentColor = Color(0xFF11150A), shape = CircleShape
                ) { Icon(Icons.Default.Add, "Создать") }
            }
        ) { innerPadding ->
            Column(Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 18.dp)) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (page != "Обзор") {
                        IconButton(onClick = { page = "Обзор" }) { Icon(Icons.Default.ArrowBack, "Назад", tint = Color.White) }
                    }
                    Column(Modifier.weight(1f)) {
                        Text("NEXORA", fontSize = 28.sp, fontWeight = FontWeight.Black, color = Color.White, letterSpacing = 1.4.sp)
                        Text("MESSENGER  ·  ОБЩАЙСЯ БЕЗ ГРАНИЦ", fontSize = 8.sp, letterSpacing = 1.4.sp, color = Muted)
                    }
                    Surface(
                        onClick = { page = "Настройки" },
                        color = if (lanRunning) Color(0xFF123C35) else Panel,
                        shape = RoundedCornerShape(50)
                    ) {
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Icon(Icons.Default.Wifi, null, tint = if (lanRunning) Color(0xFF55E6B5) else Muted, modifier = Modifier.size(15.dp))
                            Text(if (lanRunning) "LAN ON" else "LAN", color = if (lanRunning) Color(0xFF55E6B5) else Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.width(5.dp))
                    IconButton(onClick = { page = "Профиль" }) {
                        Image(painter = painterResource(id = R.drawable.nexora_profile_avatar), contentDescription = "Профиль NEXORA", modifier = Modifier.size(34.dp))
                    }
                }
                Spacer(Modifier.height(16.dp))
                when (page) {
                    "Обзор" -> OverviewPage(accent, displayName, conversations.size, queuedMessages.size, lanRunning, { page = "Сообщения" }, { page = "Контакты" }, { page = "Настройки" }, { page = "Профиль" }, { page = "Инструменты" })
                    "Инструменты" -> ToolsPage(
                        accent = accent,
                        studioImageUri = studioImageUri,
                        vaultItems = vaultItems,
                        notice = toolNotice,
                        onStudio = { studioPicker.launch(arrayOf("image/*")) },
                        onVault = { vaultPicker.launch(arrayOf("*/*")) },
                        onQrScan = { qrPicker.launch(arrayOf("image/*")) },
                        onShare = { page = "Настройки" },
                        onNoticeDismiss = { toolNotice = "" },
                        onVaultRemove = { item -> vaultItems = vaultItems - item }
                    )
                    "Сообщения" -> {
                        Text("Сообщения", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = search, onValueChange = { search = it }, modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("Поиск чатов и людей", color = Muted) },
                            leadingIcon = { Icon(Icons.Default.Search, null, tint = Muted) },
                            trailingIcon = { if (search.isNotEmpty()) IconButton(onClick = { search = "" }) { Icon(Icons.Default.Close, "Очистить", tint = Muted) } },
                            shape = RoundedCornerShape(17.dp), singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = accent, unfocusedBorderColor = Panel,
                                focusedContainerColor = Panel, unfocusedContainerColor = Panel,
                                focusedTextColor = Color.White, unfocusedTextColor = Color.White
                            )
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            listOf("Все", "Личные", "Группы", "Каналы", "Избранное").forEach { item ->
                                FilterChip(selected = filter == item, onClick = { filter = item }, label = { Text(item) },
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = accent.copy(alpha = .22f), selectedLabelColor = Color.White, labelColor = Muted))
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        if (visible.isEmpty()) {
                            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(Modifier.size(76.dp).background(Panel, CircleShape), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Forum, null, tint = accent, modifier = Modifier.size(34.dp))
                                    }
                                    Spacer(Modifier.height(16.dp))
                                    Text(if (search.isBlank()) "Здесь пока пусто" else "Ничего не найдено", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                                    Spacer(Modifier.height(6.dp))
                                    Text(if (search.isBlank()) "Создай группу или канал кнопкой +\nили добавь контакт." else "Попробуй изменить запрос.", color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
                                }
                            }
                        } else {
                            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 78.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                items(visible) { chat ->
                                    ConversationRow(chat, accent, onOpen = { openedConversation = chat; page = "Диалог" }) {
                                        conversations = conversations.map { if (it == chat) it.copy(favorite = !it.favorite) else it }
                                    }
                                }
                            }
                        }
                    }
                    "Диалог" -> {
                        Column(Modifier.weight(1f).fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(openedConversation?.title ?: "Чат", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                    Text(if (openedConversation?.kind == ChatKind.CHANNEL) "Канал NEXORA" else if (openedConversation?.kind == ChatKind.GROUP) "Групповой чат" else "Личный чат", color = Muted, fontSize = 12.sp)
                                }
                                IconButton(onClick = { clearChatDialog = true }, enabled = queuedMessages.any { it.startsWith((openedConversation?.title ?: "") + "|~|") || it.startsWith("IN|" + (openedConversation?.title ?: "") + "|~|") || it.startsWith("OUT|" + (openedConversation?.title ?: "") + "|~|") || it.startsWith("SENT|" + (openedConversation?.title ?: "") + "|~|") }) {
                                    Icon(Icons.Default.DeleteOutline, "Очистить локальную переписку", tint = if (queuedMessages.any { it.startsWith((openedConversation?.title ?: "") + "|~|") || it.startsWith("IN|" + (openedConversation?.title ?: "") + "|~|") || it.startsWith("OUT|" + (openedConversation?.title ?: "") + "|~|") || it.startsWith("SENT|" + (openedConversation?.title ?: "") + "|~|") }) accent else Muted)
                                }
                            }
                            Spacer(Modifier.height(18.dp))
                            if (queuedMessages.none { it.startsWith((openedConversation?.title ?: "") + "|~|") || it.startsWith("IN|" + (openedConversation?.title ?: "") + "|~|") || it.startsWith("OUT|" + (openedConversation?.title ?: "") + "|~|") || it.startsWith("SENT|" + (openedConversation?.title ?: "") + "|~|") }) {
                                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("Напиши первое сообщение", color = Muted) }
                            } else {
                                LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(queuedMessages.filter { item ->
                                        val key = if (item.startsWith("IN|") || item.startsWith("OUT|") || item.startsWith("SENT|")) item.substringAfter("|").substringBefore("|~|") else item.substringBefore("|~|")
                                        key == (openedConversation?.title ?: "")
                                    }) { item ->
                                        val body = item.substringAfter("|~|")
                                        val incoming = item.startsWith("IN|")
                                        Column(Modifier.fillMaxWidth(), horizontalAlignment = if (incoming) Alignment.Start else Alignment.End) {
                                            Box(
                                                Modifier.background(if (incoming) Panel else accent.copy(alpha = .20f), RoundedCornerShape(17.dp))
                                                    .border(1.dp, if (incoming) Color.White.copy(alpha = .06f) else accent.copy(alpha = .18f), RoundedCornerShape(17.dp))
                                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                                            ) { Text(body, color = Color.White, fontSize = 14.sp) }
                                            Text(when { incoming -> "Получено через LAN"; item.startsWith("SENT|") -> "Принято устройством"; else -> "Ожидает подтверждения · локальная копия" }, color = Muted, fontSize = 10.sp)
                                        }
                                    }
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(messageDraft, { messageDraft = it }, modifier = Modifier.weight(1f), placeholder = { Text("Сообщение…") }, shape = RoundedCornerShape(18.dp), maxLines = 4,
                                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = accent, unfocusedBorderColor = Panel, focusedContainerColor = Panel, unfocusedContainerColor = Panel))
                                IconButton(onClick = {
                                    val body = messageDraft.trim()
                                    val title = openedConversation?.title ?: "Чат"
                                    if (body.isNotEmpty()) {
                                        queuedMessages = queuedMessages + "OUT|$title|~|$body"
                                        conversations = conversations.map { if (it.title == title) it.copy(preview = body, time = "Сейчас") else it }
                                        messageDraft = ""
                                        val target = peerIp.trim()
                                        if (target.isNotBlank()) thread {
                                            val delivered = runCatching {
                                                val url = URL("http://$target:$peerPort/message?to=" + java.net.URLEncoder.encode(title, "UTF-8") +
                                                    "&from=" + java.net.URLEncoder.encode(phoneNumber, "UTF-8") +
                                                    "&text=" + java.net.URLEncoder.encode(body, "UTF-8"))
                                                val conn = url.openConnection() as HttpURLConnection
                                                conn.connectTimeout = 5000; conn.readTimeout = 5000
                                                val response = conn.inputStream.bufferedReader().use { it.readText() }
                                                conn.disconnect()
                                                JSONObject(response).optBoolean("accepted")
                                            }.getOrDefault(false)
                                            Handler(Looper.getMainLooper()).post {
                                                if (delivered) {
                                                    val pending = "OUT|$title|~|$body"
                                                    val accepted = "SENT|$title|~|$body"
                                                    queuedMessages = queuedMessages.map { if (it == pending) accepted else it }
                                                }
                                                lanStatus = if (delivered) "Сообщение принято LAN-устройством" else "Доставка не подтверждена — сообщение осталось локально"
                                            }
                                        } else lanStatus = "Для отправки укажи IP собеседника в настройках LAN."
                                    }
                                }, enabled = messageDraft.isNotBlank()) { Icon(Icons.Default.Send, "В очередь", tint = accent) }
                            }
                            Text(if (lanRunning) "LAN-сервер активен. Входящие сообщения проверяются автоматически; доставка зависит от подключения собеседника." else "Локальная история сохранена на устройстве. Для обмена включи LAN-сервер на обоих телефонах.", color = Muted, fontSize = 10.sp, lineHeight = 14.sp)
                        }
                    }
                    "Контакты" -> {
                        val personalContacts = conversations.filter { it.kind == ChatKind.PERSONAL }
                            .filter { search.isBlank() || it.title.contains(search, true) || it.preview.contains(search, true) }
                            .sortedWith(compareByDescending<Conversation> { it.favorite }.thenBy { it.title.lowercase() })
                        Column(Modifier.weight(1f).fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Контакты", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 23.sp)
                                    Text("${personalContacts.size} сохранено на устройстве", color = Muted, fontSize = 11.sp)
                                }
                                Button(onClick = { newContact = ""; addContactDialog = true }, colors = ButtonDefaults.buttonColors(containerColor = accent)) {
                                    Icon(Icons.Default.PersonAdd, null); Spacer(Modifier.width(6.dp)); Text("Добавить")
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            OutlinedTextField(
                                value = search, onValueChange = { search = it }, modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("Поиск по номеру", color = Muted) },
                                leadingIcon = { Icon(Icons.Default.Search, null, tint = Muted) }, singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = accent, unfocusedBorderColor = Panel, focusedContainerColor = Panel, unfocusedContainerColor = Panel, focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                            )
                            Spacer(Modifier.height(12.dp))
                            if (personalContacts.isEmpty()) {
                                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(Icons.Default.PeopleOutline, null, tint = accent, modifier = Modifier.size(48.dp))
                                        Spacer(Modifier.height(12.dp))
                                        Text(if (search.isBlank()) "Контактов пока нет" else "Ничего не найдено", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                        Text("Добавь номер телефона, чтобы создать личный чат.", color = Muted, fontSize = 12.sp)
                                    }
                                }
                            } else {
                                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                    items(personalContacts) { contact ->
                                        ConversationRow(contact, accent, onOpen = { openedConversation = contact; page = "Диалог" }) {
                                            conversations = conversations.map { if (it == contact) it.copy(favorite = !it.favorite) else it }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    "Настройки" -> SettingsPage(
                        accent, accents, accentIndex, { accentIndex = it },
                        notifications, { notifications = it }, sounds, { sounds = it },
                        vibration, { vibration = it }, privateProfile, { privateProfile = it },
                        localIp, lanPort, { lanPort = it }, lanRunning, lanStatus,
                        { port -> runCatching { LocalNexoraServer.start(port.toInt()); lanRunning = true; lanStatus = "Сервер запущен на $localIp:$port" }.onFailure { lanStatus = "Ошибка запуска: ${it.message}" } },
                        { LocalNexoraServer.stop(); lanRunning = false; lanStatus = "Сервер выключен" },
                        peerIp, { peerIp = it }, peerPort, { peerPort = it }, peerStatus,
                        { host, port -> thread {
                            val result = runCatching {
                                val health = URL("http://$host:$port/health").openConnection() as java.net.HttpURLConnection
                                health.connectTimeout = 3500; health.readTimeout = 3500
                                val response = health.inputStream.bufferedReader().use { it.readText() }
                                health.disconnect()
                                val register = URL("http://$host:$port/register?phone=" + java.net.URLEncoder.encode(phoneNumber.ifBlank { "Без номера" }, "UTF-8")).openConnection() as java.net.HttpURLConnection
                                register.requestMethod = "POST"; register.connectTimeout = 3500; register.readTimeout = 3500
                                val registered = register.inputStream.bufferedReader().use { it.readText() }
                                register.disconnect()
                                "$response · $registered"
                            }.fold({ "Устройство найдено и зарегистрировано в LAN" }, { "Нет соединения: ${it.message}" })
                            android.os.Handler(android.os.Looper.getMainLooper()).post { peerStatus = result }
                        } },
                        lanPeers,
                        { lanPeers = LocalNexoraServer.getPeers() }
                    )
                    else -> {
                        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                            Text("Твой профиль", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            Spacer(Modifier.height(18.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(20.dp)).padding(18.dp)) {
                                Image(
                                    painter = if (avatarUri.isBlank()) painterResource(id = R.drawable.nexora_profile_avatar) else rememberAsyncImagePainter(avatarUri),
                                    contentDescription = "Аватар NEXORA",
                                    modifier = Modifier.size(68.dp).background(Color(0xFF101A3A), RoundedCornerShape(18.dp)),
                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                )
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(displayName, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                                    Text(username, color = Muted, fontSize = 12.sp)
                                    Text(phoneNumber, color = Muted, fontSize = 12.sp)
                                    Text("Номер подтверждён локально", color = accent, fontSize = 11.sp)
                                }
                                IconButton(onClick = { editDialog = true }) { Icon(Icons.Default.Edit, "Изменить профиль", tint = accent) }
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(bio, color = Muted, fontSize = 13.sp)
                            Spacer(Modifier.height(18.dp))
                            ProfileAction(Icons.Default.AccountCircle, "Изменить аватар", "Выбери фотографию из галереи") { avatarPicker.launch(arrayOf("image/*")) }
                            ProfileAction(Icons.Default.Edit, "Редактировать профиль", "Имя, ник и описание") { editDialog = true }
                            ProfileAction(Icons.Default.Settings, "Настройки", "Уведомления, приватность и внешний вид") { page = "Настройки" }
                            ProfileAction(Icons.Default.Palette, "Внешний вид", "Акцентный цвет интерфейса") { page = "Настройки" }
                            ProfileAction(Icons.Default.Security, "Конфиденциальность", "Настройки видимости профиля") { page = "Настройки" }
                            ProfileAction(Icons.Default.Wifi, "Оффлайн-сеть", "IP: $localIp · порт: $lanPort") { page = "Настройки" }
                            ProfileAction(Icons.Default.Info, "О приложении", "NEXORA · версия 0.5.1") { }
                            Spacer(Modifier.height(14.dp))
                            Text("Номер подтверждён локальным кодом на этом устройстве. Для SMS-подтверждения и общения через интернет нужен общий сервер NEXORA.", color = Muted, fontSize = 11.sp, lineHeight = 17.sp)
                            Spacer(Modifier.height(20.dp))
                        }
                    }
                }
            }
        }
    }

    if (clearChatDialog) {
        val chatTitle = openedConversation?.title.orEmpty()
        AlertDialog(
            onDismissRequest = { clearChatDialog = false },
            title = { Text("Очистить переписку?") },
            text = { Text("Все локально сохранённые сообщения этого диалога будут удалены с этого устройства. Это действие нельзя отменить.") },
            confirmButton = {
                TextButton(onClick = {
                    queuedMessages = queuedMessages.filterNot { it.startsWith("$chatTitle|~|") || it.startsWith("IN|$chatTitle|~|") || it.startsWith("OUT|$chatTitle|~|") || it.startsWith("SENT|$chatTitle|~|") }
                    conversations = conversations.map { if (it.title == chatTitle) it.copy(preview = "Переписка очищена", time = "Сейчас") else it }
                    clearChatDialog = false
                }) { Text("Очистить", color = Color(0xFFFF6B82)) }
            },
            dismissButton = { TextButton(onClick = { clearChatDialog = false }) { Text("Отмена", color = accent) } },
            containerColor = Panel, titleContentColor = Color.White, textContentColor = Muted
        )
    }

    if (createDialog) {
        AlertDialog(
            onDismissRequest = { createDialog = false },
            title = { Text("Создать", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CreateOption(Icons.Default.Groups, "Создать группу", "Общение с участниками") { createKind = ChatKind.GROUP }
                    CreateOption(Icons.Default.Campaign, "Создать канал", "Публикации для подписчиков") { createKind = ChatKind.CHANNEL }
                    CreateOption(Icons.Default.PersonAdd, "Добавить в контакты", "Найти нового собеседника") { createDialog = false; newContact = ""; addContactDialog = true }
                    HorizontalDivider(color = Muted.copy(alpha = .2f))
                    Text("Название ${if (createKind == ChatKind.GROUP) "группы" else "канала"}", color = Muted, fontSize = 12.sp)
                    OutlinedTextField(
                        value = newTitle,
                        onValueChange = { newTitle = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 15.sp),
                        placeholder = { Text("Например, Друзья", color = Color(0xFF8994AA)) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            disabledTextColor = Color.White,
                            cursorColor = accent,
                            focusedBorderColor = accent,
                            unfocusedBorderColor = Color(0xFF39445D),
                            focusedContainerColor = Bg,
                            unfocusedContainerColor = Bg
                        )
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newTitle.isNotBlank()) {
                        conversations = conversations + Conversation(newTitle.trim(), if (createKind == ChatKind.GROUP) "Новая группа" else "Новый канал", "Сейчас", createKind)
                        filter = "Все"; createDialog = false
                    }
                }) { Text("Создать", color = accent) }
            },
            dismissButton = { TextButton(onClick = { createDialog = false }) { Text("Отмена") } },
            containerColor = Panel, titleContentColor = Color.White, textContentColor = Color.White
        )
    }

    if (editDialog) {
        var nameDraft by remember { mutableStateOf(displayName) }
        var usernameDraft by remember { mutableStateOf(username) }
        var bioDraft by remember { mutableStateOf(bio) }
        AlertDialog(
            onDismissRequest = { editDialog = false },
            title = { Text("Редактировать профиль") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    OutlinedTextField(nameDraft, { nameDraft = it }, label = { Text("Имя") }, singleLine = true, colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedLabelColor = accent, unfocusedLabelColor = Muted, cursorColor = accent, focusedContainerColor = Bg, unfocusedContainerColor = Bg))
                    OutlinedTextField(usernameDraft, { usernameDraft = it }, label = { Text("Имя пользователя") }, singleLine = true, colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedLabelColor = accent, unfocusedLabelColor = Muted, cursorColor = accent, focusedContainerColor = Bg, unfocusedContainerColor = Bg))
                    OutlinedTextField(bioDraft, { bioDraft = it }, label = { Text("О себе") }, minLines = 2, colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedLabelColor = accent, unfocusedLabelColor = Muted, cursorColor = accent, focusedContainerColor = Bg, unfocusedContainerColor = Bg))
                }
            },
            confirmButton = {
                TextButton(onClick = { displayName = nameDraft.ifBlank { "Мой профиль" }; username = usernameDraft; bio = bioDraft; editDialog = false }) { Text("Сохранить", color = accent) }
            },
            dismissButton = { TextButton(onClick = { editDialog = false }) { Text("Отмена") } },
            containerColor = Panel, titleContentColor = Color.White, textContentColor = Color.White
        )
    }

    if (addContactDialog) {
        AlertDialog(
            onDismissRequest = { addContactDialog = false },
            title = { Text("Добавить контакт") },
            text = {
                Column {
                    OutlinedTextField(newContact, { newContact = it }, label = { Text("Номер телефона") }, placeholder = { Text("+49...") }, singleLine = true, colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedLabelColor = accent, unfocusedLabelColor = Muted, cursorColor = accent, focusedContainerColor = Bg, unfocusedContainerColor = Bg))
                    Spacer(Modifier.height(8.dp))
                    Text("Контакт сохранится на этом телефоне. Поиск и синхронизация появятся после подключения сервера NEXORA.", color = Muted, fontSize = 12.sp)
                    if (contactError.isNotBlank()) Text(contactError, color = Color(0xFFFF6B82), fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val normalized = newContact.filter { it.isDigit() || it == '+' }
                    if (normalized.count { it.isDigit() } < 7) {
                        contactError = "Введи корректный номер телефона"
                    } else {
                        val existing = conversations.firstOrNull { it.kind == ChatKind.PERSONAL && it.title == normalized }
                        val contact = existing ?: Conversation(normalized, "Контакт добавлен · локально", "Сейчас", ChatKind.PERSONAL)
                        if (existing == null) conversations = conversations + contact
                        filter = "Все"
                        search = ""
                        openedConversation = contact
                        page = "Диалог"
                        addContactDialog = false
                        contactError = ""
                    }
                }) { Text("Добавить", color = accent) }
            },
            dismissButton = { TextButton(onClick = { addContactDialog = false }) { Text("Отмена") } },
            containerColor = Panel, titleContentColor = Color.White, textContentColor = Color.White
        )
    }
}

@Composable
private fun SettingsPage(
    accent: Color, accents: List<Color>, accentIndex: Int, onAccent: (Int) -> Unit,
    notifications: Boolean, onNotifications: (Boolean) -> Unit,
    sounds: Boolean, onSounds: (Boolean) -> Unit,
    vibration: Boolean, onVibration: (Boolean) -> Unit,
    privateProfile: Boolean, onPrivateProfile: (Boolean) -> Unit,
    localIp: String, lanPort: String, onLanPort: (String) -> Unit, lanRunning: Boolean, lanStatus: String,
    onStartLan: (String) -> Unit, onStopLan: () -> Unit,
    peerIp: String, onPeerIp: (String) -> Unit, peerPort: String, onPeerPort: (String) -> Unit,
    peerStatus: String, onConnectPeer: (String, String) -> Unit,
    lanPeers: List<LanPeer>, onRefreshPeers: () -> Unit
) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        Text("Настройки", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Spacer(Modifier.height(18.dp))
        SettingsHeading("УВЕДОМЛЕНИЯ")
        SettingSwitch("Уведомления", "Показывать уведомления приложения", notifications, onNotifications)
        SettingSwitch("Звуки", "Звук новых событий", sounds, onSounds)
        SettingSwitch("Вибрация", "Вибрация при уведомлениях", vibration, onVibration)
        Spacer(Modifier.height(12.dp))
        SettingsHeading("КОНФИДЕНЦИАЛЬНОСТЬ")
        SettingSwitch("Закрытый профиль", "Скрыть часть данных профиля", privateProfile, onPrivateProfile)
        Spacer(Modifier.height(12.dp))
        SettingsHeading("ОФФЛАЙН-СЕТЬ · ДО 10 УСТРОЙСТВ")
        Text("Твой адрес в Wi‑Fi сети", color = Color.White, fontWeight = FontWeight.SemiBold)
        Text("$localIp:$lanPort", color = Cyan, fontWeight = FontWeight.Bold)
        OutlinedTextField(lanPort, onLanPort, label = { Text("Порт сервера") }, singleLine = true, colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedLabelColor = accent, unfocusedLabelColor = Muted, focusedContainerColor = Bg, unfocusedContainerColor = Bg))
        Text(lanStatus, color = Muted, fontSize = 12.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Подключённые устройства: ${lanPeers.size}", color = Color.White, fontWeight = FontWeight.SemiBold)
                Text("Номера телефонов, зарегистрированные на этом LAN-сервере", color = Muted, fontSize = 10.sp)
            }
            TextButton(onClick = onRefreshPeers) { Text("Обновить", color = accent) }
        }
        if (lanPeers.isEmpty()) {
            Text("Пока нет зарегистрированных устройств. Другой телефон должен подключиться к этому IP и нажать «Проверить подключение».", color = Muted, fontSize = 11.sp)
        } else {
            lanPeers.forEach { peer ->
                Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.PhoneAndroid, null, tint = accent)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(peer.phone, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(peer.ip, color = Muted, fontSize = 11.sp)
                    }
                    Text("В сети", color = Cyan, fontSize = 10.sp)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onStartLan(lanPort) }, enabled = !lanRunning, colors = ButtonDefaults.buttonColors(containerColor = accent)) { Text("Запустить сервер") }
            OutlinedButton(onClick = onStopLan, enabled = lanRunning) { Text("Остановить") }
        }
        Text("Подключиться к другому устройству", color = Color.White, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(peerIp, onPeerIp, label = { Text("IP другого устройства") }, singleLine = true, colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedLabelColor = accent, unfocusedLabelColor = Muted, focusedContainerColor = Bg, unfocusedContainerColor = Bg))
        OutlinedTextField(peerPort, onPeerPort, label = { Text("Порт") }, singleLine = true, colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedLabelColor = accent, unfocusedLabelColor = Muted, focusedContainerColor = Bg, unfocusedContainerColor = Bg))
        Button(onClick = { onConnectPeer(peerIp, peerPort) }, enabled = peerIp.isNotBlank() && peerPort.toIntOrNull() != null, colors = ButtonDefaults.buttonColors(containerColor = accent)) { Text("Проверить подключение") }
        Text(peerStatus, color = Muted, fontSize = 12.sp)
        Text("Для личного обмена оба телефона должны быть в одной Wi‑Fi сети: получатель запускает сервер, отправитель указывает его IP и добавляет контакт по номеру телефона. Очередь LAN пока работает в памяти и очищается при остановке приложения.", color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
        Spacer(Modifier.height(14.dp))
        SettingsHeading("ВНЕШНИЙ ВИД")
        Text("Акцентный цвет", color = Color.White, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(13.dp)) {
            accents.forEachIndexed { index, color ->
                Box(Modifier.size(39.dp).background(color, CircleShape).clickable { onAccent(index) }, contentAlignment = Alignment.Center) {
                    if (accentIndex == index) Icon(Icons.Default.Check, null, tint = Color.White)
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.DarkMode, null, tint = accent)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Тёмная тема", color = Color.White, fontWeight = FontWeight.SemiBold)
                Text("Фирменный тёмный стиль NEXORA", color = Muted, fontSize = 11.sp)
            }
            Switch(checked = true, onCheckedChange = {}, enabled = false)
        }
        Spacer(Modifier.height(18.dp))
        SettingsHeading("ПРИЛОЖЕНИЕ")
        Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Info, null, tint = accent)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("NEXORA", color = Color.White, fontWeight = FontWeight.SemiBold)
                Text("Версия 0.5.1 · Android", color = Muted, fontSize = 11.sp)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun OverviewPage(accent: Color, displayName: String, chatCount: Int, queuedCount: Int, lanRunning: Boolean, onMessages: () -> Unit, onContacts: () -> Unit, onSettings: () -> Unit, onProfile: () -> Unit, onTools: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("ТВОЁ ПРОСТРАНСТВО", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
            Text("С возвращением, $displayName", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black)
            Text("Всё важное для общения — в одном месте.", color = Muted, fontSize = 13.sp)
        }
        Row(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF202A30), Color(0xFF111719))), RoundedCornerShape(24.dp)).border(1.dp, accent.copy(alpha = .35f), RoundedCornerShape(24.dp)).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("NEXORA 0.5.1", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 1.5.sp)
                Text("Общение без границ.", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 25.sp)
                Text("Новый центр управления чатами, контактами и настройками.", color = Color(0xFFB8C2C8), fontSize = 12.sp, lineHeight = 17.sp)
                Button(onClick = onMessages, colors = ButtonDefaults.buttonColors(containerColor = accent)) { Text("Открыть сообщения", color = Color(0xFF10140A), fontWeight = FontWeight.Bold) }
            }
            Box(Modifier.size(66.dp).background(accent.copy(alpha = .12f), CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.Default.Forum, null, tint = accent, modifier = Modifier.size(34.dp)) }
        }
        Text("ТВОЯ АКТИВНОСТЬ", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            OverviewStat("Чаты", chatCount.toString(), Icons.Default.ChatBubble, accent, Modifier.weight(1f))
            OverviewStat("В очереди", queuedCount.toString(), Icons.Default.Schedule, accent, Modifier.weight(1f))
            OverviewStat("Сеть", if (lanRunning) "ON" else "OFF", Icons.Default.Wifi, accent, Modifier.weight(1f))
        }
        Text("БЫСТРЫЙ ДОСТУП", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
        OverviewAction(Icons.Default.Chat, "Сообщения", "Личные чаты, группы и каналы", accent, onMessages)
        OverviewAction(Icons.Default.People, "Контакты", "Управление контактами", accent, onContacts)
        OverviewAction(Icons.Default.Person, "Мой профиль", "Аватар, имя и описание", accent, onProfile)
        OverviewAction(Icons.Default.Tune, "Настройки", "Внешний вид, приватность и LAN", accent, onSettings)
        OverviewAction(Icons.Default.Apps, "NEXORA Studio & Tools", "Файлы, фото, QR, игры и помощник", accent, onTools)
        Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Info, null, tint = accent); Spacer(Modifier.width(10.dp))
            Column { Text("Локальный режим", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp); Text("История и очередь хранятся на этом устройстве. Серверная доставка пока не подключена.", color = Muted, fontSize = 10.sp, lineHeight = 14.sp) }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun ToolsPage(
    accent: Color,
    studioImageUri: String,
    vaultItems: List<String>,
    notice: String,
    onStudio: () -> Unit,
    onVault: () -> Unit,
    onQrScan: () -> Unit,
    onShare: () -> Unit,
    onNoticeDismiss: () -> Unit,
    onVaultRemove: (String) -> Unit
) {
    var gameOpen by remember { mutableStateOf(false) }
    var aiOpen by remember { mutableStateOf(false) }
    var translateOpen by remember { mutableStateOf(false) }
    var cells by remember { mutableStateOf(List(9) { "" }) }
    var xTurn by remember { mutableStateOf(true) }
    var aiPrompt by remember { mutableStateOf("") }
    var translationInput by remember { mutableStateOf("") }
    var aiAnswer by remember { mutableStateOf("") }
    var translationResult by remember { mutableStateOf("") }
    val winner = remember(cells) {
        val lines = listOf(listOf(0,1,2), listOf(3,4,5), listOf(6,7,8), listOf(0,3,6), listOf(1,4,7), listOf(2,5,8), listOf(0,4,8), listOf(2,4,6))
        lines.firstOrNull { cells[it[0]].isNotEmpty() && cells[it[0]] == cells[it[1]] && cells[it[1]] == cells[it[2]] }?.let { cells[it[0]] }
            ?: if (cells.all { it.isNotEmpty() }) "Ничья" else ""
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("NEXORA TOOLS", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 1.8.sp)
        Text("Всё необходимое — внутри", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Black)
        Text("Локальные инструменты работают прямо на телефоне. Сетевые функции требуют подключения.", color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
        OverviewAction(Icons.Default.PhotoLibrary, "Studio · Фото", if (studioImageUri.isBlank()) "Открыть изображение из галереи" else "Изображение выбрано · открыть другое", accent, onStudio)
        if (studioImageUri.isNotBlank()) {
            Image(painter = rememberAsyncImagePainter(studioImageUri), contentDescription = "Выбранное изображение Studio", modifier = Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(18.dp)), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        }
        OverviewAction(Icons.Default.Folder, "Vault · Файлы", "Локальный список выбранных документов · ${vaultItems.size}", accent, onVault)
        vaultItems.takeLast(5).forEach { item ->
            Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.InsertDriveFile, null, tint = accent)
                Text(item.substringBefore("|"), color = Color.White, modifier = Modifier.weight(1f), maxLines = 1, fontSize = 12.sp)
                IconButton(onClick = { onVaultRemove(item) }) { Icon(Icons.Default.Close, "Убрать из списка", tint = Muted) }
            }
        }
        OverviewAction(Icons.Default.SportsEsports, "Games · Крестики-нолики", "Мини-игра для двух игроков на одном устройстве", accent) { gameOpen = true }
        OverviewAction(Icons.Default.AutoAwesome, "NEXORA AI · Помощник", "Быстрые локальные подсказки без отправки данных", accent) { aiOpen = true }
        OverviewAction(Icons.Default.Translate, "Translate · Переводчик", "Небольшой офлайн-словарь RU ↔ EN", accent) { translateOpen = true }
        OverviewAction(Icons.Default.QrCodeScanner, "QR Scanner · Сканер", "Распознать QR-код с сохранённого изображения", accent, onQrScan)
        OverviewAction(Icons.Default.Wifi, "Share · LAN", "Настроить локальное подключение устройств", accent, onShare)
        Text("Часть модулей пока работает локально или в beta. Облачный AI, автоматический перевод и передача файлов появятся после подключения соответствующих сервисов.", color = Muted, fontSize = 10.sp, lineHeight = 15.sp)
        Spacer(Modifier.height(18.dp))
    }
    if (notice.isNotBlank()) AlertDialog(onDismissRequest = onNoticeDismiss, title = { Text("QR Scanner") }, text = { Text(notice) }, confirmButton = { TextButton(onClick = onNoticeDismiss) { Text("Закрыть", color = accent) } }, containerColor = Panel, titleContentColor = Color.White, textContentColor = Muted)
    if (gameOpen) AlertDialog(
        onDismissRequest = { gameOpen = false },
        title = { Text("Крестики-нолики", color = Color.White) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(when { winner == "Ничья" -> "Ничья!"; winner.isNotBlank() -> "Победил $winner"; else -> "Ход: ${if (xTurn) "X" else "O"}" }, color = accent, fontWeight = FontWeight.Bold)
                for (row in 0..2) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (col in 0..2) {
                        val index = row * 3 + col
                        Button(onClick = { if (cells[index].isEmpty() && winner.isEmpty()) { cells = cells.toMutableList().also { it[index] = if (xTurn) "X" else "O" }; xTurn = !xTurn } }, enabled = cells[index].isEmpty() && winner.isEmpty(), modifier = Modifier.size(64.dp), colors = ButtonDefaults.buttonColors(containerColor = Panel, contentColor = accent)) { Text(cells[index], fontSize = 24.sp, fontWeight = FontWeight.Black) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { cells = List(9) { "" }; xTurn = true }) { Text("Заново", color = accent) } },
        dismissButton = { TextButton(onClick = { gameOpen = false }) { Text("Закрыть") } },
        containerColor = Panel, titleContentColor = Color.White, textContentColor = Muted
    )
    if (aiOpen) AlertDialog(
        onDismissRequest = { aiOpen = false },
        title = { Text("NEXORA AI · локальный режим") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(aiPrompt, { aiPrompt = it }, label = { Text("Что подсказать?") }, minLines = 2)
            if (aiAnswer.isNotBlank()) Text(aiAnswer, color = Color.White, fontSize = 13.sp)
        } },
        confirmButton = { TextButton(onClick = { aiAnswer = when {
            aiPrompt.contains("привет", true) -> "Привет! Я локальный помощник NEXORA. Могу подсказать идеи для общения и организации чатов."
            aiPrompt.contains("парол", true) -> "Используй уникальный длинный пароль и включи двухфакторную защиту."
            aiPrompt.contains("иде", true) -> "Попробуй создать тематическую группу, закрепить важные сообщения и распределить роли."
            else -> "Локальный помощник работает без сети и пока отвечает набором встроенных советов. Для полноценного AI нужен сервер или подключённая модель."
        } } ) { Text("Спросить", color = accent) } },
        dismissButton = { TextButton(onClick = { aiOpen = false; aiAnswer = "" }) { Text("Закрыть") } },
        containerColor = Panel, titleContentColor = Color.White, textContentColor = Muted
    )
    if (translateOpen) AlertDialog(
        onDismissRequest = { translateOpen = false },
        title = { Text("Офлайн-переводчик RU ↔ EN") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(translationInput, { translationInput = it }, label = { Text("Слово или фраза") })
            if (translationResult.isNotBlank()) Text(translationResult, color = Color.White)
        } },
        confirmButton = { TextButton(onClick = {
            val dictionary = mapOf("привет" to "hello", "спасибо" to "thank you", "пока" to "bye", "доброе утро" to "good morning", "как дела" to "how are you", "hello" to "привет", "thank you" to "спасибо", "bye" to "пока", "good morning" to "доброе утро", "how are you" to "как дела")
            translationResult = dictionary[translationInput.trim().lowercase()] ?: "Пока нет перевода этой фразы в офлайн-словаре."
        }) { Text("Перевести", color = accent) } },
        dismissButton = { TextButton(onClick = { translateOpen = false }) { Text("Закрыть") } },
        containerColor = Panel, titleContentColor = Color.White, textContentColor = Muted
    )
}

@Composable
private fun OverviewStat(label: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, accent: Color, modifier: Modifier = Modifier) {
    Column(modifier.background(Panel, RoundedCornerShape(17.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Icon(icon, null, tint = accent, modifier = Modifier.size(17.dp)); Text(value, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Black); Text(label, color = Muted, fontSize = 10.sp, maxLines = 1)
    }
}

@Composable
private fun OverviewAction(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, accent: Color, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(17.dp)).clickable(onClick = onClick).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).background(accent.copy(alpha = .13f), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = accent) }
        Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) { Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold); Text(subtitle, color = Muted, fontSize = 11.sp) }; Icon(Icons.Default.ChevronRight, null, tint = Muted)
    }
}
@Composable
private fun SettingsHeading(value: String) {
    Text(value, color = Purple, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun SettingSwitch(title: String, subtitle: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(15.dp)).padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = Muted, fontSize = 11.sp)
        }
        Switch(checked = checked, onCheckedChange = onChecked)
    }
    Spacer(Modifier.height(7.dp))
}

@Composable
private fun ProfileAction(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).background(Panel, RoundedCornerShape(15.dp)).clickable(onClick = onClick).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Purple)
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(subtitle, color = Muted, fontSize = 11.sp)
        }
        Icon(Icons.Default.ChevronRight, null, tint = Muted)
    }
}

@Composable
private fun CreateOption(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).background(Purple.copy(alpha = .18f), CircleShape), contentAlignment = Alignment.Center) { Icon(icon, null, tint = Purple) }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, color = Color.White, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun ConversationRow(chat: Conversation, accent: Color, onOpen: () -> Unit, onFavorite: () -> Unit) {
    Row(Modifier.fillMaxWidth().border(1.dp, Color.White.copy(alpha = .055f), RoundedCornerShape(20.dp)).background(Panel, RoundedCornerShape(20.dp)).clickable(onClick = onOpen).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).background(Brush.linearGradient(listOf(accent, Cyan)), RoundedCornerShape(17.dp)), contentAlignment = Alignment.Center) {
            Icon(when (chat.kind) {
                ChatKind.PERSONAL -> Icons.Default.Person
                ChatKind.GROUP -> Icons.Default.Groups
                ChatKind.CHANNEL -> Icons.Default.Campaign
            }, null, tint = Color.White)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(chat.title, color = Color.White, fontWeight = FontWeight.SemiBold)
            Text(chat.preview, color = Muted, fontSize = 12.sp, maxLines = 1)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(chat.time, color = Muted, fontSize = 10.sp)
            IconButton(onClick = onFavorite, modifier = Modifier.size(30.dp)) {
                Icon(if (chat.favorite) Icons.Default.Star else Icons.Default.StarBorder, "В избранное", tint = if (chat.favorite) accent else Muted, modifier = Modifier.size(17.dp))
            }
        }
    }
}


private object LocalNexoraServer {
    @Volatile private var server: ServerSocket? = null
    @Volatile private var worker: Thread? = null
    private val peers = java.util.concurrent.ConcurrentHashMap<String, LanPeer>()
    private const val MAX_PEERS = 10
    private val inbox = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.ConcurrentLinkedQueue<JSONObject>>()
    private const val MAX_PENDING_PER_PHONE = 500

    fun getPeers(): List<LanPeer> {
        val cutoff = System.currentTimeMillis() - 90_000L
        peers.entries.removeAll { it.value.lastSeen < cutoff }
        return peers.values.sortedBy { it.phone }
    }

    @Synchronized fun start(port: Int) {
        require(port in 1024..65535) { "Порт должен быть от 1024 до 65535" }
        stop()
        val socket = ServerSocket(port, 10, InetAddress.getByName("0.0.0.0"))
        server = socket
        worker = thread(name = "NEXORA-LAN", isDaemon = true) {
            while (!socket.isClosed) {
                try {
                    val client = socket.accept()
                    thread(isDaemon = true) {
                        client.use { peer ->
                            peer.soTimeout = 3000
                            val input = peer.getInputStream().bufferedReader()
                            val request = input.readLine().orEmpty()
                            while (input.readLine()?.isNotEmpty() == true) { }
                            val path = request.substringAfter(" ", "").substringBefore(" ")
                            val route = path.substringBefore("?")
                            val query = path.substringAfter("?", "")
                            val params = query.split("&").mapNotNull { part ->
                                val pair = part.split("=", limit = 2)
                                if (pair.size == 2) pair[0] to java.net.URLDecoder.decode(pair[1], "UTF-8") else null
                            }.toMap()
                            val body: String
                            val status: String
                            when {
                                route == "/health" && request.startsWith("GET ") -> {
                                    body = JSONObject().put("app", "NEXORA").put("status", "online").toString()
                                    status = "200 OK"
                                }
                                route == "/register" && request.startsWith("POST ") -> {
                                    val phone = params["phone"].orEmpty().take(40).ifBlank { "Без номера" }
                                    val ip = peer.inetAddress.hostAddress ?: "unknown"
                                    val cutoff = System.currentTimeMillis() - 90_000L
                                    peers.entries.removeAll { it.value.lastSeen < cutoff }
                                    if (!peers.containsKey(ip) && peers.size >= MAX_PEERS) {
                                        body = JSONObject().put("registered", false).put("error", "peer_limit").put("limit", MAX_PEERS).toString()
                                        status = "429 Too Many Requests"
                                    } else {
                                        peers[ip] = LanPeer(phone, ip, System.currentTimeMillis())
                                        body = JSONObject().put("registered", true).put("phone", phone).toString()
                                        status = "200 OK"
                                    }
                                }
                                route == "/message" && request.startsWith("GET ") -> {
                                    val to = params["to"].orEmpty().take(80)
                                    val from = params["from"].orEmpty().take(40)
                                    val message = params["text"].orEmpty().take(4000)
                                    if (to.isBlank() || message.isBlank()) {
                                        body = JSONObject().put("error", "invalid_message").toString(); status = "400 Bad Request"
                                    } else {
                                        val recipientQueue = inbox.computeIfAbsent(to) { java.util.concurrent.ConcurrentLinkedQueue() }
                                        while (recipientQueue.size >= MAX_PENDING_PER_PHONE) recipientQueue.poll()
                                        recipientQueue.add(JSONObject().put("from", from).put("text", message).put("receivedAt", System.currentTimeMillis()))
                                        body = JSONObject().put("accepted", true).toString(); status = "200 OK"
                                    }
                                }
                                route == "/inbox" && request.startsWith("GET ") -> {
                                    val recipient = params["phone"].orEmpty()
                                    val queue = inbox.computeIfAbsent(recipient) { java.util.concurrent.ConcurrentLinkedQueue() }
                                    val messages = JSONArray()
                                    while (true) { val item = queue.poll() ?: break; messages.put(item) }
                                    body = JSONObject().put("messages", messages).toString(); status = "200 OK"
                                }
                                route == "/peers" && request.startsWith("GET ") -> {
                                    val cutoff = System.currentTimeMillis() - 90_000L
                                    peers.entries.removeAll { it.value.lastSeen < cutoff }
                                    val array = JSONArray()
                                    peers.values.forEach { array.put(JSONObject().put("phone", it.phone).put("ip", it.ip).put("lastSeen", it.lastSeen)) }
                                    body = JSONObject().put("count", peers.size).put("peers", array).toString()
                                    status = "200 OK"
                                }
                                else -> {
                                    body = JSONObject().put("error", "not_found").toString()
                                    status = "404 Not Found"
                                }
                            }
                            val output = peer.getOutputStream()
                            output.write("HTTP/1.1 $status\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body".toByteArray())
                            output.flush()
                        }
                    }
                } catch (_: Exception) { if (!socket.isClosed) { } }
            }
        }
    }

    @Synchronized fun stop() {
        runCatching { server?.close() }
        server = null
        worker = null
        peers.clear()
    }
}


private fun decodeQrFromImage(context: Context, uri: android.net.Uri): String {
    val bitmap = context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it) }
        ?: return "Не удалось открыть изображение."
    val width = bitmap.width
    val height = bitmap.height
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    val source = RGBLuminanceSource(width, height, pixels)
    return runCatching { MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(source))).text }
        .getOrElse { "QR-код не распознан. Выбери чёткое изображение с QR-кодом." }
}

private fun getLocalIpv4(context: Context): String {
    return runCatching {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val value = wifi.connectionInfo.ipAddress
        if (value == 0) "Не подключён к Wi‑Fi" else
            listOf(value and 0xff, value shr 8 and 0xff, value shr 16 and 0xff, value shr 24 and 0xff).joinToString(".")
    }.getOrDefault("IP недоступен")
}
