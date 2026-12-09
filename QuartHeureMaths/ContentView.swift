import SwiftUI
import WebKit
import UIKit

// Catalog comes from the same publicly published data as the website.
struct SiteData: Decodable { let videos: Videos; let exercices: [ExerciseFile] }
struct ExerciseFile: Decodable {
    let fichier: String
    let niveau: String
    let chapitre: String
    let sousParties: [ExerciseTopic]
}
struct ExerciseTopic: Decodable { let label: String }
struct ExerciseDocument: Decodable { let exercices: [Exercise] }
struct ExerciseRecord { let exercise: Exercise; let source: String; let identity: String; let alternatives: [Exercise] }
struct ExerciseVariant: Decodable { let enonce, reponse, choix, aide, correction: String }
struct Exercise: Decodable {
    let sousPartie, type, enonce, reponse, choix, correction, image, variables, figure, aide: String
    let tolerance: String
    let ref: String?
    func applying(_ v: ExerciseVariant) -> Exercise {
        Exercise(sousPartie: sousPartie, type: type, enonce: v.enonce, reponse: v.reponse, choix: v.choix,
                 correction: v.correction, image: image, variables: "", figure: figure, aide: v.aide, tolerance: tolerance, ref: ref)
    }
}
func canonicalChapter(_ s: String) -> String {
    s.folding(options: [.diacriticInsensitive, .caseInsensitive], locale: Locale(identifier: "fr_FR"))
        .replacingOccurrences(of: "[^a-z0-9]+", with: "", options: .regularExpression)
}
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
    @Published var exerciseFiles: [ExerciseFile] = []
    @Published var loading = false
    @Published var error: String?

    func load() async {
        loading = true
        defer { loading = false }
        do {
            guard let url = Bundle.main.url(forResource: "site", withExtension: "json", subdirectory: "Content") else { throw URLError(.fileDoesNotExist) }
            let data = try Data(contentsOf: url)
            let site = try JSONDecoder().decode(SiteData.self, from: data)
            var allChapters = site.videos.chapitres
            for file in site.exercices {
                if !allChapters.contains(where: { $0.niveau == file.niveau && canonicalChapter($0.chapitre) == canonicalChapter(file.chapitre) }) {
                    allChapters.append(Chapter(niveau: file.niveau, section: "Exercices complémentaires", chapitre: file.chapitre,
                        sousParties: file.sousParties.map { Topic(label: $0.label, videos: []) }))
                }
            }
            chapters = allChapters
            exerciseFiles = site.exercices
            error = nil
        } catch {
            self.error = "Impossible de charger les chapitres inclus dans l’application."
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

struct GlassHero: ViewModifier {
    @ViewBuilder func body(content: Content) -> some View {
        if #available(iOS 26.0, *) {
            content.glassEffect(.regular, in: .rect(cornerRadius: 26))
        } else {
            content.background(.regularMaterial, in: RoundedRectangle(cornerRadius: 26))
        }
    }
}

struct ContentView: View {
    @StateObject private var catalog = Catalog()
    @StateObject private var progress = LocalProgress()
    @State private var showingProgress = false
    @State private var showingSettings = false
    @State private var globalSearch = ""
    @AppStorage("appearance.theme") private var theme = "automatic"
    private var selectedScheme: ColorScheme? {
        switch theme { case "light": return .light; case "dark": return .dark; default: return nil }
    }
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
                    if globalSearch.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                        SiteHomeView(catalog: catalog)
                    } else {
                        SiteSearchView(catalog: catalog, query: globalSearch)
                    }
                }
            }
            .navigationTitle("Quart d’Heure Maths")
            .navigationBarTitleDisplayMode(.inline)
            .searchable(text: $globalSearch, prompt: "Rechercher une notion, un chapitre")
            .toolbar {
                ToolbarItemGroup(placement: .navigationBarTrailing) {
                    Button { showingProgress = true } label: { Image(systemName: "chart.bar.fill") }
                        .accessibilityLabel("Ma progression")
                    Button { showingSettings = true } label: { Image(systemName: "gearshape") }
                        .accessibilityLabel("Réglages")
                }
            }
            .navigationDestination(for: Level.self) { level in LevelView(level: level, chapters: catalog.chapters.filter { $0.niveau == level.id }, exerciseFiles: catalog.exerciseFiles) }
        }
        .tint(SitePalette.indigo)
        .preferredColorScheme(selectedScheme)
        .environmentObject(progress)
        .sheet(isPresented: $showingProgress) { ProgressSummaryView().environmentObject(progress).preferredColorScheme(selectedScheme) }
        .sheet(isPresented: $showingSettings) { SettingsView().environmentObject(progress).preferredColorScheme(selectedScheme) }
        .task { await catalog.load() }
    }
}

enum SitePalette {
    static let violet = Color(red: 109/255, green: 40/255, blue: 217/255)
    static let orange = Color(red: 245/255, green: 158/255, blue: 11/255)
    static let indigo = Color(uiColor: UIColor { trait in
        trait.userInterfaceStyle == .dark ? UIColor(red: 165/255, green: 180/255, blue: 252/255, alpha: 1) : UIColor(red: 67/255, green: 56/255, blue: 202/255, alpha: 1)
    })
    static let card = Color(uiColor: UIColor { trait in
        trait.userInterfaceStyle == .dark ? UIColor(red: 28/255, green: 30/255, blue: 58/255, alpha: 1) : .white
    })
}

struct SiteHomeView: View {
    @ObservedObject var catalog: Catalog
    @Environment(\.colorScheme) private var scheme
    private var isDark: Bool { scheme == .dark }
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 24) {
                VStack(spacing: 12) {
                    Image("SiteLogo").resizable().scaledToFit().frame(width: 74, height: 74).accessibilityLabel("Logo Le Quart d’Heure Maths")
                    Text("Le Quart d’Heure Maths").font(.title.bold()).multilineTextAlignment(.center).foregroundStyle(SitePalette.indigo)
                    Text("Vidéos courtes, exercices interactifs et progressifs, suivi de vos progrès.")
                        .font(.subheadline).multilineTextAlignment(.center).foregroundStyle(.secondary)
                    Label("De la 6e à la Terminale", systemImage: "sparkles").font(.caption.bold())
                        .padding(.horizontal, 14).padding(.vertical, 8).modifier(GlassHero())
                }
                .frame(maxWidth: .infinity).padding(.vertical, 28).padding(.horizontal, 16)
                .background(LinearGradient(colors: isDark ? [Color(red: 50/255, green: 36/255, blue: 77/255), Color(red: 38/255, green: 67/255, blue: 80/255)] : [Color(red: 237/255, green: 230/255, blue: 251/255), Color(red: 227/255, green: 243/255, blue: 250/255)], startPoint: .topLeading, endPoint: .bottomTrailing), in: RoundedRectangle(cornerRadius: 26))
                levelGroup("Collège", levels: Array(Level.all.prefix(4)), tint: SitePalette.violet)
                levelGroup("Lycée", levels: Array(Level.all.dropFirst(4)), tint: SitePalette.orange)
                Text("Cours et exercices disponibles progressivement dans cette version. La progression reste sur cet appareil.")
                    .font(.footnote).foregroundStyle(.secondary)
            }
            .frame(maxWidth: 950).padding()
        }
        .background(LinearGradient(colors: isDark ? [Color(red: 18/255, green: 18/255, blue: 42/255), Color(red: 15/255, green: 26/255, blue: 51/255)] : [Color(red: 237/255, green: 233/255, blue: 254/255), Color(red: 219/255, green: 234/255, blue: 254/255)], startPoint: .topLeading, endPoint: .bottomTrailing).ignoresSafeArea())
    }
    private func levelGroup(_ title: String, levels: [Level], tint: Color) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(title).font(.title2.bold())
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 160), spacing: 12)], spacing: 12) {
                ForEach(levels) { level in
                    NavigationLink(value: level) {
                        VStack(alignment: .leading, spacing: 12) {
                            HStack {
                                Image(systemName: level.symbol).font(.title2).foregroundStyle(.white).frame(width: 44, height: 44).background(tint, in: RoundedRectangle(cornerRadius: 14))
                                Spacer()
                                Text(level.name).font(.headline).foregroundStyle(.primary).multilineTextAlignment(.trailing)
                            }
                            let count = catalog.chapters.filter { $0.niveau == level.id }.count
                            if count == 0 { Text("Bientôt").font(.subheadline).foregroundStyle(.secondary) }
                            else {
                                Label("\(count) chapitres", systemImage: "folder").font(.subheadline).foregroundStyle(.secondary)
                                Text("Voir les chapitres →").font(.subheadline.bold()).foregroundStyle(SitePalette.indigo)
                            }
                        }
                        .frame(maxWidth: .infinity, minHeight: 128, alignment: .leading).padding(16)
                        .background(SitePalette.card, in: RoundedRectangle(cornerRadius: 22))
                        .contentShape(RoundedRectangle(cornerRadius: 22))
                    }.buttonStyle(.plain)
                }
            }
        }
    }
}

