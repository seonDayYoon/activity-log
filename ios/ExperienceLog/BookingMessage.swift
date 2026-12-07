import SwiftUI
import MessageUI
import UIKit

enum PlatformOptions {
    static let defaults = ["디너의여왕", "레뷰", "강남맛집", "리뷰노트", "슈퍼멤버스"]
    static let key = "customPlatforms"

    static func decode(_ data: Data) -> [String] {
        (try? JSONDecoder().decode([String].self, from: data)) ?? []
    }
}

struct BookingProfileSection: View {
    @AppStorage("bookingName") private var name = ""
    @AppStorage("bookingNickname") private var nickname = ""
    @AppStorage("bookingURL") private var url = ""
    @AppStorage("bookingInquiry") private var inquiry = ""
    @AppStorage("bookingSaved") private var saved = false
    @State private var expanded = false
    @State private var help = false
    @State private var editName = ""
    @State private var editNickname = ""
    @State private var editURL = ""
    @State private var editInquiry = ""

    var body: some View {
        Section {
            if expanded {
                TextField("이름", text: $editName)
                TextField("닉네임", text: $editNickname)
                TextField("내 URL", text: $editURL).keyboardType(.URL).textInputAutocapitalization(.never)
                TextField("예약 문의 문구", text: $editInquiry, prompt: Text(BookingTemplate.defaultInquiry), axis: .vertical)
                    .lineLimit(2...5)
            }
            Button(expanded ? "저장" : "재설정") {
                if expanded {
                    name = editName.trimmingCharacters(in: .whitespacesAndNewlines)
                    nickname = editNickname.trimmingCharacters(in: .whitespacesAndNewlines)
                    url = editURL.trimmingCharacters(in: .whitespacesAndNewlines)
                    inquiry = editInquiry.trimmingCharacters(in: .whitespacesAndNewlines)
                    saved = true
                }
                withAnimation(.easeInOut(duration: 0.22)) { expanded.toggle() }
            }
        } header: {
            HStack(spacing: 8) {
                Text("예약 문자 기본 정보")
                Button { help = true } label: { Image(systemName: "info.circle") }
                    .accessibilityLabel("예약 문자 기본 정보 안내")
                    .popover(isPresented: $help) {
                        Text("이 정보는 기기의 앱 저장 공간에 저장되며, 앱을 삭제하면 함께 지워집니다.")
                            .padding().presentationCompactAdaptation(.popover)
                    }
            }
        }
        .onAppear {
            editName = name; editNickname = nickname; editURL = url; editInquiry = inquiry
            expanded = !saved
        }
    }
}

struct BookingMessageSheet: View {
    private let cornerRadius: CGFloat = 12
    @Environment(\.dismiss) private var dismiss
    @AppStorage("bookingName") private var name = ""
    @AppStorage("bookingNickname") private var nickname = ""
    @AppStorage("bookingURL") private var url = ""
    @AppStorage("bookingInquiry") private var inquiry = ""
    @AppStorage(PlatformOptions.key) private var options = Data()
    @State private var platform = PlatformOptions.defaults[0]
    @State private var customPlatform = ""
    @State private var directEntry = false
    @State private var people = 2
    @State private var visit = BookingTemplate.halfHour(Date())
    @State private var editingVisit = false
    @State private var candidateVisit = Date()
    @State private var draft = ""
    @State private var copied = false
    @State private var phone = ""
    @State private var compose: SMSDraft?
    @State private var smsNotice: String?
    @State private var hour = 0
    @State private var minute = 0

    private var platformName: String {
        directEntry ? customPlatform.trimmingCharacters(in: .whitespacesAndNewlines) : platform
    }

    private var template: BookingTemplate {
        BookingTemplate(platform: platformName, date: visit, people: people, name: name, nickname: nickname)
    }

