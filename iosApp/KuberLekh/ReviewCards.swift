import SwiftUI
import KuberLekhCore

/// One To review card: pick a category (remembered for the payee), Keep / Delete money received,
/// or Keep both / Merge a possible duplicate.
struct ReviewCard: View {
    @EnvironmentObject private var model: AppModel
    let card: UiReviewCard
    @State private var showAll = false

    var body: some View {
        Card {
            header(card.txn)
            Text(card.txn.source).font(.caption).foregroundStyle(.secondary)
            actions(card.txn)
        }
    }

    private func header(_ t: UiTxn) -> some View {
        NavigationLink(value: t.id) {
            HStack(spacing: 12) {
                Avatar(letter: t.letter, group: t.group, color: t.color)
                VStack(alignment: .leading, spacing: 2) {
                    Text(t.title).font(.body.weight(.semibold)).lineLimit(1)
                    Text(t.day + " · " + t.time).font(.caption).foregroundStyle(.secondary)
                }
                Spacer()
                Text(t.amount).font(.headline)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    @ViewBuilder private func actions(_ t: UiTxn) -> some View {
        if card.kind == "received" {
            received(t)
        } else if card.kind == "duplicate" {
            duplicate(t)
        } else {
            category(t)
        }
    }

    /// Money someone sent you: no category needed, just keep it or delete it (Undo below).
    @ViewBuilder private func received(_ t: UiTxn) -> some View {
        Hint(text: card.reason, color: Theme.saffron)
        MoneyInChips(selected: t.categoryId) { keep(t.id, $0) }
        HStack(spacing: 8) {
            Button("Delete") { run { $0.delete(id: t.id) } }
                .buttonStyle(.bordered).frame(maxWidth: .infinity)
            Button("Keep") { keep(t.id, "") }
                .buttonStyle(.borderedProminent).frame(maxWidth: .infinity)
        }
    }

    @ViewBuilder private func duplicate(_ t: UiTxn) -> some View {
        categoryLine(t)
        Hint(text: card.reason, color: Theme.saffron)
        HStack(spacing: 8) {
            Button("Keep both") { run { $0.confirm(id: t.id) } }
                .buttonStyle(.bordered).frame(maxWidth: .infinity)
            Button("Merge") { run { $0.mergeDuplicate(id: t.id) } }
                .buttonStyle(.borderedProminent).frame(maxWidth: .infinity)
        }
    }

    @ViewBuilder private func category(_ t: UiTxn) -> some View {
        categoryLine(t)
        Hint(text: card.reason, color: Theme.saffron)
        if showAll {
            CategoryPicker(categories: model.spendCategories, selected: nil, moneyIn: false) { pick(t.id, $0) }
        } else {
            quickChips(t)
        }
        HStack {
            Button("Not a spend") { run { $0.ignore(id: t.id) } }
            Spacer()
            if card.hasCategory {
                Button("Confirm") { run { $0.confirm(id: t.id) } }.buttonStyle(.borderedProminent)
            }
        }
        .font(.subheadline.weight(.semibold))
    }

    private func quickChips(_ t: UiTxn) -> some View {
        ChipRow {
            ForEach(card.quick, id: \.id) { c in
                Chip(label: c.label, selected: c.id == t.categoryId, dot: Theme.category(group: c.group, color: c.color)) { pick(t.id, c.id) }
            }
            Chip(label: "More…") { showAll = true }
        }
    }

    private func categoryLine(_ t: UiTxn) -> some View {
        HStack(spacing: 8) {
            Dot(color: Theme.category(group: t.group, color: t.color))
            Text(t.categoryName).font(.subheadline.weight(.medium))
        }
    }

    private func run(_ work: @escaping (UiCore) -> Void) { model.perform(work) }
    private func pick(_ id: String, _ category: String) { run { $0.confirmWithCategory(id: id, categoryId: category) } }
    private func keep(_ id: String, _ category: String) { run { $0.keepReceived(id: id, categoryId: category) } }
}

/// Bank SMS that don't say who was paid: one card with a short row each. Nothing is guessed.
struct NoPayeeGroupCard: View {
    @EnvironmentObject private var model: AppModel
    let rows: [UiTxn]
    let quick: [UiCategory]
    @State private var open: String?

    var body: some View {
        Card {
            CardTitle(text: "\(rows.count) payments without a name")
            Hint(text: "The bank SMS doesn't say who was paid. Tap one to pick what it was for (› opens its details), or leave them uncategorised. They're counted as spending either way.",
                 color: Theme.saffron)
            ForEach(rows, id: \.id) { t in rowView(t) }
            Button("Leave all uncategorised", action: leaveAll)
                .buttonStyle(.bordered).frame(maxWidth: .infinity)
        }
    }

    @ViewBuilder private func rowView(_ t: UiTxn) -> some View {
        Divider()
        HStack {
            Button { toggle(t.id) } label: { rowLabel(t) }.buttonStyle(.plain)
            DetailsChevron(id: t.id)
        }
        if open == t.id { choices(t) }
    }

    private func rowLabel(_ t: UiTxn) -> some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(t.day + " · " + t.time).font(.subheadline)
                Text(t.source).font(.caption2).foregroundStyle(.secondary).lineLimit(1)
            }
            Spacer()
            Text(t.amount).font(.body.weight(.semibold))
        }
        .contentShape(Rectangle())
    }

