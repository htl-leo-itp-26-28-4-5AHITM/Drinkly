import SwiftUI

@main
struct BottleSimulatorApp: App {
    @StateObject private var bottle = Bottle()

    var body: some Scene {
        Window("Drinkly Bottle", id: "bottle") {
            ContentView()
                .environmentObject(bottle)
                .frame(minWidth: 820, minHeight: 640)
        }
        .windowResizability(.contentMinSize)
    }
}
