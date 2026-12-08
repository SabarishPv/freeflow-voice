import Foundation

enum Pipeline {
    /// Raw transcript → final text (rules first, then optional Groq LLM cleanup).
    static func format(raw: String, ctx: DictationContext, settings s: Settings) async throws -> String {
        let ruled = Formatter.ruleBased(raw, snippets: s.snippets, dictionary: s.dictionary)
        // A spoken snippet trigger is final as-is; the LLM must not rewrite it.
        let bare = raw.lowercased().trimmingCharacters(in: CharacterSet.punctuationCharacters.union(.whitespaces))
        let isSnippet = s.snippets.contains { $0.trigger.lowercased() == bare }
        guard s.aiCleanup, !s.groqKey.isEmpty, !ruled.isEmpty, !isSnippet, s.style != .verbatim else { return ruled }
        if let cleaned = try? await Formatter.llmCleanup(ruled, ctx: ctx, settings: s), !cleaned.isEmpty {
            return cleaned
        }
        return ruled // LLM unavailable → still give the user their text
    }

    /// `FreeFlow --selftest file.wav [local|groq]` runs the real pipeline without UI.
    static func selfTest(args: [String]) async -> Int32 {
        guard args.count >= 1, let wav = try? Data(contentsOf: URL(fileURLWithPath: args[0])) else {
            print("usage: FreeFlow --selftest <16k-mono.wav> [local|groq]"); return 2
        }
        let s = Settings.shared
        let engine = args.count > 1 ? Engine(rawValue: args[1]) ?? s.engine : s.engine
        do {
            let t0 = Date()
            let tr: Transcriber = engine == .groq ? GroqTranscriber(apiKey: s.groqKey, model: s.groqSTTModel) : LocalWhisper.shared
            let raw = try await tr.transcribe(wav: wav, language: s.language, prompt: s.dictionary.joined(separator: ", "))
            let t1 = Date()
            let out = try await format(raw: raw, ctx: DictationContext(appName: "Notes", bundleID: "com.apple.Notes"), settings: s)
            print("engine: \(engine.rawValue)")
            print("raw:    \(raw)")
            print("final:  \(out)")
            print(String(format: "asr: %.2fs  format: %.2fs", t1.timeIntervalSince(t0), Date().timeIntervalSince(t1)))
            LocalWhisper.shared.stop()
            return 0
        } catch {
            print("error: \(error.localizedDescription)")
            LocalWhisper.shared.stop()
            return 1
        }
    }
}
