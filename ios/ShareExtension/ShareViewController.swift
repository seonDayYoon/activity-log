import SwiftUI
import UniformTypeIdentifiers

final class ShareViewController: UIViewController {
    override func viewDidLoad() {
        super.viewDidLoad()
        let providers = (extensionContext?.inputItems as? [NSExtensionItem] ?? [])
            .flatMap { $0.attachments ?? [] }
            .filter { $0.hasItemConformingToTypeIdentifier(UTType.image.identifier) }
        let view = ShareCaptureView(provider: providers.count == 1 ? providers.first : nil) { [weak self] in
            self?.extensionContext?.completeRequest(returningItems: nil, completionHandler: nil)
        } cancel: { [weak self] in
            self?.extensionContext?.cancelRequest(withError: CocoaError(.userCancelled))
        }
        let host = UIHostingController(rootView: view)
        addChild(host)
        host.view.frame = self.view.bounds
        host.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        self.view.addSubview(host.view)
        host.didMove(toParent: self)
    }
}

private struct ShareCaptureView: View {
    let provider: NSItemProvider?
    let finish: () -> Void
    let cancel: () -> Void
    @State private var saving = false
    @State private var saved = false
    @State private var error: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text("체험로그").font(.title2.bold())
            Text(saved ? "캡처를 받았습니다. 체험로그를 열면 기기에서 분석해 확인대기에 표시합니다."
                 : "캠페인 캡처 한 장을 체험로그로 가져옵니다.")
            if let error { Text(error).foregroundStyle(.red) }
            if provider == nil { Text("공유할 캡처 한 장을 선택해 주세요.").foregroundStyle(.secondary) }
            HStack {
                Button(saved ? "닫기" : "취소", action: saved ? finish : cancel).disabled(saving)
                Spacer()
                if !saved {
                    Button(saving ? "저장 중…" : "확인대기에 보내기", action: save)
                        .buttonStyle(.borderedProminent).disabled(provider == nil || saving)
                }
            }
        }.padding(24).frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private func save() {
        guard let provider,
              let type = provider.registeredTypeIdentifiers.first(where: { UTType($0)?.conforms(to: .image) == true })
        else { return }
        saving = true
        error = nil
        provider.loadDataRepresentation(forTypeIdentifier: type) { data, _ in
            let success: Bool
            do {
                guard let data, !data.isEmpty, data.count <= 25_000_000 else { throw CocoaError(.fileReadCorruptFile) }
                let destination = try SharedCapture.directory().appending(path: UUID().uuidString + ".capture")
                try data.write(to: destination, options: [.atomic, .completeFileProtection])
                success = true
            } catch {
                success = false
            }
            DispatchQueue.main.async {
                saving = false
                saved = success
                if !success { error = "캡처를 저장하지 못했습니다. 앱의 서명 설정이나 이미지 크기를 확인해 주세요." }
            }
        }
    }
}
