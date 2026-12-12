import SwiftUI
import WidgetKit
import UserNotifications

@MainActor
final class Store: ObservableObject {
    @Published var data: AppData
    @Published var askAI: String? = nil
    /// Navigation requests: "nzt", "brief", "review", "focus:N", "task:ID", "task5:ID", "alarm:ID", "voice".
    @Published var openRequest: String? = nil

    init() { data = Shared.load() }

    func save() {
        Shared.save(data)
        WidgetCenter.shared.reloadAllTimelines()
    }

    func reload() { data = Shared.load() }

    func mutate(_ change: (inout AppData) -> Void) {
        change(&data)
        save()
    }

    // MARK: Tasks
    func upsert(_ t: TaskItem) {
        mutate { d in
            if let i = d.tasks.firstIndex(where: { $0.id == t.id }) { d.tasks[i] = t } else { d.tasks.append(t) }
        }
        Notifier.schedule(t)
        Alarms.schedule(t)
    }

    func toggle(_ id: UUID) {
        mutate { d in
            if let i = d.tasks.firstIndex(where: { $0.id == id }) {
                d.tasks[i].done.toggle()
                d.tasks[i].doneAt = d.tasks[i].done ? Date() : nil
            }
        }
        if let t = data.tasks.first(where: { $0.id == id }) { Notifier.schedule(t); Alarms.schedule(t) }
    }

    func toggleStar(_ id: UUID) {
        mutate { d in
            if let i = d.tasks.firstIndex(where: { $0.id == id }) { d.tasks[i].important.toggle() }
        }
    }

    func toggleSub(_ taskID: UUID, _ subID: UUID) {
        mutate { d in
            if let i = d.tasks.firstIndex(where: { $0.id == taskID }),
               let j = d.tasks[i].subtasks.firstIndex(where: { $0.id == subID }) {
                d.tasks[i].subtasks[j].done.toggle()
            }
        }
    }

    func deleteTask(_ id: UUID) {
        mutate { d in d.tasks.removeAll { $0.id == id } }
        Notifier.cancel(id)
        Alarms.cancel(id)
    }

    // MARK: NZT
    func setNzt(_ f: (inout NztSettings) -> Void) {
        mutate { d in
            f(&d.nzt)
            if d.nzt.enabled && d.protocolItems.isEmpty { d.protocolItems = Nzt.defaultProtocol() }
        }
        Notifier.scheduleNzt(data)
        Alarms.scheduleWake(data.nzt)
    }
    func updDay(_ k: String = Date().dayKey, _ f: (inout DayNote) -> Void) {
        mutate { d in var n = d.day(k); f(&n); d.days[k] = n }
    }
    func setMainTask(_ id: UUID?, day: Date = Date()) { updDay(day.dayKey) { $0.mainTaskId = id } }
    func toggleProtocol(_ id: UUID) {
        updDay { n in if n.protocolDone.contains(id) { n.protocolDone.removeAll { $0 == id } } else { n.protocolDone.append(id) } }
    }
    func upsertProtocol(_ p: ProtocolItem) {
        mutate { d in
            if let i = d.protocolItems.firstIndex(where: { $0.id == p.id }) { d.protocolItems[i] = p } else { d.protocolItems.append(p) }
            d.protocolItems.sort { $0.time < $1.time }
        }
        Notifier.scheduleNzt(data)
    }
    func deleteProtocol(_ id: UUID) { mutate { d in d.protocolItems.removeAll { $0.id == id } }; Notifier.scheduleNzt(data) }
    func addFocus(_ minutes: Int, _ title: String) { if minutes > 0 { mutate { $0.focus.append(FocusSession(minutes: minutes, title: title)) } } }
    func setSleep(_ k: String, _ s: SleepLog?) { mutate { $0.sleep[k] = s } }
    func addIdea(_ t: String) {
        let v = t.trimmingCharacters(in: .whitespacesAndNewlines)
        if !v.isEmpty { mutate { $0.ideas.insert(Idea(text: v), at: 0) } }
    }
    func deleteIdea(_ id: UUID) { mutate { $0.ideas.removeAll { $0.id == id } } }
    func addWin(_ t: String) {
        let v = t.trimmingCharacters(in: .whitespacesAndNewlines)
        if !v.isEmpty { mutate { $0.wins.insert(Win(text: v), at: 0) } }
    }
    func deleteWin(_ id: UUID) { mutate { $0.wins.removeAll { $0.id == id } } }
    func logEnergy(_ v: Int) {
        let k = Date().dayKey, h = String(Cal.ru.component(.hour, from: Date()))
        mutate { d in var m = d.energy[k] ?? [:]; m[h] = v; d.energy[k] = m }
    }
    func moveTask(_ id: UUID, to day: Date) {
        mutate { d in if let i = d.tasks.firstIndex(where: { $0.id == id }) {
            d.tasks[i].day = day.startOfDay
            if let t = d.tasks[i].time {
                let c = Cal.ru.dateComponents([.hour, .minute], from: t)
                d.tasks[i].time = Cal.ru.date(bySettingHour: c.hour ?? 9, minute: c.minute ?? 0, second: 0, of: day)
            }
        } }
        if let t = data.tasks.first(where: { $0.id == id }) { Notifier.schedule(t); Alarms.schedule(t) }
    }
    func moveUndone(from: Date, to: Date) {
        for t in data.tasks(on: from) where !t.done { moveTask(t.id, to: to) }
    }

