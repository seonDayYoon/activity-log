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
    @State private var editingCalendar: CalendarField?
    @State private var candidateDate = Date()

    private enum CalendarField: String, Identifiable {
        case deadline = "마감일", visit = "방문예정일"
        var id: Self { self }
    }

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
                    HStack {
                        Text("캠페인 마감일")
                        Spacer()
                        Button {
                            item.noDeadline = item.noDeadline != true
                        } label: {
                            Label("마감일 없음", systemImage: item.noDeadline == true ? "checkmark.square.fill" : "square")
                                .font(.subheadline)
                        }
                        .buttonStyle(.borderless)
                        .tint(Palette.accent)
                        .accessibilityAddTraits(item.noDeadline == true ? .isSelected : [])
                    }
                    calendarField(.deadline, value: item.deadline, disabled: item.noDeadline == true)
                    if item.fulfillment.allowsVisit {
                        calendarField(.visit, value: item.visit)
                    }
                    if item.fulfillment.allowsVisit && item.visit != nil {
                        dateField("방문 시간", value: $item.time, parts: .hourAndMinute, leading: true)
                        Button("방문 예정 지우기") { item.visit = nil; item.time = nil }
                    }
                }
                Section("제공 내역 및 비고") {
                    TextEditor(text: $item.note).frame(minHeight: 110).accessibilityLabel("비고")
                }
                if let validation { Text(validation).foregroundStyle(.red) }
            }
            .navigationTitle(item.draft ? "캠페인 일정 검토" : "캠페인 일정 관리")
            .navigationBarTitleDisplayMode(.inline)
            .sheet(item: $editingCalendar) { field in
                NavigationStack {
                    ScrollView {
                        VisitDateCalendar(selection: $candidateDate, month: candidateDate)
                            .padding(16)
                            .frame(maxWidth: 380)
                            .frame(maxWidth: .infinity)
                    }
                    .navigationTitle(field.rawValue).navigationBarTitleDisplayMode(.inline)
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) {
                            Button("닫기") { editingCalendar = nil }
                        }
                        ToolbarItem(placement: .confirmationAction) {
                            Button("확인") { applyDate(field); editingCalendar = nil }
                        }
                    }
                }.presentationDetents([.medium, .large]).presentationCornerRadius(12)
            }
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

    private func calendarField(_ field: CalendarField, value: Date?, disabled: Bool = false) -> some View {
        Button {
            candidateDate = value ?? Date()
            editingCalendar = field
        } label: {
            LabeledContent(field.rawValue, value: disabled ? "없음" : value.map {
                Dates.label($0, "yyyy년 M월 d일")
            } ?? "선택")
        }.disabled(disabled)
    }

    private func applyDate(_ field: CalendarField) {
        let date = Dates.calendar.startOfDay(for: candidateDate)
        if field == .deadline {
            item.deadline = date
        } else {
            let changed = !Dates.sameDay(item.visit, date)
            item.visit = date
            if changed && item.platform == "슈퍼멤버스" {
                item.deadline = Dates.supermembersDeadline(for: date)
                item.noDeadline = false
            }
        }
    }

    @ViewBuilder private func dateField(_ title: String, value: Binding<Date?>,
                                        parts: DatePickerComponents, leading: Bool = false) -> some View {
        if let initial = value.wrappedValue {
            let selection = Binding(get: { value.wrappedValue ?? initial }, set: { value.wrappedValue = $0 })
            if leading {
                VStack(alignment: .leading, spacing: 8) {
                    Text(title)
                    DatePicker(title, selection: selection, displayedComponents: parts)
                        .labelsHidden().accessibilityLabel(title)
                }
            } else {
                DatePicker(title, selection: selection, displayedComponents: parts)
            }
        } else {
            Button(title + " 선택") { value.wrappedValue = Date() }
        }
    }

    private func save() {
        var updated = item
        if !updated.fulfillment.allowsVisit { updated.visit = nil; updated.time = nil }
        if updated.noDeadline == true { updated.deadline = nil }
        if let original = store.items.first(where: { $0.id == updated.id }),
           original.visit != updated.visit || original.time != updated.time {
            updated.visitCompleted = nil
        }
        updated.name = updated.name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !updated.name.isEmpty else { validation = "업체명을 입력하세요."; return }
        if updated.platform.trimmingCharacters(in: .whitespacesAndNewlines) != "슈퍼멤버스",
           updated.deadline == nil, updated.noDeadline != true {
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
