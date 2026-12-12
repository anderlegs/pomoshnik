import SwiftUI
import AppIntents

// MARK: - Voice command parser

enum Commands {
    struct Res { let say: String; var open: String? = nil }

    private static let weekdays = ["понедельник", "вторник", "сред", "четверг", "пятниц", "суббот", "воскресень"]
    private static let catSyn: [String: [String]] = [
        "Еда": ["ед", "продукт", "обед", "ужин", "завтрак", "кафе", "магазин"],
        "Транспорт": ["транспорт", "такси", "бензин", "проезд", "автобус", "заправ"],
        "Жильё": ["жиль", "квартир", "аренд", "коммунал"],
        "Связь": ["связ", "интернет", "телефон"],
        "Здоровье": ["здоров", "аптек", "лекарств", "врач"],
        "Одежда": ["одежд", "обув"],
        "Развлечения": ["развлеч", "кино", "игр"],
        "Подписки": ["подписк"],
        "Зарплата": ["зарплат", "зп"],
        "Подработка": ["подработк", "заказ", "фриланс", "кворк"],
    ]

    private static func match(_ pattern: String, _ s: String) -> (range: Range<String.Index>, groups: [String])? {
        guard let re = try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive]) else { return nil }
        let ns = s as NSString
        guard let m = re.firstMatch(in: s, range: NSRange(location: 0, length: ns.length)), let r = Range(m.range, in: s) else { return nil }
        let groups = (0..<m.numberOfRanges).map { i -> String in
            let rr = m.range(at: i)
            return rr.location == NSNotFound ? "" : ns.substring(with: rr)
        }
        return (r, groups)
    }

    private static func extractDay(_ s: String) -> (Date?, String) {
        let now = Date().startOfDay
        if let m = match("(?<![а-яё])(послезавтра|завтра|сегодня)(?![а-яё])", s) {
            let w = m.groups[1].lowercased()
            let d = w == "сегодня" ? now : w == "завтра" ? now.adding(days: 1) : now.adding(days: 2)
            var r = s; r.removeSubrange(m.range); return (d, r)
        }
        if let m = match("(?<![а-яё])во?\\s+(понедельник|вторник|среду|четверг|пятницу|субботу|воскресенье)(?![а-яё])", s) {
            let w = m.groups[1].lowercased()
            if let idx = weekdays.firstIndex(where: { w.hasPrefix($0) }) {
                let target = idx == 6 ? 1 : idx + 2 // Calendar weekday: 1 = Sunday
                var d = now.adding(days: 1)
                while Cal.ru.component(.weekday, from: d) != target { d = d.adding(days: 1) }
                var r = s; r.removeSubrange(m.range); return (d, r)
            }
        }
        return (nil, s)
    }

    private static func extractTime(_ s: String) -> ((Int, Int)?, String) {
        if let m = match("через\\s+(\\d+)\\s*(минут[уы]?|мин|час(?:а|ов)?)", s), let n = Int(m.groups[1]) {
            let t = Date().addingTimeInterval(TimeInterval(m.groups[2].lowercased().hasPrefix("час") ? n * 3600 : n * 60))
            var r = s; r.removeSubrange(m.range)
            return ((Cal.ru.component(.hour, from: t), Cal.ru.component(.minute, from: t)), r)
        }
        if let m = match("(?<![а-яё])(?:в|на|к)\\s+(\\d{1,2})(?:[:.\\s](\\d{2}))?\\s*(?:час(?:а|ов)?)?\\s*(утра|дня|вечера|ночи)?(?![а-яё])", s),
           var h = Int(m.groups[1]) {
            let min = Int(m.groups[2]) ?? 0
            switch m.groups[3].lowercased() {
            case "дня", "вечера": if h < 12 { h += 12 }
            case "ночи": if h == 12 { h = 0 }
            default: break
            }
            if (0...23).contains(h), (0...59).contains(min) { var r = s; r.removeSubrange(m.range); return ((h, min), r) }
        }
        return (nil, s)
    }

    private static func cleanTitle(_ s: String) -> String {
        var t = s.replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
            .trimmingCharacters(in: CharacterSet(charactersIn: " ,.!?:-"))
        t = t.replacingOccurrences(of: "^(что|чтобы|о том,? что|про)\\s+", with: "", options: [.regularExpression, .caseInsensitive])
        return t.capFirst
    }

    private static func taskFrom(_ raw: String, important: Bool = false) -> TaskItem {
        let (day, r1) = extractDay(raw)
        let (time, r2) = extractTime(r1)
        var t = TaskItem(title: cleanTitle(r2).isEmpty ? "Задача" : cleanTitle(r2))
        t.day = (day ?? Date()).startOfDay
        if let (h, m) = time {
            t.time = Cal.ru.date(bySettingHour: h, minute: m, second: 0, of: t.day)
            t.remind = true
        }
        t.important = important
        return t
    }

    private static func when(_ t: TaskItem) -> String {
        let day = t.day.isSameDay(Date()) ? "сегодня" : t.day.isSameDay(Date().adding(days: 1)) ? "завтра" : DF.dayMonth.string(from: t.day)
        return day + (t.time.map { " в " + $0.timeString } ?? "")
    }

    private static func plural(_ n: Int) -> String {
        if n % 10 == 1 && n % 100 != 11 { return "задача" }
        if (2...4).contains(n % 10) && !(12...14).contains(n % 100) { return "задачи" }
        return "задач"
    }

    @MainActor
    static func runStandalone(_ text: String) async -> Res { await run(store: Store(), text) }

    @MainActor
    static func run(store: Store, _ text: String) async -> Res {
        let c = text.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "^(эй\\s+|окей\\s+)?помощник[,!.\\s]*", with: "", options: [.regularExpression, .caseInsensitive])
        guard !c.isEmpty else { return Res(say: "Слушаю. Скажи, например: добавь задачу позвонить маме завтра в 10.") }
        let low = c.lowercased()
        func after(_ keys: String...) -> String? {
            for k in keys where low.hasPrefix(k) { return String(c.dropFirst(k.count)).trimmingCharacters(in: .whitespaces) }
            return nil
        }

        if let r = after("главная задача", "главной задачей", "сделай главной задачей", "главное на сегодня") {
            let t = taskFrom(r, important: true)
            store.upsert(t); store.setMainTask(t.id, day: t.day)
            return Res(say: "Главная задача на \(when(t)): \(t.title).")
        }
        if let r = after("напомни мне", "напомни", "поставь напоминание", "создай напоминание") {
            let t = taskFrom(r)
            store.upsert(t)
            return Res(say: t.time != nil ? "Напомню \(when(t)): \(t.title)." : "Записал на \(when(t)): \(t.title). Время не расслышал — без напоминания.")
        }
        if let r = after("добавь задачу", "добавь задача", "создай задачу", "новая задача", "запиши задачу", "добавь в задачи", "задача", "добавь") {
            let t = taskFrom(r)
            store.upsert(t)
            return Res(say: "Добавил задачу на \(when(t)): \(t.title).")
        }
        if let r = after("запиши идею", "запиши мысль", "сохрани идею", "идея", "мысль") {
            store.addIdea(cleanTitle(r)); return Res(say: "Идея сохранена.")
        }
        if let r = after("запиши победу", "победа") { store.addWin(cleanTitle(r)); return Res(say: "Отличная победа! Записал.") }
        if let r = after("отметь привычку", "выполнил привычку", "отметь") {
            let words = r.lowercased().split(separator: " ").filter { $0.count > 3 }
            if let h = store.data.habits.first(where: { h in words.contains { h.title.lowercased().contains($0.dropLast()) } }) {
                if !h.isDone() { store.tapHabit(h.id) }
                return Res(say: "Отметил привычку: \(h.title).")
            }
            return Res(say: "Не нашёл такую привычку.")
        }
        let isOut = ["расход", "потратил", "трата", "заплатил", "купил", "запиши расход"].contains { low.hasPrefix($0) }
        let isIn = ["доход", "получил", "заработал", "запиши доход", "пришло"].contains { low.hasPrefix($0) }
        if isOut || isIn {
            guard let m = match("(\\d[\\d\\s]*(?:[.,]\\d+)?)", c),
                  let a = Double(m.groups[1].replacingOccurrences(of: " ", with: "").replacingOccurrences(of: ",", with: ".")) else {
                return Res(say: "Не расслышал сумму.")
            }
            let list = isIn ? MoneyCats.income : MoneyCats.expense
            let cat = list.first { cat in (catSyn[cat] ?? [String(cat.lowercased().dropLast())]).contains { low.contains($0) } } ?? "Другое"
            let note = cleanTitle(c.replacingOccurrences(of: "\\d[\\d\\s.,]*", with: " ", options: .regularExpression))
            store.addTx(Transaction(income: isIn, amount: a, category: cat, note: note))
            return Res(say: "\(isIn ? "Доход" : "Расход") \(formatMoney(a, store.data.currency)), категория \(cat).")
        }
        if ["что у меня", "мои задачи", "план на сегодня", "какие задачи", "что сегодня", "что на сегодня"].contains(where: { low.contains($0) }) {
            let tomorrow = low.contains("завтра")
            let day = tomorrow ? Date().adding(days: 1) : Date()
            let tasks = store.data.tasks(on: day).filter { !$0.done }
            if tasks.isEmpty { return Res(say: tomorrow ? "На завтра задач нет." : "На сегодня задач не осталось. Красавчик!") }
            let main = store.data.mainTask(day).flatMap { $0.done ? nil : $0 }
            let list = tasks.prefix(7).map { ($0.time.map { "в " + $0.timeString + " " } ?? "") + $0.title }.joined(separator: ". ")
            return Res(say: (main.map { "Главное: \($0.title). " } ?? "") + "\(tomorrow ? "Завтра" : "Сегодня") \(tasks.count) \(plural(tasks.count)): \(list).")
        }
        if low.hasPrefix("фокус") || low.contains("запусти фокус") || low.contains("таймер") {
            let m = match("(\\d+)", low).flatMap { Int($0.groups[1]) }.map { min(max($0, 1), 180) } ?? 25
            return Res(say: "Запускаю фокус на \(m) минут.", open: "focus:\(m)")
        }
        if low.contains("брифинг") || low.contains("план дня") { return Res(say: "Открываю брифинг.", open: "brief") }
        if low.contains("разбор") || low.contains("итоги дня") { return Res(say: "Открываю вечерний разбор.", open: "review") }
        if low.contains("индекс") || low.contains("ясност") {
            return Res(say: "Индекс ясности сегодня \(Nzt.clarity(store.data, Date()).total) из 100.")
        }
        do {
            let reply = try await AI.complete(system: AI.systemPrompt(store.data) +
                "\n\nЭто голосовая команда. Отвечай очень коротко, 1–2 предложения, без markdown. Если просят что-то добавить или записать — обязательно добавь action-блоки.",
                user: c)
            var say: [String] = []
            var applied = 0
            for seg in parseSegments(reply) {
                switch seg {
                case .text(let t): say.append(t)
                case .action(_, let a): _ = store.apply(action: a); applied += 1
                }
            }
            let s = say.joined(separator: " ").trimmingCharacters(in: .whitespacesAndNewlines)
            return Res(say: s.isEmpty ? (applied > 0 ? "Готово." : "Не понял команду.") : s)
        } catch {
            return Res(say: "Не понял команду, а ИИ недоступен: \(error.localizedDescription)")
        }
    }
}

