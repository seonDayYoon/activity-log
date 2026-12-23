import Foundation

enum Fulfillment: String, Codable, CaseIterable {
    case visit = "방문", takeout = "테이크아웃", delivery = "배송", home = "재택"

    var allowsVisit: Bool { self == .visit || self == .takeout }
}

struct Campaign: Identifiable, Codable {
    var id = UUID()
    var name = ""
    var region = ""
    var platform = ""
    var fulfillment = Fulfillment.visit
    var content = "미정"
    var deadline: Date?
    var noDeadline: Bool?
    var visit: Date?
    var time: Date?
    var visitCompleted: Date?
    var note = ""
    var completed: Date?
    var draft = false

    var pending: Bool { completed == nil && (draft || visit == nil && (fulfillment.allowsVisit || deadline == nil)) }

    // Older versions left visits without a deadline outside every list.
    var reconciled: Campaign {
        var result = self
        if !draft, fulfillment.allowsVisit, deadline == nil, completed == nil {
            result.completed = visitCompleted
        }
        return result
    }

    mutating func undoCompletion() {
        completed = nil
        if deadline == nil { visitCompleted = nil }
    }

    var activeVisit: Date? {
        guard !draft, completed == nil, visitCompleted == nil, fulfillment.allowsVisit else { return nil }
        return visit
    }

    var visitCompletionTime: Date? {
        guard let activeVisit else { return nil }
        return reminderDate ?? Dates.calendar.date(byAdding: .day, value: 1, to: Dates.calendar.startOfDay(for: activeVisit))
    }

    var dateNotice: String? {
        let missingVisit = fulfillment.allowsVisit && visit == nil
        let missingDeadline = deadline == nil && noDeadline != true
        if missingVisit && missingDeadline { return "마감, 방문 예정일이 필요합니다" }
        if missingVisit { return "방문 예정일이 필요합니다" }
        if missingDeadline { return "마감 예정일이 필요합니다" }
        return nil
    }

    var reminderDate: Date? {
        guard visitCompleted == nil, fulfillment.allowsVisit, let visit, let time else { return nil }
        let parts = Dates.calendar.dateComponents([.hour, .minute], from: time)
        return Dates.calendar.date(bySettingHour: parts.hour ?? 0, minute: parts.minute ?? 0,
                                   second: 0, of: visit)
    }
}

struct TomorrowVisits {
    let tomorrow: Date
    let count: Int
    let nextUpdate: Date

    static func snoozeEnd(from now: Date) -> TimeInterval {
        now.addingTimeInterval(86_400).timeIntervalSince1970
    }

    init(items: [Campaign], now: Date, hiddenUntil: TimeInterval) {
        let calendar = Dates.calendar
        let day = calendar.date(byAdding: .day, value: 1, to: calendar.startOfDay(for: now))!
        tomorrow = day
        let expiry = Date(timeIntervalSince1970: hiddenUntil)
        if expiry > now {
            count = 0
            nextUpdate = min(expiry, day)
        } else {
            count = items.lazy.filter { Dates.sameDay($0.activeVisit, day) }.count
            nextUpdate = day
        }
    }
}

enum Dates {
    static func supermembersDeadline(for visit: Date) -> Date? {
        calendar.date(byAdding: .day, value: 7, to: calendar.startOfDay(for: visit))
    }
    static let zone = TimeZone(identifier: "Asia/Seoul")!
    static let calendar: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = zone
        return calendar
    }()

    static func label(_ date: Date, _ format: String) -> String {
        let formatter = DateFormatter()
        formatter.calendar = calendar
        formatter.timeZone = zone
        formatter.locale = Locale(identifier: "ko_KR")
        formatter.dateFormat = format
        return formatter.string(from: date)
    }

    static func sameDay(_ lhs: Date?, _ rhs: Date) -> Bool {
        lhs.map { calendar.isDate($0, inSameDayAs: rhs) } ?? false
    }
}

struct CampaignFile {
    let url: URL
    private(set) var ready = false

    init(url: URL) { self.url = url }

    mutating func load() throws -> [Campaign] {
        ready = false
        let data: Data
        do {
            data = try Data(contentsOf: url)
        } catch CocoaError.fileReadNoSuchFile {
            ready = true
            return []
        }
        let items = try JSONDecoder().decode([Campaign].self, from: data)
        ready = true
        return items.map(\.reconciled)
    }

    func write(_ items: [Campaign]) throws {
        guard ready else { throw CocoaError(.fileReadUnknown) }
        try FileManager.default.createDirectory(at: url.deletingLastPathComponent(),
                                                withIntermediateDirectories: true)
        var options: Data.WritingOptions = [.atomic]
        #if os(iOS)
        options.insert(.completeFileProtection)
        #endif
        try JSONEncoder().encode(items).write(to: url, options: options)
    }
}
