import Foundation

struct BookingTemplate: Equatable {
    static let defaultInquiry = "위 시간에 방문 가능한지 문의 드립니다. 감사합니다!"

    let introduction: String
    let visit: String
    let party: String

    init(platform: String, date: Date, people: Int, name: String, nickname: String) {
        let sender = name.isEmpty ? nickname : nickname.isEmpty ? name : "\(name)(\(nickname))"
        let prefix = platform.isEmpty ? "" : platform + " "
        if platform == "슈퍼멤버스" {
            introduction = prefix + (sender.isEmpty ? "" : "\(sender)입니다. ") + "예약 문의드립니다."
        } else {
            introduction = prefix + (sender.isEmpty ? "체험단에 선정되어 예약 문의드립니다."
                : "체험단에 선정된 \(sender)입니다.")
        }
        visit = "방문 일시 : " + Dates.label(date, "yyyy년 M월 d일 (EEEE) / a h시")
            + (Dates.calendar.component(.minute, from: date) == 0 ? "" : Dates.label(date, " m분"))
        party = "방문인원 : \(people)명"
            + (people == 1 ? "\n1인 방문도 가능한지 함께 문의드립니다." : "")
    }

    func text(url: String, inquiry: String) -> String {
        let closing = inquiry.trimmingCharacters(in: .whitespacesAndNewlines)
        return "안녕하세요.\n\(introduction)\n\n업체명: \n\(visit)\n\(party)\n\n"
            + (closing.isEmpty ? Self.defaultInquiry : closing)
            + (url.isEmpty ? "" : "\n참고 URL: \(url)")
    }

    func updating(_ draft: String, from previous: Self) -> String {
        var padded = "\n" + draft + "\n"
        for (old, new) in [(previous.introduction, introduction), (previous.visit, visit), (previous.party, party)]
            where old != new {
            if let range = padded.range(of: "\n\(old)\n") {
                padded.replaceSubrange(range, with: "\n\(new)\n")
            }
        }
        return String(padded.dropFirst().dropLast())
    }
}