    private func choices(_ t: UiTxn) -> some View {
        ChipRow {
            ForEach(quick, id: \.id) { c in
                Chip(label: c.label, dot: Theme.category(group: c.group, color: c.color)) { pick(t.id, c.id) }
            }
            NavigationLink(value: t.id) { PillText(text: "All categories & details") }.buttonStyle(.plain)
            Chip(label: "Not a spend") { notSpend(t.id) }
        }
    }

    private func toggle(_ id: String) { withAnimation { open = open == id ? nil : id } }

    private func pick(_ id: String, _ category: String) {
        open = nil
        model.perform { $0.confirmWithCategory(id: id, categoryId: category) }
    }

    private func notSpend(_ id: String) {
        open = nil
        model.perform { $0.ignore(id: id) }
    }

    private func leaveAll() {
        let ids: [String] = rows.map { $0.id }
        model.perform { $0.confirmAll(ids: ids) }
    }
}

/// Several "money received" cards in one: Keep / Delete per row, or Keep all (learns each payer).
struct ReceivedGroupCard: View {
    @EnvironmentObject private var model: AppModel
    let rows: [UiTxn]
    @State private var open: String?

    var body: some View {
        Card {
            CardTitle(text: "\(rows.count) money received")
            Hint(text: "Never counted as spending. Tap one to pick what it was (salary, from friends…), or just Keep. Once you keep money from someone, their next payments are kept automatically.",
                 color: Theme.saffron)
            ForEach(rows, id: \.id) { t in rowView(t) }
            Button("Keep all", action: keepAll)
                .buttonStyle(.bordered).frame(maxWidth: .infinity)
        }
    }

    @ViewBuilder private func rowView(_ t: UiTxn) -> some View {
        Divider()
        HStack(spacing: 10) {
            Button { toggle(t.id) } label: { rowLabel(t) }.buttonStyle(.plain)
            Text(t.amount).font(.subheadline.weight(.semibold)).foregroundStyle(Theme.good)
            DetailsChevron(id: t.id)
        }
        HStack(spacing: 16) {
            Spacer()
            Button("Delete") { delete(t.id) }
            Button("Keep") { keep(t.id, "") }
        }
        .font(.subheadline.weight(.semibold))
        .buttonStyle(.borderless)
        if open == t.id {
            MoneyInChips(selected: t.categoryId) { keep(t.id, $0) }
        }
    }

    private func rowLabel(_ t: UiTxn) -> some View {
        let who: String = t.title == "Unknown payee" ? "Someone" : t.title
        return VStack(alignment: .leading, spacing: 2) {
            Text(who).font(.subheadline).lineLimit(1)
            Text(t.day + " · " + t.source).font(.caption2).foregroundStyle(.secondary).lineLimit(1)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .contentShape(Rectangle())
    }

    private func toggle(_ id: String) { withAnimation { open = open == id ? nil : id } }

    private func keep(_ id: String, _ category: String) {
        open = nil
        model.perform { $0.keepReceived(id: id, categoryId: category) }
    }

    private func delete(_ id: String) { model.perform { $0.delete(id: id) } }

    private func keepAll() {
        let ids: [String] = rows.map { $0.id }
        model.perform { $0.keepAll(ids: ids) }
    }
}

/// "›" at the end of a row: opens the transaction page (tapping the row shows quick choices).
struct DetailsChevron: View {
    let id: String
    var body: some View {
        NavigationLink(value: id) {
            Image(systemName: "chevron.right").foregroundStyle(.secondary).padding(.leading, 4)
        }
        .accessibilityLabel("Open details")
    }
}

/// Text styled like a chip, for links inside chip rows.
struct PillText: View {
    let text: String
    var body: some View {
        Text(text).font(.subheadline)
            .padding(.horizontal, 12).padding(.vertical, 7)
            .background(Theme.field, in: Capsule())
    }
}

/// One-tap "Money in" categories (salary, from friends…); picking one keeps it and learns the payer.
struct MoneyInChips: View {
    @EnvironmentObject private var model: AppModel
    let selected: String?
    let pick: (String) -> Void

    var body: some View {
        ChipRow {
            ForEach(model.moneyInCategories, id: \.id) { c in
                Chip(label: c.label, selected: c.id == selected, dot: Theme.category(group: c.group, color: c.color)) { pick(c.id) }
            }
        }
    }
}

/// Every category as wrapping chips, plus "+ New category".
struct CategoryPicker: View {
    @EnvironmentObject private var model: AppModel
    let categories: [UiCategory]
    let selected: String?
    let moneyIn: Bool
    let pick: (String) -> Void
    @State private var creating = false

    var body: some View {
        FlowLayout(spacing: 6) {
            ForEach(categories, id: \.id) { c in
                Chip(label: c.label, selected: c.id == selected, dot: Theme.category(group: c.group, color: c.color)) { pick(c.id) }
            }
            Chip(label: "+ New category") { creating = true }
        }
        .sheet(isPresented: $creating) {
            NewCategorySheet(moneyIn: moneyIn) { pick($0) }.environmentObject(model)
        }
    }
}
