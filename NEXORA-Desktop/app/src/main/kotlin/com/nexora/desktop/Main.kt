package com.nexora.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application

fun main() = application {
    val server = remember { LocalServer() }
    var running by remember { mutableStateOf(false) }
    var port by remember { mutableStateOf("8765") }
    var status by remember { mutableStateOf("Сервер выключен") }
    var boundPort by remember { mutableStateOf<Int?>(null) }

    DisposableEffect(server) {
        onDispose { server.close() }
    }

    Window(
        onCloseRequest = ::exitApplication,
        title = "NEXORA Messenger",
    ) {
        MaterialTheme {
            Surface(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(28.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("NEXORA", style = MaterialTheme.typography.headlineLarge)
                    Text("Connect Beyond · Desktop")
                    Text("Локальный сервер", style = MaterialTheme.typography.titleLarge)
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter(Char::isDigit).take(5) },
                        label = { Text("Порт (1024–65535)") },
                        enabled = !running,
                        singleLine = true
                    )
                    Row {
                        Button(
                            enabled = !running,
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
                            }
                        ) { Text("Запустить") }
                        Spacer(Modifier.width(10.dp))
                        Button(
                            enabled = running,
                            onClick = {
                                server.close()
                                running = false
                                boundPort = null
                                status = "Сервер остановлен"
                            }
                        ) { Text("Остановить") }
                    }
                    Text(status)
                    boundPort?.let { Text("Health-check: http://127.0.0.1:$it/health") }
                    Text(
                        "Это первая desktop-основа. Discovery, защищённый обмен сообщениями, " +
                            "трей и системные уведомления будут подключены отдельными модулями."
                    )
                }
            }
        }
    }
}
