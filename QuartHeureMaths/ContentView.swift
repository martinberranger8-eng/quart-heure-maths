import SwiftUI
import WebKit
import CommonCrypto
import Security

// Catalog comes from the same publicly published data as the website.
struct SiteData: Decodable { let videos: Videos; let exercices: [ExerciseFile] }
struct ExerciseFile: Decodable {
    let fichier: String
    let niveau: String
    let chapitre: String
}
struct ExerciseDocument: Decodable { let exercices: [Exercise] }
struct ExerciseRecord { let exercise: Exercise; let source: String }
struct Exercise: Decodable {
    let sousPartie, type, enonce, reponse, choix, correction, image, variables, figure, aide: String
    let ref: String?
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
            let url = URL(string: "https://lequartheuremaths.fr/donnees/publie/site.json")!
            var request = URLRequest(url: url)
            request.cachePolicy = .reloadIgnoringLocalCacheData
            let (data, response) = try await URLSession.shared.data(for: request)
            guard let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
                throw URLError(.badServerResponse)
            }
            let site = try JSONDecoder().decode(SiteData.self, from: data)
            chapters = site.videos.chapitres
            exerciseFiles = site.exercices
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
    @StateObject private var session = StudentSession()
    @State private var showingLogin = false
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
                ToolbarItemGroup(placement: .navigationBarTrailing) {
                    Button { Task { await catalog.load() } } label: {
                        Image(systemName: "arrow.clockwise")
                    }.accessibilityLabel("Actualiser le catalogue")
                    Button { showingLogin = true } label: {
                        Image(systemName: session.id == nil ? "person.crop.circle" : "person.crop.circle.fill")
                    }.accessibilityLabel("Code élève")
                }
            }
            .navigationDestination(for: Level.self) { level in LevelView(level: level, chapters: catalog.chapters.filter { $0.niveau == level.id }, exerciseFiles: catalog.exerciseFiles) }
        }
        .tint(.orange)
        .environmentObject(session)
        .sheet(isPresented: $showingLogin) { LoginView().environmentObject(session) }
        .task { await catalog.load() }
    }
}

