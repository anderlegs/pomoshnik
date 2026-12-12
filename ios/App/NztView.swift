import SwiftUI

enum NztAI {
    static func context(_ d: AppData, _ day: Date) -> String {
        let k = day.dayKey
        let tasks = d.tasks(on: day)
        let main = d.mainTask(day)
        var s = "Дата: \(k) (\(DF.weekday.string(from: day))).\n"
        if !d.name.isEmpty { s += "Имя: \(d.name).\n" }
        var items: [String] = []
        for t in tasks {
            var line: String = ""
            if let tm = t.time { line += tm.timeString + " " }
            line += t.title
            if t.important { line += " (важно)" }
            if t.done { line += " — сделано" }
            items.append(line)
        }
        let taskLine: String = items.isEmpty ? "нет" : items.joined(separator: "; ")
        s += "Задачи: " + taskLine + "\n"
        s += "Главная задача дня: \(main?.title ?? "не выбрана")\(main?.done == true ? " (сделана)" : "")\n"
        if let sl = d.sleep[k] { s += "Сон: лёг \(sl.bed), встал \(sl.wake), \(String(format: "%.1f", sl.hours)) ч, качество \(sl.quality)/5\n" }
        s += "Фокус сегодня: \(d.focusMinutes(day)) мин из \(d.nzt.focusTarget)\n"
        let daily = d.habits.filter { !$0.weekly }
        if !daily.isEmpty {
            let hs: [String] = daily.map { h -> String in h.isDone(on: day) ? h.title + " ✓" : h.title }
            s += "Привычки: " + hs.joined(separator: "; ") + "\n"
        }
        s += "Индекс ясности вчера: \(Nzt.clarity(d, day.adding(days: -1)).total)/100, сегодня: \(Nzt.clarity(d, day).total)/100\n"
        let overdue = d.tasks.filter { !$0.done && $0.day < day.startOfDay }.prefix(8)
        if !overdue.isEmpty { s += "Зависшие задачи: " + overdue.map(\.title).joined(separator: "; ") + "\n" }
        let wins = d.wins.filter { $0.day == k }
        if !wins.isEmpty { s += "Победы дня: " + wins.map(\.text).joined(separator: "; ") + "\n" }
        return s
    }

    static func briefing(_ d: AppData) async throws -> String {
        try await AI.complete(
            system: "Ты — личный коуч в духе фильма «Области тьмы» (NZT): помогаешь человеку прожить день на максимуме ясности и фокуса. Пиши по-русски, коротко, энергично, на «ты», без markdown-заголовков и без звёздочек. До 120 слов.",
            user: context(d, Date()) + "\nСделай утренний брифинг: 1) одна фраза-настрой; 2) главный приоритет дня (если не выбран — предложи из задач); 3) план из 3–4 шагов с примерным временем; 4) один совет по энергии/фокусу.")
    }

    static func review(_ d: AppData) async throws -> String {
        try await AI.complete(
            system: "Ты — честный и доброжелательный коуч. Пиши по-русски, на «ты», без markdown-заголовков и звёздочек. До 120 слов.",
            user: context(d, Date()) + "\nСделай вечерний разбор: что получилось (похвали конкретно), что не сделано и почему это могло случиться, один урок на завтра и что выбрать главной задачей завтра.")
    }
}

func clarityColor(_ v: Int) -> Color { v >= 75 ? Palette.green : v >= 45 ? Palette.yellow : Palette.red }

struct NztView: View {
    @EnvironmentObject var store: Store
    @Environment(\.dismiss) private var dismiss
    let section: String

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 14) {
                    if !store.data.nzt.enabled {
                        NztIntro()
                    } else {
                        ClarityCard()
                        if section == "review" { ReviewCard(auto: true); BriefingCard(auto: false) } else { BriefingCard(auto: section == "brief") }
                        MainTaskCard()
                        FocusCard()
                        ProtocolCard()
                        SleepCard()
                        EnergyCard()
                        IdeasCard()
                        StaleCard()
                        if section != "review" { ReviewCard(auto: false) }
                        WinsCard()
                        WeekCard()
                        NztSettingsCard()
                    }
                }
                .padding(16)
                .padding(.bottom, 30)
            }
            .background(Palette.bg)
            .navigationTitle("Режим NZT")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Готово") { dismiss() } } }
        }
    }
}

