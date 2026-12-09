import SwiftUI

@main
struct QuartHeureMathsApp: App {
    var body: some Scene {
        WindowGroup {
            #if DEBUG
            if let index = ProcessInfo.processInfo.arguments.firstIndex(of: "-qhm-preview"), ProcessInfo.processInfo.arguments.indices.contains(index + 1) {
                DesignPreviewView(screen: ProcessInfo.processInfo.arguments[index + 1])
            } else { ContentView() }
            #else
            ContentView()
            #endif
        }
    }
}
