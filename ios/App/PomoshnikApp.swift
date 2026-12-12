import SwiftUI
import UserNotifications

final class AppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    func application(_ application: UIApplication,
                     didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        UNUserNotificationCenter.current().delegate = self
        return true
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter,
                                willPresent notification: UNNotification,
                                withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void) {
        completionHandler([.banner, .sound, .list])
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse,
                                withCompletionHandler completionHandler: @escaping () -> Void) {
        let info = response.notification.request.content.userInfo
        var req: String? = nil
        if let task = info["task"] as? String, let id = UUID(uuidString: task) {
            switch response.actionIdentifier {
            case "SNOOZE": Notifier.snooze(id)
            case "START": req = "task:\(task)"
            default: req = Alarms.enabled ? "alarm:\(task)" : nil
            }
        } else if info["alarmTest"] != nil {
            req = response.actionIdentifier == "SNOOZE" ? nil : "alarm:test"
        } else if let open = info["open"] as? String {
            req = open
        }
        if let req {
            Shared.defaults.set(req, forKey: "pending_open")
            NotificationCenter.default.post(name: .pendingOpen, object: nil)
        }
        completionHandler()
    }
}

extension Notification.Name { static let pendingOpen = Notification.Name("pendingOpen") }

struct FocusTarget: Identifiable { let id = UUID(); let task: TaskItem; let minutes: Int }
struct NavID: Identifiable { let id: String }

@main
struct PomoshnikApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) var appDelegate
    @StateObject private var store = Store()

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(store)
                .onAppear { Notifier.requestAuth() }
        }
    }
}

enum Tab: Int, CaseIterable {
    case goals, today, habits, money, ai

    var title: String { ["Цели", "Сегодня", "Привычки", "Деньги", "ИИ"][rawValue] }
    var icon: String { ["folder", "calendar", "square.grid.2x2", "creditcard", "sparkles"][rawValue] }
}

struct RootView: View {
    @EnvironmentObject var store: Store
    @Environment(\.scenePhase) private var phase
    @State private var tab: Tab = .today
    @State private var newTask: TaskItem? = nil
    @State private var keyboardShown = false
    @State private var nzt: NavID? = nil
    @State private var focus: FocusTarget? = nil
    @State private var alarm: NavID? = nil
    @State private var voiceCmd = false
    @AppStorage("accent_index", store: Shared.defaults) private var accentIndex = 0
    @AppStorage("theme_mode", store: Shared.defaults) private var themeMode = 0

    private func handle(_ r: String) {
        store.openRequest = nil
        let wasOpen = nzt != nil || voiceCmd
        nzt = nil; voiceCmd = false
        let act: () -> Void = {
            if ["nzt", "brief", "review"].contains(r) { tab = .today; nzt = NavID(id: r); return }
            if r == "voice" { voiceCmd = true; return }
            if r.hasPrefix("focus:") {
                let m = Int(r.dropFirst(6)) ?? 25
                focus = FocusTarget(task: TaskItem(title: m <= 5 ? "Просто начни — 5 минут" : "Глубокая работа"), minutes: m)
                return
            }
            if r.hasPrefix("alarm:") {
                alarm = NavID(id: String(r.dropFirst(6)))
                return
            }
            let five = r.hasPrefix("task5:")
            let idStr = r.components(separatedBy: ":").last ?? ""
            if let id = UUID(uuidString: idStr), let t = store.data.tasks.first(where: { $0.id == id }) {
                focus = FocusTarget(task: t, minutes: five ? 5 : 25)
            }
        }
        if wasOpen { DispatchQueue.main.asyncAfter(deadline: .now() + 0.55, execute: act) } else { act() }
    }

    private func consumePending() {
        if let r = Shared.defaults.string(forKey: "pending_open") {
            Shared.defaults.removeObject(forKey: "pending_open")
            store.reload()
            handle(r)
        }
    }

    var body: some View {
        ZStack(alignment: .bottom) {
            Group {
                switch tab {
                case .goals: GoalsView()
                case .today: TodayView()
                case .habits: HabitsView()
                case .money: MoneyView()
                case .ai: AIView()
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)

            if !keyboardShown {
                TabBar(tab: $tab) { newTask = TaskItem(title: "") }
                    .ignoresSafeArea(.keyboard)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillShowNotification)) { _ in
            KeyboardDismisser.shared.install()
            withAnimation(.easeOut(duration: 0.2)) { keyboardShown = true }
        }
        .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillHideNotification)) { _ in
            withAnimation(.easeOut(duration: 0.2)) { keyboardShown = false }
        }
        .tint(themeMode == 3 ? Color(hex: 0x00E5FF) : Color(hex: Palette.accentOptions[min(max(accentIndex, 0), Palette.accentOptions.count - 1)].hex))
        .preferredColorScheme(themeMode == 1 ? .light : themeMode >= 2 ? .dark : nil)
        .id("theme-\(themeMode)-\(accentIndex)")
        .sheet(item: $newTask) { t in TaskEditor(task: t, isNew: true) }
        .sheet(item: $nzt) { n in NztView(section: n.id) }
        .sheet(isPresented: $voiceCmd) { VoiceCommandSheet() }
        .fullScreenCover(item: $focus) { f in FocusView(task: f.task, minutes: f.minutes) }
        .fullScreenCover(item: $alarm) { a in
            AlarmScreen(taskID: UUID(uuidString: a.id)) { id in
                if let id { DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { store.openRequest = "task:\(id.uuidString)" } }
            }
        }
        .onChange(of: phase) { _, p in if p == .active { store.reload(); consumePending() } }
        .onChange(of: store.openRequest) { _, r in if let r { handle(r) } }
        .onReceive(NotificationCenter.default.publisher(for: .pendingOpen)) { _ in consumePending() }
        .onAppear {
            consumePending()
            Notifier.scheduleNzt(store.data)
            Alarms.scheduleWake(store.data.nzt)
        }
        .onChange(of: store.askAI) { _, v in if v != nil { tab = .ai } }
    }
}

