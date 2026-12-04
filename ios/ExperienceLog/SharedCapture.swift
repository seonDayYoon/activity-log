import Foundation

enum SharedCapture {
    static func directory() throws -> URL {
        guard let group = Bundle.main.object(forInfoDictionaryKey: "ExperienceLogAppGroup") as? String,
              let root = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: group) else {
            throw CocoaError(.fileNoSuchFile)
        }
        let queue = root.appending(path: "SharedCaptures", directoryHint: .isDirectory)
        try FileManager.default.createDirectory(at: queue, withIntermediateDirectories: true)
        return queue
    }
}
