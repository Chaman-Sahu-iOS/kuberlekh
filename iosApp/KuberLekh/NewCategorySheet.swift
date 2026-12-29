import SwiftUI
import KuberLekhCore

/// Name + group for your own category. The group decides the colour and where it shows in Insights.
struct NewCategorySheet: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    let moneyIn: Bool
    let created: (String) -> Void

    @State private var name = ""
    @State private var group: String
    @State private var problem = ""
    @State private var touched = false

    init(moneyIn: Bool, created: @escaping (String) -> Void) {
        self.moneyIn = moneyIn
        self.created = created
        _group = State(initialValue: moneyIn ? "income" : "other")
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("e.g. Pet care, Gym, Kids' school", text: $name)
                        .textInputAutocapitalization(.sentences)
                        .onChange(of: name) { _, v in
                            touched = true
                            if v.count > 35 { name = String(v.prefix(35)) }
                        }
                } header: { Text("Name") } footer: {
                    if touched && !problem.isEmpty { Text(problem).foregroundStyle(Theme.bad) }
                }
                if !moneyIn {
                    Section("Part of") {
                        FlowLayout(spacing: 6) {
                            ForEach(model.categoryGroups, id: \.key) { g in
                                Chip(label: g.label, selected: group == g.key, dot: Theme.group(g.key)) { group = g.key }
                            }
                        }
                        .padding(.vertical, 4)
                    }
                }
            }
            .navigationTitle(moneyIn ? "New money-in category" : "New category")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Create") {
                        let n = name, g = group
                        Task {
                            let id = await model.change { $0.addCategory(name: n, group: g) } ?? ""
                            if !id.isEmpty { created(id); dismiss() }
                        }
                    }
                    .disabled(!problem.isEmpty)
                }
            }
            .task(id: name) {
                let n = name
                problem = await model.read { $0.categoryNameProblem(name: n) } ?? ""
            }
        }
        .presentationDetents([.medium, .large])
    }
}