struct SiteSearchView: View {
    @ObservedObject var catalog: Catalog
    let query: String
    private var results: [Chapter] {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        return catalog.chapters.filter { chapter in
            chapter.chapitre.localizedStandardContains(q) || chapter.section.localizedStandardContains(q) || chapter.sousParties.contains { $0.label.localizedStandardContains(q) }
        }
    }
    var body: some View {
        List {
            if results.isEmpty { Text("Aucun chapitre ou notion trouvé.").foregroundStyle(.secondary) }
            ForEach(results) { chapter in
                NavigationLink {
                    ChapterView(chapter: chapter, exerciseFiles: catalog.exerciseFiles)
                } label: {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(chapter.chapitre).font(.headline)
                        Text("\(chapter.niveau) · \(chapter.section)").font(.caption).foregroundStyle(.secondary)
                        if let topic = chapter.sousParties.first(where: { $0.label.localizedStandardContains(query.trimmingCharacters(in: .whitespacesAndNewlines)) }) {
                            Text(topic.label).font(.subheadline).foregroundStyle(SitePalette.indigo)
                        }
                    }
                }
            }
        }
        .accessibilityLabel("Résultats de recherche")
    }
}

struct SettingsView: View {
    @Environment(\.dismiss) private var dismiss
    @EnvironmentObject private var progress: LocalProgress
    @AppStorage("appearance.theme") private var theme = "automatic"
    @State private var confirmReset = false
    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Picker("Thème", selection: $theme) {
                        Label("Automatique", systemImage: "circle.lefthalf.filled").tag("automatic")
                        Label("Clair", systemImage: "sun.max").tag("light")
                        Label("Sombre", systemImage: "moon").tag("dark")
                    }.pickerStyle(.inline)
                    Text("Automatique suit le réglage de l’appareil. Le choix est conservé sur cet appareil.").font(.footnote).foregroundStyle(.secondary)
                } header: { Text("Apparence") }
                Section("Ma progression") {
                    LabeledContent("Exercices réussis", value: "\(progress.solvedCount)")
                    LabeledContent("Tentatives", value: "\(progress.attemptCount)")
                    Text("Progression locale uniquement : pas de connexion ni de synchronisation avec le site pour le moment.").font(.footnote).foregroundStyle(.secondary)
                    Button("Effacer la progression", role: .destructive) { confirmReset = true }
                }
                Section("Site et ressources") {
                    Link("Nos professeurs", destination: URL(string: "https://lequartheuremaths.fr/professeurs.html")!)
                    Link("Demander un code élève", destination: URL(string: "https://lequartheuremaths.fr/demande-code.html")!)
                    Link("Connexion sur le site", destination: URL(string: "https://lequartheuremaths.fr/connexion.html")!)
                    Link("Mon espace sur le site", destination: URL(string: "https://lequartheuremaths.fr/mes-resultats.html")!)
                    Link("Ma classe sur le site", destination: URL(string: "https://lequartheuremaths.fr/mes-resultats.html#classe")!)
                    Link("Contrôles sur le site", destination: URL(string: "https://lequartheuremaths.fr/mes-resultats.html#controles")!)
                    Link("Espace professeur", destination: URL(string: "https://lequartheuremaths.fr/prof/")!)
                    Link("Chaîne YouTube", destination: URL(string: "https://www.youtube.com/@LQHMaths")!)
                    Text("Ces liens ouvrent le navigateur ou YouTube. Un code utilisé sur le site ne synchronise pas encore l’application.").font(.footnote).foregroundStyle(.secondary)
                }
                Section("À propos") {
                    LabeledContent("Version", value: Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "—")
                    LabeledContent("Langue de l’interface", value: "Français")
                    Text("Catalogue et exercices embarqués : leur mise à jour nécessite une nouvelle version de l’application. Les vidéos nécessitent Internet.").font(.footnote).foregroundStyle(.secondary)
                    Link("Mentions légales du site", destination: URL(string: "https://lequartheuremaths.fr/mentions-legales.html")!)
                    Link("Données personnelles du site", destination: URL(string: "https://lequartheuremaths.fr/donnees-personnelles.html")!)
                }
            }
            .navigationTitle("Réglages").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Fermer") { dismiss() } } }
            .confirmationDialog("Effacer toute la progression sur cet appareil ?", isPresented: $confirmReset, titleVisibility: .visible) {
                Button("Effacer", role: .destructive) { progress.reset() }
            }
        }
    }
}

