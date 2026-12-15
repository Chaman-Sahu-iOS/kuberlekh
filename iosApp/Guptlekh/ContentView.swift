import SwiftUI
import GuptlekhCore

struct ContentView: View {
    @Environment(\.scenePhase) private var scenePhase
    private let lines: [String] = CoreInfo.shared.demoLines()

    var body: some View {
        NavigationStack {
            List {
                Section("Synthetic sample alerts through the shared engine") {
                    ForEach(lines, id: \.self) { line in
                        Text(line).font(.footnote)
                    }
                }
            }
            .navigationTitle("Guptlekh")
        }
        // SECURITY: hide amounts in the app switcher snapshot.
        .blur(radius: scenePhase == .active ? 0 : 20)
    }
}
