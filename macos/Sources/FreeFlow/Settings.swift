import Foundation
import Security

enum Engine: String, CaseIterable, Identifiable {
    case local, groq
    var id: String { rawValue }
    var label: String { self == .local ? "Local (whisper.cpp, offline)" : "Groq Whisper (cloud)" }
}

enum Hotkey: String, CaseIterable, Identifiable {
    case fn, rightOption, rightCommand
    var id: String { rawValue }
    var label: String {
        switch self {
        case .fn: return "Fn / Globe"
        case .rightOption: return "Right ⌥ Option"
        case .rightCommand: return "Right ⌘ Command"
        }
    }
    /// macOS virtual key code of the modifier key.
    var keyCode: Int64 {
        switch self {
        case .fn: return 63
        case .rightOption: return 61
        case .rightCommand: return 54
        }
    }
}

enum Style: String, CaseIterable, Identifiable {
    case auto, formal, casual, verbatim
    var id: String { rawValue }
    var label: String {
        switch self {
        case .auto: return "Auto (match the app)"
        case .formal: return "Formal"
        case .casual: return "Casual"
        case .verbatim: return "Verbatim (minimal edits)"
        }
    }
}

struct Snippet: Codable, Hashable, Identifiable {
    var id = UUID()
    var trigger: String
    var expansion: String
}

/// All user preferences. Plain values in UserDefaults, API key in the Keychain.
final class Settings: ObservableObject {
    static let shared = Settings()
    private let d = UserDefaults.standard

    @Published var engine: Engine { didSet { d.set(engine.rawValue, forKey: "engine") } }
    @Published var hotkey: Hotkey { didSet { d.set(hotkey.rawValue, forKey: "hotkey") } }
    @Published var language: String { didSet { d.set(language, forKey: "language") } } // "auto" or ISO code
    @Published var localModel: String { didSet { d.set(localModel, forKey: "localModel") } }
    @Published var groqSTTModel: String { didSet { d.set(groqSTTModel, forKey: "groqSTTModel") } }
    @Published var groqLLMModel: String { didSet { d.set(groqLLMModel, forKey: "groqLLMModel") } }
    @Published var aiCleanup: Bool { didSet { d.set(aiCleanup, forKey: "aiCleanup") } }
    @Published var style: Style { didSet { d.set(style.rawValue, forKey: "style") } }
    @Published var playSounds: Bool { didSet { d.set(playSounds, forKey: "playSounds") } }
    @Published var keepHistory: Bool { didSet { d.set(keepHistory, forKey: "keepHistory") } }
    @Published var dictionary: [String] { didSet { d.set(dictionary, forKey: "dictionary") } }
    @Published var snippets: [Snippet] {
        didSet { d.set(try? JSONEncoder().encode(snippets), forKey: "snippets") }
    }
    @Published var groqKey: String { didSet { Keychain.set(groqKey, account: "groq") } }

    private init() {
        engine = Engine(rawValue: d.string(forKey: "engine") ?? "") ?? .local
        hotkey = Hotkey(rawValue: d.string(forKey: "hotkey") ?? "") ?? .fn
        language = d.string(forKey: "language") ?? "auto"
        localModel = d.string(forKey: "localModel") ?? "small-q5_1"
        groqSTTModel = d.string(forKey: "groqSTTModel") ?? "whisper-large-v3-turbo"
        groqLLMModel = d.string(forKey: "groqLLMModel") ?? "llama-3.3-70b-versatile"
        aiCleanup = d.object(forKey: "aiCleanup") as? Bool ?? true
        style = Style(rawValue: d.string(forKey: "style") ?? "") ?? .auto
        playSounds = d.object(forKey: "playSounds") as? Bool ?? true
        keepHistory = d.object(forKey: "keepHistory") as? Bool ?? true
        dictionary = d.stringArray(forKey: "dictionary") ?? []
        if let data = d.data(forKey: "snippets"),
           let s = try? JSONDecoder().decode([Snippet].self, from: data) {
            snippets = s
        } else {
            snippets = []
        }
        groqKey = Keychain.get(account: "groq") ?? ""
    }

    static var supportDir: URL {
        let url = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("FreeFlow", isDirectory: true)
        try? FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        return url
    }

    static var modelsDir: URL {
        let url = supportDir.appendingPathComponent("models", isDirectory: true)
        try? FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        return url
    }

    var localModelPath: URL { Settings.modelsDir.appendingPathComponent("ggml-\(localModel).bin") }
}

enum Keychain {
    private static let service = "com.freeflow.app"

    static func set(_ value: String, account: String) {
        let base: [String: Any] = [kSecClass as String: kSecClassGenericPassword,
                                   kSecAttrService as String: service,
                                   kSecAttrAccount as String: account]
        SecItemDelete(base as CFDictionary)
        guard !value.isEmpty else { return }
        var add = base
        add[kSecValueData as String] = Data(value.utf8)
        add[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        SecItemAdd(add as CFDictionary, nil)
    }

    static func get(account: String) -> String? {
        let q: [String: Any] = [kSecClass as String: kSecClassGenericPassword,
                                kSecAttrService as String: service,
                                kSecAttrAccount as String: account,
                                kSecReturnData as String: true,
                                kSecMatchLimit as String: kSecMatchLimitOne]
        var out: AnyObject?
        guard SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess,
              let data = out as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }
}