struct TabBar: View {
    @Binding var tab: Tab
    var onAdd: () -> Void

    var body: some View {
        HStack(spacing: 10) {
            HStack(spacing: 0) {
                ForEach(Tab.allCases, id: \.self) { t in
                    Button {
                        withAnimation(.snappy) { tab = t }
                    } label: {
                        VStack(spacing: 3) {
                            Image(systemName: t.icon).font(.system(size: 17, weight: .medium))
                            Text(t.title).font(.system(size: 10, weight: .semibold))
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 8)
                        .background(
                            Capsule().fill(tab == t ? Color.primary.opacity(0.1) : Color.clear)
                        )
                        .foregroundStyle(tab == t ? Color.primary : Color.secondary)
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(5)
            .background(.ultraThinMaterial, in: Capsule())
            .overlay(Capsule().stroke(Color.primary.opacity(0.08)))

            Button(action: onAdd) {
                Image(systemName: "plus")
                    .font(.system(size: 22, weight: .regular))
                    .foregroundStyle(Color.primary)
                    .frame(width: 58, height: 58)
                    .background(.ultraThinMaterial, in: Circle())
                    .overlay(Circle().stroke(Color.primary.opacity(0.08)))
            }
            .buttonStyle(.plain)
        }
        .shadow(color: .black.opacity(0.12), radius: 12, y: 4)
        .padding(.horizontal, 14)
        .padding(.bottom, 4)
    }
}

// MARK: - Small shared UI pieces

struct SectionHeader: View {
    let title: String
    @Binding var open: Bool
    var body: some View {
        Button {
            withAnimation(.snappy) { open.toggle() }
        } label: {
            HStack {
                Text(title).font(.footnote.weight(.bold)).foregroundStyle(Color.secondary)
                Spacer()
                Image(systemName: "chevron.down")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(Color.secondary)
                    .rotationEffect(.degrees(open ? 0 : -90))
            }
            .padding(.top, 14)
            .padding(.horizontal, 4)
        }
        .buttonStyle(.plain)
    }
}

struct Chip: View {
    var icon: String? = nil
    let text: String
    var color: Color = .secondary
    var body: some View {
        HStack(spacing: 4) {
            if let icon { Image(systemName: icon).font(.caption2) }
            Text(text).font(.caption.weight(.medium))
        }
        .foregroundStyle(color)
        .padding(.horizontal, 8)
        .padding(.vertical, 4)
        .background(Capsule().fill(Color.primary.opacity(0.06)))
    }
}

struct EmptyCard: View {
    let text: String
    var body: some View {
        Text(text)
            .font(.subheadline)
            .foregroundStyle(Color.secondary)
            .frame(maxWidth: .infinity)
            .padding(18)
            .background(RoundedRectangle(cornerRadius: 16).fill(Palette.card))
    }
}

extension View {
    func card(_ padding: CGFloat = 14) -> some View {
        self.padding(padding)
            .background(RoundedRectangle(cornerRadius: 18, style: .continuous).fill(Palette.card))
    }
}

/// Tap anywhere outside a text field (in any screen or sheet) to hide the keyboard.
final class KeyboardDismisser: NSObject, UIGestureRecognizerDelegate {
    static let shared = KeyboardDismisser()
    private var installed = Set<ObjectIdentifier>()

    func install() {
        for scene in UIApplication.shared.connectedScenes {
            guard let ws = scene as? UIWindowScene else { continue }
            for w in ws.windows where !installed.contains(ObjectIdentifier(w)) {
                let g = UITapGestureRecognizer(target: self, action: #selector(tap(_:)))
                g.cancelsTouchesInView = false
                g.requiresExclusiveTouchType = false
                g.delegate = self
                w.addGestureRecognizer(g)
                installed.insert(ObjectIdentifier(w))
            }
        }
    }

    @objc private func tap(_ g: UITapGestureRecognizer) {
        g.view?.endEditing(true)
    }

    func gestureRecognizer(_ g: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
        var v: UIView? = touch.view
        while let cur = v {
            if cur is UITextField || cur is UITextView || cur is UISearchBar { return false }
            v = cur.superview
        }
        return true
    }

    func gestureRecognizer(_ g: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool { true }
}
