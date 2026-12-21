import SwiftUI
import UniformTypeIdentifiers

struct CalendarHome: View {
    @EnvironmentObject private var store: CampaignStore
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var month = Date()
    @State private var selected = Date()
    @State private var inbox = false
    @State private var completed = false
    @State private var addMenu = false
    @State private var settings = false
    @State private var editor: Campaign?
    @State private var importing = false
    @State private var deleteCandidate: Campaign?
    @State private var revealedVisitID: UUID?
    @State private var completionCandidate: CompletionAction?
    @State private var sharingGuide = false
    @State private var booking = false
    @State private var removing: Removal?
    @State private var shrinking = false
    @State private var pendingMode: Fulfillment?
    @State private var reportDate = Date()
    @State private var annual = false
    @State private var oldestFirst = false
    @State private var report: CompletionReport?
    @State private var exporting = false
    @State private var reportType: UTType = .commaSeparatedText
    @AppStorage("shareGuideSeen") private var shareGuideSeen = false

    private enum Removal: Equatable {
        case inbox(UUID), visit(UUID), deadline(UUID)
    }

    private enum CompletionAction {
        case deadline(Campaign), visit(Campaign), restore(Campaign)

        var title: String {
            switch self {
            case .deadline: "완료하시겠습니까?"
            case let .visit(item): item.deadline == nil ? "방문을 완료하고 완료목록으로 이동할까요?" : "방문을 완료하시겠습니까?"
            case .restore: "완료를 취소하시겠습니까?"
            }
        }
    }

