import SwiftUI
import KuberLekhCore
import CoreImage.CIFilterBuiltins

/// Opens a person's page inside the Split tab (transaction ids are plain Strings).
struct PersonRef: Hashable { let id: String }

/// Split with friends, fully offline (same as Android). KuberLekh keeps your side of the hisaab;
/// friends get a text summary from the share sheet.
struct SplitView: View {
    @EnvironmentObject private var model: AppModel
    @State private var data: UiPeople?
    @State private var addingPerson = false
    @State private var paidForMe = false

    var body: some View {
        List {
            if let data { content(data) } else { ProgressView() }
        }
        .navigationTitle("Split")
        .task(id: model.version) { data = await model.read { $0.split.people(nowMillis: AppModel.now) } ?? nil }
        .navigationDestination(for: PersonRef.self) { PersonView(id: $0.id) }
        .navigationDestination(for: String.self) { DetailView(id: $0) }
        .sheet(isPresented: $addingPerson) {
            PersonNameSheet(title: "Add a person", initial: "") { name in
                await model.change { $0.split.addPerson(name: name, nowMillis: AppModel.now) }.map { !$0.isEmpty } ?? false
            }
            .environmentObject(model)
        }
        .sheet(isPresented: $paidForMe) {
            PaidForMeSheet(people: data?.people ?? []).environmentObject(model)
        }
        // The only split file picker: two importers in one screen stack can clash, so the person page
        // asks for this one (model.splitImportRequested) instead of having its own.
        .fileImporter(isPresented: $model.splitImportRequested, allowedContentTypes: [.item]) { result in
            if case .success(let url) = result { model.importSplitUpdate(url) }
        }
    }

    @ViewBuilder private func content(_ data: UiPeople) -> some View {
        Section {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Owed to you").font(.caption).foregroundStyle(.secondary)
                    Text(data.owedToYou).font(.title2.weight(.heavy)).foregroundStyle(Theme.good)
                }
                Spacer()
                VStack(alignment: .trailing, spacing: 2) {
                    Text("You owe").font(.caption).foregroundStyle(.secondary)
                    Text(data.youOwe).font(.title2.weight(.heavy))
                }
            }
        } footer: {
            Text("Works without internet. Split any spend from its page; your share is what counts in your totals.")
        }

        ForEach(data.questions, id: \.paymentId) { q in
            Section { SettleQuestionRow(q: q) }
        }

        Section {
            Button { addingPerson = true } label: { Label("Add person", systemImage: "person.badge.plus") }
            if !data.isEmpty {
                Button { paidForMe = true } label: { Label("Someone paid for me", systemImage: "indianrupeesign.circle") }
                Button { model.splitImportRequested = true } label: { Label("Import a friend's update", systemImage: "square.and.arrow.down") }
            }
        }

        if data.isEmpty {
            Section {
                Hint(text: "Add the people you share costs with. Then open any spend and tap \"Split this spend\". When they pay you back by UPI, KuberLekh asks if that payment settles it.")
            }
        } else {
            Section("People") {
                ForEach(data.people, id: \.id) { p in
                    NavigationLink(value: PersonRef(id: p.id)) { PersonRow(p: p) }
                }
            }
        }
    }
}

struct PersonAvatar: View {
    let letter: String
    var size: CGFloat = 36
    var body: some View {
        Text(letter)
            .font(.system(size: size * 0.42, weight: .bold))
            .foregroundStyle(Theme.accent)
            .frame(width: size, height: size)
            .background(Theme.accent.opacity(0.14), in: Circle())
            .accessibilityHidden(true)
    }
}

private struct PersonRow: View {
    let p: UiPerson
    var body: some View {
        HStack(spacing: 12) {
            PersonAvatar(letter: p.letter)
            VStack(alignment: .leading, spacing: 2) {
                Text(p.name).font(.body.weight(.semibold))
                if !p.last.isEmpty { Text(p.last).font(.caption).foregroundStyle(.secondary) }
            }
            Spacer()
            VStack(alignment: .trailing, spacing: 2) {
                if !p.amount.isEmpty { Text(p.amount).font(.body.weight(.bold)).foregroundStyle(Theme.tone(p.tone)) }
                Text(p.status).font(.caption2).foregroundStyle(Theme.tone(p.tone))
            }
        }
    }
}

