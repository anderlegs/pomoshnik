import SwiftUI
import AppIntents
import UserNotifications
#if canImport(AlarmKit)
import AlarmKit
#endif

/// Task alarms: real system alarms through AlarmKit (iOS 26+), notifications otherwise.
enum Alarms {
    static var enabled: Bool { Shared.defaults.object(forKey: "alarm_mode") as? Bool ?? true }
    static let wakeID = UUID(uuidString: "0A1A2A3A-4B5B-6C6C-7D7D-8E8E9F9F0000")!

    static var available: Bool {
        #if canImport(AlarmKit)
        if #available(iOS 26.0, *) { return true }
        #endif
        return false
    }

    static func requestAuth() async -> Bool {
        #if canImport(AlarmKit)
        if #available(iOS 26.0, *) {
            do { return try await AlarmManager.shared.requestAuthorization() == .authorized } catch { return false }
        }
        #endif
        return false
    }

    static func schedule(_ t: TaskItem) {
        cancel(t.id)
        guard enabled, t.remind, !t.done, let time = t.time, time > Date() else { return }
        #if canImport(AlarmKit)
        if #available(iOS 26.0, *) {
            Task { await AlarmKitBridge.schedule(id: t.id, title: t.title, at: time) }
        }
        #endif
    }

    static func cancel(_ id: UUID) {
        #if canImport(AlarmKit)
        if #available(iOS 26.0, *) { try? AlarmManager.shared.cancel(id: id) }
        #endif
    }

    static func test() {
        #if canImport(AlarmKit)
        if #available(iOS 26.0, *) {
            Task {
                _ = await requestAuth()
                await AlarmKitBridge.schedule(id: UUID(), title: "Проверка будильника", at: Date().addingTimeInterval(8))
            }
            return
        }
        #endif
        let content = UNMutableNotificationContent()
        content.title = "⏰ Проверка будильника"
        content.body = "Нажми, чтобы открыть экран будильника"
        content.sound = .default
        content.categoryIdentifier = "TASK"
        content.userInfo = ["alarmTest": true]
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: "alarm-test", content: content,
            trigger: UNTimeIntervalNotificationTrigger(timeInterval: 5, repeats: false)))
    }

    static func scheduleWake(_ n: NztSettings) {
        #if canImport(AlarmKit)
        if #available(iOS 26.0, *) {
            try? AlarmManager.shared.cancel(id: wakeID)
            guard n.enabled, n.wakeAlarm, let (h, m) = Notifier.hm(n.wake) else { return }
            Task { await AlarmKitBridge.scheduleWake(id: wakeID, hour: h, minute: m) }
        }
        #endif
    }
}

#if canImport(AlarmKit)
@available(iOS 26.0, *)
struct TaskAlarmMeta: AlarmMetadata {}

@available(iOS 26.0, *)
enum AlarmKitBridge {
    static func attributes(_ title: String, start: String) -> AlarmAttributes<TaskAlarmMeta> {
        let alert = AlarmPresentation.Alert(
            title: LocalizedStringResource(stringLiteral: title),
            stopButton: AlarmButton(text: LocalizedStringResource(stringLiteral: start), textColor: .white, systemImageName: "play.fill"),
            secondaryButton: AlarmButton(text: "Отложить", textColor: .white, systemImageName: "zzz"),
            secondaryButtonBehavior: .custom)
        return AlarmAttributes(presentation: AlarmPresentation(alert: alert), metadata: TaskAlarmMeta(), tintColor: Palette.accent)
    }

    static func schedule(id: UUID, title: String, at date: Date) async {
        guard await Alarms.requestAuth() else { return }
        let config = AlarmManager.AlarmConfiguration(
            countdownDuration: nil,
            schedule: .fixed(date),
            attributes: attributes(title, start: "Начать"),
            stopIntent: StartTaskIntent(taskID: id.uuidString),
            secondaryIntent: SnoozeTaskIntent(taskID: id.uuidString, title: title))
        _ = try? await AlarmManager.shared.schedule(id: id, configuration: config)
    }

    static func scheduleWake(id: UUID, hour: Int, minute: Int) async {
        guard await Alarms.requestAuth() else { return }
        let schedule = Alarm.Schedule.relative(.init(
            time: Alarm.Schedule.Relative.Time(hour: hour, minute: minute),
            repeats: .weekly([.monday, .tuesday, .wednesday, .thursday, .friday, .saturday, .sunday])))
        let config = AlarmManager.AlarmConfiguration(
            countdownDuration: nil,
            schedule: schedule,
            attributes: attributes("☀️ Подъём! Брифинг дня", start: "Брифинг"),
            stopIntent: StartTaskIntent(taskID: "wake"),
            secondaryIntent: SnoozeTaskIntent(taskID: "wake", title: "☀️ Подъём!"))
        _ = try? await AlarmManager.shared.schedule(id: id, configuration: config)
    }
}
#endif

