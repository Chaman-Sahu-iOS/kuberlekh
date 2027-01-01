import SwiftUI
import KuberLekhCore

/// One transaction: everything known about it, and the fixes a user needs: rename the payee
/// (optionally for all payments to them), change category, add a note, fix amount/date of entries
/// you added, mark "not a spend", or delete.
struct DetailView: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    let id: String

    @State private var d: UiDetail?
    @State private var loaded = false
    // Edits
    @State private var name = ""
    @State private var rememberName = true
    @State private var categoryId: String?
    @State private var note = ""
    @State private var amountText = ""
    @State private var when = Date()
    @State private var showAll = false
    @State private var confirmDelete = false
    @State private var creating = false
    @State private var split: UiSplitInfo?
    @State private var splitting = false

    var body: some View {
        Group {
            if let d { form(d) } else { ProgressView() }
        }
        .navigationTitle("Details")
        .navigationBarTitleDisplayMode(.inline)
        .task(id: model.version) { await load() }
        .alert("Delete this entry?", isPresented: $confirmDelete) {
            Button("Delete", role: .destructive) {
                model.perform { $0.delete(id: id) }
                dismiss()
            }
            Button("Cancel", role: .cancel) {}
        } message: { Text(d?.deleteMessage ?? "") }
    }

    private func load() async {
        let fresh = await model.read { $0.detail(id: id, nowMillis: AppModel.now) }
        guard let fresh = fresh ?? nil else {
            if loaded { dismiss() } // deleted, or wiped with "Delete all data"
            return
        }
        // Fill the fields the first time, and when the type changes (spend ↔ money-in categories).
        if !loaded || fresh.moneyIn != d?.moneyIn {
            name = fresh.name
            categoryId = fresh.categoryId
            note = fresh.note
            amountText = fresh.amountText
            when = Date(timeIntervalSince1970: TimeInterval(fresh.occurredAtMillis) / 1000)
        }
        let tid = id
        split = await model.read { $0.split.info(transactionId: tid) } ?? nil
        d = fresh
        loaded = true
    }

    private func form(_ d: UiDetail) -> some View {
        Form {
            Section {
                TipCard(.detail).listRowInsets(EdgeInsets()).listRowBackground(Color.clear)
            }
            summary(d)
            if let split, split.canSplit || split.summary != nil { splitSection(split) }
            edits(d)
            if d.showCategory { categorySection(d) }
            Section {
                Button(action: save) { Text("Save").font(.headline).frame(maxWidth: .infinity) }
                    .buttonStyle(.borderedProminent)
                    .listRowInsets(EdgeInsets())
                    .listRowBackground(Color.clear)
            }
            actions(d)
        }
        .sheet(isPresented: $creating) {
            NewCategorySheet(moneyIn: d.moneyIn) { categoryId = $0 }.environmentObject(model)
        }
        .sheet(isPresented: $splitting) {
            SplitEditorSheet(transactionId: id).environmentObject(model)
        }
    }

    /// Who shares this spend, and the button to split it (presentation lives on the Form).
    private func splitSection(_ s: UiSplitInfo) -> some View {
        Section {
            if let summary = s.summary { Text(summary).font(.subheadline) }
            if s.canSplit {
                Button(s.summary == nil ? "Split this spend" : "Change split") { splitting = true }
            }
        } header: { Text("Split with friends") }
    }

    private func summary(_ d: UiDetail) -> some View {
        Section {
            HStack(spacing: 12) {
                Avatar(letter: d.letter, group: groupOf(categoryId) ?? d.group, size: 44, color: colorOf(categoryId))
                VStack(alignment: .leading, spacing: 2) {
                    Text(d.title).font(.headline)
                    Text(d.dayTime).font(.caption).foregroundStyle(.secondary)
                }
                Spacer()
                Text(d.amount).font(.title2.weight(.heavy)).foregroundStyle(Theme.tone(d.tone))
            }
            ForEach(d.lines, id: \.label) { line in
                LabeledContent(line.label) { Text(line.value).multilineTextAlignment(.trailing) }
                    .font(.footnote)
            }
            if let refund = d.refundNote { Hint(text: refund, color: Theme.good) }
        } header: {
            HStack { Spacer(); Text(d.status).foregroundStyle(Theme.saffron) }
        }
    }

    private func edits(_ d: UiDetail) -> some View {
        Section {
            TextField("Paid to", text: $name)
                .textInputAutocapitalization(.words)
                .onChange(of: name) { _, v in if v.count > 40 { name = String(v.prefix(40)) } }
            if showRememberToggle(d) {
                Toggle("Use this name for all payments to this payee", isOn: $rememberName).font(.footnote)
            }
            if d.manual { manualFields }
            TextField("Note (optional), e.g. Dad's medicines", text: $note, axis: .vertical)
                .textInputAutocapitalization(.sentences)
                .onChange(of: note) { _, v in if v.count > 80 { note = String(v.prefix(80)) } }
        } header: { Text("Paid to") }
    }

    private func showRememberToggle(_ d: UiDetail) -> Bool {
        let trimmed = name.trimmingCharacters(in: .whitespaces)
        return !d.manual && !trimmed.isEmpty && name != d.name
    }

    @ViewBuilder private var manualFields: some View {
        TextField("Amount (₹)", text: $amountText)
            .keyboardType(.decimalPad)
            .onChange(of: amountText) { _, v in
                let clean = String(v.filter { $0.isNumber || $0 == "." }.prefix(11))
                if clean != v { amountText = clean }
            }
        DatePicker("Date", selection: $when, in: ...Date(), displayedComponents: .date)
    }

    private func categorySection(_ d: UiDetail) -> some View {
        Section {
            FlowLayout(spacing: 6) {
                ForEach(categoryChoices(d), id: \.id) { c in
                    Chip(label: c.label, selected: categoryId == c.id, dot: Theme.category(group: c.group, color: c.color)) { categoryId = c.id }
                }
                if !d.moneyIn && !showAll {
                    Chip(label: "All categories") { showAll = true }
                } else {
                    Chip(label: "+ New category") { creating = true }
                }
            }
            .padding(.vertical, 4)
        } header: {
            Text(d.moneyIn ? "Money in category" : "Category")
        } footer: {
            if !d.categoryHint.isEmpty { Text(d.categoryHint) }
        }
    }

    private func actions(_ d: UiDetail) -> some View {
        Section {
            if !d.secondaryAction.isEmpty {
                Button(d.secondaryLabel) { secondary(d.secondaryAction) }
            }
            Button("Delete", role: .destructive) { confirmDelete = true }
        }
    }

    private func secondary(_ action: String) {
        model.perform { $0.secondaryAction(id: id, action: action) }
        if action == "notSpend" { dismiss() }
    }

    private func categoryChoices(_ d: UiDetail) -> [UiCategory] {
        if d.moneyIn { return model.moneyInCategories }
        if showAll { return model.spendCategories }
        var ids: [String] = []
        if let c = categoryId { ids.append(c) }
        for c in model.frequentCategories where !ids.contains(c.id) { ids.append(c.id) }
        let all = model.spendCategories
        return ids.prefix(8).compactMap { id in all.first { $0.id == id } }
    }

    private func groupOf(_ id: String?) -> String? {
        guard let id else { return nil }
        return (model.spendCategories + model.moneyInCategories).first { $0.id == id }?.group
    }

    private func colorOf(_ id: String?) -> String {
        guard let id else { return "" }
        return (model.spendCategories + model.moneyInCategories).first { $0.id == id }?.color ?? ""
    }

    private func save() {
        guard let d else { return }
        let n = name, c = categoryId ?? "", nt = note, a = d.manual ? amountText : ""
        let at: Int64 = d.manual ? Int64(when.timeIntervalSince1970 * 1000) : 0
        let remember = rememberName
        model.perform { $0.saveEdit(id: id, name: n, categoryId: c, note: nt, amountText: a, occurredAtMillis: at, rememberName: remember) }
        dismiss()
    }
}