/// "₹400 came in on 23 Dec" → "Paid back by Rahul" / "No". Only the amount matched, so the user decides.
private struct SettleQuestionRow: View {
    @EnvironmentObject private var model: AppModel
    let q: UiSettleQuestion

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(q.title).font(.subheadline.weight(.bold))
            Text(q.theyPaid ? "Is this someone paying you back?" : "Is this you paying someone back?").font(.footnote)
            FlowLayout {
                ForEach(q.people, id: \.key) { o in
                    Button(o.label) {
                        let pay = q.paymentId, person = o.key
                        model.perform { _ = $0.split.settleWithPayment(paymentId: pay, personId: person, nowMillis: AppModel.now) }
                    }
                    .buttonStyle(.borderedProminent)
                }
                Button("No") {
                    let pay = q.paymentId
                    model.perform { $0.split.notASettle(paymentId: pay) }
                }
                .buttonStyle(.bordered)
            }
        }
        .padding(.vertical, 4)
        .listRowBackground(Theme.saffronSoft)
    }
}

/// A person's page: balance, settle up, send summary, and every row.
struct PersonView: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    let id: String
    @State private var d: UiPersonDetail?
    @State private var shareText = ""
    @State private var loaded = false
    @State private var settling = false
    @State private var renaming = false

    var body: some View {
        Group {
            if let d { list(d) } else { ProgressView() }
        }
        .navigationTitle(d?.person.name ?? "")
        .navigationBarTitleDisplayMode(.inline)
        .task(id: model.version) { await load() }
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Menu {
                    Button("Rename") { renaming = true }
                    if d?.canRemovePerson == true {
                        Button("Remove", role: .destructive) {
                            let pid = id
                            model.perform { _ = $0.split.removePerson(id: pid) }
                            dismiss()
                        }
                    }
                } label: { Image(systemName: "ellipsis.circle") }
            }
        }
        .sheet(isPresented: $renaming) {
            PersonNameSheet(title: "Rename", initial: d?.person.name ?? "") { name in
                let pid = id
                return await model.change { $0.split.renamePerson(id: pid, name: name) } ?? false
            }
            .environmentObject(model)
        }
        .sheet(isPresented: $settling) {
            if let d { SettleSheet(d: d).environmentObject(model) }
        }
    }

    private func load() async {
        let pid = id
        let fresh = await model.read { $0.split.person(id: pid) } ?? nil
        guard let fresh else { if loaded { dismiss() }; return }
        shareText = await model.read { $0.split.shareText(personId: pid) } ?? ""
        d = fresh
        loaded = true
    }

    private func list(_ d: UiPersonDetail) -> some View {
        List {
            Section {
                HStack(spacing: 12) {
                    PersonAvatar(letter: d.person.letter, size: 44)
                    Text(d.person.name).font(.headline)
                    Spacer()
                    VStack(alignment: .trailing, spacing: 2) {
                        if !d.person.amount.isEmpty {
                            Text(d.person.amount).font(.title2.weight(.heavy)).foregroundStyle(Theme.tone(d.person.tone))
                        }
                        Text(d.person.status).font(.caption).foregroundStyle(Theme.tone(d.person.tone))
                    }
                }
                HStack(spacing: 10) {
                    if !d.settleAmountText.isEmpty {
                        Button("Settle up") { settling = true }.buttonStyle(.borderedProminent)
                    }
                    if !shareText.isEmpty {
                        ShareLink(item: shareText) { Label("Send summary", systemImage: "square.and.arrow.up") }
                            .buttonStyle(.bordered)
                            .simultaneousGesture(TapGesture().onEnded { model.log("split", "summary_shared") })
                    }
                }
            }
            SyncSection(d: d)
            if d.rows.isEmpty {
                Section { Hint(text: "Nothing yet. Open a spend and tap \"Split this spend\", or use \"Someone paid for me\".") }
            } else {
                Section("Hisaab") {
                    ForEach(d.rows, id: \.id) { r in row(r) }
                }
            }
        }
    }

    @ViewBuilder private func row(_ r: UiDueRow) -> some View {
        let line = HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(r.title).font(.subheadline.weight(.semibold))
                Text(r.day).font(.caption).foregroundStyle(.secondary)
            }
            Spacer()
            Text(r.amount).font(.body.weight(.bold)).foregroundStyle(Theme.tone(r.tone))
        }
        Group {
            if r.transactionId.isEmpty { line } else { NavigationLink(value: r.transactionId) { line } }
        }
        .swipeActions {
            if r.canRemove {
                Button("Remove", role: .destructive) {
                    let rid = r.id
                    model.perform { _ = $0.split.removeRow(dueId: rid, nowMillis: AppModel.now) }
                }
            }
        }
    }
}

