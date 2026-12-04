import SwiftUI
import PhotosUI
import Vision

struct CampaignEditor: View {
    @EnvironmentObject private var store: CampaignStore
    @Environment(\.dismiss) private var dismiss
    @State var item: Campaign
    let onSave: (Campaign) -> Void
    @State private var validation: String?
    @AppStorage(PlatformOptions.key) private var platformData = Data()
    @State private var enteringPlatform = false
    @State private var platformName = ""
    @State private var deletingPlatform = false
    @State private var platformWarning = false

    init(item: Campaign, onSave: @escaping (Campaign) -> Void) {
        _item = State(initialValue: item)
        self.onSave = onSave
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("방문 업체 정보") {
                    TextField("지역명", text: $item.region)
                    Picker("제공방식", selection: $item.fulfillment) {
                        ForEach(Fulfillment.allCases, id: \.self) { Text($0.rawValue).tag($0) }
                    }
                    HStack {
                        TextField("업체명", text: $item.name)
                        if item.fulfillment.allowsVisit, let url = mapURL(item.name) {
                            Link(destination: url) { Image(systemName: "mappin.and.ellipse") }.accessibilityLabel("네이버 지도 검색")
                        }
                    }
                }
                Section("플랫폼 및 콘텐츠 유형") {
                    let savedOptions = PlatformOptions.decode(platformData)
                    Menu {
                        Button("미지정") { item.platform = "" }
                        ForEach(PlatformOptions.defaults + savedOptions, id: \.self) { name in
                            Button(name) { item.platform = name }
                        }
                        Button("직접 입력") { platformName = item.platform; enteringPlatform = true }
                    } label: {
                        LabeledContent("캠페인 플랫폼", value: item.platform.isEmpty ? "선택" : item.platform)
                    }
                    if enteringPlatform {
                        TextField("플랫폼 이름 직접 입력", text: $platformName)
                        Button {
                            let name = platformName.trimmingCharacters(in: .whitespacesAndNewlines)
                            guard !name.isEmpty else { platformWarning = true; return }
                            if let existing = (PlatformOptions.defaults + savedOptions).first(where: {
                                $0.compare(name, options: [.caseInsensitive, .widthInsensitive]) == .orderedSame
                            }) {
                                item.platform = existing
                            } else if let encoded = try? JSONEncoder().encode(savedOptions + [name]) {
                                platformData = encoded
                                item.platform = name
                            }
                            enteringPlatform = false
                        } label: { Label("옵션 추가하기", systemImage: "plus") }
                    }
                    if !savedOptions.isEmpty {
                        Button { deletingPlatform = true } label: { Label("옵션 삭제하기", systemImage: "trash") }
                    }
                    Picker("콘텐츠 유형", selection: $item.content) {
                        ForEach(["미정", "블로그", "클립", "블로그+클립", "릴스", "유튜브"], id: \.self) { Text($0) }
                    }
                }
                Section("일정 및 마감 기한") {
                    dateField("캠페인 마감일", value: $item.deadline, parts: .date)
                    if item.fulfillment.allowsVisit {
                        dateField("방문예정일", value: $item.visit, parts: .date)
                    }
                    if item.fulfillment.allowsVisit && item.visit != nil {
                        dateField("방문 시간", value: $item.time, parts: .hourAndMinute)
                        Button("방문예정일 및 시간 지우기") { item.visit = nil; item.time = nil }
                    }
                }
                Section("제공 내역 및 비고") {
                    TextEditor(text: $item.note).frame(minHeight: 110).accessibilityLabel("비고")
                }
                if let validation { Text(validation).foregroundStyle(.red) }
            }
            .navigationTitle(item.draft ? "캠페인 일정 검토" : "캠페인 일정 관리")
            .navigationBarTitleDisplayMode(.inline)
            .alert("플랫폼 이름을 입력하세요.", isPresented: $platformWarning) { Button("확인", role: .cancel) {} }
            .confirmationDialog("삭제할 옵션 선택", isPresented: $deletingPlatform, titleVisibility: .visible) {
                ForEach(PlatformOptions.decode(platformData), id: \.self) { name in
                    Button(name, role: .destructive) {
                        let remaining = PlatformOptions.decode(platformData).filter { $0 != name }
                        if let encoded = try? JSONEncoder().encode(remaining) { platformData = encoded }
                    }
                }
                Button("닫기", role: .cancel) {}
            } message: {
                Text("저장한 일정의 플랫폼 이름은 유지됩니다.")
            }
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("닫기") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("저장", action: save).fontWeight(.semibold) }
            }
        }
    }

    @ViewBuilder private func dateField(_ title: String, value: Binding<Date?>,
                                        parts: DatePickerComponents) -> some View {
        if let initial = value.wrappedValue {
            DatePicker(title, selection: Binding(get: { value.wrappedValue ?? initial },
                                                set: { value.wrappedValue = $0 }), displayedComponents: parts)
        } else {
            Button(title + " 선택") { value.wrappedValue = Date() }
        }
    }

    private func save() {
        var updated = item
        if !updated.fulfillment.allowsVisit { updated.visit = nil; updated.time = nil }
        updated.name = updated.name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !updated.name.isEmpty else { validation = "업체명을 입력하세요."; return }
        if updated.platform.trimmingCharacters(in: .whitespacesAndNewlines) != "슈퍼멤버스",
           updated.deadline == nil {
            validation = "캠페인 마감일을 입력하세요."; return
        }
        if let visit = updated.visit, let deadline = updated.deadline,
           Dates.calendar.startOfDay(for: visit) > Dates.calendar.startOfDay(for: deadline) {
            validation = "방문예정일은 캠페인 마감일보다 늦을 수 없습니다."; return
        }
        if let time = updated.reminderDate, store.items.contains(where: {
            guard $0.id != updated.id, !$0.draft, $0.completed == nil, let existing = $0.reminderDate else { return false }
            return Dates.calendar.isDate(existing, equalTo: time, toGranularity: .minute)
        }) {
            validation = "같은 날짜와 시간에 등록한 방문 일정이 있습니다."; return
        }
        updated.draft = false
        if store.save(updated) {
            onSave(updated)
            dismiss()
        } else {
            validation = store.error
            store.error = nil
        }
    }
}

