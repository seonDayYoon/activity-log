import Foundation

enum ImportParser {
    static func draft(from text: String, reference: Date = .now) -> Campaign {
        var item = Campaign()
        item.draft = true
        item.note = text
        let lines = text.split(whereSeparator: \.isNewline).map(String.init)
        let normalized = text.filter { $0.isLetter || $0.isNumber }
        item.platform = ["디너의여왕", "레뷰", "리뷰노트", "강남맛집", "슈퍼멤버스"]
            .first(where: { normalized.contains($0) }) ?? ""
        if let name = first(#"(?:업체명|매장명)\h*[:：]\h*(\S[^\r\n]*)"#, in: text) {
            item.name = name.trimmingCharacters(in: .whitespaces)
        } else if let heading = lines.first(where: { $0.hasPrefix("[") && $0.contains("]") }),
                  let bracket = heading.firstIndex(of: "]") {
            let tag = String(heading[heading.index(after: heading.startIndex)..<bracket])
            if !["릴스", "블로그", "클립", "인스타그램", "유튜브", "재택"].contains(tag) { item.region = tag }
            item.name = heading.replacingOccurrences(of: #"^(?:\s*\[[^\]]+\])+\s*"#,
                                                     with: "", options: .regularExpression)
        }
        if normalized.contains("블로그") && normalized.contains("클립") { item.content = "블로그+클립" }
        else if normalized.contains("릴스") || normalized.contains("인스타그램") { item.content = "릴스" }
        else if let label = ["블로그", "클립", "유튜브"].first(where: { normalized.contains($0) }) { item.content = label }
        item.deadline = deadline(in: text, reference: reference)
        if let visitLine = lines.first(where: { $0.range(of: #"방문\s*일시\s*[:：]"#, options: .regularExpression) != nil })
            ?? lines.first(where: { ($0.contains("방문") || $0.contains("예약")) && !dates(in: $0, reference: reference).isEmpty }) {
            item.visit = dates(in: visitLine, reference: reference).first
            if let visit = item.visit {
                item.time = time(in: visitLine, on: visit)
            }
        }
        return item
    }

    private static func deadline(in text: String, reference: Date) -> Date? {
        let normalized = text.precomposedStringWithCompatibilityMapping
            .replacingOccurrences(of: "\r\n", with: "\n").replacingOccurrences(of: "\r", with: "\n")
            .replacingOccurrences(of: "−", with: "-")
            .replacingOccurrences(of: #"(?m)^(\h*리\h*뷰)\h*\n\h*(?=기간\b)"#,
                                  with: "$1 ", options: .regularExpression)
            .replacingOccurrences(of: #"([-~〜–—])\h*\n\h*(?=\d)"#,
                                  with: "$1 ", options: .regularExpression)
            .replacingOccurrences(of: #"\n\h*(?=[-~〜–—]\h*\d)"#,
                                  with: " ", options: .regularExpression)
        let label = #"(?m)^\h*[-•*]?\h*(리\h*뷰\h*(?:기간|(?:등록|제출|작성)\h*(?:기간|마감일?|기한)?|마감일?)|콘텐츠\h*등록\h*기간|체험기\h*기간|캠페인\h*마감일?)\h*[:：]?\h*(?:\n\h*(?=\d))?([^\n]*)"#
        guard let regex = try? NSRegularExpression(pattern: label) else { return nil }
        var review: [Date?] = []
        var other: [Date?] = []
        for match in regex.matches(in: normalized, range: NSRange(normalized.startIndex..., in: normalized)) {
            guard let keyRange = Range(match.range(at: 1), in: normalized),
                  let valueRange = Range(match.range(at: 2), in: normalized) else { continue }
            let key = normalized[keyRange].filter { !$0.isWhitespace }
            let value = String(normalized[valueRange])
            let isReview = key == "리뷰기간"
            let candidate = rangeEnd(in: value, reference: reference, allowOmittedSeparator: isReview)
                ?? (!key.hasSuffix("기간") && value.range(of: #"[-~〜–—]\s*$"#, options: .regularExpression) == nil
                    && dates(in: value, reference: reference).count == 1 ? dates(in: value, reference: reference).first : nil)
            if isReview { review.append(candidate) } else { other.append(candidate) }
        }
        let candidates = review.isEmpty ? other : review
        guard let first = candidates.compactMap({ $0 }).first,
              candidates.allSatisfy({ $0 == first }) else { return nil }
        return first
    }

    private static func rangeEnd(in value: String, reference: Date, allowOmittedSeparator: Bool) -> Date? {
        let matches = datePattern.matches(in: value, range: NSRange(value.startIndex..., in: value))
        guard matches.count == 2, let first = Range(matches[0].range, in: value),
              let last = Range(matches[1].range, in: value),
              let start = dates(in: String(value[first]), reference: reference).first,
              let end = dates(in: String(value[last]), reference: start).first else { return nil }
        let gap = String(value[first.upperBound..<last.lowerBound])
        let marker = #"^\h*\.?\h*(?:\([월화수목금토일](?:요일)?\)\h*)?[-~〜–—]\h*$"#
        let blank = #"^\h*\.?\h*(?:\([월화수목금토일](?:요일)?\))?\h+$"#
        let suffix = #"^\h*\.?\h*(?:\([월화수목금토일](?:요일)?\))?\h*$"#
        guard gap.range(of: marker, options: .regularExpression) != nil
            || (allowOmittedSeparator && value[..<first.lowerBound].allSatisfy(\.isWhitespace)
                && gap.range(of: blank, options: .regularExpression) != nil
                && value[last.upperBound...].range(of: suffix, options: .regularExpression) != nil) else { return nil }
        if end >= start { return end }
        if matches[1].range(at: 1).location == NSNotFound,
           Dates.calendar.component(.month, from: start) == 12,
           Dates.calendar.component(.month, from: end) == 1 {
            return Dates.calendar.date(byAdding: .year, value: 1, to: end)
        }
        return nil
    }
    private static func first(_ pattern: String, in value: String) -> String? {
        guard let regex = try? NSRegularExpression(pattern: pattern),
              let result = regex.firstMatch(in: value, range: NSRange(value.startIndex..., in: value)),
              let range = Range(result.range(at: 1), in: value) else { return nil }
        return String(value[range])
    }

    private static func time(in value: String, on date: Date) -> Date? {
        let pattern = #"(?<!\d)(오전|오후|저녁)?\s*(\d{1,2})\s*(?::\s*(\d{2})|시\s*(?:(\d{1,2})\s*분|(반))?)"#
        guard let regex = try? NSRegularExpression(pattern: pattern),
              let match = regex.firstMatch(in: value, range: NSRange(value.startIndex..., in: value)) else { return nil }
        func part(_ group: Int) -> String {
            Range(match.range(at: group), in: value).map { String(value[$0]) } ?? ""
        }
        guard let hour = Int(part(2)) else { return nil }
        let daytime = part(1)
        let minute = Int(part(3)) ?? Int(part(4)) ?? (part(5).isEmpty ? 0 : 30)
        guard minute < 60, daytime.isEmpty ? hour < 24 : (1...12).contains(hour) else { return nil }
        let hour24 = daytime.isEmpty ? hour : hour % 12 + (daytime == "오전" ? 0 : 12)
        return Dates.calendar.date(bySettingHour: hour24, minute: minute, second: 0, of: date)
    }

    private static let datePattern = try! NSRegularExpression(
        pattern: #"(?<!\d)(?:(\d{4}|\d{2})\s*(?:년\s*|([./-])\s*(?=\d{1,2}\s*\2)))?(\d{1,2})\s*[./월-]\s*(\d{1,2})(?:\h*일)?(?!\d)"#)

    private static func dates(in value: String, reference: Date) -> [Date] {
        datePattern.matches(in: value, range: NSRange(value.startIndex..., in: value)).compactMap { match in
            func number(_ group: Int) -> Int? {
                Range(match.range(at: group), in: value).flatMap { Int(value[$0]) }
            }
            guard let month = number(3), let day = number(4) else { return nil }
            let explicit = number(1)
            let year = explicit.map { $0 < 100 ? 2000 + $0 : $0 } ?? Dates.calendar.component(.year, from: reference)
            guard let date = Dates.calendar.date(from: DateComponents(year: year, month: month, day: day)),
                  Dates.calendar.component(.month, from: date) == month,
                  Dates.calendar.component(.day, from: date) == day else { return nil }
            return date
        }
    }
}