    // MARK: Goals
    func upsertGoal(_ g: Goal) {
        mutate { d in
            if let i = d.goals.firstIndex(where: { $0.id == g.id }) { d.goals[i] = g } else { d.goals.append(g) }
        }
    }

    func deleteGoal(_ id: UUID) {
        mutate { d in
            d.goals.removeAll { $0.id == id }
            for i in d.tasks.indices where d.tasks[i].goalId == id { d.tasks[i].goalId = nil }
        }
    }

    func addSampleGoals() {
        let samples: [(String, String)] = [("Работа", "💼"), ("Личное", "🙋"), ("Здоровье", "🎾"), ("Деньги", "💰"), ("Обучение", "📚"), ("Семья", "🏡")]
        mutate { d in
            for (i, s) in samples.enumerated() { d.goals.append(Goal(title: s.0, emoji: s.1, color: i)) }
        }
    }

    // MARK: Habits
    func upsertHabit(_ h: Habit) {
        mutate { d in
            if let i = d.habits.firstIndex(where: { $0.id == h.id }) { d.habits[i] = h } else { d.habits.append(h) }
        }
        Notifier.scheduleHabit(h)
    }

    func tapHabit(_ id: UUID) {
        mutate { d in
            if let i = d.habits.firstIndex(where: { $0.id == id }) { d.habits[i].tap() }
        }
    }

    func deleteHabit(_ id: UUID) {
        mutate { d in d.habits.removeAll { $0.id == id } }
        Notifier.cancelHabit(id)
    }

    func setMood(_ level: Int, on day: Date) { mutate { d in d.moods[day.dayKey] = level } }

    // MARK: Money
    func addTx(_ t: Transaction) { mutate { d in d.transactions.append(t) } }
    func deleteTx(_ id: UUID) { mutate { d in d.transactions.removeAll { $0.id == id } } }

    // MARK: AI actions
    func apply(action a: [String: Any]) -> String {
        let type = a["type"] as? String ?? ""
        let title = (a["title"] as? String) ?? ""
        switch type {
        case "task":
            var t = TaskItem(title: title)
            t.note = a["note"] as? String ?? ""
            if let ds = a["date"] as? String, let d = DF.key.date(from: ds) { t.day = d.startOfDay }
            if let ts = a["time"] as? String, let tm = DF.time.date(from: ts) {
                let c = Cal.ru.dateComponents([.hour, .minute], from: tm)
                t.time = Cal.ru.date(bySettingHour: c.hour ?? 9, minute: c.minute ?? 0, second: 0, of: t.day)
                t.remind = (a["remind"] as? Bool) ?? true
            }
            t.important = (a["important"] as? Bool) ?? false
            if let gname = a["goal"] as? String,
               let g = data.goals.first(where: { $0.title.lowercased() == gname.lowercased() }) { t.goalId = g.id }
            if let subs = a["subtasks"] as? [String] { t.subtasks = subs.map { Subtask(title: $0) } }
            upsert(t)
            return "Задача добавлена"
        case "goal":
            upsertGoal(Goal(title: title, emoji: a["emoji"] as? String ?? "🎯", color: data.goals.count))
            return "Цель добавлена"
        case "habit":
            let target = (a["target"] as? Int) ?? Int((a["target"] as? Double) ?? 1)
            upsertHabit(Habit(title: title, emoji: a["emoji"] as? String ?? "✨", weekly: (a["weekly"] as? Bool) ?? false, target: max(1, target)))
            return "Привычка добавлена"
        case "tx":
            let amount = (a["amount"] as? Double) ?? Double((a["amount"] as? Int) ?? 0)
            addTx(Transaction(income: (a["kind"] as? String) == "in", amount: amount,
                              category: a["category"] as? String ?? "Другое", note: a["note"] as? String ?? ""))
            return "Записано"
        default:
            return "Неизвестное действие"
        }
    }
}

enum Notifier {
    static func requestAuth() {
        let c = UNUserNotificationCenter.current()
        c.requestAuthorization(options: [.alert, .sound, .badge]) { _, _ in }
        let snooze = UNNotificationAction(identifier: "SNOOZE", title: "Отложить на 10 мин")
        let start = UNNotificationAction(identifier: "START", title: "Начать", options: [.foreground])
        c.setNotificationCategories([UNNotificationCategory(identifier: "TASK", actions: [start, snooze], intentIdentifiers: [])])
    }

