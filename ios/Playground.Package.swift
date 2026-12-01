// swift-tools-version: 5.9
import PackageDescription
import AppleProductTypes

let package = Package(
    name: "ExperienceLog",
    platforms: [.iOS("17.0")],
    products: [
        .iOSApplication(
            name: "체험로그",
            targets: ["ExperienceLog"],
            bundleIdentifier: "kr.cheheom.calendar.ipadtest",
            displayVersion: "0.1.0",
            bundleVersion: "1",
            appIcon: .placeholder(icon: .pencil),
            accentColor: .presetColor(.green),
            supportedDeviceFamilies: [.pad],
            supportedInterfaceOrientations: [
                .portrait, .landscapeRight, .landscapeLeft,
                .portraitUpsideDown(.when(deviceFamilies: [.pad]))
            ]
        )
    ],
    targets: [.executableTarget(name: "ExperienceLog", path: "Sources")]
)
