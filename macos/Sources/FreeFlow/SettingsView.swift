import SwiftUI
import AppKit

struct SettingsView: View {
    var onChange: () -> Void

    var body: some View {
        TabView {
            GeneralTab(onChange: onChange).tabItem { Text("General") }
            GroqTab().tabItem { Text("Groq") }
            DictionaryTab().tabItem { Text("Dictionary") }
            SnippetsTab().tabItem { Text("Snippets") }
            HistoryTab().tabItem { Text("History") }
        }
        .padding()
        .frame(minWidth: 560, minHeight: 460)
    }
}

private struct GeneralTab: View {
    @ObservedObject var ui = UIState.shared
    @ObservedObject var s = Settings.shared
    var onChange: () -> Void

    private let models = ["base.en", "small-q5_1", "large-v3-turbo-q5_0"]
    private let languages = ["auto", "en", "ta", "hi", "te", "ml", "kn", "es", "fr", "de", "pt", "it", "ja", "ko", "zh", "ar", "ru"]

    var body: some View {
        Form {
            Section("Speech engine") {
                Picker("Engine", selection: $s.engine) {
                    ForEach(Engine.allCases) { Text($0.label).tag($0) }
                }
                .onChange(of: s.engine) { e in
                    if e == .local { LocalWhisper.shared.warmUp(model: s.localModelPath) } else { LocalWhisper.shared.stop() }
                    onChange()
                }
                Picker("Local model", selection: $s.localModel) {
                    ForEach(models, id: \.self) { m in
                        let have = FileManager.default.fileExists(atPath: Settings.modelsDir.appendingPathComponent("ggml-\(m).bin").path)
                        Text(m + (have ? "" : "  (not downloaded)")).tag(m)
                    }
                }
                .onChange(of: s.localModel) { _ in
                    LocalWhisper.shared.stop()
                    if s.engine == .local { LocalWhisper.shared.warmUp(model: s.localModelPath) }
                }
                Picker("Language", selection: $s.language) {
                    ForEach(languages, id: \.self) { Text($0 == "auto" ? "Auto-detect" : $0).tag($0) }
                }
                Text("Audio stays in memory only for the current dictation and is discarded right after. History keeps text only.")
                    .font(.caption).foregroundColor(.secondary)
            }
            Section("Shortcut") {
                Picker("Hold to talk", selection: $s.hotkey) {
                    ForEach(Hotkey.allCases) { Text($0.label).tag($0) }
                }
                .onChange(of: s.hotkey) { _ in onChange() }
                Text("Hold to dictate · double-tap for hands-free · hold Control too to edit selected text by voice · Esc cancels.\nUsing Fn? Set System Settings → Keyboard → “Press 🌐 key to” → Do Nothing.")
                    .font(.caption).foregroundColor(.secondary)
            }
            Section("Behaviour") {
                Toggle("Play sounds", isOn: $s.playSounds)
                Toggle("Keep text history", isOn: $s.keepHistory)
                HStack {
                    Text(ui.axTrusted ? "Accessibility: granted ✅" : "Accessibility: not granted ⚠️")
                    Spacer()
                    Button("Open Settings") { Permissions.openAccessibilityPane() }
                    Button("Re-check") { ui.axTrusted = Permissions.accessibilityTrusted; onChange() }
                }
            }
        }
        .formStyle(.grouped)
    }
}

private struct GroqTab: View {
    @ObservedObject var ui = UIState.shared
    @ObservedObject var s = Settings.shared

    var body: some View {
        Form {
            Section("API key") {
                SecureField("gsk_…", text: $ui.keyDraft)
                HStack {
                    Button("Save") { s.groqKey = ui.keyDraft.trimmingCharacters(in: .whitespacesAndNewlines); ui.status = "Saved to Keychain" }
                    Button("Test key") { test() }
                    Spacer()
                    Text(ui.status).font(.caption).foregroundColor(.secondary)
                }
                Link("Get a free key at console.groq.com", destination: URL(string: "https://console.groq.com/keys")!)
            }
            Section("Models") {
                modelField("Speech-to-text", $s.groqSTTModel, filter: { $0.contains("whisper") })
                modelField("Cleanup LLM", $s.groqLLMModel, filter: { !$0.contains("whisper") && !$0.contains("guard") && !$0.contains("tts") })
            }
            Section("AI cleanup") {
                Toggle("Clean up transcripts with Groq LLM", isOn: $s.aiCleanup)
                Picker("Style", selection: $s.style) {
                    ForEach(Style.allCases) { Text($0.label).tag($0) }
                }
            }
        }
        .formStyle(.grouped)
    }

