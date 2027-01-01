import SwiftUI
import KuberLekhCore

/// Keypad quick add, and "say or type it" ("200 sabzi cash").
///
/// Voice on iPhone is the keyboard's own dictation in the top box, so the app needs no microphone or
/// speech permission and never handles audio. The words only fill the fields: you still tap Save.
struct AddView: View {
    @EnvironmentObject private var model: AppModel

    @State private var amountText = ""
    @State private var note = ""
    @State private var categoryId: String?
    @State private var categoryPicked = false
    @State private var mode = "CASH"
    @State private var received = false
    @State private var said = ""
    @State private var heard: String?
    // When: nil = now. Forgot yesterday's auto? Pick Yesterday or any past date.
    @State private var dateMode = "today" // today | yesterday | picked
    @State private var picked = Date()
    @State private var showDatePicker = false
    @State private var creating = false
    @FocusState private var focus: Field?

    private enum Field { case said, note }
    private static let modes = [("CASH", "Cash"), ("UPI", "UPI"), ("CREDIT_CARD", "Card")]
    private static let keys = [["1", "2", "3"], ["4", "5", "6"], ["7", "8", "9"], [".", "0", "⌫"]]

    private var paise: Int64 { AmountKeypad.shared.toMoney(text: amountText)?.paise ?? 0 }

    private var categories: [UiCategory] {
        let list = received ? model.moneyInCategories : model.spendCategories
        guard let id = categoryId, let chosen = list.first(where: { $0.id == id }) else { return list }
        return [chosen] + list.filter { $0.id != id }
    }

    var body: some View {
        VStack(spacing: 8) {
            ScrollView { form }
                .scrollDismissesKeyboard(.interactively)
            keypad.padding(.horizontal, 16)
            saveButton
        }
        .pageBackground()
        .navigationTitle(received ? "Money received" : "Add a spend")
        .navigationBarTitleDisplayMode(.inline)
        .sheet(isPresented: $creating) {
            NewCategorySheet(moneyIn: received) { categoryId = $0; categoryPicked = true }.environmentObject(model)
        }
        .sheet(isPresented: $showDatePicker) { datePickerSheet }
    }

    // MARK: - Parts

    private var form: some View {
        VStack(alignment: .leading, spacing: 10) {
            TipCard(.add)
            sayBox
            kindAndMode
            amountLabel
            dateChips
            if let heard { Hint(text: "Heard: “\(heard)”") }
            noteField
            categoryRow
        }
        .padding(.horizontal, 16)
        .padding(.top, 8)
    }

    private var kindAndMode: some View {
        HStack(spacing: 6) {
            Chip(label: "− Spent", selected: !received) { setReceived(false) }
            Chip(label: "+ Received", selected: received) { setReceived(true) }
            Spacer()
            ForEach(Self.modes, id: \.0) { m in
                Chip(label: m.1, selected: mode == m.0) { mode = m.0 }
            }
        }
    }

    private var amountShown: String { amountText.isEmpty ? "0" : amountText }

    private var amountColor: Color {
        if paise == 0 { return .secondary }
        return received ? Theme.good : .primary
    }

    private var amountLabel: some View {
        let prefix = received ? "+ ₹ " : "₹ "
        return Text(prefix + amountShown)
            .font(.system(size: 40, weight: .heavy))
            .foregroundStyle(amountColor)
            .accessibilityLabel("Amount \(amountShown) rupees")
    }

