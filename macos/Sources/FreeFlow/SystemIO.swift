import AppKit
import ApplicationServices

// MARK: - Accessibility permission

enum Permissions {
    static var accessibilityTrusted: Bool { AXIsProcessTrusted() }

    static func promptAccessibility() {
        let key = kAXTrustedCheckOptionPrompt.takeUnretainedValue() as String
        _ = AXIsProcessTrustedWithOptions([key: true] as CFDictionary)
    }

    static func openAccessibilityPane() {
        NSWorkspace.shared.open(URL(string: "x-apple.systempreferences:com.apple.preference.security?Privacy_Accessibility")!)
    }
}

// MARK: - Reading the focused text field (context)

enum ContextReader {
    static func current() -> DictationContext {
        var ctx = DictationContext()
        if let app = NSWorkspace.shared.frontmostApplication {
            ctx.appName = app.localizedName ?? ""
            ctx.bundleID = app.bundleIdentifier ?? ""
        }
        guard Permissions.accessibilityTrusted else { return ctx }

        let system = AXUIElementCreateSystemWide()
        var focused: AnyObject?
        guard AXUIElementCopyAttributeValue(system, kAXFocusedUIElementAttribute as CFString, &focused) == .success,
              let el = focused else { return ctx }
        let element = el as! AXUIElement

        var sel: AnyObject?
        if AXUIElementCopyAttributeValue(element, kAXSelectedTextAttribute as CFString, &sel) == .success,
           let s = sel as? String {
            ctx.selectedText = s
        }
        var value: AnyObject?
        var range: AnyObject?
        if AXUIElementCopyAttributeValue(element, kAXValueAttribute as CFString, &value) == .success,
           let full = value as? String,
           AXUIElementCopyAttributeValue(element, kAXSelectedTextRangeAttribute as CFString, &range) == .success,
           let rv = range {
            var cf = CFRange()
            if AXValueGetValue(rv as! AXValue, .cfRange, &cf) {
                let ns = full as NSString
                let loc = max(0, min(cf.location, ns.length))
                let start = max(0, loc - 600)
                ctx.beforeText = ns.substring(with: NSRange(location: start, length: loc - start))
            }
        }
        return ctx
    }
}

// MARK: - Inserting text into the focused app

enum TextInserter {
    /// Pastes `text` with a synthetic ⌘V, then restores the clipboard.
    static func insert(_ text: String) {
        guard !text.isEmpty else { return }
        let pb = NSPasteboard.general
        let saved: [[NSPasteboard.PasteboardType: Data]] = (pb.pasteboardItems ?? []).map { item in
            var d: [NSPasteboard.PasteboardType: Data] = [:]
            for t in item.types { if let v = item.data(forType: t) { d[t] = v } }
            return d
        }
        pb.clearContents()
        pb.setString(text, forType: .string)
        let changeAfterSet = pb.changeCount

        postCmdV()

        DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) {
            // Only restore if nobody else touched the clipboard meanwhile.
            guard pb.changeCount == changeAfterSet else { return }
            pb.clearContents()
            if !saved.isEmpty {
                let items = saved.map { dict -> NSPasteboardItem in
                    let it = NSPasteboardItem()
                    for (t, v) in dict { it.setData(v, forType: t) }
                    return it
                }
                pb.writeObjects(items)
            }
        }
    }

    private static func postCmdV() {
        let src = CGEventSource(stateID: .combinedSessionState)
        let vKey: CGKeyCode = 9
        let down = CGEvent(keyboardEventSource: src, virtualKey: vKey, keyDown: true)
        let up = CGEvent(keyboardEventSource: src, virtualKey: vKey, keyDown: false)
        down?.flags = .maskCommand
        up?.flags = .maskCommand
        down?.post(tap: .cghidEventTap)
        up?.post(tap: .cghidEventTap)
    }
}

// MARK: - Sounds

enum Sounds {
    static func play(_ name: String) {
        guard Settings.shared.playSounds else { return }
        NSSound(named: NSSound.Name(name))?.play()
    }
    static func start() { play("Tink") }
    static func stop() { play("Pop") }
    static func error() { play("Basso") }
}
