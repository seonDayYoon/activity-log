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
    @AppStorage("bookingSaved") private var saved = false
    @State private var expanded = false
    @State private var help = false
    @State private var editName = ""
    @State private var editNickname = ""
    @State private var editURL = ""

    var body: some View {
        Section {
            if expanded {
                TextField("이름", text: $editName)
                TextField("닉네임", text: $editNickname)
                TextField("내 URL", text: $editURL).keyboardType(.URL).textInputAutocapitalization(.never)
            }
            Button(expanded ? "저장" : "재설정") {
                if expanded {
                    name = editName.trimmingCharacters(in: .whitespacesAndNewlines)
                    nickname = editNickname.trimmingCharacters(in: .whitespacesAndNewlines)
                    url = editURL.trimmingCharacters(in: .whitespacesAndNewlines)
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
            editName = name; editNickname = nickname; editURL = url
            expanded = !saved
        }
    }
}

struct BookingMessageSheet: View {
    @Environment(\.dismiss) private var dismiss
    @AppStorage("bookingName") private var name = ""
    @AppStorage("bookingNickname") private var nickname = ""
    @AppStorage("bookingURL") private var url = ""
    @AppStorage(PlatformOptions.key) private var options = Data()
    @State private var platform = PlatformOptions.defaults[0]
    @State private var copied = false

    private func message(at now: Date) -> String {
        let minute = Dates.calendar.component(.minute, from: now)
        let slot = Dates.calendar.dateInterval(of: .hour, for: now)?.start ?? now
        let time = Dates.label(slot, "yyyy년 M월 d일 a h시") + (minute >= 30 ? " 30분" : "")
        let sender = name.isEmpty ? nickname : nickname.isEmpty ? name : "\(name)(\(nickname))"
        let intro = sender.isEmpty ? "체험단에 선정되어 예약 문의드립니다." : "체험단에 선정된 \(sender)입니다."
        return "안녕하세요! \(platform) \(intro)\n\n업체명: \n방문일시: \(time)\n\n위 시간에 방문 가능한가요? 감사합니다!"
            + (url.isEmpty ? "" : "\n참고 URL: \(url)")
    }

    var body: some View {
        NavigationStack {
            Form {
                Picker("캠페인 플랫폼", selection: $platform) {
                    ForEach(PlatformOptions.defaults + PlatformOptions.decode(options), id: \.self) { Text($0).tag($0) }
                }
                TimelineView(.everyMinute) { timeline in Text(message(at: timeline.date)) }
                Button(copied ? "복사 완료" : "문자 복사하기") {
                    UIPasteboard.general.setItems([["public.utf8-plain-text": message(at: Date())]],
                                                  options: [.localOnly: true])
                    copied = true
                }.fontWeight(.semibold)
            }
            .navigationTitle("예약 문자 복사").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("닫기") { dismiss() } } }
            .onChange(of: platform) { _, _ in copied = false }
        }
    }
}