/// Add or rename a person. [save] returns false if the name can't be used.
struct PersonNameSheet: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    let title: String
    let initial: String
    let save: (String) async -> Bool
    @State private var name = ""
    @State private var problem = ""

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Name", text: $name)
                        .textInputAutocapitalization(.words)
                        .onChange(of: name) { _, v in if v.count > 40 { name = String(v.prefix(40)) }; problem = "" }
                    if !problem.isEmpty { Hint(text: problem, color: Theme.bad) }
                } footer: { Text("Stays on this phone. Only the name you type, no phone number.") }
            }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("Save") { Task { await submit() } } }
            }
            .onAppear { name = initial }
        }
        .presentationDetents([.medium])
    }

    private func submit() async {
        if !initial.isEmpty && name.trimmingCharacters(in: .whitespaces) == initial { dismiss(); return }
        let n = name
        let p = await model.read { $0.split.nameProblem(name: n) } ?? ""
        if !p.isEmpty { problem = p; return }
        if await save(n) { dismiss() } else { problem = "Couldn't save this name." }
    }
}

/// "Rahul paid ₹300 for lunch": adds the spend and what you owe.
struct PaidForMeSheet: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    let people: [UiPerson]
    @State private var personId = ""
    @State private var amount = ""
    @State private var what = ""
    @State private var problem = ""

    var body: some View {
        NavigationStack {
            Form {
                Section("Who paid?") {
                    Picker("Person", selection: $personId) {
                        ForEach(people, id: \.id) { Text($0.name).tag($0.id) }
                    }
                }
                Section {
                    TextField("Amount (₹)", text: $amount)
                        .keyboardType(.decimalPad)
                        .onChange(of: amount) { _, v in
                            let clean = String(v.filter { $0.isNumber || $0 == "." }.prefix(11))
                            if clean != v { amount = clean }
                            problem = ""
                        }
                    TextField("For what (lunch, cab…)", text: $what)
                        .onChange(of: what) { _, v in if v.count > 40 { what = String(v.prefix(40)) } }
                    if !problem.isEmpty { Hint(text: problem, color: Theme.bad) }
                } footer: { Text("It's added to your spends, and to what you owe them.") }
            }
            .navigationTitle("Someone paid for me")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("Add") { Task { await add() } } }
            }
            .onAppear { if personId.isEmpty { personId = people.first?.id ?? "" } }
        }
    }

    private func add() async {
        let pid = personId, amt = amount, w = what
        let ok = await model.change {
            $0.split.addPaidForMe(personId: pid, amountText: amt, what: w, categoryId: "",
                                  occurredAtMillis: AppModel.now, nowMillis: AppModel.now)
        } ?? false
        if ok { dismiss() } else { problem = "Pick who paid and enter the amount." }
    }
}