    private var active: [Campaign] { store.items.filter { !$0.draft && $0.completed == nil } }
    private var deadlines: [Campaign] { active.filter { Dates.sameDay($0.deadline, selected) } }
    private var visits: [Campaign] {
        active.filter { Dates.sameDay($0.activeVisit, selected) }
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
            if inbox {
                List {
                    Picker("목록", selection: $completed) {
                        Text("확인대기").tag(false)
                        Text("완료목록").tag(true)
                    }.pickerStyle(.segmented)
                    if completed {
                        Picker("기간", selection: $annual) {
                            Text("월간").tag(false)
                            Text("연간").tag(true)
                        }.pickerStyle(.segmented)
                        HStack {
                            Button { moveReport(-1) } label: { Image(systemName: "chevron.left") }
                                .accessibilityLabel("이전 기간")
                            Spacer()
                            Text(Dates.label(reportDate, annual ? "yyyy년" : "yyyy년 M월")).fontWeight(.semibold)
                            Spacer()
                            Button { moveReport(1) } label: { Image(systemName: "chevron.right") }
                                .accessibilityLabel("다음 기간")
                        }.buttonStyle(.borderless)
                        Toggle("오래된순", isOn: $oldestFirst)
                    } else {
                        Picker("제공방식", selection: $pendingMode) {
                            Text("전체").tag(Optional<Fulfillment>.none)
                            ForEach(Fulfillment.allCases, id: \.self) { mode in
                                Text(mode.rawValue).tag(Optional(mode))
                            }
                        }
                    }
                    let items = visibleInboxItems
                    Text(completed ? "완료 건수 \(items.count)건" : "확인대기 \(items.count)건")
                        .fontWeight(.semibold).listRowBackground(Palette.cream)
                    if completed {
                        HStack {
                            reportButton("CSV 저장") { exportReport(items, pdf: false) }
                            reportButton("PDF 저장") { exportReport(items, pdf: true) }
                        }.buttonStyle(.borderless).disabled(items.isEmpty)
                    }
                    if items.isEmpty { Text(completed ? "완료한 일정이 없습니다." : "확인할 일정이 없습니다.").foregroundStyle(.secondary) }
                    ForEach(items) { item in
                        jellyRow(inboxCard(item), removal: .inbox(item.id)).swipeActions(allowsFullSwipe: false) {
                            Button(role: .destructive) { deleteCandidate = item } label: { Label("삭제", systemImage: "trash") }
                        }
                    }
                }.listStyle(.insetGrouped)
                    .contentMargins(.bottom, 20, for: .scrollContent)
            } else {
                calendarScroll
            }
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
            Button(shareGuideSeen ? "공유로 가져오는 방법" : "공유로 가져오기 · 처음 사용") { sharingGuide = true }
            Button("직접 추가") { editor = Campaign() }
            Button("텍스트 및 캡처 이미지로 추가") { importing = true }
            Button("취소", role: .cancel) {}
        }
        .task(id: scenePhase) {
            guard scenePhase == .active else { return }
            if await store.importSharedCaptures() > 0 {
                inbox = true
                completed = false
            }
        }
        .alert("공유로 일정 가져오기", isPresented: $sharingGuide) {
            Button("확인") { shareGuideSeen = true }
        } message: {
            Text("캠페인 화면을 캡처하고 공유 → 체험로그를 선택하세요.\n체험로그가 보이지 않으면 더 보기 → 편집에서 즐겨찾기에 추가할 수 있습니다.\n공유한 캡처는 앱을 열면 확인대기에 표시됩니다.")
        }
        .sheet(item: $editor) { item in
            CampaignEditor(item: item) { updated in
                if let date = updated.visit ?? updated.deadline {
                    selected = date
                    month = date
                }
                inbox = updated.pending
                completed = false
                if updated.pending { pendingMode = nil }
            }
        }
        .fullScreenCover(isPresented: $booking) { BookingMessageSheet().presentationBackground(.clear) }
        .fileExporter(isPresented: $exporting, document: report, contentType: reportType,
                      defaultFilename: "체험로그 완료 내역") { result in
            if case .failure = result { store.error = "완료 내역 파일을 저장하지 못했습니다." }
        }
        .sheet(isPresented: $importing) {
            ImportScreen { item in
                if store.save(item) { inbox = true; completed = false; importing = false }
            }
        }
        .sheet(isPresented: $settings) {
            NavigationStack {
                Form {
                    Button("방문 알림 허용") { Task { await store.requestReminders() } }
                    BookingProfileSection()
                    Text("일정은 이 기기에 저장됩니다. 사진은 선택한 이미지에 한해 기기에서 분석합니다.")
                }.navigationTitle("설정").navigationBarTitleDisplayMode(.inline)
                    .toolbar { ToolbarItem(placement: .cancellationAction) { Button("닫기") { settings = false } } }
            }
        }
        .alert("삭제하시겠습니까?", isPresented: Binding(get: { deleteCandidate != nil }, set: {
            if !$0 { deleteCandidate = nil }
        }), presenting: deleteCandidate) { item in
            Button("삭제", role: .destructive) {
                animateRemoval(inbox ? .inbox(item.id) : .visit(item.id)) { store.remove(item) }
            }
            Button("취소", role: .cancel) {}
        }
        .alert(completionCandidate?.title ?? "", isPresented: Binding(get: { completionCandidate != nil }, set: {
            if !$0 { completionCandidate = nil }
        }), presenting: completionCandidate) { action in
            Button("확인") { applyCompletion(action) }
            Button("취소", role: .cancel) {}
        }
        .alert("체험로그", isPresented: Binding(get: { store.error != nil }, set: {
            if !$0 { store.error = nil }
        })) { Button("확인") { store.error = nil } } message: { Text(store.error ?? "") }
    }

    private var calendarScroll: some View {
        // A SwiftUI List can re-enter collection-view layout on iPadOS 18's first render.
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 12) {
                calendar
                Button { booking = true } label: {
                    Label("예약 문자 복사하기", systemImage: "plus")
                        .frame(maxWidth: .infinity, alignment: .trailing)
                }.buttonStyle(.borderless).foregroundStyle(Palette.accent)
                if !deadlines.isEmpty {
                    Text("마감일").font(.headline).accessibilityAddTraits(.isHeader)
                    ForEach(deadlines) { item in
                        jellyRow(calendarCard(deadlineCard(item)), removal: .deadline(item.id))
                    }
                }
                Text(Dates.label(selected, "M월 d일 (E)") + " 방문예정일")
                    .font(.headline).accessibilityAddTraits(.isHeader)
                if visits.isEmpty { Text("방문 일정이 없습니다.").foregroundStyle(.secondary) }
                ForEach(visits) { item in
                    jellyRow(visitRow(item), removal: .visit(item.id))
                }
                if let tomorrow = Dates.calendar.date(byAdding: .day, value: 1, to: Date()),
                   !Dates.sameDay(selected, tomorrow) {
                    let count = active.filter { Dates.sameDay($0.activeVisit, tomorrow) }.count
                    if count > 0 {
                        Button("내일 방문 일정 \(count)건 대기 중") { selected = tomorrow; month = tomorrow }
                            .fontWeight(.semibold)
                    }
                }
            }.padding(.horizontal, 16).padding(.vertical, 12)
        }
        .onChange(of: selected) { revealedVisitID = nil }
    }

    private func calendarCard<Content: View>(_ content: Content) -> some View {
        content.padding(12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Palette.cream, in: RoundedRectangle(cornerRadius: 12))
    }

    private func visitRow(_ item: Campaign) -> some View {
        HStack {
            calendarCard(visitCard(item))
                .simultaneousGesture(DragGesture(minimumDistance: 24).onEnded { gesture in
                    let width = gesture.translation.width
                    guard abs(width) >= 48, abs(width) > 1.5 * abs(gesture.translation.height) else { return }
                    revealedVisitID = width < 0 ? item.id : nil
                })
                .accessibilityAction(named: Text("삭제")) { deleteCandidate = item }
            if revealedVisitID == item.id {
                Button(role: .destructive) { deleteCandidate = item } label: {
                    Label("삭제", systemImage: "trash").labelStyle(.iconOnly)
                        .frame(minWidth: 44, minHeight: 44)
                }.buttonStyle(.bordered)
            }
        }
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
                Button("오늘로 이동") { selected = Date(); month = selected }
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
        }.padding(10).background(Palette.cream, in: RoundedRectangle(cornerRadius: 12))
            .simultaneousGesture(DragGesture(minimumDistance: 24).onEnded { gesture in
                let width = gesture.translation.width
                guard abs(width) >= 48, abs(width) > 1.5 * abs(gesture.translation.height) else { return }
                moveDay(width < 0 ? 1 : -1)
            })
    }

    private var visibleInboxItems: [Campaign] {
        guard completed else {
            return store.items.reversed().filter { item in
                item.pending && (pendingMode == nil || item.fulfillment == pendingMode)
            }
        }
        let unit: Calendar.Component = annual ? .year : .month
        return store.items.compactMap { item -> (Campaign, Date)? in
            guard let date = item.completed, Dates.calendar.isDate(date, equalTo: reportDate, toGranularity: unit) else { return nil }
            return (item, date)
        }.sorted { oldestFirst ? $0.1 < $1.1 : $0.1 > $1.1 }.map { $0.0 }
    }

    private func moveReport(_ value: Int) {
        reportDate = Dates.calendar.date(byAdding: annual ? .year : .month, value: value, to: reportDate) ?? reportDate
    }

    private func exportReport(_ items: [Campaign], pdf: Bool) {
        reportType = pdf ? .pdf : .commaSeparatedText
        report = CompletionReport(items: items, period: Dates.label(reportDate, annual ? "yyyy년" : "yyyy년 M월"), pdf: pdf)
        exporting = true
    }

    private func dayButton(_ date: Date) -> some View {
        let chosen = Dates.sameDay(selected, date)
        let today = Dates.sameDay(Date(), date)
        let due = active.contains { Dates.sameDay($0.deadline, date) }
        let count = active.filter { Dates.sameDay($0.activeVisit, date) }.count
        return Button { selected = date } label: {
            Text(Dates.label(date, "d"))
                .fontWeight(chosen || today ? .bold : .regular)
                .foregroundStyle(chosen ? Color.white : today ? Palette.accent : Color.primary)
                .frame(width: 30, height: 30)
                .background(chosen ? (today ? Color.red : Palette.green) : .clear, in: Circle())
                .frame(maxWidth: .infinity).frame(height: 44)
                .overlay(alignment: .topTrailing) {
                    if due || count > 0 {
                        Circle().fill(due ? Color.red : Palette.green).frame(width: 6, height: 6)
                    }
                }
                .overlay(alignment: .bottomTrailing) {
                    if count > 0 { Text("+\(count)").font(.system(size: 9)).foregroundStyle(Palette.accent) }
                }
                .contentShape(Rectangle())
        }.buttonStyle(.plain).accessibilityLabel(Dates.label(date, "M월 d일"))
    }

    private func moveMonth(_ amount: Int) {
        guard let next = Dates.calendar.date(byAdding: .month, value: amount, to: month) else { return }
        selectWithoutAnimation(Dates.calendar.dateInterval(of: .month, for: next)?.start ?? next)
    }

    private func moveDay(_ amount: Int) {
        guard let next = Dates.calendar.date(byAdding: .day, value: amount, to: selected) else { return }
        selectWithoutAnimation(next)
    }

    private func selectWithoutAnimation(_ date: Date) {
        var transaction = Transaction(animation: nil)
        transaction.disablesAnimations = true
        withTransaction(transaction) {
            selected = date
            month = date
        }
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
                if item.completed != nil {
                    Button { completionCandidate = .restore(item) } label: {
                        Image(systemName: "arrow.uturn.backward")
                            .frame(width: 44, height: 44)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.borderless)
                    .foregroundStyle(Palette.accent)
                    .accessibilityLabel("완료 취소")
                }
            }
            if !item.platform.isEmpty { Text(item.platform).foregroundStyle(.secondary) }
            if item.completed == nil {
                if item.noDeadline == true { Text("캠페인 마감일 없음").foregroundStyle(.secondary) }
                if let notice = item.dateNotice { Text(notice).foregroundStyle(Palette.warning) }
            }
            if let date = item.completed {
                Text("완료 " + Dates.label(date, "yyyy.MM.dd"))
            }
            if item.completed == nil { Button(item.draft ? "검토하기" : "일정 편집") { editor = item }.buttonStyle(.borderless) }
        }
    }

    private func reportButton(_ title: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .frame(maxWidth: .infinity, minHeight: 44)
                .contentShape(Rectangle())
                .overlay { RoundedRectangle(cornerRadius: 12).strokeBorder(Palette.accent) }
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
            HStack(alignment: .bottom) {
                Text(item.name).fontWeight(.semibold)
                Spacer()
                Button("완료") {
                    completionCandidate = .deadline(item)
                }.buttonStyle(.borderedProminent).tint(Palette.green)
            }
        }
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
                if item.fulfillment.allowsVisit, let url = mapURL(item.name) {
                    Link(destination: url) { Label("지도", systemImage: "mappin.and.ellipse") }
                }
                Spacer()
                Button("일정 편집") { editor = item }.buttonStyle(.borderless)
                if let available = item.visitCompletionTime {
                    TimelineView(.periodic(from: .now, by: 1)) { context in
                        if context.date >= available {
                            Button("방문 완료") {
                                completionCandidate = .visit(item)
                            }
                            .buttonStyle(.borderedProminent)
                            .tint(Palette.green)
                        }
                    }
                }
            }
        }
    }

    private func applyCompletion(_ action: CompletionAction) {
        switch action {
        case let .deadline(item):
            animateRemoval(.deadline(item.id)) {
                guard var current = store.items.first(where: { $0.id == item.id }),
                      !current.draft, current.completed == nil, current.deadline == item.deadline else { return }
                current.completed = Date()
                _ = store.save(current)
            }
        case let .visit(item):
            animateRemoval(.visit(item.id)) { store.completeVisit(item) }
        case let .restore(item):
            animateRemoval(.inbox(item.id)) {
                guard var current = store.items.first(where: { $0.id == item.id }),
                      current.completed == item.completed else { return }
                current.undoCompletion()
                _ = store.save(current)
            }
        }
    }

    private func jellyRow<Content: View>(_ row: Content, removal: Removal) -> some View {
        let leaving = removing == removal
        return row
            .scaleEffect(x: leaving ? (shrinking ? 0.855 : 1.035) : 1,
                         y: leaving ? (shrinking ? 0.58 : 0.93) : 1)
            .opacity(leaving && shrinking ? 0 : 1)
            .allowsHitTesting(!leaving)
    }

    private func animateRemoval(_ target: Removal, change: @escaping @MainActor () -> Void) {
        guard removing == nil else { return }
        guard !reduceMotion else { change(); return }
        withAnimation(.easeOut(duration: 0.085)) { removing = target }
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(85))
            withAnimation(.easeInOut(duration: 0.24)) { shrinking = true }
            try? await Task.sleep(for: .milliseconds(240))
            withAnimation(.easeOut(duration: 0.16)) {
                change()
                removing = nil
                shrinking = false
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
