import SwiftUI

struct CalendarHome: View {
    @EnvironmentObject private var store: CampaignStore
    @State private var month = Date()
    @State private var selected = Date()
    @State private var inbox = false
    @State private var completed = false
    @State private var addMenu = false
    @State private var settings = false
    @State private var editor: Campaign?
    @State private var importing = false
    @State private var deleteCandidate: Campaign?

    private var active: [Campaign] { store.items.filter { !$0.draft && $0.completed == nil } }
    private var deadlines: [Campaign] { active.filter { Dates.sameDay($0.deadline, selected) } }
    private var visits: [Campaign] {
        active.filter { Dates.sameDay($0.visit, selected) }
            .sorted { ($0.reminderDate ?? .distantFuture) < ($1.reminderDate ?? .distantFuture) }
    }

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                Text("체험로그").font(.title2.bold())
                Text("Calendar").font(.caption.weight(.semibold)).foregroundStyle(.secondary)
                    .padding(5).background(Palette.cream, in: RoundedRectangle(cornerRadius: 5))
                Spacer()
                Button { settings = true } label: {
                    Image(systemName: "gearshape").font(.title2).frame(width: 44, height: 44)
                }.accessibilityLabel("설정")
            }.padding(.horizontal, 18)
            Divider()
            List {
                if inbox {
                    Picker("목록", selection: $completed) {
                        Text("확인대기").tag(false)
                        Text("완료목록").tag(true)
                    }.pickerStyle(.segmented)
                    let items = store.items.filter { completed ? $0.completed != nil : $0.pending }
                    if items.isEmpty { Text(completed ? "완료한 일정이 없습니다." : "확인할 일정이 없습니다.").foregroundStyle(.secondary) }
                    ForEach(items) { item in
                        inboxCard(item).swipeActions {
                            Button(role: .destructive) { deleteCandidate = item } label: { Label("삭제", systemImage: "trash") }
                        }
                    }
                } else {
                    calendar
                    if !deadlines.isEmpty {
                        Section("마감일") {
                            ForEach(deadlines) { item in deadlineCard(item) }
                        }
                    }
                    Section(Dates.label(selected, "M월 d일 (E)") + " 방문예정일") {
                        if visits.isEmpty { Text("방문 일정이 없습니다.").foregroundStyle(.secondary) }
                        ForEach(visits) { item in
                            visitCard(item).swipeActions {
                                Button(role: .destructive) { deleteCandidate = item } label: { Label("삭제", systemImage: "trash") }
                            }
                        }
                    }
                    if let tomorrow = Dates.calendar.date(byAdding: .day, value: 1, to: Date()),
                       !Dates.sameDay(selected, tomorrow) {
                        let count = active.filter { Dates.sameDay($0.visit, tomorrow) }.count
                        if count > 0 {
                            Button("내일 방문 일정 \(count)건 대기 중") { selected = tomorrow; month = tomorrow }
                                .fontWeight(.semibold).listRowBackground(Palette.gray)
                        }
                    }
                }
            }.listStyle(.insetGrouped)
            Divider()
            HStack {
                tab("캘린더", icon: "calendar", active: !inbox) { inbox = false }
                Button { addMenu = true } label: {
                    Image(systemName: "plus").font(.title2.bold()).foregroundStyle(.white)
                        .frame(width: 52, height: 52).background(Palette.green, in: Circle())
                }.accessibilityLabel("일정 추가")
                tab("확인대기", icon: "checklist", active: inbox) { inbox = true; completed = false }
            }.padding(.vertical, 5)
        }
        .confirmationDialog("일정 추가", isPresented: $addMenu, titleVisibility: .visible) {
            Button("직접 추가") { editor = Campaign() }
            Button("텍스트 및 캡처 이미지로 추가") { importing = true }
            Button("취소", role: .cancel) {}
        }
        .sheet(item: $editor) { item in CampaignEditor(item: item) }
        .sheet(isPresented: $importing) {
            ImportScreen { item in
                if store.save(item) { inbox = true; completed = false; importing = false }
            }
        }
        .sheet(isPresented: $settings) {
            NavigationStack {
                Form {
                    Button("방문 알림 허용") { Task { await store.requestReminders() } }
                    Text("일정은 이 iPhone에 저장됩니다. 사진은 선택한 이미지에 한해 기기에서 분석합니다.")
                }.navigationTitle("설정").navigationBarTitleDisplayMode(.inline)
                    .toolbar { ToolbarItem(placement: .cancellationAction) { Button("닫기") { settings = false } } }
            }
        }
        .alert("삭제하시겠습니까?", isPresented: Binding(get: { deleteCandidate != nil }, set: {
            if !$0 { deleteCandidate = nil }
        }), presenting: deleteCandidate) { item in
            Button("삭제", role: .destructive) { store.remove(item) }
            Button("취소", role: .cancel) {}
        }
        .alert("체험로그", isPresented: Binding(get: { store.error != nil }, set: {
            if !$0 { store.error = nil }
        })) { Button("확인") { store.error = nil } } message: { Text(store.error ?? "") }
    }

    private var calendar: some View {
        let calendar = Dates.calendar
        let start = calendar.dateInterval(of: .month, for: month)?.start ?? month
        let offset = calendar.component(.weekday, from: start) - 1
        let count = calendar.range(of: .day, in: .month, for: start)?.count ?? 0
        return VStack(spacing: 10) {
            HStack {
                Text(Dates.label(month, "yyyy년 M월")).font(.headline)
                Spacer()
                Button { moveMonth(-1) } label: { Image(systemName: "chevron.left").padding(5) }.accessibilityLabel("이전 달")
                Button("오늘") { selected = Date(); month = selected }
                Button { moveMonth(1) } label: { Image(systemName: "chevron.right").padding(5) }.accessibilityLabel("다음 달")
            }.buttonStyle(.borderless)
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 0), count: 7), spacing: 4) {
                ForEach(Array("일월화수목금토"), id: \.self) { Text(String($0)).font(.caption.bold()) }
                ForEach(0..<(offset + count), id: \.self) { index in
                    if index >= offset, let date = calendar.date(byAdding: .day, value: index - offset, to: start) {
                        dayButton(date)
                    } else {
                        Color.clear.frame(height: 44)
                    }
                }
            }
        }.padding(10).listRowBackground(Palette.cream)
    }

    private func dayButton(_ date: Date) -> some View {
        let chosen = Dates.sameDay(selected, date)
        let today = Dates.sameDay(Date(), date)
        let due = active.contains { Dates.sameDay($0.deadline, date) }
        let count = active.filter { Dates.sameDay($0.visit, date) }.count
        return Button { selected = date } label: {
            Text(Dates.label(date, "d"))
                .fontWeight(chosen || today ? .bold : .regular)
                .foregroundStyle(chosen ? Color.white : today ? Palette.accent : Color.primary)
                .frame(width: 30, height: 30)
                .background(chosen ? (today ? Palette.visitToday : Palette.green) : .clear, in: Circle())
                .frame(maxWidth: .infinity).frame(height: 44)
                .overlay(alignment: .topTrailing) {
                    if due || count > 0 {
                        Circle().fill(due ? Palette.warning : Palette.accent).frame(width: 6, height: 6)
                    }
                }
                .overlay(alignment: .bottomTrailing) {
                    if count > 0 { Text("+\(count)").font(.system(size: 9)).foregroundStyle(Palette.accent) }
                }
                .contentShape(Rectangle())
        }.buttonStyle(.plain).accessibilityLabel(Dates.label(date, "M월 d일"))
    }

    private func moveMonth(_ amount: Int) {
        month = Dates.calendar.date(byAdding: .month, value: amount, to: month) ?? month
    }

    private func tab(_ title: String, icon: String, active: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 4) { Image(systemName: icon); Text(title).font(.caption.weight(.semibold)) }
                .frame(maxWidth: .infinity).foregroundStyle(active ? Palette.accent : Color.secondary)
        }
    }

    private func chip(_ item: Campaign) -> some View {
        Text(item.fulfillment.rawValue).font(.caption.weight(.semibold))
            .padding(.horizontal, 8).padding(.vertical, 4)
            .foregroundStyle(item.fulfillment.tint)
            .background(item.fulfillment.tint.opacity(0.10), in: Capsule())
            .overlay { Capsule().strokeBorder(item.fulfillment.tint, lineWidth: 1) }
            .fixedSize(horizontal: true, vertical: false)
    }

    private func inboxCard(_ item: Campaign) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text(item.name.isEmpty ? "업체명 확인 필요" : item.name).fontWeight(.semibold)
                Spacer(minLength: 8)
                chip(item)
            }
            if !item.platform.isEmpty { Text(item.platform).foregroundStyle(.secondary) }
            if let date = item.completed { Text("완료 " + Dates.label(date, "yyyy.MM.dd")) }
            if item.completed == nil { Button(item.draft ? "검토하기" : "일정 편집") { editor = item }.buttonStyle(.borderless) }
        }
    }

    private func deadlineCard(_ item: Campaign) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text(Dates.sameDay(item.deadline, Date()) ? "캠페인 마감 D-Day" : "캠페인 마감")
                    .font(.subheadline.weight(.semibold)).foregroundStyle(Palette.warning)
                Spacer(minLength: 8)
                chip(item)
            }
            HStack {
                Text(item.name).fontWeight(.semibold)
                Spacer()
                Button("완료") {
                    var updated = item
                    updated.completed = Date()
                    _ = store.save(updated)
                }.buttonStyle(.borderedProminent).tint(Palette.green)
            }
        }.listRowBackground(Palette.cream)
    }

    private func visitCard(_ item: Campaign) -> some View {
        let today = Dates.sameDay(item.visit, Date())
        return VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text((today ? "오늘 방문 예정" : "방문예정") + (item.time.map { " " + Dates.label($0, "HH:mm") } ?? ""))
                    .font(.caption.weight(.semibold)).foregroundStyle(.white)
                    .padding(6).background(today ? Palette.visitToday : Palette.green, in: RoundedRectangle(cornerRadius: 6))
                Spacer(minLength: 8)
                chip(item)
            }
            Text(item.name).fontWeight(.semibold)
            if !item.region.isEmpty { Text(item.region).foregroundStyle(.secondary) }
            HStack {
                if item.fulfillment != .delivery, let url = mapURL(item.name) {
                    Link(destination: url) { Label("지도", systemImage: "mappin.and.ellipse") }
                }
                Spacer()
                Button("일정 편집") { editor = item }.buttonStyle(.borderless)
            }
        }
    }
}

func mapURL(_ name: String) -> URL? {
    guard !name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return nil }
    var url = URLComponents()
    url.scheme = "https"
    url.host = "map.naver.com"
    url.path = "/p/search/" + name
    return url.url
}