// Visual language shared by the native level, chapter and exercise screens.
struct SiteBackground: View {
    @Environment(\.colorScheme) private var scheme
    var body: some View {
        LinearGradient(colors: scheme == .dark
            ? [Color(red: 18/255, green: 18/255, blue: 42/255), Color(red: 15/255, green: 26/255, blue: 51/255)]
            : [Color(red: 237/255, green: 233/255, blue: 254/255), Color(red: 219/255, green: 234/255, blue: 254/255)],
            startPoint: .topLeading, endPoint: .bottomTrailing).ignoresSafeArea()
    }
}
struct SiteCard: ViewModifier {
    func body(content: Content) -> some View {
        content.background(SitePalette.card, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 22, style: .continuous).stroke(SitePalette.indigo.opacity(0.08), lineWidth: 1))
            .shadow(color: SitePalette.indigo.opacity(0.08), radius: 14, x: 0, y: 6)
    }
}
struct SiteBadge: View {
    let title: String
    let icon: String
    var color: Color = SitePalette.indigo
    var body: some View {
        Label(title, systemImage: icon).font(.caption.weight(.semibold))
            .foregroundStyle(color).padding(.horizontal, 11).padding(.vertical, 7)
            .background(color.opacity(0.10), in: Capsule())
    }
}
func chapterParts(_ title: String) -> (code: String?, title: String) {
    let parts = title.split(separator: ".", maxSplits: 1).map(String.init)
    guard parts.count == 2, parts[0].range(of: "^[A-Za-z][0-9]+$", options: .regularExpression) != nil else { return (nil, title) }
    return (parts[0], parts[1].trimmingCharacters(in: .whitespacesAndNewlines))
}
func chapterTint(_ section: String) -> Color {
    let section = canonicalChapter(section)
    return Color(uiColor: UIColor { trait in
        let dark = trait.userInterfaceStyle == .dark
        if section.contains("geometr") { return dark ? UIColor(red: 0.44, green: 0.87, blue: 0.91, alpha: 1) : UIColor(red: 0.07, green: 0.48, blue: 0.56, alpha: 1) }
        if section.contains("mesure") { return dark ? UIColor(red: 1.0, green: 0.75, blue: 0.40, alpha: 1) : UIColor(red: 0.66, green: 0.29, blue: 0.05, alpha: 1) }
        if section.contains("donnee") { return dark ? UIColor(red: 0.45, green: 0.88, blue: 0.70, alpha: 1) : UIColor(red: 0.06, green: 0.42, blue: 0.32, alpha: 1) }
        return dark ? UIColor(red: 0.77, green: 0.69, blue: 1, alpha: 1) : UIColor(red: 109/255, green: 40/255, blue: 217/255, alpha: 1)
    })
}
func levelName(_ id: String) -> String { Level.all.first(where: { $0.id == id })?.name ?? id }

struct LevelView: View {
    let level: Level
    let chapters: [Chapter]
    let exerciseFiles: [ExerciseFile]
    @State private var search = ""
    @State private var selectedSection: String? = nil
    private var sections: [String] {
        var seen = Set<String>()
        return chapters.map(\.section).filter { seen.insert($0).inserted }
    }
    private var filtered: [Chapter] {
        chapters.filter { chapter in
            (selectedSection == nil || chapter.section == selectedSection) &&
            (search.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
             chapter.chapitre.localizedStandardContains(search) || chapter.section.localizedStandardContains(search) ||
             chapter.sousParties.contains { $0.label.localizedStandardContains(search) })
        }
    }
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 22) {
                levelHero
                if chapters.isEmpty {
                    Text("Les cours de ce niveau arrivent progressivement.")
                        .frame(maxWidth: .infinity, alignment: .leading).padding(20).modifier(SiteCard())
                } else {
                    searchField
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            filterButton("Tous", section: nil, count: chapters.count)
                            ForEach(sections, id: \.self) { section in
                                filterButton(section, section: section, count: chapters.filter { $0.section == section }.count)
                            }
                        }.padding(.vertical, 2)
                    }
                    if filtered.isEmpty {
                        VStack(spacing: 8) {
                            Image(systemName: "magnifyingglass").font(.title2).foregroundStyle(SitePalette.indigo)
                            Text("Aucun chapitre trouvé").font(.headline)
                            Text("Essaie une autre recherche ou un autre thème.").font(.subheadline).foregroundStyle(.secondary)
                        }.frame(maxWidth: .infinity).padding(24).modifier(SiteCard())
                    }
                    ForEach(sections, id: \.self) { section in
                        let group = filtered.filter { $0.section == section }
                        if !group.isEmpty {
                            VStack(alignment: .leading, spacing: 12) {
                                HStack(spacing: 10) {
                                    RoundedRectangle(cornerRadius: 2).fill(chapterTint(section)).frame(width: 5, height: 25)
                                    Text(section).font(.title3.bold())
                                }.padding(.horizontal, 4)
                                ForEach(group) { chapter in
                                    NavigationLink { ChapterView(chapter: chapter, exerciseFiles: exerciseFiles) } label: {
                                        ChapterCard(chapter: chapter)
                                    }.buttonStyle(.plain)
                                }
                            }
                        }
                    }
                    Text("Contenus disponibles progressivement. La progression reste sur cet appareil.")
                        .font(.footnote).foregroundStyle(.secondary).padding(.horizontal, 4)
                }
            }.frame(maxWidth: 760).padding(.horizontal, 16).padding(.top, 12).padding(.bottom, 32)
        }
        .background(SiteBackground())
        .navigationTitle(level.name).navigationBarTitleDisplayMode(.inline)
    }
    private var levelHero: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                Label(level.id == "6e" || level.id == "5e" || level.id == "4e" || level.id == "3e" ? "COLLÈGE" : "LYCÉE", systemImage: "graduationcap.fill")
                    .font(.caption.bold()).foregroundStyle(Color.white.opacity(0.85))
                Spacer()
                Image(systemName: level.symbol).font(.title2).foregroundStyle(.white.opacity(0.8))
            }
            Text("Maths en \(level.name)").font(.largeTitle.bold()).foregroundStyle(.white)
            Text("Choisis un chapitre et avance à ton rythme.").font(.subheadline).foregroundStyle(Color.white.opacity(0.85))
            HStack(spacing: 10) {
                Label("\(chapters.count) chapitres", systemImage: "square.stack.3d.up")
                Text("•")
                Label("\(chapters.flatMap(\.sousParties).count) notions", systemImage: "text.book.closed")
            }.font(.caption.weight(.semibold)).foregroundStyle(.white).padding(.top, 3)
        }.frame(maxWidth: .infinity, alignment: .leading).padding(22)
            .background(LinearGradient(colors: [Color(red: 39/255, green: 35/255, blue: 125/255), Color(red: 91/255, green: 62/255, blue: 190/255)], startPoint: .topLeading, endPoint: .bottomTrailing), in: RoundedRectangle(cornerRadius: 26))
    }
    private var searchField: some View {
        HStack(spacing: 10) {
            Image(systemName: "magnifyingglass").foregroundStyle(SitePalette.indigo)
            TextField("Rechercher dans les chapitres", text: $search).autocorrectionDisabled()
            if !search.isEmpty { Button { search = "" } label: { Image(systemName: "xmark.circle.fill").foregroundStyle(.secondary) }.accessibilityLabel("Effacer la recherche") }
        }.padding(15).modifier(SiteCard())
    }
    private func filterButton(_ title: String, section: String?, count: Int) -> some View {
        let selected = selectedSection == section
        return Button { selectedSection = section } label: {
            HStack(spacing: 6) { Text(title); Text("\(count)").opacity(0.75) }
                .font(.subheadline.weight(.semibold)).padding(.horizontal, 14).padding(.vertical, 10)
                .foregroundStyle(selected ? Color(uiColor: .systemBackground) : SitePalette.indigo)
                .background(selected ? SitePalette.indigo : SitePalette.card, in: Capsule())
        }.buttonStyle(.plain).accessibilityAddTraits(selected ? .isSelected : [])
    }
}

