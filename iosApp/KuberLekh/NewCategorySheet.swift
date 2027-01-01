import SwiftUI
import KuberLekhCore

/// Name, group (where it shows in Insights) and an optional colour for your own category.
struct NewCategorySheet: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    let moneyIn: Bool
    let created: (String) -> Void

    @State private var name = ""
    @State private var group: String
    @State private var problem = ""
    @State private var touched = false
    @State private var color = ""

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
                    Section("Colour") {
                        ColorSwatches(group: group, selected: $color).padding(.vertical, 4)
                    }
                }
            }
            .navigationTitle(moneyIn ? "New money-in category" : "New category")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Create") {
                        let n = name, g = group, c = color
                        Task {
                            let id = await model.change { $0.addCategory(name: n, group: g, color: c) } ?? ""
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

/// One tap colour choice: first the group's colour (no own colour), then the app's palette.
struct ColorSwatches: View {
    @EnvironmentObject private var model: AppModel
    let group: String
    @Binding var selected: String
    @State private var colors: [String] = []
    @State private var rowWidth: CGFloat = 0
    @State private var contentEnd: CGFloat = 0

    var body: some View {
        // One row that scrolls left and right; opens with the chosen colour in view.
        // An arrow on the right says "more colours this way"; tap it to jump to the end. Hidden at the end.
        ScrollViewReader { proxy in
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 10) {
                    swatch(Theme.group(group), on: selected.isEmpty, label: "Group colour") { selected = "" }
                        .id("group")
                    ForEach(Array(colors.enumerated()), id: \.element) { i, hex in
                        swatch(Theme.category(group: group, color: hex), on: selected == hex, label: "Colour \(i + 1)") { selected = hex }
                            .id(hex)
                    }
                }
                .padding(.vertical, 4)
                .padding(.leading, 2)
                .padding(.trailing, 40)
                .background(GeometryReader { g in
                    Color.clear.preference(key: SwatchRowEnd.self, value: g.frame(in: .named("swatches")).maxX)
                })
            }
            .coordinateSpace(name: "swatches")
            .background(GeometryReader { g in Color.clear.onAppear { rowWidth = g.size.width }.onChange(of: g.size.width) { _, w in rowWidth = w } })
            .onPreferenceChange(SwatchRowEnd.self) { end in contentEnd = end }
            .overlay(alignment: .trailing) {
                if contentEnd > rowWidth + 20 {
                    Button {
                        withAnimation { proxy.scrollTo(colors.last ?? "group", anchor: .trailing) }
                    } label: {
                        Image(systemName: "chevron.right")
                            .font(.footnote.weight(.bold))
                            .frame(width: 28, height: 28)
                            .background(Circle().fill(Color.accentColor.opacity(0.15)))
                            .padding(.leading, 14)
                            .background(LinearGradient(colors: [Color(.secondarySystemGroupedBackground).opacity(0), Color(.secondarySystemGroupedBackground)],
                                                       startPoint: .leading, endPoint: .center))
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("More colours")
                }
            }
            .onChange(of: colors) { _, _ in
                if !selected.isEmpty { proxy.scrollTo(selected, anchor: .center) }
            }
        }
        .task { colors = await model.read { $0.categoryColors() } ?? [] }
    }

    private func swatch(_ color: Color, on: Bool, label: String, tap: @escaping () -> Void) -> some View {
        Button(action: tap) {
            Circle().fill(color).frame(width: 30, height: 30)
                .padding(on ? 3 : 0)
                .overlay(Circle().stroke(on ? Color.primary : .clear, lineWidth: 2))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
        .accessibilityAddTraits(on ? .isSelected : [])
    }
}

/// Where the colour row ends, so the "more" arrow can hide once the last colour is in view.
private struct SwatchRowEnd: PreferenceKey {
    static let defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) { value = nextValue() }
}

/// Change the colour of one of your own categories (Settings → Your categories).
struct CategoryColorSheet: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    let category: UiCategory
    @State private var color = ""

    var body: some View {
        NavigationStack {
            Form { Section { ColorSwatches(group: category.group, selected: $color).padding(.vertical, 4) } }
                .navigationTitle("Colour for \(category.label)")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Save") {
                            let id = category.id, c = color
                            model.perform { $0.setCategoryColor(id: id, color: c) }
                            dismiss()
                        }
                    }
                }
                .onAppear { color = category.color }
        }
        .presentationDetents([.medium])
    }
}

/// Lets `.sheet(item:)` open a category (its id is unique).
extension UiCategory: @retroactive Identifiable {}