    var body: some View {
        GeometryReader { geometry in
            ZStack {
                Color.black.opacity(0.45).ignoresSafeArea()
                    .onTapGesture { dismiss() }.accessibilityHidden(true)
                form
                    .frame(width: min(geometry.size.width - 32, 560),
                           height: min(geometry.size.height - 24, 560))
                    .clipShape(RoundedRectangle(cornerRadius: cornerRadius))
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }

    private var form: some View {
        NavigationStack {
            Form {
                Menu {
                    ForEach(PlatformOptions.defaults + PlatformOptions.decode(options), id: \.self) { name in
                        Button(name) { platform = name; directEntry = false }
                    }
                    Button("직접 입력") { directEntry = true }
                } label: {
                    LabeledContent("캠페인 플랫폼", value: directEntry ? "직접 입력" : platform)
                }
                if directEntry { TextField("플랫폼 이름 입력", text: $customPlatform) }
                TextField("예약 전화번호 (선택)", text: $phone).keyboardType(.phonePad)
                HStack(alignment: .top, spacing: 12) {
                    VStack(alignment: .leading) {
                        Text("방문 인원").font(.caption).foregroundStyle(.secondary)
                        Picker("방문 인원", selection: $people) {
                            ForEach(1...10, id: \.self) { Text("\($0)명").tag($0) }
                        }.labelsHidden()
                    }
                    VStack(alignment: .leading) {
                        Text("방문 일시").font(.caption).foregroundStyle(.secondary)
                        Button(Dates.label(visit, "M월 d일 HH:mm")) {
                            candidateVisit = visit
                            hour = Dates.calendar.component(.hour, from: visit)
                            minute = Dates.calendar.component(.minute, from: visit)
                            editingVisit = true
                        }.buttonStyle(.bordered)
                        .accessibilityLabel("방문 날짜 및 시간 선택, " + Dates.label(visit, "M월 d일 HH:mm"))
                    }
                    Spacer(minLength: 0)
                }
                TextEditor(text: $draft).frame(minHeight: 200).accessibilityLabel("예약 문자 내용")
                Button(copied ? "복사 완료" : "문자 복사하기") {
                    UIPasteboard.general.setItems([["public.utf8-plain-text": draft]],
                                                  options: [.localOnly: true])
                    copied = true
                    let number = phone.filter { !" ()-".contains($0) }
                    guard !number.isEmpty else { return }
                    guard number.range(of: #"^\+?[0-9]+$"#, options: .regularExpression) != nil,
                          MFMessageComposeViewController.canSendText() else {
                        smsNotice = "문자 작성 화면을 열 수 없습니다.\n복사한 문자를 메시지 앱에 붙여넣어 주세요."
                        return
                    }
                    compose = SMSDraft(number: number, body: draft)
                }.fontWeight(.semibold)
                .disabled(platformName.isEmpty || draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
            .navigationTitle("예약 문자 복사").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("닫기") { dismiss() } } }
            .onAppear { draft = template.text(url: url, inquiry: inquiry) }
            .onChange(of: template) { old, new in draft = new.updating(draft, from: old, inquiry: inquiry) }
            .onChange(of: draft) { _, _ in copied = false }
            .fullScreenCover(isPresented: $editingVisit) {
                visitPicker.presentationBackground(.clear)
            }
            .fullScreenCover(item: $compose) { draft in
                MessageComposer(draft: draft) { compose = nil }.ignoresSafeArea()
            }
            .alert("예약 문자", isPresented: Binding(get: { smsNotice != nil }, set: { if !$0 { smsNotice = nil } })) {
                Button("확인", role: .cancel) {}
            } message: { Text(smsNotice ?? "") }
        }
    }

    private var visitPicker: some View {
        GeometryReader { geometry in
            ZStack {
                Color.black.opacity(0.45).ignoresSafeArea()
                VStack(alignment: .leading, spacing: 12) {
                    Text("방문 날짜 및 시간").font(.headline).accessibilityAddTraits(.isHeader)
                    ScrollView {
                        VisitDateCalendar(selection: $candidateVisit, month: candidateVisit)
                        HStack(spacing: 8) {
                            Picker("시", selection: $hour) {
                                ForEach(0..<24, id: \.self) { Text(String(format: "%02d", $0)).tag($0) }
                            }.labelsHidden()
                            Text(":").accessibilityHidden(true)
                            Picker("분", selection: $minute) {
                                Text("00").tag(0)
                                Text("30").tag(30)
                            }.labelsHidden()
                        }
                        .pickerStyle(.wheel)
                        .frame(height: 104)
                        .background(alignment: .center) {
                            Capsule().fill(Color(uiColor: .systemBackground)).frame(width: 176, height: 36)
                        }
                        .background(Palette.cream, in: RoundedRectangle(cornerRadius: cornerRadius))
                        .clipped()
                    }
                    HStack(spacing: 8) {
                        pickerAction("닫기", primary: false) { editingVisit = false }
                        pickerAction("확인", primary: true) {
                            visit = Dates.calendar.date(bySettingHour: hour, minute: minute, second: 0, of: candidateVisit)
                                ?? BookingTemplate.halfHour(candidateVisit)
                            editingVisit = false
                        }
                    }
                }
                .padding(16)
                .frame(width: min(geometry.size.width - 32, 380),
                       height: min(geometry.size.height - 24, 570))
                .background(Color(uiColor: .systemBackground), in: RoundedRectangle(cornerRadius: cornerRadius))
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }

    private func pickerAction(_ title: String, primary: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title).fontWeight(.semibold)
                .frame(maxWidth: .infinity, minHeight: 44)
                .foregroundStyle(primary ? Color.white : Color.primary)
                .background(primary ? Palette.green : Palette.gray, in: RoundedRectangle(cornerRadius: cornerRadius))
        }.buttonStyle(.plain)
    }
}

struct VisitDateCalendar: View {
    @Binding var selection: Date
    @State var month: Date

    var body: some View {
        let calendar = Dates.calendar
        let first = calendar.dateInterval(of: .month, for: month)?.start ?? month
        let offset = calendar.component(.weekday, from: first) - 1
        let count = calendar.range(of: .day, in: .month, for: first)?.count ?? 0
        VStack(spacing: 6) {
            HStack {
                monthButton(-1, "chevron.left", "이전 달")
                Spacer()
                Text(Dates.label(month, "yyyy년 M월")).fontWeight(.semibold)
                Spacer()
                monthButton(1, "chevron.right", "다음 달")
            }
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 0), count: 7), spacing: 2) {
                ForEach(Array("일월화수목금토"), id: \.self) { Text(String($0)).font(.caption) }
                ForEach(0..<(offset + count), id: \.self) { index in
                    if index >= offset, let date = calendar.date(byAdding: .day, value: index - offset, to: first) {
                        let selected = Dates.sameDay(selection, date)
                        let today = Dates.sameDay(date, Date())
                        Button { selection = date } label: {
                            Text(String(index - offset + 1))
                                .fontWeight(today ? .bold : .regular)
                                .foregroundStyle(selected ? Color.white : today ? Palette.accent : Color.primary)
                                .frame(width: 34, height: 34)
                                .background(selected ? (today ? Palette.visitToday : Palette.green) : .clear, in: Circle())
                                .frame(maxWidth: .infinity, minHeight: 42)
                                .contentShape(Rectangle())
                        }.buttonStyle(.plain)
                            .accessibilityLabel((today ? "오늘 " : "") + Dates.label(date, "M월 d일"))
                            .accessibilityAddTraits(selected ? .isSelected : [])
                    } else {
                        Color.clear.frame(height: 42).accessibilityHidden(true)
                    }
                }
            }
        }
    }

