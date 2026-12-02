import SwiftUI
import UIKit
import PhotosUI
import Vision
import UserNotifications

enum Fulfillment: String, Codable, CaseIterable {
    case visit = "방문", takeout = "테이크아웃", delivery = "배송"

    var tint: Color {
        switch self {
        case .visit: Palette.accent
        case .takeout: Palette.adaptive(0x87571f, 0xf4c480)
        case .delivery: Palette.adaptive(0x405e8c, 0xafccff)
        }
    }
}

enum Palette {
    static let green = Color(red: 0.30, green: 0.40, blue: 0.33)
    static let accent = adaptive(0x4d6654, 0xb3d3bb)
    static let cream = adaptive(0xfcf8ed, 0x292721)
    static let gray = adaptive(0xe6e8e5, 0x303532)
    static let warning = adaptive(0xa93126, 0xffa698)
    static let visitToday = Color(red: 0.66, green: 0.19, blue: 0.15)

    static func adaptive(_ light: UInt32, _ dark: UInt32) -> Color {
        Color(uiColor: UIColor { traits in
            let value = traits.userInterfaceStyle == .dark ? dark : light
            return UIColor(red: CGFloat((value >> 16) & 255) / 255,
                           green: CGFloat((value >> 8) & 255) / 255,
                           blue: CGFloat(value & 255) / 255, alpha: 1)
        })
    }
}

struct Campaign: Identifiable, Codable {
    var id = UUID()
    var name = ""
    var region = ""
    var platform = ""
    var fulfillment = Fulfillment.visit
    var content = "미정"
    var deadline: Date?
    var visit: Date?
    var time: Date?
    var note = ""
    var completed: Date?
    var draft = false

    var pending: Bool { completed == nil && (draft || visit == nil) }

    var reminderDate: Date? {
        guard let visit, let time else { return nil }
        let parts = Dates.calendar.dateComponents([.hour, .minute], from: time)
        return Dates.calendar.date(bySettingHour: parts.hour ?? 0, minute: parts.minute ?? 0,
                                   second: 0, of: visit)
    }
}

enum Dates {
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

@MainActor final class CampaignStore: ObservableObject {
    @Published private(set) var items: [Campaign] = []
    @Published var error: String?
    private let file: URL

    init() {
        file = URL.applicationSupportDirectory.appending(path: "campaigns.json")
        do {
            if FileManager.default.fileExists(atPath: file.path) {
                items = try JSONDecoder().decode([Campaign].self, from: Data(contentsOf: file))
            }
        } catch {
            self.error = "저장된 일정을 읽지 못했습니다."
        }
    }

    func save(_ item: Campaign) -> Bool {
        var updated = items
        if let index = updated.firstIndex(where: { $0.id == item.id }) {
            updated[index] = item
        } else {
            updated.append(item)
        }
        guard persist(updated) else { return false }
        syncReminder(item)
        return true
    }

    func remove(_ item: Campaign) {
        if persist(items.filter { $0.id != item.id }) {
            UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: [item.id.uuidString])
        }
    }

    private func persist(_ updated: [Campaign]) -> Bool {
        do {
            try FileManager.default.createDirectory(at: file.deletingLastPathComponent(),
                                                    withIntermediateDirectories: true)
            try JSONEncoder().encode(updated).write(to: file, options: [.atomic, .completeFileProtection])
            items = updated
            return true
        } catch {
            self.error = "일정을 저장하지 못했습니다. 잠금 상태와 저장 공간을 확인해 주세요."
            return false
        }
    }

    private func syncReminder(_ item: Campaign) {
        let center = UNUserNotificationCenter.current()
        let id = item.id.uuidString
        center.removePendingNotificationRequests(withIdentifiers: [id])
        guard !item.draft, item.completed == nil, let visit = item.reminderDate else { return }
        let interval = visit.addingTimeInterval(-3600).timeIntervalSinceNow
        guard interval >= 1 else { return }
        let message = UNMutableNotificationContent()
        message.title = "체험로그"
        message.body = "방문 예정 1시간 전입니다."
        message.sound = .default
        center.add(UNNotificationRequest(identifier: id, content: message,
                                         trigger: UNTimeIntervalNotificationTrigger(timeInterval: interval,
                                                                                    repeats: false)))
    }

    func requestReminders() async {
        do {
            if try await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) {
                items.forEach(syncReminder)
            } else {
                error = "iPhone 설정에서 체험로그의 알림을 허용할 수 있습니다."
            }
        } catch {
            self.error = "알림 허용 상태를 확인하지 못했습니다."
        }
    }
}

@main struct ExperienceLogApp: App {
    @StateObject private var store = CampaignStore()

    var body: some Scene {
        WindowGroup {
            CalendarHome()
                .environmentObject(store)
                .environment(\.calendar, Dates.calendar)
                .environment(\.timeZone, Dates.zone)
                .tint(Palette.accent)
        }
    }
}
