import AppKit
import SwiftUI

final class OverlayModel: ObservableObject {
    enum Phase: Equatable { case hidden, listening(locked: Bool, command: Bool), working, error(String) }
    @Published var phase: Phase = .hidden
    @Published var level: Float = 0
}

/// The small floating pill at the bottom of the screen (like Wispr's Flow Bar).
final class OverlayController {
    let model = OverlayModel()
    private var panel: NSPanel?

    func show(_ phase: OverlayModel.Phase) {
        model.phase = phase
        if case .hidden = phase { panel?.orderOut(nil); return }
        if panel == nil { build() }
        position()
        panel?.orderFrontRegardless()
        if case .error = phase {
            DispatchQueue.main.asyncAfter(deadline: .now() + 2.5) { [weak self] in
                if case .error = self?.model.phase { self?.show(.hidden) }
            }
        }
    }

    private func build() {
        let p = NSPanel(contentRect: NSRect(x: 0, y: 0, width: 260, height: 44),
                        styleMask: [.borderless, .nonactivatingPanel], backing: .buffered, defer: false)
        p.isFloatingPanel = true
        p.level = .statusBar
        p.backgroundColor = .clear
        p.isOpaque = false
        p.hasShadow = true
        p.ignoresMouseEvents = true
        p.collectionBehavior = [.canJoinAllSpaces, .fullScreenAuxiliary, .stationary]
        p.contentView = NSHostingView(rootView: PillView(model: model))
        panel = p
    }

    private func position() {
        guard let p = panel, let screen = NSScreen.main else { return }
        let f = screen.visibleFrame
        p.setFrameOrigin(NSPoint(x: f.midX - p.frame.width / 2, y: f.minY + 28))
    }
}

private struct PillView: View {
    @ObservedObject var model: OverlayModel

    var body: some View {
        HStack(spacing: 10) {
            switch model.phase {
            case .listening(let locked, let command):
                Circle().fill(command ? Color.purple : Color.red).frame(width: 8, height: 8)
                Bars(level: model.level)
                Text(command ? "Command" : (locked ? "Hands-free" : "Listening"))
                    .font(.system(size: 12, weight: .medium))
            case .working:
                ProgressView().controlSize(.small).scaleEffect(0.7)
                Text("Transcribing…").font(.system(size: 12, weight: .medium))
            case .error(let msg):
                Image(systemName: "exclamationmark.triangle.fill").foregroundColor(.yellow)
                Text(msg).font(.system(size: 11)).lineLimit(2)
            case .hidden:
                EmptyView()
            }
        }
        .foregroundColor(.white)
        .padding(.horizontal, 14)
        .frame(height: 36)
        .background(Capsule().fill(Color.black.opacity(0.82)))
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

private struct Bars: View {
    var level: Float
    private let weights: [Float] = [0.5, 0.8, 1.0, 0.7, 0.45]
    var body: some View {
        HStack(spacing: 2) {
            ForEach(0..<weights.count, id: \.self) { i in
                Capsule().fill(Color.white)
                    .frame(width: 3, height: CGFloat(4 + 16 * min(1, level * weights[i])))
            }
        }
        .frame(height: 20)
        .animation(.linear(duration: 0.08), value: level)
    }
}