    static func snooze(_ id: UUID, minutes: Int = 10) {
        let d = Shared.load()
        guard let t = d.tasks.first(where: { $0.id == id }) else { return }
        let content = UNMutableNotificationContent()
        content.title = "⏰ \(t.title)"
        content.body = "Отложено на \(minutes) мин"
        content.sound = .default
        content.categoryIdentifier = "TASK"
        content.userInfo = ["task": id.uuidString]
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "snooze-\(id.uuidString)", content: content,
            trigger: UNTimeIntervalNotificationTrigger(timeInterval: TimeInterval(minutes * 60), repeats: false)))
    }

    static func schedule(_ t: TaskItem) {
        let c = UNUserNotificationCenter.current()
        c.removePendingNotificationRequests(withIdentifiers: [t.id.uuidString])
        guard t.remind, !t.done, let time = t.time, time > Date() else { return }
        let content = UNMutableNotificationContent()
        content.title = t.title
        content.body = t.note.isEmpty ? "Напоминание · \(time.timeString)" : t.note
        content.sound = .default
        content.categoryIdentifier = "TASK"
        content.userInfo = ["task": t.id.uuidString]
        let comps = Cal.ru.dateComponents([.year, .month, .day, .hour, .minute], from: time)
        c.add(UNNotificationRequest(identifier: t.id.uuidString, content: content,
                                    trigger: UNCalendarNotificationTrigger(dateMatching: comps, repeats: false)))
    }

    static func cancelHabit(_ id: UUID) {
        var ids = ["habit-\(id.uuidString)"]
        for i in 0..<30 { ids.append("habit-\(id.uuidString)-\(i)") }
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: ids)
    }

    static func scheduleHabit(_ h: Habit) {
        cancelHabit(h.id)
        let c = UNUserNotificationCenter.current()
        for (i, t) in h.times.prefix(30).enumerated() {
            var comps = Cal.ru.dateComponents([.hour, .minute], from: t)
            if h.weekly, let wd = h.remindWeekday { comps.weekday = wd }
            let content = UNMutableNotificationContent()
            content.title = "\(h.emoji) \(h.title)"
            content.body = h.weekly ? "Привычка на неделю: цель \(h.target) раз" :
                (h.times.count > 1 ? "Пора выполнить привычку (\(i + 1) из \(h.times.count)) 💪" : "Пора выполнить привычку 💪")
            content.sound = .default
            c.add(UNNotificationRequest(identifier: "habit-\(h.id.uuidString)-\(i)", content: content,
                                        trigger: UNCalendarNotificationTrigger(dateMatching: comps, repeats: true)))
        }
    }

    static func cancel(_ id: UUID) {
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: [id.uuidString])
    }

    static func focusEnd(after seconds: Int, title: String) {
        let c = UNUserNotificationCenter.current()
        c.removePendingNotificationRequests(withIdentifiers: ["focus"])
        guard seconds > 0 else { return }
        let content = UNMutableNotificationContent()
        content.title = "Фокус завершён 🎉"
        content.body = title
        content.sound = .default
        c.add(UNNotificationRequest(identifier: "focus", content: content,
                                    trigger: UNTimeIntervalNotificationTrigger(timeInterval: TimeInterval(seconds), repeats: false)))
    }

    static func hm(_ s: String) -> (Int, Int)? {
        let p = s.split(separator: ":").compactMap { Int($0) }
        return p.count == 2 ? (p[0], p[1]) : nil
    }

    /// Daily NZT reminders: protocol items, briefing, review, wind-down.
    static func scheduleNzt(_ d: AppData) {
        let c = UNUserNotificationCenter.current()
        c.getPendingNotificationRequests { reqs in
            c.removePendingNotificationRequests(withIdentifiers: reqs.map(\.identifier).filter { $0.hasPrefix("nzt-") })
            guard d.nzt.enabled else { return }
            func add(_ id: String, _ time: String, _ title: String, _ body: String, open: String) {
                guard let (h, m) = hm(time) else { return }
                let content = UNMutableNotificationContent()
                content.title = title
                content.body = body
                content.sound = .default
                content.userInfo = ["open": open]
                c.add(UNNotificationRequest(identifier: id, content: content,
                                            trigger: UNCalendarNotificationTrigger(dateMatching: DateComponents(hour: h, minute: m), repeats: true)))
            }
            if !d.nzt.wakeAlarm || !Alarms.available {
                add("nzt-wake", d.nzt.wake, "☀️ Брифинг дня", "Открой, чтобы спланировать день", open: "brief")
            }
            add("nzt-review", d.nzt.review, "📝 Вечерний разбор", "Подведи итоги дня и выбери главную задачу на завтра", open: "review")
            if let (h, m) = hm(d.nzt.bed) {
                let total = ((h * 60 + m - d.nzt.windDown) % 1440 + 1440) % 1440
                add("nzt-wind", String(format: "%02d:%02d", total / 60, total % 60), "🌙 Пора сворачиваться",
                    "Через \(d.nzt.windDown) мин сон в \(d.nzt.bed). Убери экраны.", open: "nzt")
            }
            for p in d.protocolItems where p.notify && p.time != d.nzt.wake && p.time != d.nzt.review {
                add("nzt-p-\(p.id.uuidString)", p.time, "\(p.emoji) \(p.title)", "Протокол дня · \(p.time)", open: "nzt")
            }
        }
    }

    static func cancelFocus() {
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: ["focus"])
    }
}
