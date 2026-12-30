import Foundation
import Compression

/// Turns a bank statement file into what the shared core reads: CSV as text, Excel .xlsx as rows of
/// cells (first sheet, read straight from the zip in memory: no library, nothing written to disk).
/// Old .xls and PDF aren't read yet; the app says so. Same rules as Android's StatementFile.
enum StatementFile {
    enum Content {
        case csv(String)
        case rows([[String]])
        case unsupported(String)
    }

    static let maxBytes = 10 * 1024 * 1024
    private static let maxRows = 20_000
    private static let maxUnzipped = 60 * 1024 * 1024 // a crafted zip can't blow up memory

    static func read(_ data: Data, name: String) -> Content {
        if data.count > maxBytes { return .unsupported("This file is too large for a statement (over 10 MB).") }
        let n = name.lowercased()
        let head = [UInt8](data.prefix(8))
        if head.count >= 2 && head[0] == 0x50 && head[1] == 0x4B { return xlsx(data) } // "PK": a zip
        if n.hasSuffix(".pdf") || head.starts(with: Array("%PDF".utf8)) {
            return .unsupported("PDF statements can't be read yet. In net banking, download the statement as Excel (.xlsx) or CSV instead.")
        }
        if n.hasSuffix(".xls") || (head.count >= 2 && head[0] == 0xD0 && head[1] == 0xCF) {
            return .unsupported("Old Excel (.xls) files can't be read. Open it and save as .xlsx or CSV, or download CSV from net banking.")
        }
        guard let text = String(data: data, encoding: .utf8) ?? String(data: data, encoding: .isoLatin1) else {
            return .unsupported("Couldn't read this file.")
        }
        return .csv(text)
    }

    // MARK: - Excel (.xlsx)

    private static func xlsx(_ data: Data) -> Content {
        guard let zip = Zip(data) else { return .unsupported("This Excel file can't be read.") }
        guard let sheet = zip.file("xl/worksheets/sheet1.xml") else {
            return .unsupported("This Excel file has no sheet the app can read.")
        }
        let strings = zip.file("xl/sharedStrings.xml").map(SharedStrings.parse) ?? []
        return .rows(SheetRows.parse(sheet, strings: strings, maxRows: maxRows))
    }

    /// Just enough of the zip format: the central directory, stored or deflated entries.
    private struct Zip {
        let bytes: [UInt8]
        var entries: [String: (offset: Int, method: Int, compressed: Int, size: Int)] = [:]

        init?(_ data: Data) {
            bytes = [UInt8](data)
            // End of central directory: last 22+ bytes, signature 0x06054b50.
            guard bytes.count > 22 else { return nil }
            var end = -1
            var i = bytes.count - 22
            while i >= max(0, bytes.count - 66_000) {
                if u32(i) == 0x0605_4b50 { end = i; break }
                i -= 1
            }
            guard end >= 0 else { return nil }
            let count = u16(end + 10)
            var p = u32(end + 16)
            for _ in 0..<count {
                guard p + 46 <= bytes.count, u32(p) == 0x0201_4b50 else { return nil }
                let method = u16(p + 10), compressed = u32(p + 20), size = u32(p + 24)
                let nameLen = u16(p + 28), extraLen = u16(p + 30), commentLen = u16(p + 32)
                let local = u32(p + 42)
                guard p + 46 + nameLen <= bytes.count else { return nil }
                let name = String(decoding: bytes[(p + 46)..<(p + 46 + nameLen)], as: UTF8.self)
                entries[name] = (local, method, compressed, size)
                p += 46 + nameLen + extraLen + commentLen
            }
        }

        func file(_ name: String) -> Data? {
            guard let e = entries[name], e.size <= StatementFile.maxUnzipped,
                  e.offset + 30 <= bytes.count, u32(e.offset) == 0x0403_4b50 else { return nil }
            let start = e.offset + 30 + u16(e.offset + 26) + u16(e.offset + 28)
            guard start + e.compressed <= bytes.count else { return nil }
            let body = Array(bytes[start..<(start + e.compressed)])
            switch e.method {
            case 0: return Data(body)
            case 8: return inflate(body, size: e.size)
            default: return nil
            }
        }

