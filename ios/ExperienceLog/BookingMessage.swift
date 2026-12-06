import SwiftUI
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
    @State private var visit = Date()
    @State private var editingVisit = false
    @State private var candidateVisit = Date()
    @State private var draft = ""
    @State private var copied = false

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
                    .clipShape(RoundedRectangle(cornerRadius: 22))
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
                HStack(alignment: .top, spacing: 12) {
                    VStack(alignment: .leading) {
                        Text("방문 인원").font(.caption).foregroundStyle(.secondary)
                        Picker("방문 인원", selection: $people) {
                            ForEach(1...10, id: \.self) { Text("\($0)명").tag($0) }
                        }.labelsHidden()
                    }
                    Spacer(minLength: 0)
                    VStack(alignment: .leading) {
                        Text("방문 일시").font(.caption).foregroundStyle(.secondary)
                        Button(Dates.label(visit, "M월 d일 HH:mm")) {
                            candidateVisit = visit
                            editingVisit = true
                        }.buttonStyle(.bordered)
                        .accessibilityLabel("방문 날짜 및 시간 선택, " + Dates.label(visit, "M월 d일 HH:mm"))
                    }
                }
                TextEditor(text: $draft).frame(minHeight: 200).accessibilityLabel("예약 문자 내용")
                Button(copied ? "복사 완료" : "문자 복사하기") {
                    UIPasteboard.general.setItems([["public.utf8-plain-text": draft]],
                                                  options: [.localOnly: true])
                    copied = true
                }.fontWeight(.semibold)
                .disabled(platformName.isEmpty || draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
            .navigationTitle("예약 문자 복사").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("닫기") { dismiss() } } }
            .onAppear { draft = template.text(url: url, inquiry: inquiry) }
            .onChange(of: template) { old, new in draft = new.updating(draft, from: old) }
            .onChange(of: draft) { _, _ in copied = false }
            .sheet(isPresented: $editingVisit) {
                NavigationStack {
                    Form {
                        DatePicker("방문 날짜", selection: $candidateVisit, displayedComponents: .date)
                        DatePicker("방문 시간", selection: $candidateVisit, displayedComponents: .hourAndMinute)
                    }
                    .environment(\.timeZone, Dates.zone)
                    .navigationTitle("방문 날짜 및 시간").navigationBarTitleDisplayMode(.inline)
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) { Button("닫기") { editingVisit = false } }
                        ToolbarItem(placement: .confirmationAction) {
                            Button("확인") { visit = candidateVisit; editingVisit = false }
                        }
                    }
                }.presentationDetents([.medium])
            }
        }
    }
}
