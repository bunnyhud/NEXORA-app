package com.nexora.app

import android.os.Bundle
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

private val Bg = Color(0xFF080B16)
private val Panel = Color(0xFF141A2A)
private val Muted = Color(0xFF929BB0)
private val Purple = Color(0xFF8155FF)
private val Cyan = Color(0xFF22C5F5)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { NexoraApp() }
    }
}

private enum class ChatKind(val title: String) {
    PERSONAL("Личные"), GROUP("Группы"), CHANNEL("Каналы")
}
private data class Conversation(
    val title: String,
    val preview: String,
    val time: String,
    val kind: ChatKind,
    val unread: Int = 0,
    val favorite: Boolean = false
)

@Composable
fun NexoraApp() {
    var page by remember { mutableStateOf("Сообщения") }
    var filter by remember { mutableStateOf("Все") }
    var search by remember { mutableStateOf("") }
    var accent by remember { mutableStateOf(Purple) }
    var showProfile by remember { mutableStateOf(false) }
    var conversations by remember { mutableStateOf(emptyList<Conversation>()) }

    val visible = conversations.filter {
        (filter == "Все" || (filter == "Избранное" && it.favorite) || it.kind.title == filter) &&
            (search.isBlank() || it.title.contains(search, true) || it.preview.contains(search, true))
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = accent, background = Bg, surface = Panel)) {
        Surface(Modifier.fillMaxSize(), color = Bg) {
            Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
                Spacer(Modifier.height(20.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("NEXORA", fontSize = 29.sp, fontWeight = FontWeight.Black, color = Color.White)
                        Text("ОБЩАЙСЯ БЕЗ ГРАНИЦ", fontSize = 9.sp, letterSpacing = 2.5.sp, color = Muted)
                    }
                    IconButton(onClick = { page = "Профиль" }) {
                        Icon(Icons.Default.AccountCircle, "Профиль", tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                }
                Spacer(Modifier.height(22.dp))
                when (page) {
                    "Сообщения" -> {
                        Text("Сообщения", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Spacer(Modifier.height(14.dp))
                        OutlinedTextField(
                            value = search, onValueChange = { search = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("Поиск чатов и людей", color = Muted) },
                            leadingIcon = { Icon(Icons.Default.Search, null, tint = Muted) },
                            shape = RoundedCornerShape(17.dp), singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = accent, unfocusedBorderColor = Panel,
                                focusedContainerColor = Panel, unfocusedContainerColor = Panel,
                                focusedTextColor = Color.White, unfocusedTextColor = Color.White
                            )
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            listOf("Все", "Личные", "Группы", "Каналы", "Избранное").forEach { item ->
                                FilterChip(selected = filter == item, onClick = { filter = item }, label = { Text(item) },
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = accent.copy(alpha = .22f), selectedLabelColor = Color.White, labelColor = Muted))
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        if (visible.isEmpty()) {
                            Box(Modifier.fillMaxWidth().height(360.dp), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(Modifier.size(76.dp).background(Panel, CircleShape), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Forum, null, tint = accent, modifier = Modifier.size(34.dp))
                                    }
                                    Spacer(Modifier.height(16.dp))
                                    Text(if (search.isBlank()) "Здесь пока пусто" else "Ничего не найдено", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                                    Spacer(Modifier.height(6.dp))
                                    Text(if (search.isBlank()) "Твои личные чаты, группы и каналы\nпоявятся здесь." else "Попробуй изменить запрос.", color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
                                }
                            }
                        } else {
                            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                items(visible) { chat ->
                                    ConversationRow(chat, accent) {
                                        conversations = conversations.map { if (it == chat) it.copy(favorite = !it.favorite) else it }
                                    }
                                }
                            }
                        }
                    }
                    "Контакты" -> EmptyPage(Icons.Default.People, "Контакты", "Контакты появятся после подключения поиска пользователей.")
                    else -> {
                        Text("Твой профиль", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Spacer(Modifier.height(18.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(20.dp)).padding(18.dp)) {
                            Box(Modifier.size(58.dp).background(Brush.linearGradient(listOf(accent, Cyan)), CircleShape), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Person, null, tint = Color.White, modifier = Modifier.size(32.dp))
                            }
                            Spacer(Modifier.width(14.dp))
                            Column { Text("Мой профиль", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp); Text("Аккаунт ещё не подключён", color = Muted, fontSize = 12.sp) }
                        }
                        Spacer(Modifier.height(22.dp))
                        Text("Внешний вид", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                            listOf(Purple, Cyan, Color(0xFF00C98D), Color(0xFFFF5680), Color(0xFFFFA52F)).forEach { c ->
                                Box(Modifier.size(38.dp).background(c, CircleShape).clickable { accent = c }, contentAlignment = Alignment.Center) {
                                    if (accent == c) Icon(Icons.Default.Check, null, tint = Color.White)
                                }
                            }
                        }
                        Spacer(Modifier.height(22.dp))
                        Text("NEXORA · версия 0.2.0", color = Muted, fontSize = 12.sp)
                        Spacer(Modifier.height(8.dp))
                        Text("Это обновление интерфейса. Для реальных аккаунтов, доставки сообщений и синхронизации нужен сервер.", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
                    }
                }
                Spacer(Modifier.height(8.dp))
                NavigationBar(containerColor = Panel, contentColor = Muted) {
                    listOf("Сообщения" to Icons.Default.ChatBubble, "Контакты" to Icons.Default.People, "Профиль" to Icons.Default.Person).forEach { (name, icon) ->
                        NavigationBarItem(selected = page == name, onClick = { page = name }, icon = { Icon(icon, null) }, label = { Text(name, fontSize = 10.sp) },
                            colors = NavigationBarItemDefaults.colors(selectedIconColor = accent, selectedTextColor = accent, indicatorColor = accent.copy(alpha = .16f)))
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun ConversationRow(chat: Conversation, accent: Color, onFavorite: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(46.dp).background(Brush.linearGradient(listOf(accent, Cyan)), CircleShape), contentAlignment = Alignment.Center) {
            Icon(when (chat.kind) { ChatKind.PERSONAL -> Icons.Default.Person; ChatKind.GROUP -> Icons.Default.Groups; ChatKind.CHANNEL -> Icons.Default.Campaign }, null, tint = Color.White)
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

@Composable
private fun EmptyPage(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, description: String) {
    Box(Modifier.fillMaxWidth().height(360.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = Purple, modifier = Modifier.size(44.dp))
            Spacer(Modifier.height(14.dp))
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 19.sp)
            Spacer(Modifier.height(6.dp))
            Text(description, color = Muted, fontSize = 13.sp)
        }
    }
}
