import AppKit
import SwiftUI

final class AppDelegate: NSObject, NSApplicationDelegate {
    private let settings = Settings.shared
    private let recorder = AudioRecorder()
    private let hotkey = HotkeyMonitor()
    private let overlay = OverlayController()
    private var statusItem: NSStatusItem!
    private var settingsWindow: NSWindow?

    private var sessionContext = DictationContext()
    private var sessionStart = Date()
    private var commandMode = false
    private var busy = false

    func applicationDidFinishLaunching(_ note: Notification) {
        buildStatusItem()

        recorder.onLevel = { [weak self] lvl in
            DispatchQueue.main.async { self?.overlay.model.level = lvl }
        }
        hotkey.onEvent = { [weak self] e in self?.handle(e) }

        AudioRecorder.requestPermission { _ in }
        if !Permissions.accessibilityTrusted { Permissions.promptAccessibility() }
        startHotkeyWhenTrusted()

        if settings.engine == .local { LocalWhisper.shared.warmUp(model: settings.localModelPath) }
        if settings.groqKey.isEmpty && settings.engine == .groq { openSettings() }
    }

    func applicationWillTerminate(_ note: Notification) {
        LocalWhisper.shared.stop()
    }

    /// The event tap only works once Accessibility is granted, so retry until it is.
    private func startHotkeyWhenTrusted() {
        if Permissions.accessibilityTrusted, hotkey.start() {
            updateMenu()
            return
        }
        updateMenu()
        DispatchQueue.main.asyncAfter(deadline: .now() + 2) { [weak self] in self?.startHotkeyWhenTrusted() }
    }

    // MARK: - Dictation session

    private func handle(_ e: HotkeyMonitor.Event) {
        switch e {
        case .start: beginSession()
        case .lock: overlay.show(.listening(locked: true, command: commandMode))
        case .cancel: cancelSession()
        case .stop: finishSession()
        }
    }

    private func beginSession() {
        guard !busy, !recorder.isRecording else { return }
        sessionContext = ContextReader.current()
        commandMode = hotkey.controlHeld && !sessionContext.selectedText.isEmpty
        do {
            try recorder.start()
            sessionStart = Date()
            Sounds.start()
            overlay.show(.listening(locked: false, command: commandMode))
        } catch {
            hotkey.reset()
            fail("Mic error: \(error.localizedDescription)")
        }
    }

    private func cancelSession() {
        _ = recorder.stop() // samples dropped immediately
        overlay.show(.hidden)
    }

    private func finishSession() {
        guard recorder.isRecording else { return }
        if hotkey.controlHeld && !sessionContext.selectedText.isEmpty { commandMode = true }
        var samples = recorder.stop()
        let seconds = Double(samples.count) / AudioRecorder.sampleRate
        Sounds.stop()
        guard seconds >= 0.3 else { samples.removeAll(); overlay.show(.hidden); return }

        // Audio exists only in memory for this session and is released as soon as
        // it has been encoded and sent.
        var wav: Data? = WAV.encode(samples)
        samples.removeAll()

        busy = true
        overlay.show(.working)
        let ctx = sessionContext
        let isCommand = commandMode
        let s = settings

        Task { @MainActor in
            defer {
                wav = nil // drop the audio
                busy = false
                hotkey.reset()
            }
            do {
                let engine = s.engine
                let transcriber: Transcriber = engine == .groq
                    ? GroqTranscriber(apiKey: s.groqKey, model: s.groqSTTModel)
                    : LocalWhisper.shared
                let prompt = s.dictionary.joined(separator: ", ")
                let raw = try await transcriber.transcribe(wav: wav!, language: s.language, prompt: prompt)
                wav = nil

                var final: String
                if isCommand {
                    final = try await Formatter.command(instruction: raw, selected: ctx.selectedText, settings: s)
                } else {
                    final = try await Pipeline.format(raw: raw, ctx: ctx, settings: s)
                }

                guard !final.isEmpty else { overlay.show(.hidden); return }
                // Add a leading space when continuing a sentence.
                if !isCommand, let last = ctx.beforeText.last, !last.isWhitespace, !"([{\"'".contains(last) {
                    final = " " + final
                }
                overlay.show(.hidden)
                TextInserter.insert(final)
                HistoryStore.shared.add(HistoryItem(app: ctx.appName, raw: raw,
                                                    text: final.trimmingCharacters(in: .whitespaces),
                                                    engine: engine.rawValue + (isCommand ? " · command" : ""),
                                                    seconds: seconds))
            } catch {
                fail(error.localizedDescription)
            }
        }
    }

    private func fail(_ msg: String) {
        Sounds.error()
        overlay.show(.error(msg))
    }

    // MARK: - Menu bar

    private func buildStatusItem() {
        statusItem = NSStatusBar.system.statusItem(withLength: NSStatusItem.squareLength)
        statusItem.button?.image = NSImage(systemSymbolName: "waveform", accessibilityDescription: "FreeFlow")
        updateMenu()
    }

    private func updateMenu() {
        let m = NSMenu()
        let status = Permissions.accessibilityTrusted
            ? "Hold \(settings.hotkey.label) to dictate"
            : "⚠️ Grant Accessibility access…"
        let s = NSMenuItem(title: status, action: Permissions.accessibilityTrusted ? nil : #selector(openAX), keyEquivalent: "")
        s.target = self
        m.addItem(s)
        m.addItem(.separator())

        for e in Engine.allCases {
            let it = NSMenuItem(title: e.label, action: #selector(pickEngine(_:)), keyEquivalent: "")
            it.representedObject = e.rawValue
            it.state = settings.engine == e ? .on : .off
            it.target = self
            m.addItem(it)
        }
        let ai = NSMenuItem(title: "AI cleanup (Groq)", action: #selector(toggleAI), keyEquivalent: "")
        ai.state = settings.aiCleanup ? .on : .off
        ai.target = self
        m.addItem(ai)
        m.addItem(.separator())
        m.addItem(withTitle: "Settings & History…", action: #selector(openSettings), keyEquivalent: ",").target = self
        m.addItem(.separator())
        m.addItem(withTitle: "Quit FreeFlow", action: #selector(NSApplication.terminate(_:)), keyEquivalent: "q")
        statusItem.menu = m
    }

    @objc private func openAX() { Permissions.openAccessibilityPane() }

    @objc private func pickEngine(_ sender: NSMenuItem) {
        guard let raw = sender.representedObject as? String, let e = Engine(rawValue: raw) else { return }
        settings.engine = e
        if e == .local { LocalWhisper.shared.warmUp(model: settings.localModelPath) } else { LocalWhisper.shared.stop() }
        updateMenu()
    }

    @objc private func toggleAI() { settings.aiCleanup.toggle(); updateMenu() }

    @objc func openSettings() {
        if settingsWindow == nil {
            let w = NSWindow(contentRect: NSRect(x: 0, y: 0, width: 620, height: 520),
                             styleMask: [.titled, .closable, .miniaturizable, .resizable],
                             backing: .buffered, defer: false)
            w.title = "FreeFlow"
            w.isReleasedWhenClosed = false
            w.contentView = NSHostingView(rootView: SettingsView(onChange: { [weak self] in self?.updateMenu() }))
            w.center()
            settingsWindow = w
        }
        NSApp.activate(ignoringOtherApps: true)
        settingsWindow?.makeKeyAndOrderFront(nil)
    }
}
