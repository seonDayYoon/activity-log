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