struct ChapterCard: View {
    let chapter: Chapter
    private var parts: (code: String?, title: String) { chapterParts(chapter.chapitre) }
    private var tint: Color { chapterTint(chapter.section) }
    private var videoCount: Int { chapter.sousParties.flatMap(\.videos).filter { youtubeID($0) != nil }.count }
    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(alignment: .top, spacing: 12) {
                Text(parts.code ?? "•").font(.subheadline.bold()).foregroundStyle(tint)
                    .frame(minWidth: 45, minHeight: 40).background(tint.opacity(0.12), in: RoundedRectangle(cornerRadius: 12))
                VStack(alignment: .leading, spacing: 4) {
                    Text(parts.title).font(.headline).foregroundStyle(.primary).fixedSize(horizontal: false, vertical: true)
                    Text(chapter.section).font(.caption).foregroundStyle(.secondary)
                }
                Spacer(minLength: 0)
                Image(systemName: "arrow.up.right").font(.caption.bold()).foregroundStyle(tint)
            }
            VStack(alignment: .leading, spacing: 6) {
                ForEach(Array(chapter.sousParties.prefix(3).enumerated()), id: \.offset) { _, topic in
                    HStack(alignment: .firstTextBaseline, spacing: 8) {
                        Circle().fill(tint.opacity(0.65)).frame(width: 5, height: 5)
                        Text(topic.label).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                    }
                }
                if chapter.sousParties.count > 3 {
                    Text("+ \(chapter.sousParties.count - 3) autres notions").font(.caption.weight(.medium)).foregroundStyle(tint).padding(.leading, 13)
                }
            }
            Rectangle().fill(tint.opacity(0.12)).frame(height: 1)
            HStack {
                Label("\(chapter.sousParties.count) notions", systemImage: "text.book.closed").font(.caption.weight(.medium)).foregroundStyle(.secondary)
                if videoCount > 0 { Label("\(videoCount) vidéo\(videoCount > 1 ? "s" : "")", systemImage: "play.rectangle").font(.caption.weight(.medium)).foregroundStyle(.secondary) }
                Spacer(minLength: 4)
                Text("Découvrir →").font(.subheadline.bold()).foregroundStyle(SitePalette.indigo)
            }
        }.frame(maxWidth: .infinity, alignment: .leading).padding(18).modifier(SiteCard())
    }
}

struct ChapterView: View {
    let chapter: Chapter
    let exerciseFiles: [ExerciseFile]
    private var matchingFiles: [ExerciseFile] {
        exerciseFiles.filter { $0.niveau == chapter.niveau && canonicalChapter($0.chapitre) == canonicalChapter(chapter.chapitre) }
    }
    private var parts: (code: String?, title: String) { chapterParts(chapter.chapitre) }
    private var tint: Color { chapterTint(chapter.section) }
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                VStack(alignment: .leading, spacing: 12) {
                    HStack {
                        Text(levelName(chapter.niveau).uppercased()).font(.caption.bold()).tracking(1)
                        Spacer()
                        if let code = parts.code { Text(code).font(.caption.bold()).padding(.horizontal, 11).padding(.vertical, 6).background(Color.white.opacity(0.16), in: Capsule()) }
                    }.foregroundStyle(Color.white.opacity(0.9))
                    Text(parts.title).font(.largeTitle.bold()).foregroundStyle(.white).fixedSize(horizontal: false, vertical: true)
                    Text(chapter.section).font(.subheadline).foregroundStyle(Color.white.opacity(0.8))
                    Label("\(chapter.sousParties.count) notions à découvrir", systemImage: "text.book.closed")
                        .font(.caption.weight(.semibold)).foregroundStyle(.white)
                        .padding(.horizontal, 12).padding(.vertical, 8).background(Color.white.opacity(0.13), in: Capsule())
                }.frame(maxWidth: .infinity, alignment: .leading).padding(22)
                    .background(LinearGradient(colors: [Color(red: 39/255, green: 35/255, blue: 125/255), Color(red: 91/255, green: 62/255, blue: 190/255)], startPoint: .topLeading, endPoint: .bottomTrailing), in: RoundedRectangle(cornerRadius: 26))
                HStack(alignment: .firstTextBaseline) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("Les notions du chapitre").font(.title3.bold())
                        Text("Choisis par où commencer").font(.subheadline).foregroundStyle(.secondary)
                    }
                    Spacer()
                    Text("\(chapter.sousParties.count)").font(.caption.bold()).foregroundStyle(tint).padding(9).background(tint.opacity(0.12), in: Circle())
                }.padding(.horizontal, 3)
                ForEach(Array(chapter.sousParties.enumerated()), id: \.offset) { index, topic in
                    VStack(alignment: .leading, spacing: 14) {
                        NavigationLink {
                            TopicExerciseView(topic: topic.label, files: matchingFiles)
                        } label: {
                            HStack(alignment: .center, spacing: 14) {
                                Text("\(index + 1)").font(.headline.bold()).foregroundStyle(Color(uiColor: .systemBackground))
                                    .frame(width: 42, height: 42).background(tint, in: RoundedRectangle(cornerRadius: 13))
                                VStack(alignment: .leading, spacing: 4) {
                                    Text(topic.label).font(.headline).foregroundStyle(.primary).fixedSize(horizontal: false, vertical: true)
                                    Text("Explorer cette notion").font(.caption).foregroundStyle(.secondary)
                                }
                                Spacer(minLength: 2)
                                Image(systemName: "chevron.right").font(.footnote.bold()).foregroundStyle(tint)
                            }.contentShape(Rectangle())
                        }.buttonStyle(.plain)
                        let videos = topic.videos.compactMap { youtubeID($0) }
                        if !videos.isEmpty {
                            Divider()
                            ForEach(Array(videos.enumerated()), id: \.offset) { videoIndex, videoID in
                                NavigationLink { VideoPlayerView(videoID: videoID) } label: {
                                    HStack {
                                        Image(systemName: "play.rectangle.fill").foregroundStyle(Color(red: 0.85, green: 0.22, blue: 0.27))
                                        Text(videos.count == 1 ? "Regarder la vidéo" : "Regarder la vidéo \(videoIndex + 1)").font(.subheadline.weight(.semibold))
                                        Spacer()
                                        Image(systemName: "arrow.up.right").font(.caption)
                                    }.foregroundStyle(SitePalette.indigo).padding(.vertical, 3)
                                }.buttonStyle(.plain)
                            }
                        }
                    }.padding(17).modifier(SiteCard())
                }
                Label("Certains cours et exercices ne sont pas encore disponibles dans cette bêta.", systemImage: "info.circle")
                    .font(.footnote).foregroundStyle(.secondary).padding(.horizontal, 3)
            }.frame(maxWidth: 760).padding(.horizontal, 16).padding(.top, 12).padding(.bottom, 32)
        }.background(SiteBackground()).navigationTitle(parts.title).navigationBarTitleDisplayMode(.inline)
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
    func makeCoordinator() -> Coordinator { Coordinator() }
    final class Coordinator { var loadedID: String? }
    func updateUIView(_ view: WKWebView, context: Context) {
        guard context.coordinator.loadedID != videoID else { return }
        context.coordinator.loadedID = videoID
        // ID is restricted to YouTube's 11-character alphabet by youtubeID(_:).
        let html = """
        <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"></head>
        <body style="margin:0;background:#000"><iframe title="Vidéo YouTube" width="100%" height="100%" style="position:absolute;inset:0;border:0" src="https://www.youtube.com/embed/\(videoID)?playsinline=1" allow="encrypted-media; picture-in-picture; fullscreen" allowfullscreen></iframe></body></html>
        """
        let appID = (Bundle.main.bundleIdentifier ?? "fr.lequartheuremaths.app").lowercased()
        view.loadHTMLString(html, baseURL: URL(string: "https://\(appID)/"))
    }
}