struct ImportScreen: View {
    @Environment(\.dismiss) private var dismiss
    @State private var text = ""
    @State private var image: PhotosPickerItem?
    @State private var processing = false
    @State private var showOriginal = false
    @State private var imageResult = false
    @State private var message: String?
    let onDraft: (Campaign) -> Void

    var body: some View {
        NavigationStack {
            Form {
                PhotosPicker(selection: $image, matching: .images) {
                    Label("캡처 이미지 선택", systemImage: "photo")
                }
                if processing { ProgressView("이미지 분석 중") }
                if let message { Text(message).foregroundStyle(.red) }
                Section("가져온 텍스트 확인") {
                    if imageResult {
                        Button(showOriginal ? "원문 숨기기" : "원문 보기") { showOriginal.toggle() }
                    } else {
                        PasteButton(payloadType: String.self) { if let value = $0.first { text = value } }
                    }
                    if !imageResult || showOriginal {
                        TextEditor(text: $text).frame(minHeight: 200).accessibilityLabel("가져온 텍스트")
                    }
                }
            }
            .navigationTitle("텍스트·이미지로 추가")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("닫기") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("검토하기") { onDraft(ImportParser.draft(from: text)) }
                        .disabled(processing || text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
            .task(id: image) {
                guard let image else { return }
                processing = true
                message = nil
                do {
                    guard let data = try await image.loadTransferable(type: Data.self) else {
                        throw CocoaError(.fileReadUnknown)
                    }
                    let recognized = try await CaptureOCR.recognize(data)
                    guard !Task.isCancelled else { return }
                    if recognized.isEmpty { message = "이미지에서 텍스트를 찾지 못했습니다." }
                    else {
                        text = recognized
                        imageResult = true
                        showOriginal = false
                    }
                } catch {
                    guard !Task.isCancelled else { return }
                    message = "이미지를 분석하지 못했습니다."
                }
                processing = false
            }
        }
    }
}

enum CaptureOCR {
    static func recognize(_ data: Data) async throws -> String {
        try await Task.detached(priority: .userInitiated) {
            let request = VNRecognizeTextRequest()
            request.recognitionLevel = .accurate
            let languages = try request.supportedRecognitionLanguages()
            let preferred = ["ko-KR", "en-US"].filter { languages.contains($0) }
            if !preferred.isEmpty { request.recognitionLanguages = preferred }
            try VNImageRequestHandler(data: data).perform([request])
            return (request.results ?? []).compactMap { $0.topCandidates(1).first?.string }
                .joined(separator: "\n")
        }.value
    }
}

enum ImportParser {
    static func draft(from text: String) -> Campaign {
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
        let deadlineLabel = #"리뷰\s*(?:마감|기간|등록)|콘텐츠\s*등록\s*기간|체험기\s*기간"#
        for index in lines.indices where lines[index].range(of: deadlineLabel, options: .regularExpression) != nil {
            let line = lines[index]
            item.deadline = dates(in: line).last
            if item.deadline == nil, lines.indices.contains(index + 1),
               let nextDate = dates(in: lines[index + 1]).last,
               lines[index + 1].range(of: #"^\s*\d"#, options: .regularExpression) != nil {
                item.deadline = nextDate
            }
            if item.deadline != nil { break }
        }
        if let visitLine = lines.first(where: { $0.contains("방문일시") && !dates(in: $0).isEmpty })
            ?? lines.first(where: { ($0.contains("방문") || $0.contains("예약")) && !dates(in: $0).isEmpty }) {
            item.visit = dates(in: visitLine).first
            if let visit = item.visit {
                item.time = time(in: visitLine, on: visit)
            }
        }
        return item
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

    private static func dates(in value: String) -> [Date] {
        let pattern = #"(?<!\d)(?:(\d{4}|\d{2})\s*[./년-]\s*)?(\d{1,2})\s*[./월-]\s*(\d{1,2})(?!\d)"#
        guard let regex = try? NSRegularExpression(pattern: pattern) else { return [] }
        return regex.matches(in: value, range: NSRange(value.startIndex..., in: value)).compactMap { match in
            func number(_ group: Int) -> Int? {
                Range(match.range(at: group), in: value).flatMap { Int(value[$0]) }
            }
            guard let month = number(2), let day = number(3) else { return nil }
            let explicit = number(1)
            let year = explicit.map { $0 < 100 ? 2000 + $0 : $0 } ?? Dates.calendar.component(.year, from: Date())
            guard let date = Dates.calendar.date(from: DateComponents(year: year, month: month, day: day)),
                  Dates.calendar.component(.month, from: date) == month,
                  Dates.calendar.component(.day, from: date) == day else { return nil }
            return date
        }
    }
}
