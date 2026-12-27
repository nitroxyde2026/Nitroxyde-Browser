import AVFoundation
import UIKit
import WebKit

/// Musique de fond : playlist du navigateur, ou musique propre au thème spécial. Elle se tait quand une page joue du son.
final class Music {
    var onChange: () -> Void = {}
    private(set) var tracks: [URL] = []
    private var player: AVAudioPlayer?
    private var theme = "dark", wanted = false, away = false, pageSound = false
    private var index = 0
    private let store = Store.shared

    init() {
        tracks = Music.audio("music")
 let saved = store.str("musicTrack", "Seismic Souls")
        index = tracks.firstIndex { $0.lastPathComponent.contains(saved) } ?? 0
 try? AVAudioSession.sharedInstance().setCategory(.ambient)
    }
    private static func audio(_ folder: String) -> [URL] {
        let l = (try? FileManager.default.contentsOfDirectory(at: Web.dir.appendingPathComponent(folder), includingPropertiesForKeys: nil)) ?? []
        return l.filter { ["mp3", "m4a"].contains($0.pathExtension.lowercased()) }.sorted { $0.lastPathComponent < $1.lastPathComponent }
    }

    private var themeTrack: URL? { Music.audio("themes/" + theme).first }
    private var target: URL? { themeTrack ?? (tracks.isEmpty ? nil : tracks[index % tracks.count]) }
    var isTheme: Bool { themeTrack != nil }
    var isPlaying: Bool { player?.isPlaying ?? false }
    var volume: Int { store.int("musicVol", 35) }
    var title: String { split().0 }
    var artist: String { split().1 }
    private func split() -> (String, String) {
        guard let n = target?.deletingPathExtension().lastPathComponent else { return ("", "") }
        guard let r = n.range(of: " - ", options: .backwards) else { return (n, "") }
        return (String(n[..<r.lowerBound]), String(n[r.upperBound...]))
    }
    var state: [String: Any] {
        ["has": target != nil, "playing": isPlaying, "title": title, "artist": artist, "theme": isTheme, "vol": volume, "index": index,
         "tracks": tracks.map { $0.deletingPathExtension().lastPathComponent }]
    }

    func setTheme(_ id: String) { theme = id; if player?.url != target { player?.stop(); player = nil; sync() }; onChange() }
    func setVolume(_ v: Int) { store.put("musicVol", max(0, min(100, v))); player?.volume = Float(volume) / 100 }
    func play() { wanted = true; sync(); onChange() }
    func toggle() { wanted = !isPlaying; sync(); onChange() }
    func next() { play(at: index + 1) }
    func play(at i: Int) {
 guard !isTheme, !tracks.isEmpty, i >= 0 else { return }
        index = i % tracks.count
        store.put("musicTrack", tracks[index].lastPathComponent)
 player?.stop(); player = nil; wanted = true; sync(); onChange()
    }
    func background(_ b: Bool) { away = b; sync() }
    /// Une vidéo ou un son démarre (ou s'arrête) dans une page
    func page(playing: Bool) {
        guard playing != pageSound else { return }
        pageSound = playing
        try? AVAudioSession.sharedInstance().setCategory(playing ? .playback : .ambient)   // le son d'une page continue écran verrouillé
        sync(); onChange()
    }
    private func sync() {
 guard wanted, !away, !pageSound, let t = target else { player?.pause(); return }
 if player == nil { player = try? AVAudioPlayer(contentsOf: t); player?.numberOfLoops = -1; player?.volume = Float(volume) / 100 }
        player?.play()
    }
}

/// Bloqueur : règles compilées par WebKit (même moteur que les bloqueurs de Safari), renouvelées chaque jour.
final class Blocker {
    static let shared = Blocker()
    private(set) var lists: [WKContentRuleList] = []
    private(set) var rules = 0
    var onChange: () -> Void = {}
    private let store = Store.shared
    private static let base = "https://github.com/nitroxyde2026/Nitroxyde-Browser/releases/download/ios-filtres/"
    private var loading = false

    struct Info: Codable { let version: Double; let files: Int; let rules: Int }
    var on: Bool { store.bool("adblock", true) }
    func isOff(_ host: String) -> Bool { store.strings("adblockOff").contains { host == $0 || host.hasSuffix("." + $0) } }
    func active(_ host: String) -> Bool { on && !isOff(host) }
    func setOff(_ host: String, _ off: Bool) {
 var l = store.strings("adblockOff").filter { $0 != host }
 if off { l.append(host) }
 store.put("adblockOff", l)
    }

    private var saved: URL { FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("filtres", isDirectory: true) }

    func start() {
        Task { @MainActor in
     let bundled = Bundle.main.resourceURL!.appendingPathComponent("filtres", isDirectory: true)
     let a = Self.info(bundled), b = Self.info(saved)
     if let b, b.version > (a?.version ?? 0), await load(saved, b) {} else if let a { _ = await load(bundled, a) }
            await update()
        }
    }
    private static func info(_ dir: URL) -> Info? { (try? Data(contentsOf: dir.appendingPathComponent("infos.json"))).flatMap { try? JSONDecoder().decode(Info.self, from: $0) } }