// Pour éviter une correction erronée, seuls les formats de données compris intégralement sont proposés.
func plainNumber(_ input: String) -> Double? {
    let clean = input.replacingOccurrences(of: "[\\s\\u00A0\\u202F()%€]", with: "", options: .regularExpression)
        .replacingOccurrences(of: "°C?$", with: "", options: .regularExpression)
        .replacingOccurrences(of: "−", with: "-").replacingOccurrences(of: "–", with: "-")
        .replacingOccurrences(of: ",", with: ".")
    guard clean.range(of: "^[+-]?[0-9]+(\\.[0-9]+)?$", options: .regularExpression) != nil else { return nil }
    return Double(clean)
}
func fractionParts(_ input: String) -> (Int64, Int64)? {
    let raw = input.replacingOccurrences(of: "−", with: "-").trimmingCharacters(in: .whitespacesAndNewlines)
    let pieces = raw.components(separatedBy: "/").map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
    guard pieces.count == 2,
          pieces.allSatisfy({ $0.range(of: "^[+-]?[0-9]{1,10}$", options: .regularExpression) != nil }),
          let n = Int64(pieces[0]), let d = Int64(pieces[1]),
          abs(n) <= 1_000_000_000, abs(d) <= 1_000_000_000, d != 0 else { return nil }
    return (n, d)
}
func fractionAnswer(_ raw: String) -> String? {
    let parts = raw.components(separatedBy: ":")
    guard parts.count == 2, parts[0].trimmingCharacters(in: .whitespacesAndNewlines).lowercased() == "f", fractionParts(parts[1]) != nil else { return nil }
    return parts[1].trimmingCharacters(in: .whitespacesAndNewlines)
}
struct CompletionField { let index: Int; let answer: String; let choices: [String]; let fraction: Bool }
struct CompletionPiece { let text: String; let field: CompletionField? }
func completionPieces(_ body: String) -> [CompletionPiece]? {
    guard !body.contains("|") else { return nil }
    let regex = try! NSRegularExpression(pattern: "\\[([^\\[\\]]+)\\]")
    let whole = body as NSString
    let matches = regex.matches(in: body, range: NSRange(location: 0, length: whole.length))
    guard !matches.isEmpty else { return nil }
    var pieces: [CompletionPiece] = []; var offset = 0; var fieldIndex = 0
    for match in matches {
        let prefix = whole.substring(with: NSRange(location: offset, length: match.range.location - offset))
        if prefix.contains("[") || prefix.contains("]") { return nil }
        if !prefix.isEmpty { pieces.append(CompletionPiece(text: prefix, field: nil)) }
        let raw = whole.substring(with: match.range(at: 1)).trimmingCharacters(in: .whitespacesAndNewlines)
        var choiceValues: [String] = []; var answer = raw; var isFraction = false
        if let fraction = fractionAnswer(raw) { answer = fraction; isFraction = true }
        else if raw.contains(";") {
            let parts = raw.components(separatedBy: ";").map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            let marked = parts.filter { $0.hasPrefix("*") }
            guard marked.count == 1, parts.allSatisfy({ !$0.isEmpty }) else { return nil }
            answer = String(marked[0].dropFirst()).trimmingCharacters(in: .whitespacesAndNewlines)
            choiceValues = parts.map { ($0.hasPrefix("*") ? String($0.dropFirst()) : $0).trimmingCharacters(in: .whitespacesAndNewlines) }
            guard !answer.isEmpty, !choiceValues.contains(""), Set(choiceValues).count == choiceValues.count else { return nil }
        } else if plainNumber(raw) == nil && raw.range(of: "^[A-Za-zÀ-ÿœŒ '’\\u00A0-]{5,}$", options: .regularExpression) == nil { return nil }
        pieces.append(CompletionPiece(text: "", field: CompletionField(index: fieldIndex, answer: answer, choices: choiceValues, fraction: isFraction)))
        fieldIndex += 1; offset = match.range.location + match.range.length
    }
    let tail = whole.substring(from: offset)
    guard !tail.contains("[") && !tail.contains("]") else { return nil }
    if !tail.isEmpty { pieces.append(CompletionPiece(text: tail, field: nil)) }
    return pieces
}
func completionEqual(_ actual: String, _ expected: String, fraction: Bool = false) -> Bool {
    if fraction {
        guard let (n, d) = fractionParts(actual), let (en, ed) = fractionParts(expected) else { return false }
        return abs(n) == abs(en) && n * ed == en * d
    }
    if let expectedNumber = plainNumber(expected) { return plainNumber(actual).map { abs($0 - expectedNumber) <= 1e-9 } ?? false }
    return actual.trimmingCharacters(in: .whitespacesAndNewlines).folding(options: [.diacriticInsensitive, .caseInsensitive], locale: Locale(identifier: "fr_FR")) == expected.trimmingCharacters(in: .whitespacesAndNewlines).folding(options: [.diacriticInsensitive, .caseInsensitive], locale: Locale(identifier: "fr_FR"))
}
func supportedExercise(_ e: Exercise) -> Bool {
    guard e.variables.isEmpty, e.figure.isEmpty else { return false }
    if !e.image.isEmpty && courseImage(e.image) == nil { return false }
    let fields = [e.enonce, e.reponse, e.choix, e.aide, e.correction]
    guard !fields.contains(where: { $0.contains("[image]") || $0.contains("{") || $0.contains("<") || $0.contains("$") || $0.contains("\\") }) else { return false }
    let kind = e.type.lowercased()
    if kind == "completer" { return completionPieces(e.choix) != nil }
    if kind != "ordre" && kind != "associer" && fields.contains(where: { $0.contains("[") }) { return false }
    let choices = e.choix.components(separatedBy: "|").map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }
    let answers = e.reponse.components(separatedBy: "|").map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }
    switch kind {
    case "ordre": return choices.count >= 2 && Set(choices).count == choices.count && choices.allSatisfy { !$0.hasPrefix("~") }
    case "associer":
        let pairs = choices.map { $0.replacingOccurrences(of: "→", with: "->").components(separatedBy: "->").map { $0.trimmingCharacters(in: .whitespacesAndNewlines) } }
        return pairs.count >= 2 && pairs.allSatisfy { $0.count == 2 && !$0[0].isEmpty && !$0[1].isEmpty } && Set(pairs.map { $0[0] }).count == pairs.count && Set(pairs.map { $0[1] }).count == pairs.count
    case "qcm": return choices.count >= 2 && Set(choices).count == choices.count && choices.filter { $0 == e.reponse.trimmingCharacters(in: .whitespacesAndNewlines) }.count == 1
    case "qcm-multiple": return choices.count >= 2 && Set(choices).count == choices.count && !answers.isEmpty && Set(answers).count == answers.count && answers.allSatisfy { choices.contains($0) }
    case "vrai-faux": return !choices.isEmpty && choices.count == answers.count && answers.allSatisfy { ["V", "F"].contains(String($0.uppercased().prefix(1))) }
    case "nombre": return plainNumber(e.reponse) != nil && (e.tolerance.isEmpty || (plainNumber(e.tolerance) ?? -1) >= 0)
    default: return false
    }
}

