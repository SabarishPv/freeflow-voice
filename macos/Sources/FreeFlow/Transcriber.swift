import Foundation

struct FlowError: LocalizedError {
    let message: String
    init(_ m: String) { message = m }
    var errorDescription: String? { message }
}

// MARK: - Multipart helper (all in memory, never on disk)

struct Multipart {
    let boundary = "FreeFlow-\(UUID().uuidString)"
    private(set) var body = Data()

    mutating func field(_ name: String, _ value: String) {
        body.append("--\(boundary)\r\nContent-Disposition: form-data; name=\"\(name)\"\r\n\r\n\(value)\r\n".data(using: .utf8)!)
    }
    mutating func file(_ name: String, filename: String, mime: String, data: Data) {
        body.append("--\(boundary)\r\nContent-Disposition: form-data; name=\"\(name)\"; filename=\"\(filename)\"\r\nContent-Type: \(mime)\r\n\r\n".data(using: .utf8)!)
        body.append(data)
        body.append("\r\n".data(using: .utf8)!)
    }
    mutating func finish() -> Data {
        body.append("--\(boundary)--\r\n".data(using: .utf8)!)
        return body
    }
}

protocol Transcriber {
    func transcribe(wav: Data, language: String, prompt: String) async throws -> String
}

// MARK: - Groq Whisper (cloud)

struct GroqTranscriber: Transcriber {
    let apiKey: String
    let model: String

    func transcribe(wav: Data, language: String, prompt: String) async throws -> String {
        guard !apiKey.isEmpty else { throw FlowError("Add your Groq API key in Settings → Groq") }
        var mp = Multipart()
        mp.file("file", filename: "audio.wav", mime: "audio/wav", data: wav)
        mp.field("model", model)
        mp.field("response_format", "json")
        mp.field("temperature", "0")
        if language != "auto" { mp.field("language", language) }
        if !prompt.isEmpty { mp.field("prompt", String(prompt.prefix(800))) }

        var req = URLRequest(url: URL(string: "https://api.groq.com/openai/v1/audio/transcriptions")!)
        req.httpMethod = "POST"
        req.timeoutInterval = 60
        req.setValue("Bearer \(apiKey)", forHTTPHeaderField: "Authorization")
        req.setValue("multipart/form-data; boundary=\(mp.boundary)", forHTTPHeaderField: "Content-Type")
        let body = mp.finish()

        let (data, resp) = try await URLSession.shared.upload(for: req, from: body)
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        guard code == 200 else { throw FlowError("Groq STT error \(code): \(Groq.errorText(data))") }
        let json = try JSONSerialization.jsonObject(with: data) as? [String: Any]
        return (json?["text"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
    }
}

// MARK: - Local whisper.cpp (offline)

/// Keeps one `whisper-server` process running so the model stays loaded.
/// Audio goes to it over loopback, straight from memory.
final class LocalWhisper: Transcriber {
    static let shared = LocalWhisper()
    private var process: Process?
    private var loadedModel: URL?
    private let port = 8178
    private let queue = DispatchQueue(label: "freeflow.whisper")

    static func serverBinary() -> String? {
        ["/opt/homebrew/bin/whisper-server", "/usr/local/bin/whisper-server"]
            .first { FileManager.default.isExecutableFile(atPath: $0) }
    }

    func stop() {
        process?.terminate()
        process = nil
        loadedModel = nil
    }

    /// Starts the server if it isn't already running with the requested model.
    func ensureRunning(model: URL) throws {
        try queue.sync {
            if let p = process, p.isRunning, loadedModel == model { return }
            process?.terminate()
            guard let bin = Self.serverBinary() else {
                throw FlowError("whisper.cpp not installed. Run: brew install whisper-cpp")
            }
            guard FileManager.default.fileExists(atPath: model.path) else {
                throw FlowError("Model missing: \(model.lastPathComponent). Run scripts/download_model.sh")
            }
            let p = Process()
            p.executableURL = URL(fileURLWithPath: bin)
            p.arguments = ["-m", model.path, "--host", "127.0.0.1", "--port", String(port),
                           "-t", String(max(2, ProcessInfo.processInfo.activeProcessorCount - 2)),
                           "--no-timestamps"]
            p.standardOutput = FileHandle.nullDevice
            p.standardError = FileHandle.nullDevice
            try p.run()
            process = p
            loadedModel = model
        }
    }

    /// Waits until the server answers (the model is loading).
    private func waitReady() async throws {
        let url = URL(string: "http://127.0.0.1:\(port)/")!
        for _ in 0..<120 {
            if let (_, r) = try? await URLSession.shared.data(from: url),
               (r as? HTTPURLResponse) != nil { return }
            try await Task.sleep(nanoseconds: 250_000_000)
        }
        throw FlowError("Local whisper server did not start")
    }

    func warmUp(model: URL) {
        Task { try? ensureRunning(model: model); try? await waitReady() }
    }

    func transcribe(wav: Data, language: String, prompt: String) async throws -> String {
        try ensureRunning(model: Settings.shared.localModelPath)
        try await waitReady()

        var mp = Multipart()
        mp.file("file", filename: "audio.wav", mime: "audio/wav", data: wav)
        mp.field("response_format", "json")
        mp.field("temperature", "0.0")
        mp.field("language", language)
        if !prompt.isEmpty { mp.field("prompt", String(prompt.prefix(600))) }

        var req = URLRequest(url: URL(string: "http://127.0.0.1:\(port)/inference")!)
        req.httpMethod = "POST"
        req.timeoutInterval = 120
        req.setValue("multipart/form-data; boundary=\(mp.boundary)", forHTTPHeaderField: "Content-Type")
        let (data, resp) = try await URLSession.shared.upload(for: req, from: mp.finish())
        guard (resp as? HTTPURLResponse)?.statusCode == 200 else {
            throw FlowError("Local whisper error: \(String(data: data, encoding: .utf8) ?? "")")
        }
        let json = try JSONSerialization.jsonObject(with: data) as? [String: Any]
        return (json?["text"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
    }
}

enum Groq {
    static func errorText(_ data: Data) -> String {
        if let j = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
           let e = j["error"] as? [String: Any], let m = e["message"] as? String { return m }
        return String(data: data.prefix(300), encoding: .utf8) ?? "unknown error"
    }

    /// Lists model ids available to this key (used by "Test key" in Settings).
    static func models(apiKey: String) async throws -> [String] {
        var req = URLRequest(url: URL(string: "https://api.groq.com/openai/v1/models")!)
        req.setValue("Bearer \(apiKey)", forHTTPHeaderField: "Authorization")
        let (data, resp) = try await URLSession.shared.data(for: req)
        guard (resp as? HTTPURLResponse)?.statusCode == 200 else { throw FlowError(errorText(data)) }
        let j = try JSONSerialization.jsonObject(with: data) as? [String: Any]
        let list = j?["data"] as? [[String: Any]] ?? []
        return list.compactMap { $0["id"] as? String }.sorted()
    }
}