    private func monthButton(_ delta: Int, _ icon: String, _ label: String) -> some View {
        Button {
            month = Dates.calendar.date(byAdding: .month, value: delta, to: month) ?? month
        } label: {
            Image(systemName: icon).frame(width: 44, height: 44)
        }.buttonStyle(.plain).accessibilityLabel(label)
    }
}

private struct SMSDraft: Identifiable {
    let id = UUID()
    let number: String
    let body: String
}

private struct MessageComposer: UIViewControllerRepresentable {
    let draft: SMSDraft
    let onClose: () -> Void

    func makeCoordinator() -> Coordinator { Coordinator(onClose: onClose) }

    func makeUIViewController(context: Context) -> MFMessageComposeViewController {
        let controller = MFMessageComposeViewController()
        controller.recipients = [draft.number]
        controller.body = draft.body
        controller.messageComposeDelegate = context.coordinator
        return controller
    }

    func updateUIViewController(_ controller: MFMessageComposeViewController, context: Context) {}

    final class Coordinator: NSObject, MFMessageComposeViewControllerDelegate {
        let onClose: () -> Void
        init(onClose: @escaping () -> Void) { self.onClose = onClose }
        func messageComposeViewController(_ controller: MFMessageComposeViewController,
                                          didFinishWith result: MessageComposeResult) { onClose() }
    }
}