struct TopicExerciseView: View {
    @EnvironmentObject private var progress: LocalProgress
    let topic: String
    let files: [ExerciseFile]
    @State private var exercises: [ExerciseRecord] = []
    @State private var courses: [ExerciseRecord] = []
    @State private var unsupported = 0
    @State private var loading = true
    @State private var message: String?
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                VStack(alignment: .leading, spacing: 10) {
                    Label("NOTION", systemImage: "book.closed.fill").font(.caption.bold()).tracking(1).foregroundStyle(Color.white.opacity(0.85))
                    Text(topic).font(.title.bold()).foregroundStyle(.white).fixedSize(horizontal: false, vertical: true)
                    Text("Comprendre, puis s’entraîner à son rythme.").font(.subheadline).foregroundStyle(Color.white.opacity(0.85))
                }.frame(maxWidth: .infinity, alignment: .leading).padding(22)
                    .background(LinearGradient(colors: [Color(red: 39/255, green: 35/255, blue: 125/255), SitePalette.violet], startPoint: .topLeading, endPoint: .bottomTrailing), in: RoundedRectangle(cornerRadius: 26))
                if loading {
                    ProgressView("Chargement des exercices…").frame(maxWidth: .infinity).padding(24).modifier(SiteCard())
                } else if let message {
                    Label(message, systemImage: "info.circle").font(.subheadline).frame(maxWidth: .infinity, alignment: .leading).padding(18).modifier(SiteCard())
                } else {
                    if !courses.isEmpty {
                        HStack { Text("Comprendre").font(.title3.bold()); Spacer(); SiteBadge(title: "\(courses.count) étape\(courses.count > 1 ? "s" : "")", icon: "book") }
                        ForEach(Array(courses.enumerated()), id: \.offset) { index, course in
                            NavigationLink { SimpleCourseView(exercise: course.exercise) } label: {
                                HStack(spacing: 13) {
                                    Image(systemName: "book.fill").font(.headline).foregroundStyle(SitePalette.indigo)
                                        .frame(width: 46, height: 46).background(SitePalette.indigo.opacity(0.1), in: RoundedRectangle(cornerRadius: 14))
                                    VStack(alignment: .leading, spacing: 4) {
                                        Text("Le cours pas à pas").font(.headline).foregroundStyle(.primary)
                                        Text("Étape \(index + 1)").font(.subheadline).foregroundStyle(.secondary)
                                    }
                                    Spacer()
                                    Image(systemName: "chevron.right").font(.footnote.bold()).foregroundStyle(SitePalette.indigo)
                                }.padding(17).modifier(SiteCard())
                            }.buttonStyle(.plain)
                        }
                    }
                    HStack { Text("S’entraîner").font(.title3.bold()); Spacer(); SiteBadge(title: "\(exercises.count) disponible\(exercises.count > 1 ? "s" : "")", icon: "pencil") }
                    if exercises.isEmpty {
                        Text("Aucun exercice compatible dans cette notion pour le moment.").font(.subheadline).foregroundStyle(.secondary)
                            .frame(maxWidth: .infinity, alignment: .leading).padding(18).modifier(SiteCard())
                    }
                    ForEach(Array(exercises.enumerated()), id: \.offset) { index, exercise in
                        let state = progress.records[exercise.source + "|" + exercise.identity]
                        NavigationLink { NativeExerciseView(record: exercise) } label: {
                            HStack(spacing: 13) {
                                Text("\(index + 1)").font(.headline.bold()).foregroundStyle(SitePalette.indigo)
                                    .frame(width: 44, height: 44).background(SitePalette.indigo.opacity(0.12), in: RoundedRectangle(cornerRadius: 14))
                                VStack(alignment: .leading, spacing: 4) {
                                    Text("Exercice \(index + 1)").font(.headline).foregroundStyle(.primary)
                                    Text(state?.solved == true ? "Réussi" : (state?.attempts ?? 0) > 0 ? "Déjà essayé" : "À découvrir")
                                        .font(.caption).foregroundStyle(state?.solved == true ? Color.green : Color.secondary)
                                }
                                Spacer()
                                Image(systemName: state?.solved == true ? "checkmark.circle.fill" : "arrow.right")
                                    .foregroundStyle(state?.solved == true ? Color.green : SitePalette.indigo)
                            }.padding(16).modifier(SiteCard())
                        }.buttonStyle(.plain)
                    }
                    if unsupported > 0 { Label("\(unsupported) autre(s) contenu(s) ne sont pas encore disponibles dans l’app.", systemImage: "info.circle").font(.footnote).foregroundStyle(.secondary) }
                    Label("Progression enregistrée sur cet appareil, sans synchronisation avec le site.", systemImage: "iphone")
                        .font(.footnote).foregroundStyle(.secondary)
                }
            }.frame(maxWidth: 760).padding(.horizontal, 16).padding(.top, 12).padding(.bottom, 32)
        }.background(SiteBackground())
        .navigationTitle(topic).navigationBarTitleDisplayMode(.inline)
        .task { await load() }
    }
    private func load() async {
        defer { loading = false }
        guard !files.isEmpty else { message = "Aucun fichier d’exercices associé à ce chapitre."; return }
        do {
            var found: [ExerciseRecord] = []
            for file in files {
                guard file.fichier.range(of: "^[A-Za-z0-9_-]+$", options: .regularExpression) != nil,
                      let url = Bundle.main.url(forResource: file.fichier, withExtension: "json", subdirectory: "Content/exercices") else { throw URLError(.fileDoesNotExist) }
                let data = try Data(contentsOf: url)
                let decoded = try JSONDecoder().decode(ExerciseDocument.self, from: data)
                var variants: [String: [ExerciseVariant]] = [:]
                if let variantURL = Bundle.main.url(forResource: file.fichier, withExtension: "json", subdirectory: "Content/variants"),
                   let variantData = try? Data(contentsOf: variantURL),
                   let parsed = try? JSONDecoder().decode([String: [ExerciseVariant]].self, from: variantData) { variants = parsed }
                let keyCounts = Dictionary(decoded.exercices.map { (exerciseKey($0), 1) }, uniquingKeysWith: +)
                found += decoded.exercices.enumerated().compactMap { index, original in
                    guard canonicalChapter(original.sousPartie) == canonicalChapter(topic) else { return nil }
                    let alternatives = (variants[String(index)] ?? []).map { original.applying($0) }
                    let displayed = alternatives.randomElement() ?? original
                    let key = exerciseKey(original)
                    let identity = keyCounts[key, default: 0] > 1 ? "\(key)-\(index)" : key
                    return ExerciseRecord(exercise: displayed, source: file.fichier, identity: identity, alternatives: alternatives)
                }
            }
            exercises = found.filter { supportedExercise($0.exercise) }
            courses = found.filter { supportedCourse($0.exercise) }
            unsupported = found.count - exercises.count - courses.count
        } catch { message = "Impossible de charger les exercices inclus dans l’application." }
    }
}

struct ExercisePanel<Content: View>: View {
    let title: String?
    @ViewBuilder let content: Content
    init(_ title: String? = nil, @ViewBuilder content: () -> Content) {
        self.title = title; self.content = content()
    }
    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            if let title { Text(title).font(.headline).foregroundStyle(SitePalette.indigo) }
            content
        }.frame(maxWidth: .infinity, alignment: .leading).padding(20).modifier(SiteCard())
    }
}

