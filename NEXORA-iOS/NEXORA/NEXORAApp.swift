import SwiftUI

@main
struct NEXORAApp: App {
    var body: some Scene { WindowGroup { RootView() .preferredColorScheme(.dark) } }
}

struct ChatItem: Identifiable {
    let id = UUID(); let name: String; let message: String; let time: String; let symbol: String; let tint: Color; let unread: Int
}

struct RootView: View {
    @State private var tab = 0
    @State private var selected: ChatItem?
    @State private var accent = Color(red: 0.776, green: 1.0, blue: 0.239)
    private let items = [
        ChatItem(name: "Алексей", message: "Скину тебе файлы чуть позже", time: "12:30", symbol: "A", tint: .green, unread: 2),
        ChatItem(name: "Дизайн-команда", message: "Мария: новый макет готов", time: "11:48", symbol: "✦", tint: .cyan, unread: 5),
        ChatItem(name: "Мария", message: "Спасибо! 💜", time: "Вчера", symbol: "М", tint: .pink, unread: 0),
        ChatItem(name: "Локальная сеть", message: "Вы подключены поблизости", time: "Пн", symbol: "⌁", tint: .purple, unread: 0)
    ]
    var body: some View {
        ZStack {
            Color(red: 0.051, green: 0.059, blue: 0.071).ignoresSafeArea()
            if let chat = selected { ConversationView(chat: chat, accent: accent) { selected = nil } }
            else {
                VStack(spacing: 20) {
                    HStack { VStack(alignment: .leading, spacing: 2) { Text("NEXORA").font(.system(size: 29, weight: .black, design: .rounded)).tracking(1); Text("L O C A L   M E S S E N G E R").font(.system(size: 8, weight: .medium)).foregroundStyle(.white.opacity(0.5)) }; Spacer(); Button { tab = 3 } label: { Image(systemName: "slider.horizontal.3").font(.title3) } }
                    Group {
                        if tab == 0 { VStack(alignment: .leading, spacing: 14) { Text("Твои диалоги").font(.title2.bold()); HStack { Image(systemName: "magnifyingglass"); Text("Поиск сообщений и людей").foregroundStyle(.white.opacity(0.45)); Spacer() }.padding(14).background(Panel, in: RoundedRectangle(cornerRadius: 16)); ScrollView { LazyVStack(spacing: 10) { ForEach(items) { item in ChatRow(item: item).onTapGesture { selected = item } } } } }
                        } else if tab == 1 { VStack(alignment: .leading, spacing: 14) { Text("Контакты").font(.title2.bold()); ForEach(items) { item in ChatRow(item: item).onTapGesture { selected = item } }; Spacer() } }
                        else if tab == 2 { VStack(alignment: .leading, spacing: 14) { Text("Твои пространства").font(.title2.bold()); ForEach(["Дизайн-команда", "Друзья", "Локальная сеть"], id: \.self) { name in ChatRow(item: ChatItem(name: name, message: "Групповой чат · участники рядом", time: "", symbol: "✦", tint: .cyan, unread: 0)).onTapGesture { selected = ChatItem(name: name, message: "", time: "", symbol: "✦", tint: .cyan, unread: 0) } }; Spacer() } }
                        else { VStack(alignment: .leading, spacing: 18) { Text("Персонализация").font(.title2.bold()); Text("Акцентный цвет").foregroundStyle(.white.opacity(0.6)); HStack(spacing: 15) { ForEach([Color.purple, .cyan, .green, .pink, .orange], id: \.self) { color in Circle().fill(color).frame(width: 42, height: 42).overlay { if accent == color { Image(systemName: "checkmark") } }.onTapGesture { accent = color } } }; Spacer(); Text("NEXORA · версия 0.5.1").foregroundStyle(.white.opacity(0.4)) } }
                    }.frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                    HStack { nav("bubble.left.and.bubble.right.fill", "Чаты", 0); nav("person.2.fill", "Контакты", 1); nav("person.3.fill", "Группы", 2); nav("gearshape.fill", "Настройки", 3) }.padding(.vertical, 12).background(Panel, in: RoundedRectangle(cornerRadius: 22))
                }.padding(.horizontal, 18).padding(.top, 14).padding(.bottom, 8)
            }
        }.tint(accent)
    }
    private func nav(_ icon: String, _ title: String, _ index: Int) -> some View { Button { tab = index } label: { VStack(spacing: 5) { Image(systemName: icon); Text(title).font(.system(size: 10, weight: .medium)) }.foregroundStyle(tab == index ? accent : .white.opacity(0.5)).frame(maxWidth: .infinity) } }
}

private let Panel = Color(red: 0.09, green: 0.105, blue: 0.125)
struct ChatRow: View {
    let item: ChatItem
    var body: some View { HStack(spacing: 12) { Circle().fill(LinearGradient(colors: [item.tint, item.tint.opacity(0.45)], startPoint: .topLeading, endPoint: .bottomTrailing)).frame(width: 48, height: 48).overlay { Text(item.symbol).font(.headline.bold()) }; VStack(alignment: .leading, spacing: 5) { Text(item.name).font(.system(size: 15, weight: .semibold)); Text(item.message).font(.system(size: 12)).foregroundStyle(.white.opacity(0.55)).lineLimit(1) }; Spacer(); VStack(alignment: .trailing, spacing: 6) { Text(item.time).font(.system(size: 10)).foregroundStyle(.white.opacity(0.5)); if item.unread > 0 { Text("\(item.unread)").font(.system(size: 10, weight: .bold)).padding(.horizontal, 7).padding(.vertical, 3).background(Color(red: 0.776, green: 1.0, blue: 0.239), in: Capsule()) } } }.padding(14).background(Panel, in: RoundedRectangle(cornerRadius: 19)) }
}
struct ConversationView: View {
    let chat: ChatItem; let accent: Color; let back: () -> Void
    @State private var draft = ""; @State private var messages = ["Привет! Как дела?", "Всё отлично, рад тебя видеть 👋"]
    var body: some View { VStack(spacing: 16) { HStack { Button(action: back) { Image(systemName: "chevron.left") }; Circle().fill(chat.tint).frame(width: 38, height: 38).overlay { Text(chat.symbol) }; VStack(alignment: .leading) { Text(chat.name).font(.headline); Text("● Рядом · локальная сеть").font(.system(size: 10)).foregroundStyle(.green) }; Spacer(); Image(systemName: "phone") }; ScrollView { VStack(spacing: 12) { ForEach(Array(messages.enumerated()), id: \.offset) { index, message in HStack { if index % 2 == 0 { Text(message).padding(14).background(Panel, in: RoundedRectangle(cornerRadius: 17)); Spacer() } else { Spacer(); Text(message).padding(14).background(accent, in: RoundedRectangle(cornerRadius: 17)) } } } } }; HStack { TextField("Сообщение…", text: $draft).padding(13).background(Panel, in: Capsule()); Button { if !draft.isEmpty { messages.append(draft); draft = "" } } label: { Image(systemName: "paperplane.fill").padding(14).background(accent, in: Circle()) } } }.padding(18) }
}
