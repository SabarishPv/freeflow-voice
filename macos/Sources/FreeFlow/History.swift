import Foundation

/// Text-only history. Audio is never stored.
struct HistoryItem: Codable, Identifiable, Hashable {
    var id = UUID()
    var date = Date()
    var app: String
    var raw: String
    var text: String
    var engine: String
    var seconds: Double
}

final class HistoryStore: ObservableObject {
    static let shared = HistoryStore()
    @Published private(set) var items: [HistoryItem] = []
    private let url = Settings.supportDir.appendingPathComponent("history.json")
    private let maxItems = 1000

    private init() {
        if let d = try? Data(contentsOf: url),
           let list = try? JSONDecoder().decode([HistoryItem].self, from: d) { items = list }
    }

    func add(_ item: HistoryItem) {
        guard Settings.shared.keepHistory else { return }
        items.insert(item, at: 0)
        if items.count > maxItems { items.removeLast(items.count - maxItems) }
        save()
    }

    func delete(_ item: HistoryItem) { items.removeAll { $0.id == item.id }; save() }
    func clear() { items = []; save() }

    private func save() {
        guard let d = try? JSONEncoder().encode(items) else { return }
        try? d.write(to: url, options: [.atomic, .completeFileProtection])
    }
}
