package com.nexora.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

private val Bg = Color(0xFF070A14)
private val Panel = Color(0xFF121827)
private val Purple = Color(0xFF713BFF)
private val Cyan = Color(0xFF12B8F6)
private val Muted = Color(0xFF929BB0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { NexoraApp() } }
}

data class Chat(val name: String, val message: String, val time: String, val color: Color, val unread: Int = 0)

@Composable fun NexoraApp() {
    var tab by remember { mutableStateOf("Чаты") }
    var selected by remember { mutableStateOf<Chat?>(null) }
    var draft by remember { mutableStateOf("") }
    var accent by remember { mutableStateOf(Purple) }
    var messages by remember { mutableStateOf(listOf("Привет! Как дела?", "Всё отлично, рад тебя видеть 👋")) }
    val chats = remember { listOf(Chat("Алексей", "Скину тебе файлы чуть позже", "12:30", Color(0xFF16C79A), 2), Chat("Дизайн-команда", "Мария: новый макет готов", "11:48", Cyan, 5), Chat("Мария", "Спасибо! 💜", "Вчера", Color(0xFFFF9E57)), Chat("Локальная сеть", "Вы подключены поблизости", "Пн", Color(0xFF9B72FF))) }
    MaterialTheme(colorScheme = darkColorScheme(primary = accent, background = Bg, surface = Panel)) {
        Surface(Modifier.fillMaxSize(), color = Bg) {
            if (selected != null) {
                Column(Modifier.fillMaxSize().padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { selected = null }) { Icon(Icons.Default.ArrowBack, null, tint = Color.White) }
                        Avatar(selected!!.name, selected!!.color, 40)
                        Spacer(Modifier.width(10.dp)); Column(Modifier.weight(1f)) { Text(selected!!.name, color = Color.White, fontWeight = FontWeight.SemiBold); Text("● Рядом · локальная сеть", color = Color(0xFF28D890), fontSize = 11.sp) }
                        IconButton(onClick = {}) { Icon(Icons.Default.Call, null, tint = Color.White) }
                        IconButton(onClick = {}) { Icon(Icons.Default.MoreVert, null, tint = Color.White) }
                    }
                    Spacer(Modifier.height(20.dp))
                    messages.forEachIndexed { i, msg ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = if (i % 2 == 0) Arrangement.Start else Arrangement.End) {
                            Surface(color = if (i % 2 == 0) Panel else Brush.horizontalGradient(listOf(accent, Cyan)).let { Color(0xFF4230A8) }, shape = RoundedCornerShape(18.dp)) { Text(msg, Modifier.widthIn(max = 280.dp).padding(14.dp), color = Color.White) }
                        }; Spacer(Modifier.height(10.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(draft, { draft = it }, Modifier.weight(1f), placeholder = { Text("Сообщение…", color = Muted) }, shape = RoundedCornerShape(24.dp), singleLine = true)
                        Spacer(Modifier.width(8.dp)); IconButton(onClick = { if (draft.isNotBlank()) { messages = messages + draft; draft = "" } }, modifier = Modifier.background(accent, CircleShape)) { Icon(Icons.Default.Send, null, tint = Color.White) }
                    }
                }
            } else Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
                Spacer(Modifier.height(20.dp))
                Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("NEXORA", fontSize = 28.sp, fontWeight = FontWeight.Black, color = Color.White); Text("LOCAL MESSENGER", fontSize = 9.sp, letterSpacing = 3.sp, color = Muted) }; IconButton(onClick = { tab = "Настройки" }) { Icon(Icons.Default.Tune, null, tint = Color.White) } }
                Spacer(Modifier.height(24.dp))
                when (tab) {
                    "Чаты" -> { Text("Твои диалоги", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White); Spacer(Modifier.height(14.dp)); SearchBar(); Spacer(Modifier.height(14.dp)); LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) { items(chats) { chat -> ChatRow(chat) { selected = chat } } } }
                    "Контакты" -> { Text("Контакты", fontSize = 22.sp, color = Color.White, fontWeight = FontWeight.Bold); Spacer(Modifier.height(16.dp)); chats.forEach { ChatRow(it) { selected = it } } }
                    "Группы" -> { Text("Твои пространства", fontSize = 22.sp, color = Color.White, fontWeight = FontWeight.Bold); Spacer(Modifier.height(16.dp)); listOf("Дизайн-команда", "Друзья", "Локальная сеть").forEach { ChatRow(Chat(it, "Групповой чат · участники рядом", "", Cyan)) { selected = Chat(it,"","",Cyan) } } }
                    else -> { Text("Персонализация", fontSize = 22.sp, color = Color.White, fontWeight = FontWeight.Bold); Spacer(Modifier.height(10.dp)); Text("Акцентный цвет", color = Muted); Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(vertical = 18.dp)) { listOf(Purple, Cyan, Color(0xFF00D68F), Color(0xFFFF4F85), Color(0xFFFFA52F)).forEach { c -> Box(Modifier.size(42.dp).background(c, CircleShape).clickable { accent = c }, contentAlignment = Alignment.Center) { if (accent == c) Icon(Icons.Default.Check, null, tint = Color.White) } } }; Text("NEXORA · версия 0.1.0", color = Muted) }
                }
                Spacer(Modifier.weight(1f)); NavigationBar(containerColor = Panel, contentColor = Muted) { listOf("Чаты" to Icons.Default.ChatBubble, "Контакты" to Icons.Default.People, "Группы" to Icons.Default.Groups, "Настройки" to Icons.Default.Settings).forEach { (name, icon) -> NavigationBarItem(selected = tab == name, onClick = { tab = name }, icon = { Icon(icon, null) }, label = { Text(name, fontSize = 10.sp) }, colors = NavigationBarItemDefaults.colors(selectedIconColor = accent, selectedTextColor = accent, indicatorColor = accent.copy(alpha = .15f))) } }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable private fun SearchBar() { Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.Search, null, tint = Muted); Spacer(Modifier.width(10.dp)); Text("Поиск сообщений и людей", color = Muted, fontSize = 14.sp) } }
@Composable private fun Avatar(name: String, color: Color, size: Int) { Box(Modifier.size(size.dp).background(Brush.linearGradient(listOf(color, color.copy(alpha = .45f))), CircleShape), contentAlignment = Alignment.Center) { Text(name.take(1), color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size/2).sp) } }
@Composable private fun ChatRow(chat: Chat, onClick: () -> Unit) { Row(Modifier.fillMaxWidth().background(Panel.copy(alpha = .85f), RoundedCornerShape(20.dp)).clickable(onClick = onClick).padding(14.dp), verticalAlignment = Alignment.CenterVertically) { Avatar(chat.name, chat.color, 48); Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Text(chat.name, color = Color.White, fontWeight = FontWeight.SemiBold); Spacer(Modifier.height(4.dp)); Text(chat.message, color = Muted, fontSize = 12.sp, maxLines = 1) }; Column(horizontalAlignment = Alignment.End) { Text(chat.time, color = Muted, fontSize = 10.sp); if (chat.unread > 0) { Spacer(Modifier.height(6.dp)); Box(Modifier.background(Purple, CircleShape).padding(horizontal = 7.dp, vertical = 2.dp)) { Text(chat.unread.toString(), color = Color.White, fontSize = 10.sp) } } } } }
