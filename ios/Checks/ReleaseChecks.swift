import Foundation

@main
struct ReleaseChecks {
    static func checkTomorrowVisits() {
        let now = Dates.calendar.date(from: DateComponents(year: 2026, month: 12, day: 31, hour: 14))!
        let tomorrow = now.addingTimeInterval(86_400)
        let midnight = Dates.calendar.startOfDay(for: tomorrow)
        let hiddenUntil = TomorrowVisits.snoozeEnd(from: now)
        precondition(hiddenUntil == tomorrow.timeIntervalSince1970)
        let active = Campaign(visit: tomorrow, time: tomorrow)
        let next = Campaign(visit: tomorrow.addingTimeInterval(86_400))
        let items = [
            active, Campaign(fulfillment: .takeout, visit: midnight),
            Campaign(visit: tomorrow, draft: true), Campaign(visit: tomorrow, completed: now),
            Campaign(visit: tomorrow, visitCompleted: now), Campaign(deadline: tomorrow),
            Campaign(fulfillment: .delivery, visit: tomorrow), Campaign(visit: now), next
        ]
        let visible = TomorrowVisits(items: items, now: now, hiddenUntil: 0)
        precondition(visible.count == 2 && visible.tomorrow == midnight && visible.nextUpdate == midnight)
        precondition(Dates.label(visible.tomorrow, "yyyy-MM-dd") == "2027-01-01")
        let hidden = TomorrowVisits(items: items, now: now, hiddenUntil: hiddenUntil)
        precondition(hidden.count == 0 && hidden.nextUpdate == midnight)
        let afterMidnight = TomorrowVisits(items: items, now: midnight, hiddenUntil: hiddenUntil)
        precondition(afterMidnight.count == 0 && afterMidnight.nextUpdate == tomorrow)
        precondition(TomorrowVisits(items: items, now: tomorrow.addingTimeInterval(-1), hiddenUntil: hiddenUntil).count == 0)
        precondition(TomorrowVisits(items: items, now: tomorrow, hiddenUntil: hiddenUntil).count == 1)
        precondition(TomorrowVisits(items: [active], now: tomorrow, hiddenUntil: hiddenUntil).count == 0)
        precondition(active.reminderDate == tomorrow)
    }

    static func main() {
        checkTomorrowVisits()
        let visit = BookingTemplate.halfHour(Dates.calendar.date(from: DateComponents(year: 2026, month: 12, day: 3, hour: 19, minute: 47))!)
        precondition(Dates.calendar.component(.minute, from: visit) == 30)
        precondition(Dates.supermembersDeadline(for: visit).map { Dates.label($0, "yyyy-MM-dd") } == "2026-12-10")
        let deadline = Dates.calendar.startOfDay(for: visit.addingTimeInterval(86_400))
        let regular = BookingTemplate(platform: "디너의여왕", date: visit, people: 2, name: "김하늘", nickname: "")
        let solo = BookingTemplate(platform: "슈퍼멤버스", date: visit, people: 1, name: "김하늘", nickname: "")
        let initial = regular.text(url: "", inquiry: "")
        precondition(initial.contains("2026년 12월 3일 (목요일) / 오후 7시 30분"))
        precondition(initial.contains(BookingTemplate.defaultInquiry))
        let edited = regular.text(url: "", inquiry: "예약 부탁드립니다.")
            .replacingOccurrences(of: "업체명: ", with: "업체명: 길동이네")
        let updated = solo.updating(edited, from: regular, inquiry: "예약 부탁드립니다.")
        precondition(!updated.contains("체험단에 선정된") && !updated.contains("1인 방문도 가능한지"))
        precondition(updated.contains("업체명: 길동이네") && updated.hasSuffix(BookingTemplate.soloInquiry))
        precondition(regular.updating(updated, from: solo, inquiry: "예약 부탁드립니다.").hasSuffix("예약 부탁드립니다."))
        let imported = ImportParser.draft(from: edited, reference: visit)
        precondition(imported.name == "길동이네" && imported.reminderDate == visit)

        for value in ["리뷰\n기간\n26.12.01 ~ 26.12.04", "리뷰 기간 26.12.01.  26.12.04.",
                      "리뷰 기간 26.12.01 − 26.12.04", "리뷰 기간: 12/01-12/04",
                      "리뷰 기간 12/01\n~ 12/04", "리뷰 등록: 12/02\n리뷰 기간 12/01 ~ 12/04"] {
            precondition(ImportParser.draft(from: value, reference: visit).deadline == deadline, value)
        }
        for value in ["리뷰 기간: 12/01 ~", "리뷰 기간: 12/04 ~ 12/01", "리뷰 기간: 12/01 12/04 12/06"] {
            precondition(ImportParser.draft(from: value, reference: visit).deadline == nil, value)
        }

        var item = Campaign()
        precondition(item.dateNotice == "마감, 방문 예정일이 필요합니다")
        item.noDeadline = true
        precondition(item.pending && item.dateNotice == "방문 예정일이 필요합니다")
        item.noDeadline = nil
        item.visit = visit
        item.time = visit
        item.deadline = deadline
        precondition(item.visitCompletionTime == visit)
        item.time = nil
        precondition(item.visitCompletionTime == deadline)
        item.time = visit
        let oldRecord = try! JSONEncoder().encode(item)
        let restored = try! JSONDecoder().decode(Campaign.self, from: oldRecord)
        precondition(restored.noDeadline == nil && restored.visitCompleted == nil)
        item.visitCompleted = visit
        precondition(item.activeVisit == nil && item.reminderDate == nil && item.deadline == deadline)
        let completed = try! JSONDecoder().decode(Campaign.self, from: JSONEncoder().encode(item))
        precondition(completed.visitCompleted == visit)
        precondition(item.reconciled.completed == nil)
        item.deadline = nil
        item.noDeadline = true
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: url) }
        var file = CampaignFile(url: url)
        let empty = try! file.load()
        precondition(empty.isEmpty && file.ready)
        try! file.write([item])
        var recovered = try! file.load()[0]
        precondition(recovered.id == item.id && recovered.completed == visit)
        recovered.undoCompletion()
        precondition(recovered.reconciled.activeVisit == visit)
        let broken = Data("[".utf8)
        try! broken.write(to: url)
        precondition((try? file.load()) == nil && !file.ready)
        do {
            try file.write([])
            preconditionFailure("Overwrote unreadable data")
        } catch {
            let original = try! Data(contentsOf: url)
            precondition(original == broken)
        }
        print("iOS booking, OCR deadline, and visit completion checks passed")
    }
}
