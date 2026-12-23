package com.nexora.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application

private val NexoraBg = Color(0xFF080B16)
private val NexoraPanel = Color(0xFF141A2A)
private val NexoraPurple = Color(0xFFC6FF3D)
private val NexoraMuted = Color(0xFF929BB0)

fun main() = application {
    val server = remember { LocalServer() }
    var running by remember { mutableStateOf(false) }
    var port by remember { mutableStateOf("8765") }
    var status by remember { mutableStateOf("Сервер выключен") }
    var boundPort by remember { mutableStateOf<Int?>(null) }

    DisposableEffect(server) {
        onDispose { server.close() }
    }

    Window(onCloseRequest = ::exitApplication, title = "NEXORA Messenger") {
        MaterialTheme(
            colorScheme = darkColorScheme(
                primary = NexoraPurple,
                background = NexoraBg,
                surface = NexoraPanel,
                onBackground = Color.White,
                onSurface = Color.White
            )
        ) {
            Surface(modifier = Modifier.fillMaxSize(), color = NexoraBg) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(30.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("NEXORA", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                            Text("ОБЩАЙСЯ БЕЗ ГРАНИЦ  ·  VERSION 0.5.1", color = NexoraMuted, fontSize = 10.sp, letterSpacing = 1.4.sp)
                        }
                        Text(
                            if (running) "● ONLINE" else "● OFFLINE",
                            color = if (running) Color(0xFF55E6B5) else NexoraMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = NexoraPanel)
                    ) {
                        Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Локальная сеть", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(
                                "Подготовка соединения между устройствами в одной Wi-Fi сети.",
                                color = NexoraMuted,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            OutlinedTextField(
                                value = port,
                                onValueChange = { port = it.filter(Char::isDigit).take(5) },
                                label = { Text("Порт сервера") },
                                enabled = !running,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    focusedBorderColor = NexoraPurple,
                                    unfocusedBorderColor = Color(0xFF39445D),
                                    focusedLabelColor = NexoraPurple,
                                    unfocusedLabelColor = NexoraMuted,
                                    cursorColor = NexoraPurple
                                )
                            )
                            Row {
                                Button(
                                    enabled = !running && (port.toIntOrNull()?.let { it in 1024..65535 } == true),
                                    onClick = {
                                        runCatching { server.start(port.toInt()) }
                                            .onSuccess {
                                                running = true
                                                boundPort = it
                                                status = "Сервер запущен · порт $it"
                                            }
                                            .onFailure {
                                                status = "Ошибка запуска: ${it.message ?: "неизвестная ошибка"}"
                                            }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = NexoraPurple)
                                ) { Text("Запустить") }
                                Spacer(Modifier.width(10.dp))
                                Button(
                                    enabled = running,
                                    onClick = {
                                        server.close()
                                        running = false
                                        boundPort = null
                                        status = "Сервер остановлен"
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF30384D))
                                ) { Text("Остановить") }
                            }
                            Text(status, color = if (running) Color(0xFF55E6B5) else NexoraMuted, fontWeight = FontWeight.SemiBold)
                            boundPort?.let {
                                Text("Проверка: http://127.0.0.1:$it/health", color = Color(0xFF8FCBFF), fontSize = 12.sp)
                            }
                        }
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = NexoraPanel)
                    ) {
                        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Что дальше", color = Color.White, fontWeight = FontWeight.Bold)
                            Text("Автообнаружение устройств · защищённое подключение · синхронизация чатов · облачный резервный маршрут.", color = NexoraMuted, lineHeight = 20.sp)
                            Text("Текущая сборка — интерфейс и проверка доступности локального сервера. Реальная доставка сообщений ещё разрабатывается.", color = NexoraMuted, fontSize = 11.sp, lineHeight = 16.sp)
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                }
            }
        }
    }
}
