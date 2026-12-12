import SwiftUI
import AVFoundation
import CryptoKit

/// Free Microsoft Edge neural voices ("Read aloud").
enum NeuralTTS {
    static let token = "6A5AA1D4EAFF4E9FB37E23D68491D6F4"
    static let ver = "130.0.2849.68"
    static let voices: [(id: String, name: String)] = [
        ("ru-RU-SvetlanaNeural", "Светлана"), ("ru-RU-DmitryNeural", "Дмитрий"), ("ru-RU-DariyaNeural", "Дария"),
    ]

    static func gec() -> String {
        var t = Int64(Date().timeIntervalSince1970) + 11_644_473_600
        t -= t % 300
        let ticks = t * 10_000_000
        let digest = SHA256.hash(data: Data("\(ticks)\(token)".utf8))
        return digest.map { String(format: "%02X", $0) }.joined()
    }

    static func stamp() -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = TimeZone(identifier: "UTC")
        f.dateFormat = "EEE MMM dd yyyy HH:mm:ss 'GMT+0000 (Coordinated Universal Time)'"
        return f.string(from: Date())
    }

    static func esc(_ s: String) -> String {
        s.replacingOccurrences(of: "&", with: "&amp;").replacingOccurrences(of: "<", with: "&lt;")
            .replacingOccurrences(of: ">", with: "&gt;").replacingOccurrences(of: "\"", with: "&quot;")
            .replacingOccurrences(of: "'", with: "&apos;")
    }

    static func chunks(_ text: String, max: Int = 900) -> [String] {
        var out: [String] = []
        var cur = ""
        for w in text.split(separator: " ") {
            if cur.count + w.count + 1 > max, !cur.isEmpty { out.append(cur); cur = "" }
            cur += (cur.isEmpty ? "" : " ") + w
        }
        if !cur.isEmpty { out.append(cur) }
        return out
    }

    static func synth(_ text: String, voice: String, rate: Int) async throws -> Data {
        let conn = UUID().uuidString.replacingOccurrences(of: "-", with: "")
        let url = URL(string: "wss://speech.platform.bing.com/consumer/speech/synthesize/readaloud/edge/v1?TrustedClientToken=\(token)&Sec-MS-GEC=\(gec())&Sec-MS-GEC-Version=1-\(ver)&ConnectionId=\(conn)")!
        var req = URLRequest(url: url)
        req.timeoutInterval = 30
        let major = ver.split(separator: ".").first.map(String.init) ?? "130"
        req.setValue("no-cache", forHTTPHeaderField: "Pragma")
        req.setValue("no-cache", forHTTPHeaderField: "Cache-Control")
        req.setValue("chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold", forHTTPHeaderField: "Origin")
        req.setValue("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/\(major).0.0.0 Safari/537.36 Edg/\(major).0.0.0", forHTTPHeaderField: "User-Agent")
        req.setValue("muid=\(UUID().uuidString.replacingOccurrences(of: "-", with: ""));", forHTTPHeaderField: "Cookie")
        let ws = URLSession.shared.webSocketTask(with: req)
        ws.resume()
        defer { ws.cancel(with: .normalClosure, reason: nil) }
        let ts = stamp()
        try await ws.send(.string("X-Timestamp:\(ts)\r\nContent-Type:application/json; charset=utf-8\r\nPath:speech.config\r\n\r\n" +
            "{\"context\":{\"synthesis\":{\"audio\":{\"metadataoptions\":{\"sentenceBoundaryEnabled\":\"false\",\"wordBoundaryEnabled\":\"false\"},\"outputFormat\":\"audio-24khz-48kbitrate-mono-mp3\"}}}}\r\n"))
        let name = "Microsoft Server Speech Text to Speech Voice (ru-RU, \(voice.replacingOccurrences(of: "ru-RU-", with: "")))"
        let ssml = "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='ru-RU'><voice name='\(name)'>" +
            "<prosody pitch='+0Hz' rate='\(rate >= 0 ? "+" : "")\(rate)%' volume='+0%'>\(esc(text))</prosody></voice></speak>"
        try await ws.send(.string("X-RequestId:\(conn)\r\nContent-Type:application/ssml+xml\r\nX-Timestamp:\(ts)Z\r\nPath:ssml\r\n\r\n\(ssml)"))
        var audio = Data()
        while true {
            let msg = try await ws.receive()
            switch msg {
            case .string(let s):
                if s.contains("Path:turn.end") {
                    if audio.isEmpty { throw AIError(message: "Пустой ответ голоса") }
                    return audio
                }
            case .data(let d):
                guard d.count > 2 else { continue }
                let hl = Int(d[d.startIndex]) << 8 | Int(d[d.startIndex + 1])
                guard d.count >= 2 + hl else { continue }
                let header = String(decoding: d[(d.startIndex + 2)..<(d.startIndex + 2 + hl)], as: UTF8.self)
                if header.contains("Path:audio") { audio.append(d[(d.startIndex + 2 + hl)...]) }
            @unknown default:
                break
            }
        }
    }

    static func speech(_ text: String, voice: String, rate: Int) async throws -> Data {
        var all = Data()
        for c in chunks(text) {
            all.append(try await withThrowingTaskGroup(of: Data.self) { g in
                g.addTask { try await NeuralTTS.synth(c, voice: voice, rate: rate) }
                g.addTask { try await Task.sleep(nanoseconds: 30_000_000_000); throw AIError(message: "Нейроголос не ответил") }
                let r = try await g.next()!
                g.cancelAll()
                return r
            })
        }
        return all
    }
}