// MARK: - Siri / Shortcuts / Action button

struct VoiceCommandIntent: AppIntent {
    static var title: LocalizedStringResource = "Команда Помощнику"
    static var description = IntentDescription("Добавить задачу, расход, идею или узнать план — голосом.")

    @Parameter(title: "Команда", requestValueDialog: IntentDialog("Что сделать?"))
    var text: String

    init() {}

    func perform() async throws -> some IntentResult & ProvidesDialog {
        let r = await Commands.runStandalone(text)
        return .result(dialog: "\(r.say)")
    }
}

struct TodayPlanIntent: AppIntent {
    static var title: LocalizedStringResource = "План на сегодня"
    static var description = IntentDescription("Помощник прочитает задачи на сегодня.")

    init() {}

    func perform() async throws -> some IntentResult & ProvidesDialog {
        let r = await Commands.runStandalone("что у меня сегодня")
        return .result(dialog: "\(r.say)")
    }
}

struct PomoShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(intent: VoiceCommandIntent(),
                    phrases: ["Команда \(.applicationName)", "Попроси \(.applicationName)", "Скажи \(.applicationName)", "Добавь в \(.applicationName)"],
                    shortTitle: "Команда", systemImageName: "mic.fill")
        AppShortcut(intent: TodayPlanIntent(),
                    phrases: ["Что у меня сегодня в \(.applicationName)", "План на сегодня в \(.applicationName)"],
                    shortTitle: "План на сегодня", systemImageName: "list.bullet")
    }
}