private struct CardTitle: View {
    let text: String
    var body: some View { Text(text).font(.caption.weight(.bold)).foregroundStyle(Color.secondary) }
}

private struct Pill: View {
    let text: String
    var filled = true
    var action: () -> Void
    var body: some View {
        Button(action: action) {
            Text(text).font(.subheadline.weight(.semibold)).lineLimit(1)
                .foregroundStyle(filled ? Color.white : Color.primary)
                .padding(.horizontal, 14).padding(.vertical, 9)
                .background(Capsule().fill(filled ? Palette.accent : Color.primary.opacity(0.07)))
        }
        .buttonStyle(.plain)
    }
}

private struct Bar: View {
    let value: Double
    var color: Color = Palette.accent
    var height: CGFloat = 6
    var body: some View {
        GeometryReader { g in
            ZStack(alignment: .leading) {
                Capsule().fill(Color.primary.opacity(0.08))
                Capsule().fill(color).frame(width: g.size.width * min(max(value, 0), 1))
            }
        }
        .frame(height: height)
    }
}

private struct NztIntro: View {
    @EnvironmentObject var store: Store
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("💊 Режим NZT").font(.largeTitle.weight(.bold))
            Text("День на максимуме ясности, как в «Областях тьмы»: протокол дня по времени, утренний брифинг от ИИ, главная задача дня, фокус-блоки, сон, энергия, банк идей, вечерний разбор и индекс ясности 0–100.")
                .foregroundStyle(Color.secondary)
            Pill(text: "Включить режим NZT") { store.setNzt { $0.enabled = true } }
            Pill(text: "Включить с неоновой темой NZT", filled: false) {
                store.setNzt { $0.enabled = true }
                Shared.defaults.set(3, forKey: "theme_mode")
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .card(18)
    }
}

private struct ClarityCard: View {
    @EnvironmentObject var store: Store
    var body: some View {
        let c = Nzt.clarity(store.data, Date())
        let xp = Nzt.xp(store.data)
        let level = xp / 500 + 1
        let streak = Nzt.streak(store.data)
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 16) {
                ZStack {
                    Circle().stroke(Color.primary.opacity(0.08), lineWidth: 12)
                    Circle().trim(from: 0, to: CGFloat(c.total) / 100)
                        .stroke(clarityColor(c.total), style: StrokeStyle(lineWidth: 12, lineCap: .round))
                        .rotationEffect(.degrees(-90))
                    VStack(spacing: 0) {
                        Text("\(c.total)").font(.system(size: 32, weight: .bold))
                        Text("ясность").font(.caption2).foregroundStyle(Color.secondary)
                    }
                }
                .frame(width: 110, height: 110)
                VStack(alignment: .leading, spacing: 5) {
                    Text("Уровень \(level)").font(.title3.weight(.bold))
                    Bar(value: Double(xp % 500) / 500)
                    Text("\(xp % 500) / 500 XP до уровня \(level + 1)").font(.caption).foregroundStyle(Color.secondary)
                    Text(streak > 0 ? "🔥 Серия: \(streak) дн. с ясностью ≥ 60" : "Набери 60+, чтобы начать серию")
                        .font(.footnote).foregroundStyle(Color.secondary)
                }
            }
            ForEach(c.parts, id: \.label) { p in
                HStack {
                    Text(p.label).font(.footnote).frame(width: 110, alignment: .leading)
                    Bar(value: Double(p.got) / Double(p.max))
                    Text("\(p.got)/\(p.max)").font(.caption).foregroundStyle(Color.secondary).frame(width: 44, alignment: .trailing)
                }
            }
        }
        .card(16)
    }
}

private struct AiText: View {
    let text: String
    let loading: Bool
    let error: String?
    var body: some View {
        if loading {
            HStack(spacing: 10) { ProgressView(); Text("ИИ думает…").foregroundStyle(Color.secondary) }
        } else if let e = error {
            Text("⚠️ \(e)").foregroundStyle(Palette.red).font(.subheadline)
        } else if !text.isEmpty {
            Text(text).font(.body)
        }
    }
}

private struct BriefingCard: View {
    @EnvironmentObject var store: Store
    @ObservedObject var sp = Speaker.shared
    let auto: Bool
    @State private var loading = false
    @State private var err: String? = nil

