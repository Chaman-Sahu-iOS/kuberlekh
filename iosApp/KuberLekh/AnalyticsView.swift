import SwiftUI
import UniformTypeIdentifiers
import KuberLekhCore

/// Analytics & logs, on this iPhone only: how each feature is used, how well bank messages are read
/// (per sender), and the event log with filters. Nothing personal is recorded or shown.
struct AnalyticsView: View {
    @EnvironmentObject private var model: AppModel
    @State private var tab = 0
    @State private var period = "30d"

    private let periods = [("today", "Today"), ("7d", "7 days"), ("30d", "30 days"), ("all", "All")]

    var body: some View {
        VStack(spacing: 0) {
            Picker("Show", selection: $tab) {
                Text("Usage").tag(0)
                Text("Capture").tag(1)
                Text("Log").tag(2)
            }
            .pickerStyle(.segmented)
            .padding(.horizontal, 16)
            .padding(.top, 8)
            ChipRow {
                ForEach(periods, id: \.0) { p in
                    Chip(label: p.1, selected: period == p.0) { period = p.0 }
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
            switch tab {
            case 0: UsageTab(period: period)
            case 1: CaptureTab(period: period)
            default: LogTab(period: period)
            }
        }
        .pageBackground()
        .navigationTitle("Analytics & logs")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear { model.log("screen", "analytics") }
    }
}

// MARK: - Usage

private struct UsageTab: View {
    @EnvironmentObject private var model: AppModel
    let period: String
    @State private var groups: [UiUsageGroup] = []

    var body: some View {
        List {
            if groups.isEmpty {
                Text("Nothing recorded in this period yet.").foregroundStyle(.secondary)
            }
            ForEach(groups, id: \.feature) { g in
                Section {
                    ForEach(g.lines, id: \.label) { line in usageRow(line) }
                } header: {
                    HStack {
                        Text(g.label)
                        Spacer()
                        Text("\(g.total)")
                    }
                }
            }
        }
        .task(id: "\(period)-\(model.version)") {
            let p = period
            groups = await model.read { $0.analyticsUsage(period: p, nowMillis: AppModel.now) } ?? []
        }
    }

    private func usageRow(_ line: UiUsageLine) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text(line.label).font(.subheadline)
                Spacer()
                Text("\(line.count)").font(.subheadline.weight(.semibold))
            }
            Bar(fraction: line.fraction, color: Theme.accent)
        }
    }
}

// MARK: - Capture health

private struct CaptureTab: View {
    @EnvironmentObject private var model: AppModel
    let period: String
    @State private var lines: [UiHealthLine] = []

    var body: some View {
        List {
            Section {
                if lines.isEmpty {
                    Text("No messages handed over in this period. Set up bank SMS capture in Settings.")
                        .foregroundStyle(.secondary)
                }
                ForEach(lines, id: \.self) { h in healthRow(h) }
            } footer: {
                Text("Per sender: how many messages arrived and what became of them. Skipped ones are OTPs, offers and reminders. \"Not recognised\" means a money message in a format the app doesn't know yet: tell us the sender so it can be added.")
            }
        }
        .task(id: "\(period)-\(model.version)") {
            let p = period
            lines = await model.read { $0.analyticsHealth(period: p, nowMillis: AppModel.now) } ?? []
        }
    }

    private func healthRow(_ h: UiHealthLine) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text(h.sender).font(.subheadline.weight(.semibold))
                Text(h.source).font(.caption).foregroundStyle(.secondary)
                Spacer()
                if h.unknown > 0 {
                    Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(Theme.saffron)
                } else {
                    Image(systemName: "checkmark.circle.fill").foregroundStyle(Theme.good)
                }
            }
            Text(h.summary).font(.caption).foregroundStyle(.secondary)
            if !h.warning.isEmpty { Text(h.warning).font(.caption).foregroundStyle(Theme.saffron) }
        }
        .accessibilityElement(children: .combine)
    }
}

// MARK: - Log with filters

private struct LogTab: View {
    @EnvironmentObject private var model: AppModel
    let period: String
    @State private var levels: Set<String> = []
    @State private var features: Set<String> = []
    @State private var text = ""
    @State private var rows: [UiLogRow] = []
    @State private var confirmClear = false
    @State private var exporting = false
    @State private var exportFile: ExportFile?
    @State private var report: ShareItem?