/// Settle up by hand (cash, or a payment the app didn't see).
struct SettleSheet: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    let d: UiPersonDetail
    @State private var amount = ""
    @State private var problem = ""
    @State private var saving = false

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Amount (₹)", text: $amount)
                        .keyboardType(.decimalPad)
                        .onChange(of: amount) { _, v in
                            let clean = String(v.filter { $0.isNumber || $0 == "." }.prefix(11))
                            if clean != v { amount = clean }
                            problem = ""
                        }
                    if !problem.isEmpty { Hint(text: problem, color: Theme.bad) }
                } footer: {
                    Text("Paid by UPI? You don't need this: when the payment arrives in the app, KuberLekh asks if it settles \(d.person.name)'s share.")
                }
            }
            .navigationTitle(d.theyOwe ? "\(d.person.name) paid you back" : "You paid \(d.person.name) back")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("Settle") { Task { await settle() } }.disabled(saving) }
            }
            .onAppear { if amount.isEmpty { amount = d.settleAmountText } }
        }
        .presentationDetents([.medium])
    }

    private func settle() async {
        guard !saving else { return } // one cash payment is never saved twice
        saving = true
        let pid = d.person.id, amt = amount, theyPaid = d.theyOwe
        let p = await model.change { $0.split.settle(personId: pid, amountText: amt, theyPaid: theyPaid, nowMillis: AppModel.now) } ?? "Couldn't save. Try again."
        if p.isEmpty { dismiss() } else { problem = p; saving = false }
    }
}

/// Pick people, split equally or type each share; your share is the rest (same as Android).
struct SplitEditorSheet: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    let transactionId: String

    private struct Line: Identifiable {
        let id: String
        let name: String
        var selected: Bool
        var amount: String
    }

    @State private var editor: UiSplitEditor?
    @State private var lines: [Line] = []
    @State private var yours = ""
    @State private var newName = ""
    @State private var problem = ""

    var body: some View {
        NavigationStack {
            Group {
                if let editor { form(editor) } else { ProgressView() }
            }
            .navigationTitle("Split")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("Save") { Task { await save() } } }
            }
        }
        .task { await load() }
    }

    private func load() async {
        let tid = transactionId
        guard let e = await model.read({ $0.split.editor(transactionId: tid) }) ?? nil else { dismiss(); return }
        editor = e
        lines = e.shares.map { Line(id: $0.personId, name: $0.name, selected: $0.selected, amount: $0.amountText) }
        await refreshYours()
    }

    private func form(_ e: UiSplitEditor) -> some View {
        Form {
            Section {
                ForEach($lines) { $line in
                    HStack {
                        Toggle(line.name, isOn: $line.selected)
                            .toggleStyle(CheckToggle())
                            .onChange(of: line.selected) { _, on in
                                if !on { line.amount = "" }
                                Task { await splitEqually() }
                            }
                        if line.selected {
                            TextField("₹", text: $line.amount)
                                .keyboardType(.decimalPad)
                                .multilineTextAlignment(.trailing)
                                .frame(width: 110)
                                .onChange(of: line.amount) { _, v in
                                    let clean = String(v.filter { $0.isNumber || $0 == "." }.prefix(11))
                                    if clean != v { line.amount = clean }
                                    problem = ""
                                    Task { await refreshYours() }
                                }
                        }
                    }
                }
                HStack {
                    TextField("Add a person", text: $newName)
                        .textInputAutocapitalization(.words)
                        .onChange(of: newName) { _, v in if v.count > 40 { newName = String(v.prefix(40)) }; problem = "" }
                    Button("Add") { Task { await addPerson() } }.disabled(newName.trimmingCharacters(in: .whitespaces).isEmpty)
                }
            } header: {
                Text("\(e.title) · total \(e.total)")
            } footer: {
                Text("Tick who shares it; you paid.")
            }
            Section {
                if lines.filter(\.selected).count > 1 {
                    Button("Split equally") { Task { await splitEqually() } }
                }
                Text(yours).font(.headline).foregroundStyle(yours.hasPrefix("Your share") ? Color.primary : Theme.bad)
                if !problem.isEmpty { Hint(text: problem, color: Theme.bad) }
            }
            if e.isSplit {
                Section {
                    Button("Remove split", role: .destructive) {
                        let tid = transactionId
                        model.perform { _ = $0.split.save(transactionId: tid, personIds: [], amountTexts: [], nowMillis: AppModel.now) }
                        dismiss()
                    }
                }
            }
        }
    }

    private func refreshYours() async {
        guard let total = editor?.totalPaise else { return }
        let amounts = lines.filter(\.selected).map(\.amount)
        yours = await model.read { $0.split.yourShareText(totalPaise: total, amountTexts: amounts) } ?? ""
    }

    private func splitEqually() async {
        guard let total = editor?.totalPaise else { return }
        let idx = lines.indices.filter { lines[$0].selected }
        let count = Int32(idx.count)
        let eq = await model.read { $0.split.equalShares(totalPaise: total, others: count) } ?? []
        for (k, i) in idx.enumerated() where k < eq.count { lines[i].amount = eq[k] }
        await refreshYours()
    }

    private func addPerson() async {
        let n = newName
        let p = await model.read { $0.split.nameProblem(name: n) } ?? ""
        if !p.isEmpty { problem = p; return }
        let id = await model.change { $0.split.addPerson(name: n, nowMillis: AppModel.now) } ?? ""
        guard !id.isEmpty else { return }
        lines.append(Line(id: id, name: n.trimmingCharacters(in: .whitespaces), selected: true, amount: ""))
        newName = ""
        await splitEqually()
    }

    private func save() async {
        let tid = transactionId
        let chosen = lines.filter(\.selected)
        let ids = chosen.map(\.id), amounts = chosen.map(\.amount)
        let p = await model.change { $0.split.save(transactionId: tid, personIds: ids, amountTexts: amounts, nowMillis: AppModel.now) } ?? ""
        if p.isEmpty { dismiss() } else { problem = p }
    }
}