struct NativeExerciseView: View {
    let record: ExerciseRecord
    @EnvironmentObject private var progress: LocalProgress
    @State private var exercise: Exercise
    init(record: ExerciseRecord) {
        self.record = record
        _exercise = State(initialValue: record.exercise)
        _shuffled = State(initialValue: record.exercise.choix.components(separatedBy: "|").map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }.shuffled())
    }
    @State private var shuffled: [String]
    @State private var arranged: [String] = []
    @State private var matches: [Int: String] = [:]
    @State private var selected: Set<String> = []
    @State private var answers: [Int: Bool] = [:]
    @State private var number = ""
    @State private var completed: [Int: String] = [:]
    @State private var checked = false
    @State private var wasCorrect = false
    @State private var hint = false
    private var kind: String { exercise.type.lowercased() }
    private var choices: [String] { exercise.choix.components(separatedBy: "|").map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty } }
    private var expected: [String] { exercise.reponse.components(separatedBy: "|").map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty } }
    private var pairs: [[String]] { choices.map { $0.replacingOccurrences(of: "→", with: "->").components(separatedBy: "->").map { $0.trimmingCharacters(in: .whitespacesAndNewlines) } } }
    private var completionFields: [CompletionField] { (completionPieces(exercise.choix) ?? []).compactMap(\.field) }
    private var canVerify: Bool {
        switch kind {
        case "ordre": return arranged.count == choices.count
        case "associer": return matches.count == pairs.count && pairs.indices.allSatisfy { !(matches[$0] ?? "").isEmpty }
        case "completer": return !completionFields.isEmpty && completionFields.allSatisfy { !(completed[$0.index] ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
        case "nombre": return plainNumber(number) != nil
        case "vrai-faux": return answers.count == choices.count
        default: return !selected.isEmpty
        }
    }
    private func isCorrect() -> Bool {
        switch kind {
        case "ordre": return arranged == choices
        case "associer": return pairs.indices.allSatisfy { matches[$0] == pairs[$0][1] }
        case "completer": return completionFields.allSatisfy { completionEqual(completed[$0.index] ?? "", $0.answer, fraction: $0.fraction) }
        case "nombre": guard let a = plainNumber(number), let b = plainNumber(exercise.reponse) else { return false }; return abs(a - b) <= (plainNumber(exercise.tolerance) ?? 0) + 1e-9
        case "vrai-faux": return choices.indices.allSatisfy { answers[$0] == expected[$0].uppercased().hasPrefix("V") }
        default: return selected == Set(expected)
        }
    }
    private var correctionText: String {
        if !exercise.correction.isEmpty { return exercise.correction }
        switch kind {
        case "completer": return "Réponses : " + completionFields.map(\.answer).joined(separator: " · ")
        case "ordre": return choices.enumerated().map { "\($0.offset + 1). \($0.element)" }.joined(separator: "\n")
        case "associer": return pairs.map { $0[0] + " → " + $0[1] }.joined(separator: "\n")
        case "vrai-faux": return zip(choices, expected).map { pair in pair.0 + " : " + pair.1 }.joined(separator: "\n")
        default: return "Réponse : " + exercise.reponse
        }
    }
    var body: some View {
        ScrollView {
          VStack(alignment: .leading, spacing: 16) {
            HStack {
                SiteBadge(title: "À TOI DE JOUER", icon: "pencil.and.outline")
                Spacer()
                Image(systemName: "sparkles").foregroundStyle(SitePalette.violet)
            }
            ExercisePanel {
                if let image = courseImage(exercise.image) { Image(uiImage: image).resizable().scaledToFit().accessibilityLabel("Illustration de l’exercice") }
                Text(exercise.enonce).font(.headline)
            }
            ExercisePanel("Ta réponse") {
                if kind == "ordre" {
                    Text("Appuie sur les étapes dans le bon ordre ; touche une étape choisie pour la retirer.").font(.footnote)
                    ForEach(shuffled, id: \.self) { choice in
                        Button {
                            checked = false
                            if let index = arranged.firstIndex(of: choice) { arranged.remove(at: index) } else { arranged.append(choice) }
                        } label: { HStack { Text(arranged.firstIndex(of: choice).map { "\($0 + 1)." } ?? "○"); Text(choice) } }.foregroundStyle(.primary)
                    }
                } else if kind == "associer" {
                    ForEach(Array(pairs.enumerated()), id: \.offset) { index, pair in
                        VStack(alignment: .leading) {
                            Text(pair[0])
                            Picker("Associer", selection: Binding(get: { matches[index] ?? "" }, set: { matches[index] = $0; checked = false })) {
                                Text("Choisir…").tag("")
                                ForEach(pairs.map { $0[1] }.sorted(), id: \.self) { choice in Text(choice).tag(choice) }
                            }
                        }
                    }
                } else if kind == "completer" {
                    ForEach(Array((completionPieces(exercise.choix) ?? []).enumerated()), id: \.offset) { _, piece in
                        if let field = piece.field {
                            if field.choices.isEmpty {
                                TextField(field.fraction ? "Fraction : numérateur/dénominateur" : "Réponse", text: Binding(get: { completed[field.index] ?? "" }, set: { completed[field.index] = $0; checked = false }))
                            } else {
                                Picker("Choisir", selection: Binding(get: { completed[field.index] ?? "" }, set: { completed[field.index] = $0; checked = false })) {
                                    Text("Choisir…").tag("")
                                    ForEach(field.choices, id: \.self) { choice in Text(choice).tag(choice) }
                                }
                            }
                        } else { Text(piece.text) }
                    }
                } else if kind == "nombre" {
                    TextField("Réponse", text: $number).keyboardType(.numbersAndPunctuation).onChange(of: number) { _ in checked = false }
                } else if kind == "vrai-faux" {
                    ForEach(Array(choices.enumerated()), id: \.offset) { index, choice in
                        VStack(alignment: .leading) {
                            Text(choice)
                            HStack {
                                Button { answers[index] = true; checked = false } label: { Label("Vrai", systemImage: answers[index] == true ? "largecircle.fill.circle" : "circle") }
                                Button { answers[index] = false; checked = false } label: { Label("Faux", systemImage: answers[index] == false ? "largecircle.fill.circle" : "circle") }
                            }.buttonStyle(.borderless)
                        }
                    }
                } else {
                    ForEach(choices, id: \.self) { choice in
                        Button {
                            checked = false
                            if kind == "qcm" { selected = [choice] }
                            else if selected.contains(choice) { selected.remove(choice) } else { selected.insert(choice) }
                        } label: { Label(choice, systemImage: selected.contains(choice) ? "checkmark.circle.fill" : "circle") }
                            .foregroundStyle(.primary)
                    }
                }
                Button {
                    wasCorrect = isCorrect(); checked = true
                    progress.record(key: record.source + "|" + record.identity, correct: wasCorrect)
                } label: {
                    Label("Vérifier ma réponse", systemImage: "checkmark.circle.fill")
                        .font(.headline).frame(maxWidth: .infinity).padding(.vertical, 13)
                }.buttonStyle(.borderedProminent).tint(SitePalette.indigo).disabled(!canVerify)
            }
            if checked {
                ExercisePanel(wasCorrect ? "Bonne réponse !" : "Ce n’est pas encore ça") {
                    Text(correctionText)
                }
            }
            if !exercise.aide.isEmpty {
                ExercisePanel { Button { hint.toggle() } label: { Label(hint ? "Masquer le coup de pouce" : "Coup de pouce", systemImage: "lightbulb.fill").font(.headline) }; if hint { Text(exercise.aide) } }
            }
            if record.alternatives.count > 1 {
                ExercisePanel { Button("Refaire avec d’autres nombres") {
                    let other = record.alternatives.filter { $0.enonce != exercise.enonce || $0.choix != exercise.choix || $0.reponse != exercise.reponse }
                    if let next = other.randomElement() { exercise = next }
                    selected = []; answers = [:]; completed = [:]; arranged = []; matches = [:]; number = ""; checked = false; hint = false
                    shuffled = exercise.choix.components(separatedBy: "|").map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }.shuffled()
                } }
            }
          }.frame(maxWidth: 760).padding(.horizontal, 16).padding(.top, 12).padding(.bottom, 32)
        }.background(SiteBackground()).navigationTitle("Exercice").navigationBarTitleDisplayMode(.inline)
    }
}

