import UIKit

@main
final class AppDelegate: UIResponder, UIApplicationDelegate {
    var window: UIWindow?
    func application(_ app: UIApplication, didFinishLaunchingWithOptions o: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        #if DEBUG
 if ProcessInfo.processInfo.environment["NX_RAZ"] != nil, let id = Bundle.main.bundleIdentifier { UserDefaults.standard.removePersistentDomain(forName: id) }
 #endif
        let w = UIWindow(frame: UIScreen.main.bounds)
        w.rootViewController = BrowserVC()
        w.makeKeyAndVisible()
 window = w
        return true
    }
}

struct Link: Codable, Equatable { var t: String; var u: String }

/// Réglages, favoris, historique, raccourcis et onglets : tout reste sur l'iPhone.
final class Store {
    static let shared = Store()
    private let d = UserDefaults.standard

    func bool(_ k: String, _ def: Bool) -> Bool { d.object(forKey: k) as? Bool ?? def }
    func int(_ k: String, _ def: Int) -> Int { d.object(forKey: k) as? Int ?? def }
    func str(_ k: String, _ def: String) -> String { d.string(forKey: k) ?? def }
    func strings(_ k: String) -> [String] { d.stringArray(forKey: k) ?? [] }
    func put(_ k: String, _ v: Any) { d.set(v, forKey: k) }

    func links(_ k: String) -> [Link] {
        if let x = d.data(forKey: k), let l = try? JSONDecoder().decode([Link].self, from: x) { return l }
        if k == "shortcuts" {
     return [Link(t: "YouTube", u: "https://m.youtube.com/"), Link(t: "Wikipédia", u: "https://fr.m.wikipedia.org/"),
      Link(t: "Discord", u: "https://discord.com/app"), Link(t: "Nitroxyde", u: "https://nitroxyde.fr/")]
 }
        return []
    }
    func links(_ k: String, _ l: [Link]) { if let x = try? JSONEncoder().encode(l) { d.set(x, forKey: k) } }

    func isBookmarked(_ u: String) -> Bool { links("bookmarks").contains { $0.u == u } }
    func toggleBookmark(_ l: Link) -> Bool {
 var a = links("bookmarks")
        if let i = a.firstIndex(where: { $0.u == l.u }) { a.remove(at: i); links("bookmarks", a); return false }
 a.append(l); links("bookmarks", a); return true
    }
    func addHistory(_ l: Link) { links("history", Array(([l] + links("history").filter { $0.u != l.u }).prefix(500))) }
}

extension UIColor {
    convenience init(hex: UInt32) {
        self.init(red: CGFloat(hex >> 16 & 255) / 255, green: CGFloat(hex >> 8 & 255) / 255, blue: CGFloat(hex & 255) / 255, alpha: 1)
    }
}

/// Mêmes couleurs que sur PC et Android
struct Theme {
    let id: String, bg: UIColor, bar: UIColor, field: UIColor, tx: UIColor, dim: UIColor, ac: UIColor, line: UIColor, light: Bool, special: Bool

    static let names: [(String, String)] = [("dark", "Sombre"), ("light", "Clair"), ("tron", "TRON"), ("matrix", "Matrix"), ("outrun", "Outrun · Nightcall")]
    static func name(_ id: String) -> String { names.first { $0.0 == id }?.1 ?? "Sombre" }

    private static func make(_ id: String, _ c: [UInt32], light: Bool = false, special: Bool = false) -> Theme {
        Theme(id: id, bg: UIColor(hex: c[0]), bar: UIColor(hex: c[1]), field: UIColor(hex: c[2]), tx: UIColor(hex: c[3]),
       dim: UIColor(hex: c[4]), ac: UIColor(hex: c[5]), line: UIColor(hex: c[6]), light: light, special: special)
    }
    static func get(_ id: String) -> Theme {
 switch id {
 case "light": return make(id, [0xffffff, 0xf1f3f6, 0xffffff, 0x14171c, 0x5f6873, 0x4d7cff, 0xcfd6de], light: true)
 case "tron": return make(id, [0x000000, 0x02070b, 0x000000, 0xe6fbff, 0x5fa8bf, 0x00e5ff, 0x0b4a63], special: true)
 case "matrix": return make(id, [0x000300, 0x020a03, 0x000000, 0xc9ffd6, 0x4fa864, 0x1cff5b, 0x0c3a17], special: true)
        case "outrun": return make(id, [0x12031f, 0x1c0630, 0x12031f, 0xffe8fb, 0xc58bd6, 0xff4fd8, 0x4a1670], special: true)
 default: return make("dark", [0x050506, 0x101114, 0x050506, 0xeef2f7, 0x7b828c, 0xa9c8ff, 0x2a2b31])
 }
    }
}

struct Engine {
    let id: String, name: String, url: String
    static let all = [
        Engine(id: "duckduckgo", name: "DuckDuckGo", url: "https://duckduckgo.com/?q="), Engine(id: "google", name: "Google", url: "https://www.google.com/search?q="),
        Engine(id: "brave", name: "Brave", url: "https://search.brave.com/search?q="), Engine(id: "ecosia", name: "Ecosia", url: "https://www.ecosia.org/search?q="),
        Engine(id: "startpage", name: "Startpage", url: "https://www.startpage.com/do/search?q="), Engine(id: "qwant", name: "Qwant", url: "https://www.qwant.com/?q=")]
    static var current: Engine { let id = Store.shared.str("engine", "duckduckgo"); return all.first { $0.id == id } ?? all[0] }
}

enum Web {
    static let dir = Bundle.main.resourceURL!.appendingPathComponent("web", isDirectory: true)
    static let version = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.0.0"

    static func enc(_ s: String) -> String { s.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? "" }
    static func page(_ name: String, _ hash: String) -> URL { URL(string: dir.appendingPathComponent(name).absoluteString + "#" + enc(hash))! }
    static func host(_ u: String) -> String {
        guard let h = URL(string: u)?.host?.lowercased() else { return u }
        return h.hasPrefix("www.") ? String(h.dropFirst(4)) : h
    }
    /// Texte de la barre d'adresse : adresse ou recherche
    static func resolve(_ text: String) -> URL? {
        let q = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if q.range(of: "^https?://", options: [.regularExpression, .caseInsensitive]) != nil, let u = URL(string: q) { return u }
        if q.range(of: "^(localhost|[\\w-]+(\\.[\\w-]+)+)(:\\d+)?(/\\S*)?$", options: .regularExpression) != nil, let u = URL(string: "https://" + q) { return u }
        return URL(string: Engine.current.url + enc(q))
    }
    /// Paramètres de suivi retirés (utm_, fbclid, gclid…) ; nil si rien à changer
    static func clean(_ u: URL) -> URL? {
        guard var c = URLComponents(url: u, resolvingAgainstBaseURL: false), let q = c.percentEncodedQueryItems else { return nil }
        let k = q.filter { $0.name.range(of: "^(utm_[a-z_]+|fbclid|gclid|msclkid|igshid|mc_eid|yclid)$", options: [.regularExpression, .caseInsensitive]) == nil }
        if k.count == q.count { return nil }
        c.percentEncodedQueryItems = k.isEmpty ? nil : k
 return c.url
    }
}