    @MainActor private func load(_ dir: URL, _ i: Info) async -> Bool {
        guard let st = WKContentRuleListStore.default() else { return false }
        var out: [WKContentRuleList] = []
 for n in 0..<i.files {
     let id = "nx-\(Int(i.version))-\(n)"
            if let l = try? await st.contentRuleList(forIdentifier: id) { out.append(l); continue }
     guard let json = try? String(contentsOf: dir.appendingPathComponent("regles-\(n).json"), encoding: .utf8) else { return false }
            do { if let l = try await st.compileContentRuleList(forIdentifier: id, encodedContentRuleList: json) { out.append(l) } }
     catch { NSLog("NX regles %d refusees : %@", n, "\(error)"); return false }
        }
        lists = out; rules = i.rules
        NSLog("NX bloqueur pret : %d fichiers, %d regles", out.count, i.rules)
        onChange()
        for old in await st.availableIdentifiers() ?? [] where old.hasPrefix("nx-") && !old.hasPrefix("nx-\(Int(i.version))-") { try? await st.removeContentRuleList(forIdentifier: old) }
        return true
    }

    /// Une fois par jour : nouvelles listes, sans mettre l'application à jour
    @MainActor func update() async {
 let last = store.int("filtresVus", 0), now = Int(Date().timeIntervalSince1970)
        guard !loading, now - last > 86400 else { return }
        loading = true; defer { loading = false }
        func get(_ f: String) async -> Data? {
     guard let (d, r) = try? await URLSession.shared.data(from: URL(string: Self.base + f)!), (r as? HTTPURLResponse)?.statusCode == 200 else { return nil }
     return d
        }
        guard let d = await get("infos.json"), let i = try? JSONDecoder().decode(Info.self, from: d), i.files < 30 else { return }
 store.put("filtresVus", now)
        if i.version <= max(Self.info(saved)?.version ?? 0, Self.info(Bundle.main.resourceURL!.appendingPathComponent("filtres"))?.version ?? 0) { return }
        try? FileManager.default.createDirectory(at: saved, withIntermediateDirectories: true)
 for n in 0..<i.files {
     guard let x = await get("regles-\(n).json") else { return }
     try? x.write(to: saved.appendingPathComponent("regles-\(n).json"))
        }
 if await load(saved, i) { try? d.write(to: saved.appendingPathComponent("infos.json")) }
    }

    // YouTube : les annonces sont retirées des données du lecteur avant qu'il ne les lise
    static let youtube = """
    (function(){if(!/(^|\\.)youtube(-nocookie)?\\.com$/.test(location.hostname))return;
    var K=['adPlacements','adSlots','playerAds','adBreakHeartbeatParams'];
    function cut(o,n){try{if(o&&typeof o==='object'){if(Array.isArray(o)){if(!n&&o.length<60)o.forEach(function(x){cut(x,1)})}else{K.forEach(function(k){if(k in o)delete o[k]});if(o.playerResponse)cut(o.playerResponse,1)}}}catch(e){}return o}
    JSON.parse=new Proxy(JSON.parse,{apply:function(f,t,a){return cut(Reflect.apply(f,t,a))}});
    Response.prototype.json=new Proxy(Response.prototype.json,{apply:function(f,t,a){return Reflect.apply(f,t,a).then(function(o){return cut(o)})}});
    ['ytInitialPlayerResponse','playerResponse'].forEach(function(k){var v;try{Object.defineProperty(window,k,{configurable:true,get:function(){return v},set:function(x){v=cut(x)}})}catch(e){}})})();
    """
    // Signale les sons joués par la page, pour couper la musique du navigateur
    static let media = """
    (function(){var on=false;function rep(){var p=[].some.call(document.querySelectorAll('video,audio'),function(m){return !m.paused&&!m.ended&&!m.muted&&m.volume>0});if(p!==on){on=p;webkit.messageHandlers.nxMedia.postMessage(p)}}
    ['playing','pause','ended','volumechange','emptied'].forEach(function(e){document.addEventListener(e,function(){setTimeout(rep,50)},true)});addEventListener('pagehide',function(){if(on){on=false;webkit.messageHandlers.nxMedia.postMessage(false)}})})();
    """
}

/// Nouvelle version annoncée sur nitroxyde.fr
struct Update { let version: String, notes: String }
enum Updater {
    static func fetch() async throws -> Update? {
        let u = URL(string: "https://www.nitroxyde.fr/version.json?t=\(Int(Date().timeIntervalSince1970))")!
 let (d, _) = try await URLSession.shared.data(from: u)
 guard let j = try JSONSerialization.jsonObject(with: d) as? [String: Any], let i = j["ios"] as? [String: Any], let v = i["version"] as? String else { return nil }
        return v.compare(Web.version, options: .numeric) == .orderedDescending ? Update(version: v, notes: i["notes"] as? String ?? "") : nil
    }
}