// Référence fixe lorsqu’elle existe ; sinon FNV-1a sur les unités UTF-16, comme le site.
func exerciseKey(_ exercise: Exercise) -> String {
    if let ref = exercise.ref?.lowercased(), ref.range(of: "^[0-9a-f]{8}$", options: .regularExpression) != nil { return ref }
    let text = [exercise.type.lowercased(), exercise.enonce, exercise.choix, exercise.reponse]
        .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.joined(separator: "\u{1}")
    var hash: UInt32 = 0x811c9dc5
    for unit in text.utf16 { hash = (hash ^ UInt32(unit)) &* 0x01000193 }
    return String(format: "%08x", hash)
}

func courseImage(_ name: String) -> UIImage? {
    guard name.range(of: "^[A-Za-z0-9_.-]+\\.png$", options: .regularExpression) != nil,
          let url = Bundle.main.url(forResource: name, withExtension: nil, subdirectory: "Content/images") else { return nil }
    return UIImage(contentsOfFile: url.path)
}
func supportedCourse(_ e: Exercise) -> Bool {
    guard e.type.lowercased() == "cours", e.variables.isEmpty, e.figure.isEmpty else { return false }
    if !e.image.isEmpty && courseImage(e.image) == nil { return false }
    if e.image.isEmpty && e.enonce.contains("[image]") { return false }
    return !e.enonce.contains("{") && !e.enonce.contains("$") && !e.enonce.contains("<") && !e.enonce.contains("[arbre]")
}
func readableCourse(_ text: String) -> String {
    text.replacingOccurrences(of: "[retenir]", with: "\nÀ retenir\n")
        .replacingOccurrences(of: "[/retenir]", with: "\n")
        .replacingOccurrences(of: "[exemple]", with: "\nExemple\n")
        .replacingOccurrences(of: "[/exemple]", with: "\n")
        .replacingOccurrences(of: "**", with: "")
        .replacingOccurrences(of: "(?m)^#{1,3}\\s*", with: "", options: .regularExpression)
}
struct SimpleCourseView: View {
    let exercise: Exercise
    var body: some View {
        let chunks = exercise.enonce.components(separatedBy: "[image]")
        let image = courseImage(exercise.image)
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                if chunks.count == 1, let image { Image(uiImage: image).resizable().scaledToFit().accessibilityLabel("Illustration du cours") }
                ForEach(Array(chunks.enumerated()), id: \.offset) { index, chunk in
                    if index > 0, let image { Image(uiImage: image).resizable().scaledToFit().accessibilityLabel("Illustration du cours") }
                    Text(readableCourse(chunk)).frame(maxWidth: .infinity, alignment: .leading).textSelection(.enabled)
                }
            }
            .frame(maxWidth: 700, alignment: .leading)
            .padding(20).modifier(SiteCard()).padding(16)
        }.background(SiteBackground()).navigationTitle("Cours").navigationBarTitleDisplayMode(.inline)
    }
}

struct LocalAttempt: Codable { var attempts: Int; var solved: Bool }
@MainActor final class LocalProgress: ObservableObject {
    @Published private(set) var records: [String: LocalAttempt]
    private let key = "local.progress.v1"
    init() {
        if let data = UserDefaults.standard.data(forKey: "local.progress.v1"),
           let value = try? JSONDecoder().decode([String: LocalAttempt].self, from: data) { records = value }
        else { records = [:] }
    }
    func record(key: String, correct: Bool) {
        var item = records[key] ?? LocalAttempt(attempts: 0, solved: false)
        item.attempts += 1; item.solved = item.solved || correct; records[key] = item
        if let data = try? JSONEncoder().encode(records) { UserDefaults.standard.set(data, forKey: self.key) }
    }
    func reset() { records = [:]; UserDefaults.standard.removeObject(forKey: key) }
    var solvedCount: Int { records.values.filter(\.solved).count }
    var attemptCount: Int { records.values.reduce(0) { $0 + $1.attempts } }
}
struct ProgressSummaryView: View {
    @EnvironmentObject private var progress: LocalProgress
    @Environment(\.dismiss) private var dismiss
    @State private var confirm = false
    var body: some View {
        NavigationStack {
            List {
                Section("Sur cet appareil") {
                    LabeledContent("Exercices réussis", value: "\(progress.solvedCount)")
                    LabeledContent("Tentatives", value: "\(progress.attemptCount)")
                    Text("Ces résultats ne sont pas synchronisés avec le site ni avec d’autres appareils.").font(.footnote).foregroundStyle(.secondary)
                }
                Section { Button("Effacer ma progression", role: .destructive) { confirm = true } }
            }
            .navigationTitle("Ma progression")
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Fermer") { dismiss() } } }
            .confirmationDialog("Effacer toute la progression sur cet appareil ?", isPresented: $confirm, titleVisibility: .visible) {
                Button("Effacer", role: .destructive) { progress.reset() }
            }
        }
    }
}

#if DEBUG
// Only used by the automated simulator screenshots; absent from Release builds.
struct DesignPreviewView: View {
    let screen: String
    @StateObject private var catalog = Catalog()
    @StateObject private var progress = LocalProgress()
    var body: some View {
        NavigationStack {
            Group {
                if let chapter = catalog.chapters.first(where: { $0.niveau == "6e" }) {
                    switch screen {
                    case "level":
                        LevelView(level: Level.all[0], chapters: catalog.chapters.filter { $0.niveau == "6e" }, exerciseFiles: catalog.exerciseFiles)
                    case "chapter":
                        ChapterView(chapter: chapter, exerciseFiles: catalog.exerciseFiles)
                    case "topic":
                        TopicExerciseView(topic: chapter.sousParties[0].label, files: catalog.exerciseFiles.filter { $0.niveau == chapter.niveau && canonicalChapter($0.chapitre) == canonicalChapter(chapter.chapitre) })
                    case "exercise":
                        if let record = sampleExercise() { NativeExerciseView(record: record) } else { Text("Exercice indisponible") }
                    default: SiteHomeView(catalog: catalog)
                    }
                } else { ProgressView() }
            }
        }.environmentObject(progress).tint(SitePalette.indigo).task { await catalog.load() }
    }
    private func sampleExercise() -> ExerciseRecord? {
        guard let url = Bundle.main.url(forResource: "6e-n1-nombres-entiers", withExtension: "json", subdirectory: "Content/exercices"),
              let data = try? Data(contentsOf: url),
              let document = try? JSONDecoder().decode(ExerciseDocument.self, from: data),
              let exercise = document.exercices.first(where: { supportedExercise($0) }) else { return nil }
        return ExerciseRecord(exercise: exercise, source: "preview", identity: "sample", alternatives: [])
    }
}
#endif