    private var noteField: some View {
        let hint = received ? "From whom / what for? e.g. Papa, rent, salary" : "What for? e.g. sabzi, auto, chai"
        return TextField(hint, text: $note)
            .focused($focus, equals: .note)
            .textInputAutocapitalization(.sentences)
            .padding(12)
            .background(Theme.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            .onChange(of: note) { _, v in
                if v.count > 40 { note = String(v.prefix(40)) }
                suggestCategory()
            }
    }

    private var categoryRow: some View {
        ChipRow {
            ForEach(categories, id: \.id) { c in
                Chip(label: c.label, selected: categoryId == c.id, dot: Theme.category(group: c.group, color: c.color)) {
                    categoryId = categoryId == c.id ? nil : c.id
                    categoryPicked = true
                }
            }
            Chip(label: "+ New category") { creating = true }
        }
    }

    private var saveButton: some View {
        Button(action: save) {
            Text("Save").font(.headline).frame(maxWidth: .infinity).frame(height: 34)
        }
        .buttonStyle(.borderedProminent)
        .disabled(paise == 0)
        .padding(.horizontal, 16)
        .padding(.bottom, 8)
    }

    private var sayBox: some View {
        HStack(spacing: 8) {
            Image(systemName: "mic").foregroundStyle(.secondary)
            TextField("Say or type it: 200 sabzi cash", text: $said)
                .focused($focus, equals: .said)
                .submitLabel(.done)
                .onSubmit(applySaid)
            if !said.isEmpty {
                Button("Fill", action: applySaid).font(.subheadline.weight(.semibold))
            }
        }
        .padding(12)
        .background(Theme.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    private var pickedLabel: String {
        guard dateMode == "picked" else { return "📅 Pick date" }
        let day: String = picked.formatted(.dateTime.weekday(.abbreviated).day().month(.abbreviated))
        return "📅 " + day
    }

    private var dateChips: some View {
        HStack(spacing: 8) {
            Chip(label: "Today", selected: dateMode == "today") { dateMode = "today" }
            Chip(label: "Yesterday", selected: dateMode == "yesterday") { dateMode = "yesterday" }
            Chip(label: pickedLabel, selected: dateMode == "picked") { showDatePicker = true }
        }
    }

    private var datePickerSheet: some View {
        NavigationStack {
            DatePicker("Date", selection: $picked, in: ...Date(), displayedComponents: .date)
                .datePickerStyle(.graphical)
                .padding()
                .navigationTitle("When was it?")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Done") { dateMode = "picked"; showDatePicker = false }
                    }
                    ToolbarItem(placement: .cancellationAction) { Button("Cancel") { showDatePicker = false } }
                }
        }
        .presentationDetents([.medium, .large])
    }

    private var keypad: some View {
        VStack(spacing: 6) {
            ForEach(Self.keys, id: \.self) { row in
                HStack(spacing: 6) {
                    ForEach(row, id: \.self) { key in keyButton(key) }
                }
            }
        }
    }

    private func keyButton(_ key: String) -> some View {
        let spoken: String = key == "⌫" ? "Delete" : key
        return Button {
            amountText = AmountKeypad.shared.press(current: amountText, key: key)
        } label: {
            Text(key)
                .font(.title2.weight(.semibold))
                .frame(maxWidth: .infinity)
                .frame(height: 46)
                .background(Theme.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(spoken)
    }

    // MARK: - Actions

    private func setReceived(_ value: Bool) {
        guard received != value else { return }
        received = value
        categoryId = nil
        categoryPicked = false
    }

    /// Suggest a category from the words until the user picks one themselves.
    private func suggestCategory() {
        guard !categoryPicked, !received else { return }
        let text = note
        Task {
            if let e = await model.read({ $0.parseQuickEntry(text: text) }), note == text, !categoryPicked, !received {
                categoryId = e.categoryId
            }
        }
    }

    private func applySaid() {
        let text = said.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return }
        focus = nil
        Task {
            guard let e = await model.read({ $0.parseQuickEntry(text: text) }) else { return }
            heard = text
            said = ""
            if !e.amountText.isEmpty { amountText = e.amountText }
            if e.received && !received { setReceived(true) }
            if !e.note.isEmpty { note = e.note }
            if let c = e.categoryId, !received { categoryId = c; categoryPicked = false }
            mode = e.mode
        }
    }

    private func save() {
        guard paise > 0 else { return }
        let at: Int64
        switch dateMode {
        case "yesterday": at = AppModel.now - 86_400_000
        case "picked": at = min(Int64(picked.timeIntervalSince1970 * 1000), AppModel.now)
        default: at = AppModel.now
        }
        let p = paise, n = note, m = mode, c = categoryId ?? "", r = received
        model.perform { $0.addEntry(paise: p, note: n, mode: m, categoryId: c, received: r, occurredAtMillis: at) }
        amountText = ""; note = ""; categoryId = nil; categoryPicked = false; heard = nil
        dateMode = "today"; received = false; focus = nil
        model.tab = .home
    }
}