@MainActor
final class Speaker: NSObject, ObservableObject, AVSpeechSynthesizerDelegate, AVAudioPlayerDelegate {
    static let shared = Speaker()

    @Published var speaking = false
    @Published var lastError: String? = nil
    @Published var neural: Bool { didSet { Shared.defaults.set(neural, forKey: "voice_neural") } }
    @Published var neuralVoice: String { didSet { Shared.defaults.set(neuralVoice, forKey: "voice_neural_name") } }
    @Published var systemVoice: String { didSet { Shared.defaults.set(systemVoice, forKey: "voice_system_name") } }
    @Published var speed: Int { didSet { Shared.defaults.set(speed, forKey: "voice_speed") } }

    private let synth = AVSpeechSynthesizer()
    private var player: AVAudioPlayer?
    private var job: Task<Void, Never>?

    override init() {
        let d = Shared.defaults
        neural = d.object(forKey: "voice_neural") as? Bool ?? true
        neuralVoice = d.string(forKey: "voice_neural_name") ?? NeuralTTS.voices[0].id
        systemVoice = d.string(forKey: "voice_system_name") ?? ""
        speed = d.object(forKey: "voice_speed") as? Int ?? 1
        super.init()
        synth.delegate = self
    }

    var systemVoices: [AVSpeechSynthesisVoice] {
        AVSpeechSynthesisVoice.speechVoices().filter { $0.language.hasPrefix("ru") }
            .sorted { $0.quality.rawValue > $1.quality.rawValue }
    }

    static func clean(_ text: String) -> String {
        var c = text.replacingOccurrences(of: "```[\\s\\S]*?```", with: " ", options: .regularExpression)
        c = c.replacingOccurrences(of: "[*#`_>|]", with: "", options: .regularExpression)
        c = String(c.unicodeScalars.filter { !($0.properties.isEmojiPresentation || ($0.properties.isEmoji && $0.value > 0x2000)) })
        return String(c.trimmingCharacters(in: .whitespacesAndNewlines).prefix(3900))
    }

    func speak(_ text: String) {
        stop()
        let c = Speaker.clean(text)
        guard !c.isEmpty else { return }
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playback, mode: .spokenAudio, options: [.duckOthers])
        try? session.setActive(true)
        speaking = true
        guard neural else { speakSystem(c); return }
        let voice = neuralVoice
        let rate = [-15, 0, 15][min(max(speed, 0), 2)]
        job = Task {
            do {
                let data = try await NeuralTTS.speech(c, voice: voice, rate: rate)
                if Task.isCancelled { return }
                lastError = nil
                let p = try AVAudioPlayer(data: data)
                p.delegate = self
                player = p
                p.play()
            } catch {
                if Task.isCancelled { return }
                lastError = error.localizedDescription
                speakSystem(c)
            }
        }
    }

    private func speakSystem(_ text: String) {
        let u = AVSpeechUtterance(string: text)
        u.voice = AVSpeechSynthesisVoice(identifier: systemVoice) ?? AVSpeechSynthesisVoice(language: "ru-RU")
        u.rate = AVSpeechUtteranceDefaultSpeechRate * [0.9, 1.05, 1.2][min(max(speed, 0), 2)]
        synth.speak(u)
    }

    func stop() {
        job?.cancel(); job = nil
        player?.stop(); player = nil
        synth.stopSpeaking(at: .immediate)
        speaking = false
    }

    nonisolated func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) {
        Task { @MainActor in self.speaking = false }
    }
    nonisolated func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didCancel utterance: AVSpeechUtterance) {
        Task { @MainActor in self.speaking = false }
    }
    nonisolated func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) {
        Task { @MainActor in self.speaking = false }
    }
}

struct VoiceSettingsSection: View {
    @ObservedObject var sp = Speaker.shared

    private func test() { sp.speak("Привет! Я твой помощник. Сегодня отличный день, чтобы сделать главное.") }

    var body: some View {
        Section {
            Picker("Голос", selection: $sp.neural) {
                Text("Нейроголос").tag(true)
                Text("Системный").tag(false)
            }
            .pickerStyle(.segmented)
            if sp.neural {
                Picker("Кто говорит", selection: $sp.neuralVoice) {
                    ForEach(NeuralTTS.voices, id: \.id) { Text($0.name).tag($0.id) }
                }
                .onChange(of: sp.neuralVoice) { _, _ in test() }
            } else {
                Picker("Кто говорит", selection: $sp.systemVoice) {
                    Text("По умолчанию").tag("")
                    ForEach(sp.systemVoices, id: \.identifier) { v in
                        Text(v.name + (v.quality == .premium ? " ★★" : v.quality == .enhanced ? " ★" : "")).tag(v.identifier)
                    }
                }
                .onChange(of: sp.systemVoice) { _, _ in test() }
            }
            Picker("Скорость", selection: $sp.speed) {
                Text("Медленнее").tag(0); Text("Обычно").tag(1); Text("Быстрее").tag(2)
            }
            .pickerStyle(.segmented)
            Button(sp.speaking ? "■ Остановить" : "▶ Прослушать") { sp.speaking ? sp.stop() : test() }
        } header: {
            Text("Голос помощника")
        } footer: {
            Text(sp.neural
                 ? "Нейроголос звучит как живой человек, нужен интернет. Без сети включится системный." + (sp.lastError.map { "\n⚠️ \($0)" } ?? "")
                 : "Голоса iPhone. Лучшие (★) можно скачать: Настройки → Универсальный доступ → Устн. контент → Голоса → Русский.")
        }
    }
}