    private func go() {
        guard !loading else { return }
        loading = true; err = nil
        Task {
            do {
                let t = try await NztAI.briefing(store.data)
                store.updDay { $0.briefing = t }
                sp.speak(t)
            } catch { err = error.localizedDescription }
            loading = false
        }
    }

    var body: some View {
        let b = store.data.day(Date().dayKey).briefing
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                CardTitle(text: "☀️ УТРЕННИЙ БРИФИНГ")
                Spacer()
                if !b.isEmpty {
                    Button { sp.speaking ? sp.stop() : sp.speak(b) } label: {
                        Image(systemName: sp.speaking ? "speaker.slash.fill" : "speaker.wave.2.fill").foregroundStyle(Palette.accent)
                    }
                }
            }
            AiText(text: b, loading: loading, error: err)
            if b.isEmpty && !loading && err == nil {
                Text("ИИ посмотрит задачи, сон и вчерашний день и составит план.").font(.subheadline).foregroundStyle(Color.secondary)
            }
            Pill(text: b.isEmpty ? "Сделать брифинг" : "Обновить", filled: b.isEmpty) { go() }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .card(16)
        .onAppear { if auto && b.isEmpty { go() } }
    }
}

private struct MainTaskCard: View {
    @EnvironmentObject var store: Store
    @State private var adding = false
    @State private var newTitle = ""