// MARK: - In-app voice command sheet

struct VoiceCommandSheet: View {
    @EnvironmentObject var store: Store
    @Environment(\.dismiss) private var dismiss
    @StateObject private var voice = VoiceIO()
    @State private var reply = ""
    @State private var busy = false

    var body: some View {
        VStack(spacing: 16) {
            Text(voice.recording ? "Говори…" : busy ? "Выполняю…" : "Голосовая команда")
                .font(.subheadline.weight(.semibold)).foregroundStyle(Color.secondary)
                .padding(.top, 24)
            if !voice.transcript.isEmpty {
                Text("«\(voice.transcript)»").font(.title3.weight(.semibold)).multilineTextAlignment(.center)
            }
            if !reply.isEmpty {
                Text(reply).font(.body).foregroundStyle(Palette.accent).multilineTextAlignment(.center)
            }
            if let e = voice.error { Text(e).font(.footnote).foregroundStyle(Palette.red) }
            if voice.recording && voice.transcript.isEmpty {
                Text("Например: «добавь задачу позвонить маме завтра в 10», «потратил 500 на еду», «что у меня сегодня»")
                    .font(.footnote).foregroundStyle(Color.secondary).multilineTextAlignment(.center)
            }
            Spacer(minLength: 0)
            Button { voice.toggleRecording() } label: {
                Image(systemName: voice.recording ? "stop.fill" : "mic.fill")
                    .font(.system(size: 32, weight: .semibold)).foregroundStyle(.white)
                    .frame(width: 80, height: 80)
                    .background(Circle().fill(voice.recording ? Palette.red : Palette.accent))
                    .scaleEffect(voice.recording ? 1.08 : 1)
                    .animation(.easeInOut(duration: 0.6).repeatForever(autoreverses: true), value: voice.recording)
            }
            .buttonStyle(.plain)
            Text("Подсказка: скажи «Привет, Siri, команда Помощник» — и говори без рук. Ещё можно повесить команду на кнопку действия iPhone.")
                .font(.caption).foregroundStyle(Color.secondary).multilineTextAlignment(.center)
                .padding(.bottom, 16)
        }
        .padding(.horizontal, 24)
        .presentationDetents([.medium])
        .task { await voice.startRecording() }
        .onChange(of: voice.recording) { was, now in
            guard was, !now else { return }
            let t = voice.transcript.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !t.isEmpty else { return }
            busy = true
            Task {
                let r = await Commands.run(store: store, t)
                reply = r.say
                busy = false
                Speaker.shared.speak(r.say)
                if let o = r.open {
                    try? await Task.sleep(nanoseconds: 900_000_000)
                    store.openRequest = o
                    dismiss()
                }
            }
        }
        .onDisappear { voice.stopRecording() }
    }
}
