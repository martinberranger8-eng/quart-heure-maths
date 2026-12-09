import SwiftUI

@main
struct QuartHeureMathsApp: App {
    var body: some Scene {
        WindowGroup {
            #if DEBUG
            if let index = ProcessInfo.processInfo.arguments.firstIndex(of: "-qhm-preview"), ProcessInfo.processInfo.arguments.indices.contains(index + 1) {
                let preview = ProcessInfo.processInfo.arguments[index + 1]
                if preview == "space" { ContentView(initialTab: 1) }
                else if preview == "settings" { ContentView(initialTab: 2) }
                else { DesignPreviewView(screen: preview) }
            } else { ContentView() }
            #else
            ContentView()
            #endif
        }
    }
}