    var body: some View {
        let main = store.data.mainTask()
        let candidates = store.data.tasks(on: Date()).filter { !$0.done }
        VStack(alignment: .leading, spacing: 10) {
            CardTitle(text: "🎯 ГЛАВНАЯ ЗАДАЧА ДНЯ")
            if let m = main {
                HStack(spacing: 10) {
                    Button { store.toggle(m.id) } label: {
                        Image(systemName: m.done ? "checkmark.circle.fill" : "circle").font(.system(size: 26))
                            .foregroundStyle(m.done ? Palette.accent : Color.secondary)
                    }.buttonStyle(.plain)
                    Text(m.title).font(.title3.weight(.bold)).strikethrough(m.done).foregroundStyle(m.done ? Color.secondary : Color.primary)
                }
                if !m.done { Pill(text: "▶ Фокус на ней") { store.openRequest = "task:\(m.id.uuidString)" } }
            } else {
                Text("Одна задача, которая сделает день успешным, даже если остальное не успеешь.").font(.subheadline).foregroundStyle(Color.secondary)
            }
            HStack(spacing: 8) {
                Menu {
                    if candidates.isEmpty { Text("Нет задач на сегодня") }
                    ForEach(candidates) { t in Button(t.title) { store.setMainTask(t.id) } }
                } label: {
                    Text("Выбрать из задач").font(.subheadline.weight(.semibold)).foregroundStyle(Color.primary)
                        .padding(.horizontal, 14).padding(.vertical, 9)
                        .background(Capsule().fill(Color.primary.opacity(0.07)))
                }
                Pill(text: "+ Новая", filled: false) { adding = true }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .card(16)
        .alert("Главная задача дня", isPresented: $adding) {
            TextField("Что сделаешь сегодня обязательно?", text: $newTitle)
            Button("Готово") {
                let v = newTitle.trimmingCharacters(in: .whitespaces)
                if !v.isEmpty { let t = TaskItem(title: v, important: true); store.upsert(t); store.setMainTask(t.id) }
                newTitle = ""
            }
            Button("Отмена", role: .cancel) { newTitle = "" }
        }
    }
}

private struct FocusCard: View {
    @EnvironmentObject var store: Store
    var body: some View {
        let today = store.data.focusMinutes(Date())
        let target = store.data.nzt.focusTarget
        let week = (0..<7).reduce(0) { $0 + store.data.focusMinutes(Date().adding(days: -$1)) }
        VStack(alignment: .leading, spacing: 10) {
            CardTitle(text: "🧠 ФОКУС-БЛОКИ")
            HStack(alignment: .lastTextBaseline) {
                Text("\(today)").font(.system(size: 30, weight: .bold))
                Text("/ \(target) мин сегодня").foregroundStyle(Color.secondary)
                Spacer()
                Text("неделя: \(week / 60) ч \(week % 60) м").font(.footnote).foregroundStyle(Color.secondary)
            }
            Bar(value: Double(today) / Double(max(target, 1)), color: Palette.green, height: 8)
            HStack(spacing: 8) {
                ForEach([25, 50, 90], id: \.self) { m in Pill(text: "\(m) мин") { store.openRequest = "focus:\(m)" } }
            }
            Pill(text: "Не могу начать · 5 мин", filled: false) { store.openRequest = "focus:5" }
            Text("Совет: включи режим фокусировки iPhone «Не беспокоить» на время блока.").font(.caption).foregroundStyle(Color.secondary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .card(16)
    }
}

private struct ProtocolCard: View {
    @EnvironmentObject var store: Store
    @State private var edit: ProtocolItem? = nil

    var body: some View {
        let note = store.data.day(Date().dayKey)
        let now = Date().timeString
        let doneCount = note.protocolDone.filter { id in store.data.protocolItems.contains { $0.id == id } }.count
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                CardTitle(text: "📋 ПРОТОКОЛ ДНЯ")
                Spacer()
                Text("\(doneCount)/\(store.data.protocolItems.count)").font(.footnote).foregroundStyle(Color.secondary)
                Button { edit = ProtocolItem(time: now, title: "") } label: { Image(systemName: "plus").foregroundStyle(Palette.accent) }
                    .padding(.leading, 8)
            }
            ForEach(store.data.protocolItems) { p in
                let done = note.protocolDone.contains(p.id)
                HStack(spacing: 10) {
                    Image(systemName: done ? "checkmark.circle.fill" : "circle").font(.system(size: 22))
                        .foregroundStyle(done ? Palette.accent : Color.secondary)
                    Text(p.time).font(.subheadline.weight(.semibold)).monospacedDigit()
                        .foregroundStyle(!done && p.time < now ? Palette.orange : Color.secondary).frame(width: 48, alignment: .leading)
                    Text("\(p.emoji) \(p.title)").strikethrough(done).foregroundStyle(done ? Color.secondary : Color.primary)
                    Spacer(minLength: 0)
                }
                .padding(.vertical, 5)
                .contentShape(Rectangle())
                .onTapGesture { withAnimation(.snappy) { store.toggleProtocol(p.id) } }
                .contextMenu {
                    Button { edit = p } label: { Label("Изменить", systemImage: "pencil") }
                    Button(role: .destructive) { store.deleteProtocol(p.id) } label: { Label("Удалить", systemImage: "trash") }
                }
            }
            Text("Нажми — отметить, удержи — изменить. Напоминания приходят по времени.").font(.caption).foregroundStyle(Color.secondary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .card(16)
        .sheet(item: $edit) { p in ProtocolEditor(item: p) }
    }
}

private struct ProtocolEditor: View {
    @EnvironmentObject var store: Store
    @Environment(\.dismiss) private var dismiss
    @State var item: ProtocolItem
    @State private var time = Date()

    var body: some View {
        NavigationStack {
            Form {
                TextField("Что делать", text: $item.title)
                TextField("Эмодзи", text: $item.emoji)
                DatePicker("Время", selection: $time, displayedComponents: .hourAndMinute)
                Toggle("Напоминание", isOn: $item.notify)
                if store.data.protocolItems.contains(where: { $0.id == item.id }) {
                    Button("Удалить пункт", role: .destructive) { store.deleteProtocol(item.id); dismiss() }
                }
            }
            .navigationTitle(item.title.isEmpty ? "Новый пункт" : "Пункт протокола")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Отмена") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Готово") {
                        var p = item
                        p.time = time.timeString
                        if p.emoji.isEmpty { p.emoji = "✨" }
                        if !p.title.trimmingCharacters(in: .whitespaces).isEmpty { store.upsertProtocol(p) }
                        dismiss()
                    }
                }
            }
            .onAppear { time = DF.time.date(from: item.time).flatMap { t in
                let c = Cal.ru.dateComponents([.hour, .minute], from: t)
                return Cal.ru.date(bySettingHour: c.hour ?? 7, minute: c.minute ?? 0, second: 0, of: Date())
            } ?? Date() }
        }
        .presentationDetents([.medium])
    }
}

private func timeBinding(_ s: String, _ set: @escaping (String) -> Void) -> Binding<Date> {
    Binding(get: {
        guard let (h, m) = Notifier.hm(s) else { return Date() }
        return Cal.ru.date(bySettingHour: h, minute: m, second: 0, of: Date()) ?? Date()
    }, set: { set($0.timeString) })
}

private struct SleepCard: View {
    @EnvironmentObject var store: Store
    var body: some View {
        let k = Date().dayKey
        let s = store.data.sleep[k]
        let bed = s?.bed ?? store.data.nzt.bed
        let wake = s?.wake ?? store.data.nzt.wake
        let hist = (1...7).compactMap { store.data.sleep[Date().adding(days: -$0).dayKey]?.hours }
        VStack(alignment: .leading, spacing: 10) {
            CardTitle(text: "🌙 СОН ПРОШЛОЙ НОЧЬЮ")
            HStack {
                DatePicker("Лёг", selection: timeBinding(bed) { store.setSleep(k, SleepLog(bed: $0, wake: wake, quality: s?.quality ?? 3)) },
                           displayedComponents: .hourAndMinute)
                    .fixedSize()
                Spacer()
                DatePicker("Встал", selection: timeBinding(wake) { store.setSleep(k, SleepLog(bed: bed, wake: $0, quality: s?.quality ?? 3)) },
                           displayedComponents: .hourAndMinute)
                    .fixedSize()
            }
            HStack(spacing: 6) {
                Text("Качество").font(.subheadline).foregroundStyle(Color.secondary)
                Spacer()
                ForEach(0..<5) { i in
                    Text(["😫", "😕", "😐", "🙂", "😴"][i]).font(.title3)
                        .frame(width: 40, height: 40)
                        .background(Circle().fill(s?.quality == i + 1 ? Palette.accent.opacity(0.25) : Color.primary.opacity(0.05)))
                        .onTapGesture { store.setSleep(k, SleepLog(bed: bed, wake: wake, quality: i + 1)) }
                }
            }
            if let s {
                Text(String(format: "Спал %.1f ч", s.hours)).font(.headline).foregroundStyle(s.hours >= 7 ? Palette.green : Palette.orange)
            } else {
                Text("Отметь сон — он входит в индекс ясности.").font(.footnote).foregroundStyle(Color.secondary)
            }
            if !hist.isEmpty {
                Text(String(format: "Среднее за неделю: %.1f ч", hist.reduce(0, +) / Double(hist.count))).font(.footnote).foregroundStyle(Color.secondary)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .card(16)
    }
}

private struct EnergyCard: View {
    @EnvironmentObject var store: Store
    var body: some View {
        let cur = store.data.energy[Date().dayKey]?[String(Cal.ru.component(.hour, from: Date()))]
        let hours = Array(6...23)
        let avg: [Double] = hours.map { h in
            let v = (0..<14).compactMap { store.data.energy[Date().adding(days: -$0).dayKey]?[String(h)] }
            return v.isEmpty ? 0 : Double(v.reduce(0, +)) / Double(v.count)
        }
        let best = zip(hours, avg).filter { $0.1 > 0 }.max { $0.1 < $1.1 }
        VStack(alignment: .leading, spacing: 10) {
            CardTitle(text: "⚡ ЭНЕРГИЯ СЕЙЧАС")
            HStack(spacing: 8) {
                ForEach(0..<5) { i in
                    Text(["🪫", "😮‍💨", "😐", "💪", "⚡"][i]).font(.title3)
                        .frame(maxWidth: .infinity).frame(height: 44)
                        .background(RoundedRectangle(cornerRadius: 12).fill(cur == i + 1 ? Palette.accent.opacity(0.25) : Color.primary.opacity(0.05)))
                        .onTapGesture { store.logEnergy(i + 1) }
                }
            }
            if avg.contains(where: { $0 > 0 }) {
                HStack(alignment: .bottom, spacing: 2) {
                    ForEach(avg.indices, id: \.self) { i in
                        RoundedRectangle(cornerRadius: 2)
                            .fill(avg[i] >= 4 ? Palette.green : avg[i] > 0 ? Palette.accent : Color.primary.opacity(0.08))
                            .frame(height: max(2, 70 * avg[i] / 5))
                    }
                }
                .frame(height: 70, alignment: .bottom)
                HStack { ForEach(["6", "10", "14", "18", "23"], id: \.self) { Text($0).font(.caption2).foregroundStyle(Color.secondary).frame(maxWidth: .infinity, alignment: .leading) } }
                if let b = best { Text("Пик энергии около \(b.0):00 — ставь туда фокус-блоки.").font(.footnote).foregroundStyle(Color.secondary) }
            } else {
                Text("Отмечай энергию несколько раз в день — через пару дней увидишь свои пиковые часы.").font(.footnote).foregroundStyle(Color.secondary)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .card(16)
    }
}

private struct IdeasCard: View {
    @EnvironmentObject var store: Store
    @State private var text = ""
    @State private var all = false
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            CardTitle(text: "💡 БАНК ИДЕЙ · БЫСТРАЯ МЫСЛЬ")
            HStack {
                TextField("Запиши мысль, пока не ушла…", text: $text, axis: .vertical)
                    .lineLimit(1...3)
                    .padding(10)
                    .background(RoundedRectangle(cornerRadius: 10).fill(Color.primary.opacity(0.05)))
                Button { store.addIdea(text); text = "" } label: { Image(systemName: "plus.circle.fill").font(.title2).foregroundStyle(Palette.accent) }
            }
            ForEach(all ? store.data.ideas : Array(store.data.ideas.prefix(5))) { i in
                HStack {
                    Text("• " + i.text)
                    Spacer()
                    Button("в задачу") { store.upsert(TaskItem(title: i.text)); store.deleteIdea(i.id) }.font(.footnote)
                    Button { store.deleteIdea(i.id) } label: { Image(systemName: "trash").font(.footnote).foregroundStyle(Color.secondary) }
                }
                .buttonStyle(.plain)
                .padding(.vertical, 2)
            }
            if store.data.ideas.count > 5 {
                Button(all ? "Свернуть" : "Все идеи (\(store.data.ideas.count))") { all.toggle() }.font(.subheadline)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .card(16)
    }
}

private struct StaleCard: View {
    @EnvironmentObject var store: Store
    var body: some View {
        let today = Date().startOfDay
        let stale = store.data.tasks.filter { !$0.done && $0.day < today }.sorted { $0.day < $1.day }
        if !stale.isEmpty {
            VStack(alignment: .leading, spacing: 8) {
                CardTitle(text: "🐌 ЗАВИСШИЕ ЗАДАЧИ · \(stale.count)")
                Text("Не тяни: перенеси на сегодня, начни на 5 минут или удали.").font(.footnote).foregroundStyle(Color.secondary)
                ForEach(stale.prefix(8)) { t in
                    VStack(alignment: .leading, spacing: 4) {
                        Text(t.title).font(.subheadline.weight(.semibold))
                        HStack(spacing: 14) {
                            Text("с \(DF.dayMonth.string(from: t.day))").font(.caption).foregroundStyle(Palette.orange)
                            Button("На сегодня") { store.moveTask(t.id, to: today) }
                            Button("5 минут") { store.moveTask(t.id, to: today); store.openRequest = "task5:\(t.id.uuidString)" }
                            Button("Удалить", role: .destructive) { store.deleteTask(t.id) }
                        }
                        .font(.footnote)
                        .buttonStyle(.plain)
                        .foregroundStyle(Palette.accent)
                    }
                    .padding(.vertical, 3)
                }
                if stale.count > 1 { Pill(text: "Все — на сегодня", filled: false) { stale.forEach { store.moveTask($0.id, to: today) } } }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .card(16)
        }
    }
}

private struct ReviewCard: View {
    @EnvironmentObject var store: Store
    let auto: Bool
    @State private var loading = false
    @State private var err: String? = nil
    @State private var askWin = false
    @State private var askTomorrow = false
    @State private var input = ""

    private func go() {
        guard !loading else { return }
        loading = true; err = nil
        Task {
            do {
                let t = try await NztAI.review(store.data)
                store.updDay { $0.review = t }
            } catch { err = error.localizedDescription }
            loading = false
        }
    }

    var body: some View {
        let r = store.data.day(Date().dayKey).review
        let undone = store.data.tasks(on: Date()).filter { !$0.done }.count
        VStack(alignment: .leading, spacing: 10) {
            CardTitle(text: "📝 ВЕЧЕРНИЙ РАЗБОР")
            AiText(text: r, loading: loading, error: err)
            Pill(text: r.isEmpty ? "Разобрать день с ИИ" : "Обновить разбор", filled: r.isEmpty) { go() }
            HStack(spacing: 8) {
                Pill(text: "🏆 Победа дня", filled: false) { askWin = true }
                Pill(text: "🎯 Главная на завтра", filled: false) { askTomorrow = true }
            }
            if undone > 0 {
                Pill(text: "Перенести невыполненное (\(undone)) на завтра", filled: false) { store.moveUndone(from: Date(), to: Date().adding(days: 1)) }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .card(16)
        .onAppear { if auto && r.isEmpty { go() } }
        .alert("Победа дня", isPresented: $askWin) {
            TextField("Что получилось сегодня?", text: $input)
            Button("Готово") { store.addWin(input); input = "" }
            Button("Отмена", role: .cancel) { input = "" }
        }
        .alert("Главная задача на завтра", isPresented: $askTomorrow) {
            TextField("Что сделаешь завтра первым делом?", text: $input)
            Button("Готово") {
                let v = input.trimmingCharacters(in: .whitespaces)
                if !v.isEmpty {
                    var t = TaskItem(title: v, important: true)
                    t.day = Date().adding(days: 1).startOfDay
                    store.upsert(t); store.setMainTask(t.id, day: t.day)
                }
                input = ""
            }
            Button("Отмена", role: .cancel) { input = "" }
        }
    }
}

private struct WinsCard: View {
    @EnvironmentObject var store: Store
    var body: some View {
        let since = Date().adding(days: -6).dayKey
        let manual = store.data.wins.filter { $0.day >= since }.map { ($0.day, "🏆 " + $0.text, Optional($0.id)) }
        let auto = store.data.tasks.filter { $0.done && $0.important && $0.day.dayKey >= since }.map { ($0.day.dayKey, "✅ " + $0.title, UUID?.none) }
        let focus = store.data.focus.filter { $0.day >= since && $0.minutes >= 50 }.map { ($0.day, "🧠 \($0.minutes) мин фокуса: \($0.title)", UUID?.none) }
        let all = Array((manual + auto + focus).sorted { $0.0 > $1.0 }.prefix(12))
        VStack(alignment: .leading, spacing: 6) {
            CardTitle(text: "🏆 ЛЕНТА ПОБЕД · 7 ДНЕЙ")
            if all.isEmpty {
                Text("Здесь появятся твои победы: важные сделанные задачи, длинные фокус-блоки и то, что запишешь сам.").font(.footnote).foregroundStyle(Color.secondary)
            }
            ForEach(Array(all.enumerated()), id: \.offset) { _, w in
                HStack {
                    Text(DF.key.date(from: w.0).map { DF.dayMonth.string(from: $0) } ?? w.0).font(.caption).foregroundStyle(Color.secondary).frame(width: 66, alignment: .leading)
                    Text(w.1)
                    Spacer(minLength: 0)
                    if let id = w.2 { Button { store.deleteWin(id) } label: { Image(systemName: "trash").font(.caption).foregroundStyle(Color.secondary) }.buttonStyle(.plain) }
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .card(16)
    }
}

private struct WeekCard: View {
    @EnvironmentObject var store: Store
    var body: some View {
        let days = (0..<7).reversed().map { Date().adding(days: -$0) }
        let vals = days.map { Nzt.clarity(store.data, $0).total }
        let focus = days.reduce(0) { $0 + store.data.focusMinutes($1) }
        let done = days.reduce(0) { acc, d in acc + store.data.tasks(on: d).filter(\.done).count }
        let best = vals.indices.max { vals[$0] < vals[$1] } ?? 0
        VStack(alignment: .leading, spacing: 10) {
            CardTitle(text: "📊 НЕДЕЛЯ")
            HStack(alignment: .bottom, spacing: 8) {
                ForEach(vals.indices, id: \.self) { i in
                    VStack(spacing: 4) {
                        Text("\(vals[i])").font(.system(size: 10)).foregroundStyle(Color.secondary)
                        RoundedRectangle(cornerRadius: 4).fill(clarityColor(vals[i])).frame(height: max(3, 90 * CGFloat(vals[i]) / 100))
                        Text(DF.weekdayShort.string(from: days[i])).font(.caption2).foregroundStyle(Color.secondary)
                    }
                    .frame(maxWidth: .infinity)
                }
            }
            .frame(height: 130, alignment: .bottom)
            HStack(spacing: 10) {
                StatBox(title: "Средняя ясность", value: "\(vals.reduce(0, +) / max(vals.count, 1))", color: Palette.accent)
                StatBox(title: "Фокус", value: "\(focus / 60) ч \(focus % 60) м", color: Palette.green)
            }
            HStack(spacing: 10) {
                StatBox(title: "Сделано задач", value: "\(done)", color: .primary)
                StatBox(title: "Лучший день", value: "\(DF.weekdayShort.string(from: days[best])) · \(vals[best])", color: Palette.yellow)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .card(16)
    }
}

private struct StatBox: View {
    let title: String
    let value: String
    let color: Color
    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title).font(.caption).foregroundStyle(Color.secondary)
            Text(value).font(.headline).foregroundStyle(color).lineLimit(1).minimumScaleFactor(0.7)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(12)
        .background(RoundedRectangle(cornerRadius: 12).fill(Color.primary.opacity(0.05)))
    }
}

private struct NztSettingsCard: View {
    @EnvironmentObject var store: Store
    @AppStorage("theme_mode", store: Shared.defaults) private var themeMode = 0
    var body: some View {
        let n = store.data.nzt
        VStack(alignment: .leading, spacing: 12) {
            CardTitle(text: "⚙️ НАСТРОЙКИ РЕЖИМА")
            DatePicker("Подъём", selection: timeBinding(n.wake) { v in store.setNzt { $0.wake = v } }, displayedComponents: .hourAndMinute)
            Toggle(Alarms.available ? "Будильник подъёма (системный)" : "Брифинг по уведомлению", isOn: Binding(get: { n.wakeAlarm }, set: { v in store.setNzt { $0.wakeAlarm = v } }))
            DatePicker("Вечерний разбор", selection: timeBinding(n.review) { v in store.setNzt { $0.review = v } }, displayedComponents: .hourAndMinute)
            DatePicker("Отбой", selection: timeBinding(n.bed) { v in store.setNzt { $0.bed = v } }, displayedComponents: .hourAndMinute)
            Text("Напомнить сворачиваться до сна за:").font(.subheadline)
            Picker("", selection: Binding(get: { n.windDown }, set: { v in store.setNzt { $0.windDown = v } })) {
                ForEach([15, 30, 60], id: \.self) { Text("\($0) мин").tag($0) }
            }.pickerStyle(.segmented)
            Text("Цель фокуса в день:").font(.subheadline)
            Picker("", selection: Binding(get: { n.focusTarget }, set: { v in store.setNzt { $0.focusTarget = v } })) {
                ForEach([60, 120, 180, 240], id: \.self) { Text("\($0 / 60) ч").tag($0) }
            }.pickerStyle(.segmented)
            Toggle("Цветовая тема NZT (неон)", isOn: Binding(get: { themeMode == 3 }, set: { themeMode = $0 ? 3 : 2 }))
            Button("Выключить режим NZT", role: .destructive) { store.setNzt { $0.enabled = false } }
        }
        .card(16)
    }
}

/// Compact NZT card on the Today screen.
struct NztTodayCard: View {
    @EnvironmentObject var store: Store
    var onOpen: () -> Void
    var body: some View {
        let c = Nzt.clarity(store.data, Date())
        let main = store.data.mainTask()
        HStack(spacing: 12) {
            Text("\(c.total)").font(.title2.weight(.bold)).foregroundStyle(clarityColor(c.total))
                .frame(width: 52, height: 52)
                .background(Circle().fill(clarityColor(c.total).opacity(0.18)))
            VStack(alignment: .leading, spacing: 3) {
                Text("💊 NZT · индекс ясности").font(.caption.weight(.bold)).foregroundStyle(Color.secondary)
                if let m = main {
                    HStack(spacing: 6) {
                        Button { store.toggle(m.id) } label: {
                            Image(systemName: m.done ? "checkmark.circle.fill" : "circle").foregroundStyle(m.done ? Palette.accent : Color.secondary)
                        }.buttonStyle(.plain)
                        Text("🎯 " + m.title).font(.subheadline.weight(.semibold)).lineLimit(1).strikethrough(m.done)
                            .foregroundStyle(m.done ? Color.secondary : Color.primary)
                    }
                } else {
                    Text("Выбери главную задачу дня →").font(.subheadline).foregroundStyle(Palette.accent)
                }
                Text("Фокус \(store.data.focusMinutes(Date()))/\(store.data.nzt.focusTarget) мин").font(.caption).foregroundStyle(Color.secondary)
            }
            Spacer(minLength: 0)
        }
        .card(14)
        .contentShape(Rectangle())
        .onTapGesture(perform: onOpen)
    }
}
