import SwiftUI
import UniformTypeIdentifiers
import UIKit

struct CompletionReport: FileDocument {
    static var readableContentTypes: [UTType] { [.commaSeparatedText, .pdf] }
    let data: Data

    init(configuration: ReadConfiguration) throws {
        guard let data = configuration.file.regularFileContents else { throw CocoaError(.fileReadCorruptFile) }
        self.data = data
    }

    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: data)
    }

    init(items: [Campaign], period: String, pdf: Bool) {
        let columns = ["순서", "제공방식", "플랫폼", "업체명", "마감일", "완료일"]
        let records = items.enumerated().map { index, item in
            [String(index + 1), item.fulfillment.rawValue, item.platform, item.name,
             item.deadline.map { Dates.label($0, "yyyy-MM-dd") } ?? "",
             item.completed.map { Dates.label($0, "yyyy-MM-dd") } ?? ""]
        }
        if pdf {
            let page = CGRect(x: 0, y: 0, width: 595, height: 842)
            let widths: [CGFloat] = [40, 70, 88, 141, 92, 92]
            data = UIGraphicsPDFRenderer(bounds: page).pdfData { context in
                func draw(_ values: [String], y: CGFloat, heading: Bool) {
                    var x: CGFloat = 36
                    let font = heading ? UIFont.boldSystemFont(ofSize: 10) : UIFont.systemFont(ofSize: 10)
                    for (index, value) in values.enumerated() {
                        let cell = CGRect(x: x, y: y, width: widths[index], height: 32)
                        context.cgContext.setStrokeColor(UIColor(white: 0.83, alpha: 1).cgColor)
                        context.cgContext.stroke(cell, width: 0.5)
                        let paragraph = NSMutableParagraphStyle()
                        paragraph.lineBreakMode = .byTruncatingTail
                        (value as NSString).draw(in: cell.insetBy(dx: 5, dy: 7), withAttributes: [
                            .font: font, .paragraphStyle: paragraph, .foregroundColor: UIColor.black
                        ])
                        x += widths[index]
                    }
                }
                let pageSize = 22
                for start in stride(from: 0, to: max(1, records.count), by: pageSize) {
                    context.beginPage()
                    ("\(period) 완료 내역 · \(records.count)건" as NSString).draw(
                        at: CGPoint(x: 36, y: 35), withAttributes: [.font: UIFont.boldSystemFont(ofSize: 17)])
                    draw(columns, y: 68, heading: true)
                    for (index, record) in records.dropFirst(start).prefix(pageSize).enumerated() {
                        draw(record, y: 100 + CGFloat(index) * 32, heading: false)
                    }
                }
            }
        } else {
            func field(_ value: String) -> String {
                let first = value.trimmingCharacters(in: .whitespacesAndNewlines).first
                let safe = first.map { "=+-@".contains($0) } == true ? "'" + value : value
                return "\"" + safe.replacingOccurrences(of: "\"", with: "\"\"") + "\""
            }
            let csv = ([columns] + records).map { $0.map(field).joined(separator: ",") }.joined(separator: "\r\n")
            data = Data(("\u{feff}" + csv).utf8)
        }
    }
}