        private func inflate(_ input: [UInt8], size: Int) -> Data? {
            guard size > 0 else { return Data() }
            var out = [UInt8](repeating: 0, count: size)
            let n = input.withUnsafeBufferPointer { src in
                out.withUnsafeMutableBufferPointer { dst in
                    // COMPRESSION_ZLIB is raw deflate, which is what zip stores.
                    compression_decode_buffer(dst.baseAddress!, size, src.baseAddress!, input.count, nil, COMPRESSION_ZLIB)
                }
            }
            return n == size ? Data(out) : nil
        }

        private func u16(_ i: Int) -> Int { Int(bytes[i]) | Int(bytes[i + 1]) << 8 }
        private func u32(_ i: Int) -> Int { u16(i) | u16(i + 2) << 16 }
    }

    /// xl/sharedStrings.xml: the text of each <si> (joining rich-text runs).
    private final class SharedStrings: NSObject, XMLParserDelegate {
        private var out: [String] = []
        private var current = ""
        private var inSi = false, inT = false

        static func parse(_ data: Data) -> [String] {
            let h = SharedStrings()
            let p = XMLParser(data: data)
            p.delegate = h
            p.parse()
            return h.out
        }

        func parser(_ parser: XMLParser, didStartElement name: String, namespaceURI: String?, qualifiedName: String?, attributes: [String: String] = [:]) {
            if name == "si" { inSi = true; current = "" } else if name == "t" { inT = inSi }
        }

        func parser(_ parser: XMLParser, foundCharacters string: String) {
            if inT { current += string }
        }

        func parser(_ parser: XMLParser, didEndElement name: String, namespaceURI: String?, qualifiedName: String?) {
            if name == "t" { inT = false } else if name == "si" { out.append(current); inSi = false }
        }
    }

    /// The first sheet's rows. Cells are placed by their column letter so empty cells keep their place.
    /// Numbers stay numbers; the core turns Excel day numbers into dates only in the date column.
    private final class SheetRows: NSObject, XMLParserDelegate {
        private let strings: [String]
        private let maxRows: Int
        private var rows: [[String]] = []
        private var row: [Int: String]?
        private var col = 0
        private var type: String?
        private var value = ""
        private var inValue = false

        private init(strings: [String], maxRows: Int) {
            self.strings = strings
            self.maxRows = maxRows
        }

        static func parse(_ data: Data, strings: [String], maxRows: Int) -> [[String]] {
            let h = SheetRows(strings: strings, maxRows: maxRows)
            let p = XMLParser(data: data)
            p.delegate = h
            p.parse()
            return h.rows
        }

        func parser(_ parser: XMLParser, didStartElement name: String, namespaceURI: String?, qualifiedName: String?, attributes: [String: String] = [:]) {
            switch name {
            case "row": row = [:]
            case "c":
                col = Self.column(attributes["r"]) ?? (row?.count ?? 0)
                type = attributes["t"]
                value = ""
            case "v", "t": inValue = true
            default: break
            }
        }

        func parser(_ parser: XMLParser, foundCharacters string: String) {
            if inValue { value += string }
        }

        func parser(_ parser: XMLParser, didEndElement name: String, namespaceURI: String?, qualifiedName: String?) {
            switch name {
            case "v", "t": inValue = false
            case "c": row?[col] = cellText()
            case "row":
                if let r = row {
                    let last = r.keys.max() ?? -1
                    rows.append(last < 0 ? [] : (0...last).map { r[$0] ?? "" })
                }
                row = nil
                if rows.count >= maxRows { parser.abortParsing() }
            default: break
            }
        }

        private func cellText() -> String {
            if type == "s", let i = Int(value), i >= 0, i < strings.count { return strings[i] }
            return type == "s" ? "" : value
        }

        /// "C12" → 2
        private static func column(_ ref: String?) -> Int? {
            guard let letters = ref?.prefix(while: { $0.isLetter }), !letters.isEmpty else { return nil }
            var n = 0
            for ch in letters.uppercased().unicodeScalars { n = n * 26 + Int(ch.value) - 64 }
            return n - 1
        }
    }
}