    private let levelOptions = [("INFO", "Info"), ("WARN", "Warning"), ("ERROR", "Error")]
    private let featureOptions = [("capture", "Capture"), ("review", "Review"), ("add", "Add"), ("edit", "Edit"),
                                  ("statement", "Statement"), ("backup", "Backup"), ("data", "Data"),
                                  ("settings", "Settings"), ("screen", "Screens"), ("app", "App")]

    private var key: String {
        "\(period)|\(levels.sorted())|\(features.sorted())|\(text)|\(model.version)"
    }

    var body: some View {
        List {
            Section { filters }
            Section {
                if rows.isEmpty { Text("Nothing matches.").foregroundStyle(.secondary) }
                ForEach(rows, id: \.key) { r in logRow(r) }
            } header: {
                Text("\(rows.count) events" + (rows.count >= 500 ? " (newest 500)" : ""))
            }
        }
        .searchable(text: $text, prompt: "Search events")
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                Button { Task { if let url = await model.reportFile() { report = ShareItem(url: url) } } } label: {
                    Image(systemName: "envelope")
                }
                .accessibilityLabel("Send report")
                Button { export() } label: { Image(systemName: "square.and.arrow.up") }
                    .accessibilityLabel("Export log")
                Button(role: .destructive) { confirmClear = true } label: { Image(systemName: "trash") }
                    .accessibilityLabel("Clear log")
            }
        }
        .alert("Clear the log?", isPresented: $confirmClear) {
            Button("Clear", role: .destructive) { model.perform { $0.clearLog() } }
            Button("Cancel", role: .cancel) {}
        } message: { Text("Usage counts and capture health start again from now. Your spends aren't touched.") }
        .fileExporter(isPresented: $exporting, document: exportFile, contentType: .plainText,
                      defaultFilename: "KuberLekh-log.txt") { _ in exportFile = nil }
        .sheet(item: $report) { ShareSheet(items: [$0.url]) }
        .task(id: key) { await load() }
    }

    private var filters: some View {
        VStack(alignment: .leading, spacing: 8) {
            ChipRow {
                ForEach(levelOptions, id: \.0) { l in
                    Chip(label: l.1, selected: levels.contains(l.0), dot: levelColor(l.0)) { toggle(&levels, l.0) }
                }
            }
            ChipRow {
                ForEach(featureOptions, id: \.0) { f in
                    Chip(label: f.1, selected: features.contains(f.0)) { toggle(&features, f.0) }
                }
            }
            if !levels.isEmpty || !features.isEmpty {
                Button("Clear filters") { levels = []; features = [] }.font(.footnote)
            }
        }
        .buttonStyle(.plain)
    }

    private func logRow(_ r: UiLogRow) -> some View {
        HStack(alignment: .top, spacing: 10) {
            Circle().fill(levelColor(r.level)).frame(width: 8, height: 8).padding(.top, 6)
            VStack(alignment: .leading, spacing: 2) {
                Text(r.title).font(.subheadline)
                if !r.detail.isEmpty { Text(r.detail).font(.caption).foregroundStyle(.secondary) }
                Text(r.time + " · " + r.feature).font(.caption2).foregroundStyle(.secondary)
            }
        }
        .accessibilityElement(children: .combine)
    }

    private func levelColor(_ level: String) -> Color {
        switch level {
        case "ERROR": return Theme.bad
        case "WARN": return Theme.saffron
        default: return Theme.good
        }
    }

    private func toggle(_ set: inout Set<String>, _ value: String) {
        if set.contains(value) { set.remove(value) } else { set.insert(value) }
    }

    private func load() async {
        let f = Array(features), l = Array(levels), p = period, t = text
        rows = await model.read { $0.logRows(features: f, levels: l, period: p, text: t, nowMillis: AppModel.now) } ?? []
    }

    private func export() {
        Task {
            let text = await model.read { $0.logExport() } ?? ""
            exportFile = ExportFile(data: Data(text.utf8))
            exporting = true
        }
    }
}