struct LevelView: View {
    let level: Level
    let chapters: [Chapter]
    let exerciseFiles: [ExerciseFile]
    @State private var search = ""
    var filtered: [Chapter] {
        search.isEmpty ? chapters : chapters.filter { $0.chapitre.localizedCaseInsensitiveContains(search) || $0.section.localizedCaseInsensitiveContains(search) }
    }
    var body: some View {
        List {
            if chapters.isEmpty { Text("Les cours de ce niveau arrivent progressivement.").foregroundStyle(.secondary) }
            ForEach(filtered) { chapter in
                NavigationLink {
                    ChapterView(chapter: chapter, exerciseFiles: exerciseFiles)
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
    let exerciseFiles: [ExerciseFile]
    var body: some View {
        List {
            Section("Notions") {
                ForEach(chapter.sousParties) { topic in
                    VStack(alignment: .leading, spacing: 4) {
                        NavigationLink {
                            TopicExerciseView(topic: topic.label, files: exerciseFiles.filter { $0.niveau == chapter.niveau && canonicalChapter($0.chapitre) == canonicalChapter(chapter.chapitre) })
                        } label: { Text(topic.label).font(.headline) }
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
                Text("Les exercices natifs et la synchronisation sont en cours de développement ; seule une partie des cours et des QCM est disponible dans cette version de travail.")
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

// QCM statiques uniquement : les autres formats ne sont jamais corrigés au hasard.
func supportedQCM(_ e: Exercise) -> Bool {
    guard e.type.lowercased() == "qcm", e.variables.isEmpty, e.image.isEmpty, e.figure.isEmpty else { return false }
    let fields = [e.enonce, e.reponse, e.choix, e.aide, e.correction]
    guard !fields.contains(where: { $0.contains("{") || $0.contains("<") || $0.contains("$") || $0.contains("[") }) else { return false }
    let choices = e.choix.components(separatedBy: "|").map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }
    let answer = e.reponse.trimmingCharacters(in: .whitespacesAndNewlines)
    return choices.count >= 2 && Set(choices).count == choices.count && choices.filter { $0 == answer }.count == 1
}

struct TopicExerciseView: View {
    let topic: String
    let files: [ExerciseFile]
    @State private var exercises: [ExerciseRecord] = []
    @State private var courses: [ExerciseRecord] = []
    @State private var unsupported = 0
    @State private var loading = true
    @State private var message: String?
    var body: some View {
        List {
            if loading { ProgressView("Chargement des exercices…") }
            else if let message { Text(message) }
            else {
                Section {
                    Text("Version de travail : seuls certains QCM sont disponibles. Avec un code élève, les réponses vérifiées sont envoyées au site.").font(.footnote).foregroundStyle(.secondary)
                }
                if !courses.isEmpty {
                    Section("Cours pas à pas") {
                        ForEach(Array(courses.enumerated()), id: \.offset) { index, course in
                            NavigationLink("Étape \(index + 1)") { SimpleCourseView(exercise: course.exercise) }
                        }
                    }
                }
                Section("QCM disponibles") {
                    if exercises.isEmpty { Text("Aucun QCM compatible dans cette notion pour le moment.") }
                    ForEach(Array(exercises.enumerated()), id: \.offset) { index, exercise in
                        NavigationLink("Exercice \(index + 1)") { StaticQCMView(record: exercise) }
                    }
                }
                if unsupported > 0 { Text("\(unsupported) autre(s) exercice(s) ne sont pas encore disponibles en natif.").font(.footnote).foregroundStyle(.secondary) }
            }
        }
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
                      let url = URL(string: "https://lequartheuremaths.fr/donnees/publie/exercices/\(file.fichier).json") else { continue }
                let (data, response) = try await URLSession.shared.data(from: url)
                guard let response = response as? HTTPURLResponse, (200..<300).contains(response.statusCode) else { throw URLError(.badServerResponse) }
                let decoded = try JSONDecoder().decode(ExerciseDocument.self, from: data)
                found += decoded.exercices.filter { canonicalChapter($0.sousPartie) == canonicalChapter(topic) }.map { ExerciseRecord(exercise: $0, source: file.fichier) }
            }
            exercises = found.filter { supportedQCM($0.exercise) }
            courses = found.filter { supportedCourse($0.exercise) }
            unsupported = found.count - exercises.count - courses.count
        } catch { message = "Impossible de charger les exercices. Vérifie ta connexion et réessaie." }
    }
}

struct StaticQCMView: View {
    let record: ExerciseRecord
    @EnvironmentObject private var session: StudentSession
    private var exercise: Exercise { record.exercise }
    @State private var selection: String?
    @State private var saving = false
    @State private var saveError: String?
    @State private var saved = false
    @State private var checked = false
    @State private var hint = false
    var choices: [String] { exercise.choix.components(separatedBy: "|").map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty } }
    var body: some View {
        Form {
            Section { Text(exercise.enonce).font(.headline) }
            Section("Ta réponse") {
                ForEach(choices, id: \.self) { choice in
                    Button { selection = choice; checked = false; saveError = nil; saved = false } label: {
                        Label(choice, systemImage: selection == choice ? "largecircle.fill.circle" : "circle")
                    }.foregroundStyle(.primary).disabled(saving)
                }
                Button(saving ? "Enregistrement…" : "Vérifier") {
                    checked = true; saved = false; saveError = nil
                    guard let selection, session.id != nil else { return }
                    let correct = selection == exercise.reponse.trimmingCharacters(in: .whitespacesAndNewlines)
                    saving = true
                    Task {
                        do { try await session.sendExercise(record, correct: correct); saved = true }
                        catch { saveError = "Réponse non enregistrée sur le site. Vérifie ta connexion puis réessaie." }
                        saving = false
                    }
                }.disabled(selection == nil || saving)
                if saved { Label("Réponse enregistrée sur le site", systemImage: "checkmark.circle").font(.footnote) }
                if let saveError { Text(saveError).foregroundStyle(.red).font(.footnote) }
            }
            if checked {
                Section(selection == exercise.reponse.trimmingCharacters(in: .whitespacesAndNewlines) ? "Bonne réponse" : "Ce n’est pas encore ça") {
                    Text(exercise.correction.isEmpty ? "Réponse : \(exercise.reponse)" : exercise.correction)
                }
            }
            if !exercise.aide.isEmpty {
                Section { Button(hint ? "Masquer le coup de pouce" : "Coup de pouce") { hint.toggle() }; if hint { Text(exercise.aide) } }
            }
        }.navigationTitle("Exercice").navigationBarTitleDisplayMode(.inline)
    }
}

// Les identifiants dérivés sont des secrets : stockage uniquement dans le trousseau local.
private enum StudentKeychain {
    static let service = "fr.lequartheuremaths.student-session"
    static func load() -> String? {
        let query: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service,
                                    kSecAttrAccount as String: "student", kSecReturnData as String: true,
                                    kSecMatchLimit as String: kSecMatchLimitOne]
        var item: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &item) == errSecSuccess,
              let data = item as? Data, let id = String(data: data, encoding: .utf8),
              id.range(of: "^[0-9a-f]{32}$", options: .regularExpression) != nil else { return nil }
        return id
    }
    static func remove() {
        SecItemDelete([kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service, kSecAttrAccount as String: "student"] as CFDictionary)
    }
    static func save(_ id: String) throws {
        remove()
        let query: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service,
                                    kSecAttrAccount as String: "student", kSecValueData as String: Data(id.utf8),
                                    kSecAttrAccessible as String: kSecAttrAccessibleWhenUnlockedThisDeviceOnly]
        guard SecItemAdd(query as CFDictionary, nil) == errSecSuccess else { throw URLError(.cannotCreateFile) }
    }
}
private func studentID(_ code: String) throws -> String {
    let bytes = Array(code.uppercased().utf8.filter { (65...90).contains($0) || (48...57).contains($0) })
    guard !bytes.isEmpty else { throw URLError(.badURL) }
    let salt = Array("lqhm-identifiant".utf8)
    let outputLength = 16
    var output = [UInt8](repeating: 0, count: outputLength)
    let status = bytes.withUnsafeBytes { password in
        salt.withUnsafeBytes { saltBuffer in
            CCKeyDerivationPBKDF(CCPBKDFAlgorithm(kCCPBKDF2), password.baseAddress!.assumingMemoryBound(to: Int8.self), bytes.count,
                                saltBuffer.baseAddress!.assumingMemoryBound(to: UInt8.self), salt.count,
                                CCPseudoRandomAlgorithm(kCCPRFHmacAlgSHA256), 150_000, &output, outputLength)
        }
    }
    guard status == kCCSuccess else { throw URLError(.unknown) }
    return output.map { String(format: "%02x", $0) }.joined()
}
@MainActor final class StudentSession: ObservableObject {
    @Published var id: String? = StudentKeychain.load()
    @Published var busy = false
    @Published var message: String?
    func login(code: String, remember: Bool) async {
        guard !code.isEmpty else { message = "Saisis ton code élève."; return }
        busy = true; defer { busy = false }
        do {
            let derived = try await Task.detached(priority: .userInitiated) { try studentID(code) }.value
            var request = URLRequest(url: URL(string: "https://lequartheuremaths.fr/api/connexion-code.php")!)
            request.httpMethod = "POST"; request.setValue("application/json", forHTTPHeaderField: "Content-Type")
            request.httpBody = try JSONSerialization.data(withJSONObject: ["id": derived])
            let (data, response) = try await URLSession.shared.data(for: request)
            guard let response = response as? HTTPURLResponse, (200..<300).contains(response.statusCode),
                  let object = try JSONSerialization.jsonObject(with: data) as? [String: Any] else { throw URLError(.badServerResponse) }
            guard object["ok"] as? Bool == true else { message = "Code inconnu ou expiré. Vérifie-le et réessaie."; return }
            if remember { try StudentKeychain.save(derived) } else { StudentKeychain.remove() }
            id = derived; message = nil
        } catch { message = "Connexion impossible. Vérifie le réseau et réessaie." }
    }
    func sendExercise(_ record: ExerciseRecord, correct: Bool) async throws {
        guard let id else { throw URLError(.userAuthenticationRequired) }
        // Le site utilise le même identifiant dérivé pour rouvrir la session et poster une tentative.
        func post(_ path: String, _ body: [String: Any]) async throws {
            var request = URLRequest(url: URL(string: "https://lequartheuremaths.fr" + path)!)
            request.httpMethod = "POST"; request.setValue("application/json", forHTTPHeaderField: "Content-Type")
            request.httpBody = try JSONSerialization.data(withJSONObject: body)
            let (data, response) = try await URLSession.shared.data(for: request)
            guard let response = response as? HTTPURLResponse, (200..<300).contains(response.statusCode),
                  let object = try JSONSerialization.jsonObject(with: data) as? [String: Any], object["erreur"] == nil else { throw URLError(.badServerResponse) }
            guard object["ok"] as? Bool == true else { throw URLError(.badServerResponse) }
        }
        try await post("/api/connexion-code.php", ["id": id])
        try await post("/api/progression.php", ["a": "ex", "id": id, "f": record.source, "k": exerciseKey(record.exercise), "ok": correct])
    }
    func logout() {
        StudentKeychain.remove(); id = nil; message = nil
        // Le serveur maintient aussi un cookie de session.
        Task {
            var request = URLRequest(url: URL(string: "https://lequartheuremaths.fr/api/connexion-code.php")!)
            request.httpMethod = "POST"; request.setValue("application/json", forHTTPHeaderField: "Content-Type")
            request.httpBody = try? JSONSerialization.data(withJSONObject: ["deconnexion": true])
            _ = try? await URLSession.shared.data(for: request)
        }
    }
}
struct LoginView: View {
    @EnvironmentObject var session: StudentSession
    @Environment(\.dismiss) var dismiss
    @State private var code = ""
    @State private var rememberCode = true
    var body: some View {
        NavigationStack {
            Form {
                if session.id != nil {
                    Section { Label("Code élève enregistré", systemImage: "checkmark.circle") }
                    Section { Button("Se déconnecter", role: .destructive) { session.logout(); dismiss() } }
                } else {
                    Section("Ton code élève") {
                        SecureField("Code élève", text: $code).textInputAutocapitalization(.characters).autocorrectionDisabled()
                        Toggle("Retenir sur cet appareil", isOn: $rememberCode)
                        Button(session.busy ? "Connexion…" : "Se connecter") {
                            Task { await session.login(code: code, remember: rememberCode); if session.id != nil { code = ""; dismiss() } }
                        }.disabled(session.busy)
                        if let message = session.message { Text(message).foregroundStyle(.red).font(.footnote) }
                    }
                }
                Section { Text("Les réponses aux QCM compatibles sont envoyées au site. La synchronisation complète est encore en développement.").font(.footnote).foregroundStyle(.secondary) }
            }
            .navigationTitle("Code élève")
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Fermer") { dismiss() } } }
        }
    }
}

// Référence fixe lorsqu’elle existe ; sinon FNV-1a sur les unités UTF-16, comme le site.
func exerciseKey(_ exercise: Exercise) -> String {
    if let ref = exercise.ref?.lowercased(), ref.range(of: "^[0-9a-f]{8}$", options: .regularExpression) != nil { return ref }
    let text = ["qcm", exercise.enonce, exercise.choix, exercise.reponse]
        .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.joined(separator: "\u{1}")
    var hash: UInt32 = 0x811c9dc5
    for unit in text.utf16 { hash = (hash ^ UInt32(unit)) &* 0x01000193 }
    return String(format: "%08x", hash)
}

func supportedCourse(_ e: Exercise) -> Bool {
    guard e.type.lowercased() == "cours", e.variables.isEmpty, e.image.isEmpty, e.figure.isEmpty else { return false }
    return !e.enonce.contains("{") && !e.enonce.contains("$") && !e.enonce.contains("<") && !e.enonce.contains("[image]") && !e.enonce.contains("[arbre]")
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
        ScrollView {
            Text(readableCourse(exercise.enonce))
                .frame(maxWidth: 700, alignment: .leading)
                .padding(20)
                .textSelection(.enabled)
        }.navigationTitle("Cours").navigationBarTitleDisplayMode(.inline)
    }
}