/// A checkbox-style toggle for the split editor rows.
private struct CheckToggle: ToggleStyle {
    func makeBody(configuration: Configuration) -> some View {
        Button { configuration.isOn.toggle() } label: {
            HStack(spacing: 10) {
                Image(systemName: configuration.isOn ? "checkmark.circle.fill" : "circle")
                    .foregroundStyle(configuration.isOn ? Theme.accent : .secondary)
                configuration.label.foregroundStyle(.primary)
            }
        }
        .buttonStyle(.plain)
    }
}

/// Pair with this friend's phone and swap encrypted update files; no internet (same as Android).
private struct SyncSection: View {
    @EnvironmentObject private var model: AppModel
    let d: UiPersonDetail
    @State private var code: PairCode?
    @State private var entering = false
    @State private var confirmNewCode = false
    @State private var shareURL: ShareItem?

    var body: some View {
        Section {
            // Presentations sit on this one row: on a Section they'd be copied onto every row.
            Text(d.syncText).font(.footnote).foregroundStyle(.secondary)
                .sheet(item: $code) { c in PairCodeSheet(name: d.person.name, code: c.code, qrText: c.qr) }
                .alert("Pair again?", isPresented: $confirmNewCode) {
                    Button("New code") { Task { await showCode() } }
                    Button("Cancel", role: .cancel) {}
                } message: { Text("\(d.person.name)'s phone will need the new code before your updates open there.") }
                .sheet(isPresented: $entering) { EnterCodeSheet(d: d).environmentObject(model) }
                .sheet(item: $shareURL) { ShareSheet(items: [$0.url]) }
            if !d.paired {
                Hint(text: "No internet needed. Pair once: one phone shows a code, the other types it on your name. Then send each other an update file with AirDrop, WhatsApp or Quick Share; only \(d.person.name)'s phone can open it.")
                Button("Show my code") { Task { await showCode() } }
                Button("Enter their code") { entering = true }
            } else {
                Button { Task { await send() } } label: { Label("Send update", systemImage: "square.and.arrow.up") }
                Button { model.splitImportRequested = true } label: { Label("Import update", systemImage: "square.and.arrow.down") }
                Button("Pair again") { confirmNewCode = true }
                Button("Stop syncing", role: .destructive) {
                    let pid = d.person.id
                    model.perform { $0.split.unpair(personId: pid) }
                }
            }
        } header: { Text("Sync with \(d.person.name)'s phone") }
    }