    @ViewBuilder
    private func modelField(_ title: String, _ binding: Binding<String>, filter: @escaping (String) -> Bool) -> some View {
        let opts = ui.available.filter(filter)
        if opts.isEmpty {
            TextField(title, text: binding)
        } else {
            Picker(title, selection: binding) {
                ForEach(Array(Set(opts + [binding.wrappedValue])).sorted(), id: \.self) { Text($0).tag($0) }
            }
        }
    }

    private func test() {
        let key = ui.keyDraft.trimmingCharacters(in: .whitespacesAndNewlines)
        ui.status = "Testing…"
        Task { @MainActor in
            do {
                ui.available = try await Groq.models(apiKey: key)
                ui.status = "✅ Key works (\(ui.available.count) models)"
            } catch {
                ui.status = "❌ \(error.localizedDescription)"
            }
        }
    }
}

private struct DictionaryTab: View {
    @ObservedObject var ui = UIState.shared
    @ObservedObject var s = Settings.shared

    var body: some View {
        VStack(alignment: .leading) {
            Text("Names, jargon and acronyms the engine should spell correctly.").foregroundColor(.secondary)
            HStack {
                TextField("e.g. Kubernetes, Sabarish, gRPC", text: $ui.word).onSubmit(add)
                Button("Add", action: add)
            }
            List {
                ForEach(s.dictionary, id: \.self) { w in
                    HStack {
                        Text(w)
                        Spacer()
                        Button(role: .destructive) { s.dictionary.removeAll { $0 == w } } label: { Image(systemName: "trash") }
                            .buttonStyle(.borderless)
                    }
                }
            }
        }
    }

    private func add() {
        let w = ui.word.trimmingCharacters(in: .whitespaces)
        guard !w.isEmpty, !s.dictionary.contains(w) else { return }
        s.dictionary.append(w)
        ui.word = ""
    }
}

private struct SnippetsTab: View {
    @ObservedObject var ui = UIState.shared
    @ObservedObject var s = Settings.shared

    var body: some View {
        VStack(alignment: .leading) {
            Text("Say the trigger phrase and FreeFlow types the expansion.").foregroundColor(.secondary)
            HStack {
                TextField("Trigger (e.g. my email)", text: $ui.trigger).frame(width: 170)
                TextField("Expansion", text: $ui.expansion)
                Button("Add") {
                    guard !ui.trigger.isEmpty, !ui.expansion.isEmpty else { return }
                    s.snippets.append(Snippet(trigger: ui.trigger, expansion: ui.expansion))
                    ui.trigger = ""; ui.expansion = ""
                }
            }
            List {
                ForEach(s.snippets) { sn in
                    HStack(alignment: .top) {
                        Text(sn.trigger).bold().frame(width: 150, alignment: .leading)
                        Text(sn.expansion).lineLimit(2)
                        Spacer()
                        Button(role: .destructive) { s.snippets.removeAll { $0.id == sn.id } } label: { Image(systemName: "trash") }
                            .buttonStyle(.borderless)
                    }
                }
            }
        }
    }
}

private struct HistoryTab: View {
    @ObservedObject var ui = UIState.shared
    @ObservedObject var h = HistoryStore.shared

    private var filtered: [HistoryItem] {
        ui.query.isEmpty ? h.items : h.items.filter { $0.text.localizedCaseInsensitiveContains(ui.query) }
    }

    var body: some View {
        VStack {
            HStack {
                TextField("Search", text: $ui.query)
                Text("\(h.items.count) entries · \(totalWords) words").font(.caption).foregroundColor(.secondary)
                Button("Clear all", role: .destructive) { h.clear() }
            }
            List(filtered) { it in
                VStack(alignment: .leading, spacing: 4) {
                    Text(it.text).textSelection(.enabled)
                    HStack {
                        Text(it.date.formatted(date: .abbreviated, time: .shortened))
                        Text("· \(it.app) · \(it.engine) · \(String(format: "%.1fs", it.seconds))")
                        Spacer()
                        Button { copy(it.text) } label: { Image(systemName: "doc.on.doc") }.buttonStyle(.borderless)
                        Button(role: .destructive) { h.delete(it) } label: { Image(systemName: "trash") }.buttonStyle(.borderless)
                    }
                    .font(.caption).foregroundColor(.secondary)
                }
                .padding(.vertical, 2)
            }
        }
    }

    private var totalWords: Int { h.items.reduce(0) { $0 + $1.text.split(separator: " ").count } }

    private func copy(_ t: String) {
        NSPasteboard.general.clearContents()
        NSPasteboard.general.setString(t, forType: .string)
    }
}

/// Holds transient UI state (instead of @State, which needs Xcode's macro plugin).
final class UIState: ObservableObject {
    static let shared = UIState()
    @Published var axTrusted = Permissions.accessibilityTrusted
    @Published var keyDraft = Settings.shared.groqKey
    @Published var status = ""
    @Published var available: [String] = []
    @Published var word = ""
    @Published var trigger = ""
    @Published var expansion = ""
    @Published var query = ""
}