/// "Начать" on the system alarm: opens the app on the task's focus timer (or the briefing for the wake alarm).
struct StartTaskIntent: LiveActivityIntent {
    static var title: LocalizedStringResource = "Начать задачу"
    static var isDiscoverable: Bool = false
    static var openAppWhenRun: Bool = true

    @Parameter(title: "Задача") var taskID: String

    init() {}
    init(taskID: String) { self.taskID = taskID }

    func perform() async throws -> some IntentResult {
        Shared.defaults.set(taskID == "wake" ? "brief" : "task:\(taskID)", forKey: "pending_open")
        return .result()
    }
}

/// "Отложить": schedules the same alarm again in 10 minutes.
struct SnoozeTaskIntent: LiveActivityIntent {
    static var title: LocalizedStringResource = "Отложить"
    static var isDiscoverable: Bool = false
    static var openAppWhenRun: Bool = false

    @Parameter(title: "Задача") var taskID: String
    @Parameter(title: "Название") var name: String

    init() {}
    init(taskID: String, title: String) { self.taskID = taskID; self.name = title }

    func perform() async throws -> some IntentResult {
        #if canImport(AlarmKit)
        if #available(iOS 26.0, *) {
            await AlarmKitBridge.schedule(id: UUID(uuidString: taskID) ?? UUID(), title: name, at: Date().addingTimeInterval(600))
        }
        #endif
        return .result()
    }
}

// MARK: - In-app alarm screen (opened from a task notification)

struct AlarmScreen: View {
    @EnvironmentObject var store: Store
    @Environment(\.dismiss) private var dismiss
    let taskID: UUID?
    var onStart: (UUID?) -> Void

    var body: some View {
        let task = taskID.flatMap { id in store.data.tasks.first { $0.id == id } }
        ZStack {
            Color.black.ignoresSafeArea()
            VStack(spacing: 10) {
                Label("Будильник", systemImage: "alarm.fill")
                    .font(.headline).foregroundStyle(.white.opacity(0.7))
                    .padding(.top, 40)
                TimelineView(.periodic(from: .now, by: 1)) { ctx in
                    Text(ctx.date.timeString)
                        .font(.system(size: 96, weight: .semibold, design: .rounded))
                        .monospacedDigit()
                        .foregroundStyle(.white)
                }
                Text(task?.title ?? "Проверка будильника")
                    .font(.title2.weight(.bold)).foregroundStyle(.white)
                    .multilineTextAlignment(.center).padding(.horizontal, 24)
                if let n = task?.note, !n.isEmpty {
                    Text(n).font(.body).foregroundStyle(.white.opacity(0.6)).multilineTextAlignment(.center).padding(.horizontal, 30)
                }
                Spacer()
                Button {
                    if let id = taskID { Notifier.snooze(id) }
                    dismiss()
                } label: {
                    Text("Отложить")
                        .font(.title3.weight(.semibold))
                        .foregroundStyle(.white)
                        .frame(width: 200, height: 58)
                        .background(Capsule().fill(Palette.red))
                }
                .padding(.bottom, 26)
                SwipeToStart { onStart(taskID); dismiss() }
                    .padding(.horizontal, 28)
                    .padding(.bottom, 40)
            }
        }
        .preferredColorScheme(.dark)
    }
}

struct SwipeToStart: View {
    var onDone: () -> Void
    @State private var offset: CGFloat = 0

    var body: some View {
        GeometryReader { geo in
            let knob: CGFloat = 62
            let maxX = geo.size.width - knob - 8
            ZStack(alignment: .leading) {
                Capsule().fill(Color.white.opacity(0.15))
                Text("Проведи, чтобы начать")
                    .font(.headline).foregroundStyle(.white.opacity(0.75))
                    .frame(maxWidth: .infinity)
                    .opacity(1 - Double(offset / max(maxX, 1)))
                Circle().fill(.white)
                    .frame(width: knob, height: knob)
                    .overlay(Image(systemName: "chevron.right.2").font(.title3.weight(.bold)).foregroundStyle(.black))
                    .offset(x: 4 + offset)
                    .gesture(DragGesture()
                        .onChanged { v in offset = min(max(0, v.translation.width), maxX) }
                        .onEnded { _ in
                            if offset > maxX * 0.8 {
                                withAnimation(.snappy) { offset = maxX }
                                UINotificationFeedbackGenerator().notificationOccurred(.success)
                                onDone()
                            } else { withAnimation(.snappy) { offset = 0 } }
                        })
            }
        }
        .frame(height: 70)
    }
}
