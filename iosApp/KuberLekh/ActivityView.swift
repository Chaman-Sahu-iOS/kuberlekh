import SwiftUI
import KuberLekhCore

/// All entries, with the review queue pinned on top, and search with filters.
struct ActivityView: View {
    @EnvironmentObject private var model: AppModel

    // Search and filters (kept while a transaction page is open).
    @State private var text = ""
    @State private var month = ""       // "2026-12" or ""
    @State private var group = ""       // "food" or ""
    @State private var mode = ""        // "UPI" or ""
    @State private var onlyNotSpends = false
    @State private var results: UiSearch?

    private var filtering: Bool {
        !text.trimmingCharacters(in: .whitespaces).isEmpty || !month.isEmpty || !group.isEmpty || !mode.isEmpty || onlyNotSpends
    }
    private var searchKey: String { "\(text)|\(month)|\(group)|\(mode)|\(onlyNotSpends)|\(model.version)" }

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 10) {
                TipCard(.activity)
                filters
                if filtering { searchResults } else if let a = model.activity { list(a) }
            }
            .padding(16)
        }
        .pageBackground()
        .navigationTitle("Activity")
        .searchable(text: $text, prompt: "Payee, note, amount…")
        .navigationDestination(for: String.self) { DetailView(id: $0) }
        .task(id: searchKey) {
            guard filtering else { results = nil; return }
            let t = String(text.prefix(40)), m = month, g = group, md = mode, n = onlyNotSpends
            results = await model.read { $0.search(text: t, yearMonth: m, group: g, modeLabel: md, onlyNotSpends: n) }
        }
    }

    // MARK: - Filters

    private var filters: some View {
        ChipRow {
            menuChip(label: label(month, in: model.monthOptions, empty: "Any month"), selected: !month.isEmpty,
                     anyLabel: "Any month", options: model.monthOptions) { month = $0 }
            menuChip(label: label(group, in: model.groupOptions, empty: "Any category"), selected: !group.isEmpty,
                     anyLabel: "Any category", options: model.groupOptions) { group = $0 }
            menuChip(label: mode.isEmpty ? "Paid with" : mode, selected: !mode.isEmpty,
                     anyLabel: "Any method", options: model.modeOptions) { mode = $0 }
            Chip(label: "Not a spend", selected: onlyNotSpends) { onlyNotSpends.toggle() }
            if filtering {
                Button("Clear") { text = ""; month = ""; group = ""; mode = ""; onlyNotSpends = false }
                    .font(.subheadline.weight(.semibold))
            }
        }
    }

    private func label(_ key: String, in options: [UiOption], empty: String) -> String {
        options.first { $0.key == key }?.label ?? empty
    }

    private func menuChip(label: String, selected: Bool, anyLabel: String, options: [UiOption], pick: @escaping (String) -> Void) -> some View {
        Menu {
            Button(anyLabel) { pick("") }
            ForEach(options, id: \.key) { o in Button(o.label) { pick(o.key) } }
        } label: {
            HStack(spacing: 4) {
                Text(label).lineLimit(1)
                Image(systemName: "chevron.down").font(.caption2)
            }
            .font(.subheadline)
            .padding(.horizontal, 12).padding(.vertical, 7)
            .foregroundStyle(selected ? Theme.accent : .primary)
            .background(selected ? Theme.accent.opacity(0.15) : Theme.field, in: Capsule())
            .overlay(Capsule().stroke(selected ? Theme.accent : .clear, lineWidth: 1))
        }
    }

    // MARK: - Search results

    @ViewBuilder private var searchResults: some View {
        if let r = results {
            Text(r.title).font(.subheadline.weight(.bold))
            if r.rows.isEmpty {
                Hint(text: "Nothing matches. Try fewer words or clear a filter.")
            }
            ForEach(r.rows, id: \.id) { t in
                NavigationLink(value: t.id) {
                    Card { TxnRow(row: t, subtitle: "\(t.day) · \(t.source)") }
                }
                .buttonStyle(.plain)
            }
        } else {
            ProgressView().frame(maxWidth: .infinity)
        }
    }

    // MARK: - Review + all entries

    @ViewBuilder private func list(_ a: UiActivity) -> some View {
        if a.reviewCount > 0 {
            Text(a.reviewTitle).font(.subheadline.weight(.bold)).foregroundStyle(Theme.saffron)
            if !a.receivedGroup.isEmpty { ReceivedGroupCard(rows: a.receivedGroup) }
            if !a.noPayeeGroup.isEmpty { NoPayeeGroupCard(rows: a.noPayeeGroup, quick: a.quick) }
            ForEach(a.cards, id: \.txn.id) { ReviewCard(card: $0) }
        }
        if let older = a.olderText {
            Card(fill: Color(uiColor: .tertiarySystemGroupedBackground)) {
                CardTitle(text: older)
                Hint(text: "Mostly from the first SMS import. They are already counted in your totals; ones without a category show as Uncategorised. New spends at the same shops will be asked about as they happen.")
                Button("Mark older ones as reviewed") { model.perform { $0.acceptOlder(nowMillis: AppModel.now) } }
                    .buttonStyle(.bordered)
            }
        }
        if a.days.isEmpty && a.reviewCount == 0 {
            Card { Hint(text: "Nothing here yet. Tap + to add a spend.") }
        }
        ForEach(a.days, id: \.label) { day in
            Text(day.label).font(.footnote.weight(.semibold)).foregroundStyle(.secondary).padding(.top, 8)
            Card {
                ForEach(day.rows, id: \.id) { t in
                    NavigationLink(value: t.id) { TxnRow(row: t) }.buttonStyle(.plain)
                }
            }
        }
    }
}
