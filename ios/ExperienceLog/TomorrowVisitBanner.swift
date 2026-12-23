import SwiftUI
import UIKit

struct TomorrowVisitBanner: View {
    let items: [Campaign]
    let select: (Date) -> Void
    @AppStorage("tomorrowVisitHiddenUntil") private var hiddenUntil = 0.0
    @Environment(\.scenePhase) private var phase
    @State private var now = Date()
    @State private var confirming = false

    var body: some View {
        let visits = TomorrowVisits(items: items, now: now, hiddenUntil: hiddenUntil)
        VStack(spacing: 0) {
            if visits.count > 0 {
                let date = Dates.label(visits.tomorrow, "M/d (E)")
                HStack(spacing: 0) {
                    Button { select(visits.tomorrow) } label: {
                        HStack(spacing: 8) {
                            VisitBell()
                            Text("내일 방문 \(visits.count)건  ·  \(date)")
                                .font(.subheadline.weight(.semibold))
                                .lineLimit(1).minimumScaleFactor(0.75)
                        }
                        .padding(.leading, 14)
                        .frame(maxWidth: .infinity, minHeight: 48, alignment: .leading)
                        .contentShape(Rectangle())
                    }
                    .accessibilityLabel("내일 방문 \(visits.count)건, \(date) 일정 보기")
                    Button { confirming = true } label: {
                        Image(systemName: "xmark").foregroundStyle(.secondary)
                            .frame(width: 48, height: 48).contentShape(Rectangle())
                    }
                    .accessibilityLabel("1일 전 알림 닫기")
                }
                .buttonStyle(.plain)
                .background(Palette.adaptive(0xe8eee5, 0x26392b), in: RoundedRectangle(cornerRadius: 12))
                .padding(.horizontal, 16).padding(.top, 10)
                .alert("1일 전 알림을 닫을까요?", isPresented: $confirming) {
                    Button("취소", role: .cancel) {}
                    Button("24시간 닫기") { hiddenUntil = TomorrowVisits.snoozeEnd(from: Date()) }
                } message: {
                    Text("24시간 동안 알림이 울리지 않습니다.\n방문 1시간 전 알림은 그대로 유지됩니다.")
                }
            }
        }
        // Keep the wake-up attached even when the banner is hidden or there are no visits.
        .task(id: [now, visits.nextUpdate]) {
            do {
                try await Task.sleep(for: .seconds(max(0, visits.nextUpdate.timeIntervalSinceNow)))
                now = Date()
            } catch { return }
        }
        .onChange(of: phase) { if phase == .active { now = Date() } }
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.significantTimeChangeNotification)) { _ in
            now = Date()
        }
        .onChange(of: visits.tomorrow) { confirming = false }
    }
}

private struct VisitBell: View {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.scenePhase) private var phase
    @State private var lowPower = ProcessInfo.processInfo.isLowPowerModeEnabled
    @State private var pulse = 0

    var body: some View {
        let enabled = phase == .active && !reduceMotion && !lowPower
        Image(systemName: "bell")
            .font(.system(size: 18)).foregroundStyle(Palette.accent)
            .frame(width: 20, height: 20).accessibilityHidden(true)
            .keyframeAnimator(initialValue: 0.0, trigger: pulse) { content, t in
                let angle = -20 * (1 - t) * sin(6 * Double.pi * t)
                content.rotationEffect(.degrees(enabled ? angle : 0), anchor: UnitPoint(x: 0.5, y: 0.13))
            } keyframes: { _ in
                MoveKeyframe(0.0)
                LinearKeyframe(1.0, duration: 0.84)
            }
            .onReceive(NotificationCenter.default.publisher(for: .NSProcessInfoPowerStateDidChange)) { _ in
                lowPower = ProcessInfo.processInfo.isLowPowerModeEnabled
            }
            .task(id: enabled) {
                guard enabled else { return }
                do {
                    try await Task.sleep(for: .milliseconds(350))
                    while !Task.isCancelled {
                        pulse += 1
                        try await Task.sleep(for: .seconds(5))
                    }
                } catch { return }
            }
    }
}