    private func showCode() async {
        let c = await model.splitPairCode(d.person.id)
        guard !c.isEmpty else { return }
        let qr = await model.read { $0.split.pairQrText(code: c) } ?? c
        code = PairCode(code: c, qr: qr)
    }

    private func send() async {
        if let url = await model.splitUpdateFile(d.person.id) { shareURL = ShareItem(url: url) }
    }
}

private struct ShareItem: Identifiable {
    let url: URL
    var id: String { url.path }
}

/// The system share sheet for a file (AirDrop, WhatsApp, Files…).
private struct ShareSheet: UIViewControllerRepresentable {
    let items: [Any]
    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }
    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}

/// Type the code shown on the friend's phone.
private struct EnterCodeSheet: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    let d: UiPersonDetail
    @State private var code = ""
    @State private var problem = ""
    @State private var scanning = false

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("20 letters and numbers", text: $code)
                        .textInputAutocapitalization(.characters)
                        .autocorrectionDisabled()
                        .font(.body.monospaced())
                        .onChange(of: code) { _, v in if v.count > 60 { code = String(v.prefix(60)) }; problem = "" }
                    if !problem.isEmpty { Hint(text: problem, color: Theme.bad) }
                } footer: { Text("Open \(d.person.name)'s KuberLekh → Split → your name → Show my code.") }
                Section {
                    Button { scanning = true } label: { Label("Scan QR code", systemImage: "qrcode.viewfinder") }
                }
            }
            .sheet(isPresented: $scanning) {
                QRScannerSheet { text in
                    scanning = false
                    code = text
                    Task { await pair() }
                }
            }
            .navigationTitle("Code from \(d.person.name)")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) { Button("Pair") { Task { await pair() } } }
            }
        }
        .presentationDetents([.medium])
    }

    private func pair() async {
        let p = await model.splitEnterCode(d.person.id, code)
        if p.isEmpty { dismiss() } else { problem = p }
    }
}

private struct PairCode: Identifiable {
    let code: String
    let qr: String
    var id: String { code }
}

/// The pairing code: a QR code to scan and the same code as text.
private struct PairCodeSheet: View {
    @Environment(\.dismiss) private var dismiss
    let name: String
    let code: String
    let qrText: String

    var body: some View {
        NavigationStack {
            VStack(spacing: 18) {
                if let image = Self.qrImage(qrText) {
                    Image(uiImage: image).interpolation(.none).resizable().scaledToFit()
                        .frame(width: 240, height: 240)
                        .accessibilityLabel("Pairing QR code")
                }
                Text(code).font(.title2.monospaced().weight(.bold)).textSelection(.enabled)
                Text("On \(name)'s phone: KuberLekh → Split → your name → Enter their code → Scan QR code (or type it). Show it in person; anyone with this code can open your updates.")
                    .font(.footnote).foregroundStyle(.secondary).multilineTextAlignment(.center)
                Spacer()
            }
            .padding(24)
            .navigationTitle("Your pairing code")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }
    }

    /// Drawn on the phone with Core Image; nothing leaves it.
    static func qrImage(_ text: String) -> UIImage? {
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(text.utf8)
        filter.correctionLevel = "M"
        guard let output = filter.outputImage?.transformed(by: CGAffineTransform(scaleX: 10, y: 10)),
              let cg = CIContext().createCGImage(output, from: output.extent) else { return nil }
        return UIImage(cgImage: cg)
    }
}
