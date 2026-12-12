import SwiftUI
import AVFoundation
import CryptoKit

/// Human-like voices from Google Gemini (uses the user's own Gemini key).
enum GeminiTTS {
    static let voices: [(id: String, name: String)] = [
        ("Kore", "Кора — женский, уверенный"), ("Aoede", "Аэда — женский, лёгкий"),
        ("Leda", "Леда — женский, молодой"), ("Sulafat", "Сулафат — женский, тёплый"),
        ("Charon", "Харон — мужской, спокойный"), ("Puck", "Пак — мужской, бодрый"),
        ("Orus", "Орус — мужской, твёрдый"), ("Fenrir", "Фенрир — мужской, энергичный"),
    ]
    static var cachedModel: String?

    static func model(_ key: String) async -> String {
        if let m = cachedModel { return m }
        var found = "gemini-2.5-flash-preview-tts"
        if let url = URL(string: "https://generativelanguage.googleapis.com/v1beta/models?pageSize=300&key=\(key)"),
           let (data, _) = try? await URLSession.shared.data(from: url),
           let j = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
           let arr = j["models"] as? [[String: Any]] {
            let names: [String] = arr.compactMap { ($0["name"] as? String)?.replacingOccurrences(of: "models/", with: "") }
            let tts = names.filter { $0.contains("tts") }
            if let m = tts.first(where: { $0.contains("flash") }) ?? tts.first { found = m }
        }
        cachedModel = found
        return found
    }

    static func wav(_ pcm: Data, rate: Int = 24000) -> Data {
        var d = Data()
        func u32(_ v: UInt32) { var x = v.littleEndian; d.append(Data(bytes: &x, count: 4)) }
        func u16(_ v: UInt16) { var x = v.littleEndian; d.append(Data(bytes: &x, count: 2)) }
        d.append(Data("RIFF".utf8)); u32(UInt32(36 + pcm.count)); d.append(Data("WAVE".utf8))
        d.append(Data("fmt ".utf8)); u32(16); u16(1); u16(1); u32(UInt32(rate)); u32(UInt32(rate * 2)); u16(2); u16(16)
        d.append(Data("data".utf8)); u32(UInt32(pcm.count)); d.append(pcm)
        return d
    }

    static func speech(_ text: String, voice: String) async throws -> Data {
        let key = AI.key(.gemini)
        if key.isEmpty { throw AIError(message: "Добавь ключ Gemini: ИИ → ⋯ → Ключи и настройки") }
        let m = await model(key)
        var req = URLRequest(url: URL(string: "https://generativelanguage.googleapis.com/v1beta/models/\(m):generateContent?key=\(key)")!)
        req.httpMethod = "POST"
        req.timeoutInterval = 60
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        let body: [String: Any] = [
            "contents": [["parts": [["text": text]]]],
            "generationConfig": [
                "responseModalities": ["AUDIO"],
                "speechConfig": ["voiceConfig": ["prebuiltVoiceConfig": ["voiceName": voice]]],
            ],
        ]
        req.httpBody = try JSONSerialization.data(withJSONObject: body)
        let (data, resp) = try await URLSession.shared.data(for: req)
        let j = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
        if let http = resp as? HTTPURLResponse, http.statusCode != 200 {
            let msg = (j?["error"] as? [String: Any])?["message"] as? String ?? "HTTP \(http.statusCode)"
            throw AIError(message: "Gemini: " + String(msg.prefix(160)))
        }
        let cands = j?["candidates"] as? [[String: Any]]
        let content = cands?.first?["content"] as? [String: Any]
        let parts = content?["parts"] as? [[String: Any]] ?? []
        for p in parts {
            if let inline = p["inlineData"] as? [String: Any], let b64 = inline["data"] as? String,
               let pcm = Data(base64Encoded: b64) {
                let mime = inline["mimeType"] as? String ?? ""
                var rate = 24000
                if let r = mime.components(separatedBy: "rate=").last.flatMap({ Int($0.prefix { $0.isNumber }) }) { rate = r }
                return wav(pcm, rate: rate)
            }
        }
        throw AIError(message: "Gemini не вернул звук")
    }
}

@MainActor
final class Speaker: NSObject, ObservableObject, AVSpeechSynthesizerDelegate, AVAudioPlayerDelegate {
    static let shared = Speaker()

    @Published var speaking = false
    @Published var lastError: String? = nil
    @Published var neural: Bool { didSet { Shared.defaults.set(neural, forKey: "voice_gemini") } }
    @Published var neuralVoice: String { didSet { Shared.defaults.set(neuralVoice, forKey: "voice_gemini_name") } }
    @Published var systemVoice: String { didSet { Shared.defaults.set(systemVoice, forKey: "voice_system_name") } }
    @Published var speed: Int { didSet { Shared.defaults.set(speed, forKey: "voice_speed") } }

    private let synth = AVSpeechSynthesizer()
    private var player: AVAudioPlayer?
    private var job: Task<Void, Never>?

    override init() {
        let d = Shared.defaults
        neural = d.object(forKey: "voice_gemini") as? Bool ?? false
        neuralVoice = d.string(forKey: "voice_gemini_name") ?? GeminiTTS.voices[0].id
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
        let rate: Float = [0.88, 1.0, 1.15][min(max(speed, 0), 2)]
        job = Task {
            do {
                let data = try await GeminiTTS.speech(c, voice: voice)
                if Task.isCancelled { return }
                lastError = nil
                let p = try AVAudioPlayer(data: data)
                p.delegate = self
                p.enableRate = true
                p.rate = rate
                p.prepareToPlay()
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
        u.voice = AVSpeechSynthesisVoice(identifier: systemVoice) ?? systemVoices.first ?? AVSpeechSynthesisVoice(language: "ru-RU")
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
                Text("iPhone").tag(false)
                Text("Живой (Gemini)").tag(true)
            }
            .pickerStyle(.segmented)
            if sp.neural {
                Picker("Кто говорит", selection: $sp.neuralVoice) {
                    ForEach(GeminiTTS.voices, id: \.id) { Text($0.name).tag($0.id) }
                }
                .onChange(of: sp.neuralVoice) { _, _ in test() }
            } else {
                Picker("Кто говорит", selection: $sp.systemVoice) {
                    Text("Лучший доступный").tag("")
                    ForEach(sp.systemVoices, id: \.identifier) { v in
                        Text(v.name + (v.quality == .premium ? " ★★" : v.quality == .enhanced ? " ★" : "")).tag(v.identifier)
                    }
                }
                .onChange(of: sp.systemVoice) { _, _ in test() }
                if !sp.systemVoices.contains(where: { $0.quality != .default }) {
                    Button("Скачать улучшенные голоса iPhone") {
                        if let u = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(u) }
                    }
                }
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
                 ? "Голоса Google Gemini звучат как живой человек. Нужен интернет и бесплатный ключ Gemini (aistudio.google.com/apikey). Если не получится — заговорит голос iPhone." + (sp.lastError.map { "\n⚠️ \($0)" } ?? "")
                 : "Самые естественные голоса iPhone (★, ★★) — Милена и Юрий «улучшенный». Скачать: Настройки → Универсальный доступ → Устный контент → Голоса → Русский.")
        }
    }
}
