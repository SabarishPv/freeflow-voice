import AppKit

/// Global push-to-talk via a CGEventTap.
///  • Hold the hotkey → dictate; release → transcribe.
///  • Double-tap → hands-free (lock); press once more → transcribe.
///  • Hold Control as well → command mode (rewrites the selected text).
///  • Esc while recording → cancel.
final class HotkeyMonitor {
    enum Event { case start, stop, cancel, lock }

    var onEvent: ((Event) -> Void)?
    /// Set while recording when Control was seen held at the same time.
    private(set) var controlHeld = false

    private var tap: CFMachPort?
    private var runLoopSource: CFRunLoopSource?
    private var isDown = false
    private var downAt = Date.distantPast
    private var lastTapAt = Date.distantPast
    private var recording = false
    private var locked = false

    private let tapThreshold: TimeInterval = 0.25
    private let doubleTapWindow: TimeInterval = 0.45

    func start() -> Bool {
        stop()
        let mask = (1 << CGEventType.flagsChanged.rawValue) | (1 << CGEventType.keyDown.rawValue)
        let refcon = Unmanaged.passUnretained(self).toOpaque()
        guard let tap = CGEvent.tapCreate(
            tap: .cgSessionEventTap, place: .headInsertEventTap, options: .listenOnly,
            eventsOfInterest: CGEventMask(mask),
            callback: { _, type, event, refcon in
                let me = Unmanaged<HotkeyMonitor>.fromOpaque(refcon!).takeUnretainedValue()
                if type == .tapDisabledByTimeout || type == .tapDisabledByUserInput {
                    if let t = me.tap { CGEvent.tapEnable(tap: t, enable: true) }
                } else {
                    me.handle(type: type, event: event)
                }
                return Unmanaged.passUnretained(event)
            },
            userInfo: refcon) else { return false }
        self.tap = tap
        runLoopSource = CFMachPortCreateRunLoopSource(kCFAllocatorDefault, tap, 0)
        CFRunLoopAddSource(CFRunLoopGetMain(), runLoopSource, .commonModes)
        CGEvent.tapEnable(tap: tap, enable: true)
        return true
    }

    func stop() {
        if let s = runLoopSource { CFRunLoopRemoveSource(CFRunLoopGetMain(), s, .commonModes) }
        if let t = tap { CFMachPortInvalidate(t) }
        tap = nil; runLoopSource = nil
    }

    /// Called by the app when a session ends for any reason (e.g. an error).
    func reset() { recording = false; locked = false; controlHeld = false }

    private func handle(type: CGEventType, event: CGEvent) {
        let keyCode = event.getIntegerValueField(.keyboardEventKeycode)

        if type == .keyDown {
            if recording && keyCode == 53 { // Esc
                reset()
                emit(.cancel)
            }
            return
        }

        // flagsChanged
        if recording && event.flags.contains(.maskControl) { controlHeld = true }

        let hk = Settings.shared.hotkey
        guard keyCode == hk.keyCode else { return }
        let flag: CGEventFlags = hk == .fn ? .maskSecondaryFn : (hk == .rightOption ? .maskAlternate : .maskCommand)
        let pressed = event.flags.contains(flag)
        guard pressed != isDown else { return }
        isDown = pressed

        if pressed {
            downAt = Date()
            if locked {               // third press in hands-free mode → finish
                locked = false
                recording = false
                emit(.stop)
            } else if !recording {
                recording = true
                controlHeld = event.flags.contains(.maskControl)
                emit(.start)
            }
        } else {
            guard recording, !locked else { return }
            let held = Date().timeIntervalSince(downAt)
            if held < tapThreshold {
                if Date().timeIntervalSince(lastTapAt) < doubleTapWindow {
                    locked = true       // double-tap → hands-free
                    lastTapAt = .distantPast
                    emit(.lock)
                } else {
                    lastTapAt = Date()  // single short tap → not a dictation
                    recording = false
                    emit(.cancel)
                }
            } else {
                recording = false
                emit(.stop)
            }
        }
    }

    private func emit(_ e: Event) {
        DispatchQueue.main.async { self.onEvent?(e) }
    }
}
