import SwiftUI
import WebKit

// Catalog comes from the same publicly published data as the website.
struct SiteData: Decodable { let videos: Videos }
struct Videos: Decodable { let chapitres: [Chapter] }
struct Chapter: Decodable, Identifiable {
    let niveau: String
    let section: String
    let chapitre: String
    let sousParties: [Topic]
    var id: String { "\(niveau)|\(section)|\(chapitre)" }
}
struct Topic: Decodable, Identifiable {
    let label: String
    let videos: [String]
    var id: String { label }
}

@MainActor final class Catalog: ObservableObject {
    @Published var chapters: [Chapter] = []
    @Published var loading = false
    @Published var error: String?

    func load() async {
        loading = true
        defer { loading = false }
        do {
            let url = URL(string: "https://lequartheuremaths.fr/donnees/publie/site.json")!
            var request = URLRequest(url: url)
            request.cachePolicy = .reloadIgnoringLocalCacheData
            let (data, response) = try await URLSession.shared.data(for: request)
            guard let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
                throw URLError(.badServerResponse)
            }
            chapters = try JSONDecoder().decode(SiteData.self, from: data).videos.chapitres
            error = nil
        } catch {
            self.error = "Impossible de charger les chapitres. Vérifie ta connexion puis réessaie."
        }
    }
}

struct Level: Identifiable, Hashable {
    let id: String
    let name: String
    let symbol: String
    static let all = [
        Level(id: "6e", name: "6ème", symbol: "6.circle.fill"),
        Level(id: "5e", name: "5ème", symbol: "5.circle.fill"),
        Level(id: "4e", name: "4ème", symbol: "4.circle.fill"),
        Level(id: "3e", name: "3ème", symbol: "3.circle.fill"),
        Level(id: "2nd", name: "Seconde", symbol: "2.circle.fill"),
        Level(id: "1ere", name: "Première", symbol: "1.circle.fill"),
        Level(id: "Terminale", name: "Terminale", symbol: "graduationcap.circle.fill")
    ]
}

struct ContentView: View {
    @StateObject private var catalog = Catalog()
    var body: some View {
        NavigationStack {
            Group {
                if catalog.loading && catalog.chapters.isEmpty { ProgressView("Chargement des chapitres…") }
                else if let error = catalog.error, catalog.chapters.isEmpty {
                    VStack(spacing: 16) {
                        Image(systemName: "wifi.exclamationmark").font(.largeTitle)
                        Text(error).multilineTextAlignment(.center)
                        Button("Réessayer") { Task { await catalog.load() } }.buttonStyle(.borderedProminent)
                    }.padding()
                } else {
                    ScrollView {
                        VStack(alignment: .leading, spacing: 22) {
                            HStack(alignment: .center, spacing: 16) {
                                Image(systemName: "function")
                                    .font(.system(size: 30, weight: .bold))
                                    .frame(width: 62, height: 62)
                                    .foregroundStyle(.orange)
                                    .background(.orange.opacity(0.13), in: RoundedRectangle(cornerRadius: 20))
                                VStack(alignment: .leading, spacing: 5) {
                                    Text("Les maths, à ton rythme.")
                                        .font(.title3.bold())
                                    Text("Vidéos, cours et exercices, du collège au lycée.")
                                        .font(.subheadline).foregroundStyle(.secondary)
                                }
                                Spacer(minLength: 0)
                            }
                            .padding(20)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 26))
                            Text("Choisis ton niveau").font(.title2.bold())
                            LazyVGrid(columns: [GridItem(.adaptive(minimum: 165), spacing: 12)], spacing: 12) {
                                ForEach(Level.all) { level in
                                    NavigationLink(value: level) {
                                        VStack(alignment: .leading, spacing: 14) {
                                            Image(systemName: level.symbol).font(.title2).foregroundStyle(.orange)
                                            VStack(alignment: .leading, spacing: 4) {
                                                Text(level.name).font(.headline).foregroundStyle(.primary)
                                                Text("\(catalog.chapters.filter { $0.niveau == level.id }.count) chapitres")
                                                    .font(.caption).foregroundStyle(.secondary)
                                            }
                                            Image(systemName: "arrow.right").foregroundStyle(.orange)
                                        }
                                        .frame(maxWidth: .infinity, minHeight: 130, alignment: .leading)
                                        .padding(16)
                                        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 24))
                                        .contentShape(RoundedRectangle(cornerRadius: 24))
                                    }.buttonStyle(.plain)
                                }
                            }
                        }
                        .frame(maxWidth: 950)
                        .padding()
                    }
                    .background {
                        LinearGradient(colors: [.orange.opacity(0.12), Color(uiColor: .systemBackground), .blue.opacity(0.07)], startPoint: .topLeading, endPoint: .bottomTrailing).ignoresSafeArea()
                    }
                    .refreshable { await catalog.load() }
                }
            }
            .navigationTitle("Quart d’Heure Maths")
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button { Task { await catalog.load() } } label: {
                        Image(systemName: "arrow.clockwise")
                    }.accessibilityLabel("Actualiser le catalogue")
                }
            }
            .navigationDestination(for: Level.self) { level in LevelView(level: level, chapters: catalog.chapters.filter { $0.niveau == level.id }) }
        }
        .tint(.orange)
        .task { await catalog.load() }
    }
}

struct LevelView: View {
    let level: Level
    let chapters: [Chapter]
    @State private var search = ""
    var filtered: [Chapter] {
        search.isEmpty ? chapters : chapters.filter { $0.chapitre.localizedCaseInsensitiveContains(search) || $0.section.localizedCaseInsensitiveContains(search) }
    }
    var body: some View {
        List {
            if chapters.isEmpty { Text("Les cours de ce niveau arrivent progressivement.").foregroundStyle(.secondary) }
            ForEach(filtered) { chapter in
                NavigationLink {
                    ChapterView(chapter: chapter)
                } label: {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(chapter.chapitre).font(.headline)
                        Text(chapter.section).font(.caption).foregroundStyle(.secondary)
                    }
                }
            }
        }
        .navigationTitle(level.name)
        .searchable(text: $search, prompt: "Rechercher un chapitre")
    }
}

struct ChapterView: View {
    let chapter: Chapter
    var body: some View {
        List {
            Section("Notions") {
                ForEach(chapter.sousParties) { topic in
                    VStack(alignment: .leading, spacing: 4) {
                        Text(topic.label)
                        ForEach(Array(topic.videos.enumerated()), id: \.offset) { index, video in
                            if let videoID = youtubeID(video) {
                                NavigationLink {
                                    VideoPlayerView(videoID: videoID)
                                } label: {
                                    Label("Vidéo \(index + 1)", systemImage: "play.rectangle")
                                        .font(.subheadline)
                                }
                            }
                        }
                    }
                }
            }
            Section {
                Text("Les exercices et la synchronisation sont en cours de développement.")
                    .font(.footnote).foregroundStyle(.secondary)
            }
        }
        .navigationTitle(chapter.chapitre)
        .navigationBarTitleDisplayMode(.inline)
    }
}

// Accept only standard YouTube hosts and IDs, never arbitrary HTML.
func youtubeID(_ string: String) -> String? {
    let normalized = string.hasPrefix("www.youtube.com/") ? "https://" + string : string
    guard let components = URLComponents(string: normalized),
          let host = components.host?.lowercased() else { return nil }
    let id: String?
    if host == "youtu.be" { id = components.path.split(separator: "/").first.map(String.init) }
    else if ["youtube.com", "www.youtube.com", "m.youtube.com"].contains(host) {
        if components.path == "/watch" { id = components.queryItems?.first(where: { $0.name == "v" })?.value }
        else if components.path.hasPrefix("/embed/") || components.path.hasPrefix("/shorts/") { id = components.path.split(separator: "/").dropFirst().first.map(String.init) }
        else { id = nil }
    } else { id = nil }
    guard let id, id.count == 11, id.range(of: "^[A-Za-z0-9_-]{11}$", options: .regularExpression) != nil else { return nil }
    return id
}

struct VideoPlayerView: View {
    let videoID: String
    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            YouTubePlayer(videoID: videoID).frame(minHeight: 200).aspectRatio(16/9, contentMode: .fit)
            Text("Lecteur YouTube officiel. Les vues sont comptabilisées selon les règles de YouTube.")
                .font(.footnote).foregroundStyle(.secondary)
            Spacer()
        }.padding().navigationTitle("Vidéo").navigationBarTitleDisplayMode(.inline)
    }
}

struct YouTubePlayer: UIViewRepresentable {
    let videoID: String
    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.allowsInlineMediaPlayback = true
        config.mediaTypesRequiringUserActionForPlayback = .all
        let web = WKWebView(frame: .zero, configuration: config)
        web.scrollView.isScrollEnabled = false
        return web
    }
    func updateUIView(_ view: WKWebView, context: Context) {
        // ID is restricted to YouTube's 11-character alphabet by youtubeID(_:).
        let html = """
        <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"></head>
        <body style="margin:0;background:#000"><iframe title="Vidéo YouTube" width="100%" height="100%" style="position:absolute;inset:0;border:0" src="https://www.youtube.com/embed/\(videoID)?playsinline=1" allow="encrypted-media; picture-in-picture; fullscreen" allowfullscreen></iframe></body></html>
        """
        let appID = (Bundle.main.bundleIdentifier ?? "fr.lequartheuremaths.app").lowercased()
        view.loadHTMLString(html, baseURL: URL(string: "https://\(appID)/"))
    }
}
