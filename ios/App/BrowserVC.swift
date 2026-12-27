import UIKit
import WebKit

final class Tab {
    let web: WKWebView
    var title = "Nouvel onglet", thumb: UIImage?, desktop = false, popup = false
    var watch: [NSKeyValueObservation] = []
    init(_ w: WKWebView) { web = w }
    var url: String { web.url?.absoluteString ?? "" }
    var isWeb: Bool { web.url?.scheme?.hasPrefix("http") ?? false }
    var host: String { web.url?.host?.lowercased() ?? "" }
}

/// Évite que la page garde le navigateur en mémoire
private final class Relay: NSObject, WKScriptMessageHandler {
    weak var to: BrowserVC?
    func userContentController(_ c: WKUserContentController, didReceive m: WKScriptMessage) {
 if m.name == "nxMedia", let on = m.body as? Bool { to?.music.page(playing: on) }
 // Commandes : seulement depuis nos propres pages, jamais depuis un site
        if m.name == "nxCmd", m.frameInfo.isMainFrame, m.frameInfo.securityOrigin.protocol == "file", let w = m.webView, w.url?.isFileURL == true, let s = m.body as? String, s.hasPrefix("nx:"), let u = URL(string: s) { to?.command(u, w) }
    }
}

/// Nitroxyde pour iPhone et iPad : même interface que sur Android. Pages dans WebKit, le moteur imposé par Apple.
final class BrowserVC: UIViewController {
    let store = Store.shared, music = Music(), blocker = Blocker.shared
    private(set) var tabs: [Tab] = []
    private(set) var cur = -1
    var th = Theme.get("dark")

    private let bar = UIView(), host = UIView(), box = UIView(), progress = UIView(), row = UIStackView()
    private let field = UITextField(), lock = UIImageView()
    private let home = UIButton(type: .system), reload = UIButton(type: .system), tabsBtn = UIButton(type: .system), menuBtn = UIButton(type: .system)
    private let sug = UITableView()
    private var sugRows: [(icon: String, title: String, sub: String?, go: String)] = [], sugSeq = 0
    private var place: [NSLayoutConstraint] = [], progressW: NSLayoutConstraint!, sugH: NSLayoutConstraint!
    private var intro: WKWebView?, introWatch: NSKeyValueObservation?
    private var update: Update?, checking = false, updError = "", lastPopup = Date.distantPast, lastCheck = Date.distantPast
    private let relay = Relay()
    private var barTop: Bool { store.bool("barTop", true) }
    private var shownTab: Tab? { tabs.indices.contains(cur) ? tabs[cur] : nil }

    override var preferredStatusBarStyle: UIStatusBarStyle { th.light && intro == nil ? .darkContent : .lightContent }

    // MARK: Démarrage
    override func viewDidLoad() {
 super.viewDidLoad()
        relay.to = self
        th = Theme.get(store.str("theme", "dark"))
        buildUI(); placeBar(); applyTheme()
        music.onChange = { [weak self] in DispatchQueue.main.async { self?.refreshPages() } }
        music.setTheme(th.id)
        blocker.onChange = { [weak self] in self?.applyBlocker(); self?.refreshPages() }
 blocker.start()

 let env = ProcessInfo.processInfo.environment
 var start = store.strings("tabs")
 #if DEBUG
 if let u = env["NX_URL"] { start = [u] }
 #endif
        for u in start { openTab(URL(string: u), show: false) }
        if tabs.isEmpty { openTab(nil, show: false) }
        select(max(0, min(store.int("tab", 0), tabs.count - 1)))

        let nc = NotificationCenter.default
 nc.addObserver(self, selector: #selector(leave), name: UIApplication.didEnterBackgroundNotification, object: nil)
        nc.addObserver(self, selector: #selector(back), name: UIApplication.willEnterForegroundNotification, object: nil)
        let seen = store.str("launchSeen", "")
        store.put("launchSeen", Web.version)
        var play = true
 #if DEBUG
        if env["NX_SANSINTRO"] != nil { play = false }
 if let t = env["NX_THEME"] { setTheme(t, intro: false) }
        #else
        _ = env
        #endif
        if play, seen != Web.version || store.bool("launchAnim", true) { playIntro("launch.html", seen.isEmpty ? "first" : seen != Web.version ? "update:" + Web.version : "boot") }
 if play, store.bool("musicStart", true) { music.play() }
        checkUpdate(false)
    }
    @objc private func leave() {
        store.put("tabs", tabs.map { $0.isWeb ? $0.url : "" }.filter { !$0.isEmpty }); store.put("tab", cur)
 music.background(true)
    }
    @objc private func back() { music.background(false); checkUpdate(false); Task { await blocker.update() } }

    // MARK: Interface
    private func icon(_ b: UIButton, _ name: String, _ label: String, _ f: @escaping () -> Void) {
        b.setImage(UIImage(systemName: name, withConfiguration: UIImage.SymbolConfiguration(pointSize: 17, weight: .medium)), for: .normal)
 b.accessibilityLabel = label; b.accessibilityIdentifier = "nx-" + label
        b.addAction(UIAction { _ in f() }, for: .touchUpInside)
        b.widthAnchor.constraint(equalToConstant: 42).isActive = true
        b.heightAnchor.constraint(equalToConstant: 44).isActive = true
    }
    private func buildUI() {
        icon(home, "house", "Accueil") { [weak self] in self?.goHome() }
        icon(reload, "arrow.clockwise", "Actualiser") { [weak self] in
            guard let s = self else { return }
     if s.field.isFirstResponder { s.field.text = ""; s.suggest("") } else if let w = s.shownTab?.web { if w.isLoading { w.stopLoading() } else { w.reload() } }
 }
        icon(menuBtn, "ellipsis", "Menu") { [weak self] in self?.showMenu() }
        tabsBtn.accessibilityLabel = "Onglets"; tabsBtn.accessibilityIdentifier = "nx-Onglets"
        tabsBtn.titleLabel?.font = .systemFont(ofSize: 13, weight: .bold)
        tabsBtn.layer.cornerRadius = 7; tabsBtn.layer.borderWidth = 2
        tabsBtn.addAction(UIAction { [weak self] _ in self?.showGrid() }, for: .touchUpInside)
        tabsBtn.addGestureRecognizer(UILongPressGestureRecognizer(target: self, action: #selector(longTabs)))
 tabsBtn.widthAnchor.constraint(equalToConstant: 28).isActive = true
 tabsBtn.heightAnchor.constraint(equalToConstant: 28).isActive = true

        field.font = .systemFont(ofSize: 16)
 field.keyboardType = .webSearch; field.returnKeyType = .go
        field.autocapitalizationType = .none; field.autocorrectionType = .no; field.spellCheckingType = .no
        field.accessibilityIdentifier = "adresse"
 field.delegate = self
        field.addAction(UIAction { [weak self] _ in self?.suggest(self?.field.text ?? "") }, for: .editingChanged)
        lock.contentMode = .scaleAspectFit
        box.layer.cornerRadius = 22; box.layer.borderWidth = 1
        for v in [lock, field, reload] as [UIView] { v.translatesAutoresizingMaskIntoConstraints = false; box.addSubview(v) }
        row.addArrangedSubview(home); row.addArrangedSubview(box); row.addArrangedSubview(tabsBtn); row.addArrangedSubview(menuBtn)
        row.alignment = .center; row.spacing = 4; row.setCustomSpacing(10, after: box)
        bar.addSubview(row); row.translatesAutoresizingMaskIntoConstraints = false

        sug.dataSource = self; sug.delegate = self; sug.isHidden = true; sug.layer.cornerRadius = 18; sug.rowHeight = 52
 host.clipsToBounds = true
 for v in [host, bar, sug, progress] { v.translatesAutoresizingMaskIntoConstraints = false; view.addSubview(v) }
        progressW = progress.widthAnchor.constraint(equalToConstant: 0)
        sugH = sug.heightAnchor.constraint(equalToConstant: 0)
 let g = view.safeAreaLayoutGuide
 NSLayoutConstraint.activate([
     lock.leadingAnchor.constraint(equalTo: box.leadingAnchor, constant: 13), lock.centerYAnchor.constraint(equalTo: box.centerYAnchor), lock.widthAnchor.constraint(equalToConstant: 15),
     field.leadingAnchor.constraint(equalTo: lock.trailingAnchor, constant: 8), field.topAnchor.constraint(equalTo: box.topAnchor), field.bottomAnchor.constraint(equalTo: box.bottomAnchor),
     field.trailingAnchor.constraint(equalTo: reload.leadingAnchor), reload.trailingAnchor.constraint(equalTo: box.trailingAnchor), reload.centerYAnchor.constraint(equalTo: box.centerYAnchor),
     box.heightAnchor.constraint(equalToConstant: 44),
     row.leadingAnchor.constraint(equalTo: g.leadingAnchor, constant: 4), row.trailingAnchor.constraint(equalTo: g.trailingAnchor, constant: -4),
     bar.leadingAnchor.constraint(equalTo: view.leadingAnchor), bar.trailingAnchor.constraint(equalTo: view.trailingAnchor),
     host.leadingAnchor.constraint(equalTo: view.leadingAnchor), host.trailingAnchor.constraint(equalTo: view.trailingAnchor),
     sug.leadingAnchor.constraint(equalTo: g.leadingAnchor, constant: 6), sug.trailingAnchor.constraint(equalTo: g.trailingAnchor, constant: -6), sugH,
     progress.leadingAnchor.constraint(equalTo: view.leadingAnchor), progress.heightAnchor.constraint(equalToConstant: 2.5), progressW])
    }
    /// Barre d'adresse en haut (par défaut) ou en bas, au pouce
    private func placeBar() {
 NSLayoutConstraint.deactivate(place)
        let g = view.safeAreaLayoutGuide
        if barTop {
     place = [bar.topAnchor.constraint(equalTo: view.topAnchor), row.topAnchor.constraint(equalTo: g.topAnchor, constant: 6), bar.bottomAnchor.constraint(equalTo: row.bottomAnchor, constant: 6),
       host.topAnchor.constraint(equalTo: bar.bottomAnchor), host.bottomAnchor.constraint(equalTo: view.bottomAnchor),
       sug.topAnchor.constraint(equalTo: bar.bottomAnchor, constant: 2), progress.topAnchor.constraint(equalTo: bar.bottomAnchor)]
        } else {
            place = [host.topAnchor.constraint(equalTo: g.topAnchor), host.bottomAnchor.constraint(equalTo: bar.topAnchor),
row.topAnchor.constraint(equalTo: bar.topAnchor, constant: 6), row.bottomAnchor.constraint(equalTo: view.keyboardLayoutGuide.topAnchor, constant: -6), bar.bottomAnchor.constraint(equalTo: view.bottomAnchor),
       sug.bottomAnchor.constraint(equalTo: bar.topAnchor, constant: -2), progress.bottomAnchor.constraint(equalTo: bar.topAnchor)]
 }
        NSLayoutConstraint.activate(place)
    }
    private func applyTheme() {
        view.backgroundColor = th.bg; host.backgroundColor = th.bg; bar.backgroundColor = th.bar; progress.backgroundColor = th.ac
        overrideUserInterfaceStyle = th.light ? .light : .dark
        box.backgroundColor = th.field; box.layer.borderColor = (th.special ? th.ac.withAlphaComponent(0.45) : th.line).cgColor
 field.textColor = th.tx; field.tintColor = th.ac; field.keyboardAppearance = th.light ? .light : .dark
 for b in [home, reload, menuBtn] { b.tintColor = th.tx }
        tabsBtn.setTitleColor(th.tx, for: .normal); tabsBtn.layer.borderColor = th.tx.cgColor
 sug.backgroundColor = th.bar; sug.separatorColor = th.line
        for t in tabs { t.web.backgroundColor = th.bg; t.web.scrollView.backgroundColor = th.bg; t.web.underPageBackgroundColor = th.bg }
        setNeedsStatusBarAppearanceUpdate()
 showURL(); refreshPages()
    }
    private func setTheme(_ id: String, intro play: Bool) {
        th = Theme.get(id); store.put("theme", th.id); music.setTheme(th.id); applyTheme()
 if play, th.special { playIntro("intro.html", th.id); music.play() }
    }

    // MARK: Animations de lancement et de thème
    private func playIntro(_ file: String, _ id: String) {
        endIntro()
        let c = WKWebViewConfiguration(); c.mediaTypesRequiringUserActionForPlayback = []
        let w = WKWebView(frame: view.bounds, configuration: c)
        w.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        w.isOpaque = false; w.backgroundColor = UIColor(hex: 0x04050a); w.scrollView.isScrollEnabled = false; w.scrollView.contentInsetAdjustmentBehavior = .never
        w.accessibilityIdentifier = "intro"
 view.addSubview(w); intro = w; setNeedsStatusBarAppearanceUpdate()
        introWatch = w.observe(\.title) { [weak self] w, _ in
     if w.title == "out" { w.backgroundColor = .clear } else if w.title == "fin" { DispatchQueue.main.async { if self?.intro === w { self?.endIntro() } } }
 }
        w.loadFileURL(Web.page("shared/" + file, id), allowingReadAccessTo: Web.dir)
 DispatchQueue.main.asyncAfter(deadline: .now() + (file == "launch.html" ? 14 : 9)) { [weak self, weak w] in if let w, self?.intro === w { self?.endIntro() } }
    }
    private func endIntro() {
        guard let w = intro else { return }
        intro = nil; introWatch = nil
        UIView.animate(withDuration: 0.25, animations: { w.alpha = 0 }) { _ in w.removeFromSuperview() }
 setNeedsStatusBarAppearanceUpdate()
    }

    // MARK: Onglets
    private func makeWeb(_ given: WKWebViewConfiguration?) -> WKWebView {
        let c = given ?? WKWebViewConfiguration()
        if given == nil {   // une fenêtre ouverte par une page partage les réglages de la page
     c.allowsInlineMediaPlayback = true
     c.preferences.javaScriptCanOpenWindowsAutomatically = false
     c.preferences.isElementFullscreenEnabled = true
     // Identité : moteur de Safari suivi de notre nom, comme Firefox ou Edge sur iPhone
     c.applicationNameForUserAgent = "Version/\(UIDevice.current.systemVersion) Mobile/15E148 Safari/604.1 Nitroxyde/\(Web.version)"
            c.userContentController.add(relay, name: "nxMedia"); c.userContentController.add(relay, name: "nxCmd")
        }
        let w = WKWebView(frame: host.bounds, configuration: c)
        w.navigationDelegate = self; w.uiDelegate = self
 w.allowsBackForwardNavigationGestures = true
        w.isFindInteractionEnabled = true
        w.isOpaque = false; w.backgroundColor = th.bg; w.scrollView.backgroundColor = th.bg; w.underPageBackgroundColor = th.bg
        #if DEBUG
 if #available(iOS 16.4, *) { w.isInspectable = true }
 #endif
        let r = UIRefreshControl()
        r.addAction(UIAction { [weak w, weak r] _ in w?.reload(); DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) { r?.endRefreshing() } }, for: .valueChanged)
        w.scrollView.refreshControl = r
 return w
    }
    @discardableResult
    func openTab(_ u: URL?, show: Bool = true, page: String = "newtab.html", config: WKWebViewConfiguration? = nil) -> Tab {
        let t = Tab(makeWeb(config))
        t.watch = [
            t.web.observe(\.estimatedProgress) { [weak self, weak t] _, _ in if let t, t === self?.shownTab { self?.showProgress() } },
            t.web.observe(\.isLoading) { [weak self, weak t] _, _ in if let t, t === self?.shownTab { self?.showProgress() } },
     t.web.observe(\.url) { [weak self, weak t] _, _ in if let t, t === self?.shownTab { self?.showURL() } },
     t.web.observe(\.title) { [weak t] w, _ in if let t { t.title = t.isWeb ? (w.title?.isEmpty == false ? w.title! : t.host) : (w.title ?? "Nouvel onglet") } }]
 tabs.append(t)
        if config == nil { applyBlocker(t); if let u { t.web.load(URLRequest(url: u)) } else { local(t.web, page) } }   // un seul chargement : WebKit perd le second s'il suit aussitôt
 if show { select(tabs.count - 1) }
        count()
        return t
    }
    private func local(_ w: WKWebView, _ page: String) { w.loadFileURL(Web.page(page, stateJSON()), allowingReadAccessTo: Web.dir) }
    private func goHome() { if let w = shownTab?.web { field.resignFirstResponder(); local(w, "newtab.html") } }
    private func openSettings() {
        if let i = tabs.firstIndex(where: { $0.web.url?.lastPathComponent == "settings.html" }) { select(i); refreshPages() } else { openTab(nil, page: "settings.html") }
    }
    func select(_ i: Int) {
        guard tabs.indices.contains(i) else { return }
        field.resignFirstResponder()
        cur = i
        let w = tabs[i].web
        host.subviews.forEach { if $0 !== w { $0.removeFromSuperview() } }
        w.frame = host.bounds; w.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        if w.superview !== host { host.addSubview(w) }
        showURL(); showProgress(); count()
    }
    func closeTab(_ i: Int) {
        guard tabs.indices.contains(i) else { return }
        let t = tabs.remove(at: i)
        t.watch = []; t.web.stopLoading(); t.web.removeFromSuperview(); music.page(playing: false)
        if tabs.isEmpty { cur = -1; openTab(nil); return }
        select(i < cur || cur >= tabs.count ? max(0, cur - 1) : cur)
    }
    func closeAll() { while tabs.count > 1 { closeTab(tabs.count - 1) }; closeTab(0) }
    private func count() { tabsBtn.setTitle("\(tabs.count)", for: .normal) }
    @objc private func longTabs(_ g: UILongPressGestureRecognizer) { if g.state == .began { UIImpactFeedbackGenerator(style: .medium).impactOccurred(); openTab(nil) } }
    private func showGrid() {
        guard let t = shownTab else { return }
        field.resignFirstResponder()
        t.web.takeSnapshot(with: nil) { [weak self] img, _ in
     guard let s = self else { return }
     t.thumb = img ?? t.thumb
     s.present(TabGrid(s), animated: true)
        }
    }

    // MARK: Bloqueur
    private func applyBlocker(_ one: Tab? = nil, host h: String? = nil) {
        for t in one.map({ [$0] }) ?? tabs {
     let c = t.web.configuration.userContentController, on = blocker.active(h ?? t.host)
     c.removeAllContentRuleLists(); c.removeAllUserScripts()
     c.addUserScript(WKUserScript(source: Blocker.media, injectionTime: .atDocumentStart, forMainFrameOnly: false))
            guard on else { continue }
     blocker.lists.forEach { c.add($0) }
     c.addUserScript(WKUserScript(source: Blocker.youtube, injectionTime: .atDocumentStart, forMainFrameOnly: false))
 }
    }

    // MARK: Barre d'adresse
    private func showURL() {
        guard !field.isFirstResponder else { return }
        let t = shownTab, web = t?.isWeb ?? false, settings = t?.web.url?.lastPathComponent == "settings.html"
        field.text = web ? Web.host(t!.url) : ""
        field.attributedPlaceholder = NSAttributedString(string: settings ? "Réglages" : "Recherche ou adresse", attributes: [.foregroundColor: th.dim])
        lock.image = UIImage(systemName: !web ? "shield" : t!.url.hasPrefix("https") ? "lock.fill" : "lock.open.fill")
 lock.tintColor = !web ? th.ac : t!.url.hasPrefix("https") ? th.dim : UIColor(hex: 0xff8a8a)
    }
    private func showProgress() {
        guard let w = shownTab?.web else { return }
        reload.setImage(UIImage(systemName: w.isLoading || field.isFirstResponder ? "xmark" : "arrow.clockwise", withConfiguration: UIImage.SymbolConfiguration(pointSize: 15, weight: .medium)), for: .normal)
 progressW.constant = view.bounds.width * CGFloat(max(0.08, w.estimatedProgress))
 UIView.animate(withDuration: 0.25) { self.progress.alpha = w.isLoading ? 1 : 0; self.view.layoutIfNeeded() }
    }
    private func navigate(_ s: String) {
        guard let u = Web.resolve(s) else { return }
        field.resignFirstResponder()
 shownTab?.web.load(URLRequest(url: u))
    }
    /// Favoris et historique (sur l'iPhone) tout de suite, puis suggestions de DuckDuckGo
    private func suggest(_ text: String) {
        sugSeq += 1
        let seq = sugSeq, q = text.trimmingCharacters(in: .whitespaces), low = q.lowercased()
 guard !q.isEmpty else { showSug([]); return }
 var mine: [(icon: String, title: String, sub: String?, go: String)] = []
        for (k, ic) in [("bookmarks", "star"), ("history", "clock")] {
     for l in store.links(k) where mine.count < 3 && (l.u.lowercased().contains(low) || l.t.lowercased().contains(low)) && !mine.contains(where: { $0.go == l.u }) { mine.append((ic, l.t.isEmpty ? Web.host(l.u) : l.t, Web.host(l.u), l.u)) }
        }
 showSug(mine)
        guard store.bool("suggest", true), q.count < 80, !low.hasPrefix("http") else { return }
        Task { @MainActor in
     try? await Task.sleep(nanoseconds: 120_000_000)
     guard seq == sugSeq, let (d, _) = try? await URLSession.shared.data(from: URL(string: "https://duckduckgo.com/ac/?type=list&q=" + Web.enc(q))!),
    let a = try? JSONSerialization.jsonObject(with: d) as? [Any], a.count > 1, let l = a[1] as? [String], seq == sugSeq, field.isFirstResponder else { return }
     showSug(l.filter { $0.lowercased() != low }.prefix(5).map { ("magnifyingglass", $0, nil, $0) } + mine)
        }
    }
    private func showSug(_ r: [(icon: String, title: String, sub: String?, go: String)]) {
        sugRows = barTop ? r : r.reversed()   // le plus pertinent au plus près de la barre
        sug.isHidden = r.isEmpty; sugH.constant = CGFloat(min(r.count, 5)) * 52; sug.reloadData()
    }

    // MARK: Menu
    private func showMenu() {
 guard let t = shownTab else { return }
        let u = t.url, web = t.isWeb, h = Web.host(u)
 typealias R = Sheet.Row
        var page: [R] = [R(icon: "plus", title: "Nouvel onglet", run: { [weak self] in self?.openTab(nil) })]
        if web {
     page += [
  R(icon: store.isBookmarked(u) ? "star.fill" : "star", title: store.isBookmarked(u) ? "Retirer des favoris" : "Ajouter aux favoris", run: { [weak self] in
      guard let s = self else { return }; s.toast(s.store.toggleBookmark(Link(t: t.title, u: u)) ? "Ajouté aux favoris" : "Retiré des favoris") }),
         R(icon: "square.and.arrow.up", title: "Partager", run: { [weak self] in self?.share([URL(string: u) as Any]) }),
         R(icon: "magnifyingglass", title: "Rechercher dans la page", run: { t.web.findInteraction?.presentFindNavigator(showingReplace: false) }),
         R(icon: "square.grid.2x2", title: "Ajouter au nouvel onglet", run: { [weak self] in self?.addShortcut(t.title, u) })]
        }
 let saved: [R] = [
     R(icon: "star.square.on.square", title: "Favoris", run: { [weak self] in self?.showSaved("bookmarks", "Favoris") }),
     R(icon: "clock.arrow.circlepath", title: "Historique", run: { [weak self] in self?.showSaved("history", "Historique") })]
 var opts: [R] = []
 if music.state["has"] as? Bool == true { opts.append(R(icon: music.isPlaying ? "pause.fill" : "play.fill", title: music.title, sub: music.isTheme ? "Musique du thème" : "Musique · " + music.artist, run: { [weak self] in self?.music.toggle() })) }
 opts.append(R(icon: "paintpalette", title: "Thème", sub: Theme.name(th.id), run: { [weak self] in self?.showThemes() }))
        if web { opts.append(R(icon: "desktopcomputer", title: "Version pour ordinateur", on: t.desktop, run: { t.desktop.toggle(); t.web.reload() })) }
        opts.append(R(icon: "rectangle.topthird.inset.filled", title: "Barre d'adresse en haut", on: barTop, run: { [weak self] in guard let s = self else { return }; s.setOption("barTop", !s.barTop) }))
 opts.append(R(icon: "shield", title: "Bloquer pubs et traceurs", sub: blocker.rules > 0 ? "\(blocker.rules.formatted(.number.locale(Locale(identifier: "fr_FR")))) règles actives" : "Préparation des règles…", on: blocker.on, run: { [weak self] in
     guard let s = self else { return }; s.setOption("adblock", !s.blocker.on); t.web.reload() }))
 if web, blocker.on { opts.append(R(icon: "shield.slash", title: "Bloquer sur " + h, sub: "À couper si ce site s'affiche mal", on: !blocker.isOff(h), run: { [weak self] in
     guard let s = self else { return }; s.blocker.setOff(h, !s.blocker.isOff(h)); s.applyBlocker(t); t.web.reload() })) }
        var top: [R] = []
        if let up = update { top = [R(icon: "arrow.down.circle.fill", title: "Nitroxyde \(up.version) est disponible", sub: "Toucher pour l'obtenir", run: { [weak self] in self?.openUpdate() })] }
        Sheet.show(Sheet("Nitroxyde", th, [top, page, saved, opts, [R(icon: "gearshape", title: "Réglages", run: { [weak self] in self?.openSettings() })]]), from: self)
    }
    private func showThemes() {
        Sheet.show(Sheet("Thème", th, [Theme.names.map { id, n in Sheet.Row(icon: id == th.id ? "checkmark.circle.fill" : "circle", title: n, run: { [weak self] in self?.setTheme(id, intro: true) }) }]), from: self)
    }
    private func showSaved(_ k: String, _ title: String) {
 let l = store.links(k)
        guard !l.isEmpty else { toast(k == "history" ? "Aucun historique" : "Aucun favori"); return }
 Sheet.show(Sheet(title, th, [l.map { x in Sheet.Row(icon: k == "history" ? "clock" : "star", title: x.t.isEmpty ? Web.host(x.u) : x.t, sub: Web.host(x.u),
     run: { [weak self] in self?.navigate(x.u) }, delete: { [weak self] in guard let s = self else { return }; s.store.links(k, s.store.links(k).filter { $0.u != x.u }) }) }]), from: self)
    }
    private func addShortcut(_ t: String, _ u: String) { store.links("shortcuts", store.links("shortcuts") + [Link(t: t.isEmpty ? Web.host(u) : t, u: u)]); refreshPages(); toast("Ajouté au nouvel onglet") }
    private func share(_ items: [Any]) {
 let a = UIActivityViewController(activityItems: items, applicationActivities: nil)
        a.popoverPresentationController?.sourceView = menuBtn
        present(a, animated: true)
    }
    func toast(_ s: String) {
        let l = UILabel()
        l.text = "   " + s + "   "; l.font = .systemFont(ofSize: 14, weight: .medium); l.textColor = th.tx; l.backgroundColor = th.bar; l.textAlignment = .center; l.numberOfLines = 2
        l.layer.cornerRadius = 20; l.layer.borderWidth = 1; l.layer.borderColor = th.line.cgColor; l.clipsToBounds = true; l.alpha = 0
 l.translatesAutoresizingMaskIntoConstraints = false; view.addSubview(l)
        NSLayoutConstraint.activate([l.centerXAnchor.constraint(equalTo: view.centerXAnchor), l.bottomAnchor.constraint(equalTo: view.safeAreaLayoutGuide.bottomAnchor, constant: -74),
  l.heightAnchor.constraint(greaterThanOrEqualToConstant: 42), l.widthAnchor.constraint(lessThanOrEqualTo: view.widthAnchor, constant: -40)])
        UIView.animate(withDuration: 0.2) { l.alpha = 1 }
        UIView.animate(withDuration: 0.3, delay: 2.4, animations: { l.alpha = 0 }) { _ in l.removeFromSuperview() }
    }

    // MARK: Pages locales (nouvel onglet, réglages) : état transmis, commandes reçues par des liens nx:…
    private func stateJSON() -> String {
 var up: [String: Any] = ["checking": checking, "error": updError]
        if let u = update { up["version"] = u.version; up["notes"] = u.notes }
        let o: [String: Any] = [
            "ios": true, "theme": th.id, "themeName": Theme.name(th.id), "engine": Engine.current.name, "engineId": Engine.current.id, "anim": store.bool("anim", true), "blocked": 0, "rules": blocker.rules,
     "version": Web.version, "shortcuts": store.links("shortcuts").map { ["t": $0.t, "u": $0.u] }, "musicStart": store.bool("musicStart", true), "adblock": blocker.on,
     "suggest": store.bool("suggest", true), "barTop": barTop, "launchAnim": store.bool("launchAnim", true), "cookies3": true, "dark": false, "darkOk": false, "zoom": store.int("zoom", 100), "notifs": true,
     "music": music.state, "update": up, "themes": Theme.names.map { [$0.0, $0.1] }, "engines": Engine.all.map { [$0.id, $0.name] }]
 return (try? JSONSerialization.data(withJSONObject: o)).flatMap { String(data: $0, encoding: .utf8) } ?? "{}"
    }
    private func refreshPages() {
        let js = "window.nxState&&nxState(" + stateJSON() + ")"
        for t in tabs where t.web.url?.isFileURL == true { t.web.evaluateJavaScript(js) }
    }
    private func setOption(_ k: String, _ on: Bool) {
 guard ["anim", "musicStart", "suggest", "launchAnim", "barTop", "adblock"].contains(k) else { return }
        store.put(k, on)
        if k == "barTop" { placeBar() }
        if k == "adblock" { applyBlocker() }
        refreshPages()
    }
    fileprivate func command(_ u: URL, _ w: WKWebView) {
        let raw = String(u.absoluteString.dropFirst(3)), p = raw.split(separator: "?", maxSplits: 1).map(String.init)
        var c = URLComponents(); c.percentEncodedQuery = p.count > 1 ? p[1].replacingOccurrences(of: "+", with: "%20") : nil
 func arg(_ k: String) -> String { c.queryItems?.first { $0.name == k }?.value ?? "" }
 switch p.first ?? "" {
        case "search": if let x = Web.resolve(arg("q")) { w.load(URLRequest(url: x)) }
 case "theme": setTheme(arg("id"), intro: true)
        case "music": if arg("op") == "next" { music.next() } else { music.toggle() }
        case "track": if let i = Int(arg("i")) { music.play(at: i) }
        case "vol": if let v = Int(arg("v")) { music.setVolume(v) }
        case "set":
     let v = arg("v")
     switch arg("k") {
     case "engine": store.put("engine", v); refreshPages()
     case "zoom": store.put("zoom", max(50, min(200, Int(v) ?? 100))); tabs.forEach { zoom($0.web) }; refreshPages()
     default: setOption(arg("k"), v == "1")
     }
 case "add": if let x = Web.resolve(arg("u")), !arg("u").isEmpty { addShortcut(arg("t"), x.absoluteString) }
 case "del": var l = store.links("shortcuts"); if let i = Int(arg("i")), l.indices.contains(i) { l.remove(at: i); store.links("shortcuts", l); refreshPages() }
 case "settings": openSettings()
        case "update": checkUpdate(true)
        case "install": openUpdate()
        case "clear": clear()
 default: break
        }
    }
    private func zoom(_ w: WKWebView) { let z = store.int("zoom", 100); if w.url?.isFileURL != true, z != 100 { w.evaluateJavaScript("document.documentElement.style.webkitTextSizeAdjust='\(z)%'") } }
    private func clear() {
        let a = UIAlertController(title: "Effacer les données de navigation ?", message: "Historique, cookies et cache. Tes favoris et réglages sont gardés ; tu seras déconnecté des sites.", preferredStyle: .alert)
        a.addAction(UIAlertAction(title: "Annuler", style: .cancel))
 a.addAction(UIAlertAction(title: "Effacer", style: .destructive) { [weak self] _ in
     self?.store.links("history", [])
     WKWebsiteDataStore.default().removeData(ofTypes: WKWebsiteDataStore.allWebsiteDataTypes(), modifiedSince: .distantPast) { self?.toast("Données effacées") }
 })
        present(a, animated: true)
    }
    private func checkUpdate(_ manual: Bool) {
        guard manual || Date().timeIntervalSince(lastCheck) > 1800 else { return }
        lastCheck = Date(); checking = manual; updError = ""; refreshPages()
 Task { @MainActor in
     do { update = try await Updater.fetch() } catch { if manual { updError = "Vérification impossible (hors ligne ?)." } }
     checking = false; refreshPages()
 }
    }
    private func openUpdate() { openTab(URL(string: "https://www.nitroxyde.fr/telecharger#ios")) }
}

// MARK: - Saisie et suggestions
extension BrowserVC: UITextFieldDelegate, UITableViewDataSource, UITableViewDelegate {
    func textFieldDidBeginEditing(_ f: UITextField) { f.text = shownTab?.isWeb == true ? shownTab!.url : ""; showProgress(); DispatchQueue.main.async { f.selectAll(nil) } }
    func textFieldDidEndEditing(_ f: UITextField) { sugSeq += 1; showSug([]); showURL(); showProgress() }
    func textFieldShouldReturn(_ f: UITextField) -> Bool { let s = f.text ?? ""; if !s.trimmingCharacters(in: .whitespaces).isEmpty { navigate(s) }; return true }

    func tableView(_ t: UITableView, numberOfRowsInSection s: Int) -> Int { sugRows.count }
    func tableView(_ t: UITableView, cellForRowAt p: IndexPath) -> UITableViewCell {
 let r = sugRows[p.row], c = UITableViewCell(style: .subtitle, reuseIdentifier: nil)
        var k = c.defaultContentConfiguration()
        k.text = r.title; k.secondaryText = r.sub; k.image = UIImage(systemName: r.icon); k.imageProperties.tintColor = th.dim
        k.textProperties.color = th.tx; k.textProperties.numberOfLines = 1; k.secondaryTextProperties.color = th.dim
        c.contentConfiguration = k; c.backgroundColor = .clear
        return c
    }
    func tableView(_ t: UITableView, didSelectRowAt p: IndexPath) { navigate(sugRows[p.row].go) }
}

// MARK: - Navigation, fenêtres et téléchargements
extension BrowserVC: WKNavigationDelegate, WKUIDelegate, WKDownloadDelegate {
    func webView(_ w: WKWebView, decidePolicyFor a: WKNavigationAction, preferences: WKWebpagePreferences, decisionHandler: @escaping @MainActor (WKNavigationActionPolicy, WKWebpagePreferences) -> Void) {
 guard let u = a.request.url, let sc = u.scheme?.lowercased(), let t = tabs.first(where: { $0.web === w }) else { decisionHandler(.allow, preferences); return }
        let main = a.targetFrame?.isMainFrame ?? false
        if sc == "nx" { decisionHandler(.cancel, preferences); if w.url?.isFileURL == true { command(u, w) }; return }
        if a.shouldPerformDownload { decisionHandler(.download, preferences); return }
        if sc.hasPrefix("http") {
     if main {
  if a.request.httpMethod ?? "GET" == "GET", let c = Web.clean(u) { decisionHandler(.cancel, preferences); w.load(URLRequest(url: c)); return }
  applyBlocker(t, host: u.host?.lowercased() ?? "")
  preferences.preferredContentMode = t.desktop ? .desktop : .recommended
     }
     decisionHandler(.allow, preferences); return
 }
        if ["about", "data", "blob", "file", "javascript"].contains(sc) { decisionHandler(sc == "file" && w.url?.isFileURL == false ? .cancel : .allow, preferences); return }
        decisionHandler(.cancel, preferences)
 if main || a.navigationType == .linkActivated { UIApplication.shared.open(u) { [weak self] ok in if !ok { self?.toast("Aucune application pour ouvrir ce lien") } } }
    }
    func webView(_ w: WKWebView, decidePolicyFor r: WKNavigationResponse, decisionHandler: @escaping @MainActor (WKNavigationResponsePolicy) -> Void) { decisionHandler(r.canShowMIMEType ? .allow : .download) }
    func webView(_ w: WKWebView, didFinish n: WKNavigation!) {
        guard let t = tabs.first(where: { $0.web === w }) else { return }
        t.popup = false
 if t.isWeb { store.addHistory(Link(t: w.title ?? "", u: t.url)); zoom(w) } else { refreshPages() }
    }
    func webView(_ w: WKWebView, didFailProvisionalNavigation n: WKNavigation!, withError e: Error) {
        let x = e as NSError
        guard let i = tabs.firstIndex(where: { $0.web === w }), x.code != NSURLErrorCancelled, x.code != 102 else { return }
        if x.code == 104 { if tabs[i].popup { closeTab(i); toast("Pop-up publicitaire bloquée") } else { toast("Page bloquée par le bloqueur de pubs") }; return }
        toast(x.code == NSURLErrorNotConnectedToInternet ? "Pas de connexion Internet" : x.localizedDescription)
    }
    func webViewWebContentProcessDidTerminate(_ w: WKWebView) { if w.url?.isFileURL == true { local(w, w.url!.lastPathComponent) } else { w.reload() } }

    func webView(_ w: WKWebView, createWebViewWith c: WKWebViewConfiguration, for a: WKNavigationAction, windowFeatures f: WKWindowFeatures) -> WKWebView? {
 let h = w.url?.host?.lowercased() ?? ""
        if blocker.active(h), Date().timeIntervalSince(lastPopup) < 1 { return nil }   // un appui = une seule fenêtre
        lastPopup = Date()
        let t = openTab(nil, config: c)
        t.popup = true
        return t.web
    }
    func webViewDidClose(_ w: WKWebView) { if let i = tabs.firstIndex(where: { $0.web === w }) { closeTab(i) } }

    private func ask(_ w: WKWebView, _ m: String, _ acts: [UIAlertAction], _ setup: (UIAlertController) -> Void = { _ in }, busy: () -> Void) {
        guard presentedViewController == nil else { busy(); return }
        let a = UIAlertController(title: w.url?.isFileURL == true ? nil : Web.host(w.url?.absoluteString ?? ""), message: m, preferredStyle: .alert)
 setup(a); acts.forEach(a.addAction); present(a, animated: true)
    }
    func webView(_ w: WKWebView, runJavaScriptAlertPanelWithMessage m: String, initiatedByFrame f: WKFrameInfo, completionHandler done: @escaping @MainActor () -> Void) {
 ask(w, m, [UIAlertAction(title: "OK", style: .default) { _ in done() }], busy: { done() })
    }
    func webView(_ w: WKWebView, runJavaScriptConfirmPanelWithMessage m: String, initiatedByFrame f: WKFrameInfo, completionHandler done: @escaping @MainActor (Bool) -> Void) {
 ask(w, m, [UIAlertAction(title: "Annuler", style: .cancel) { _ in done(false) }, UIAlertAction(title: "OK", style: .default) { _ in done(true) }], busy: { done(false) })
    }
    func webView(_ w: WKWebView, runJavaScriptTextInputPanelWithPrompt m: String, defaultText d: String?, initiatedByFrame f: WKFrameInfo, completionHandler done: @escaping @MainActor (String?) -> Void) {
        var box: UITextField?
 ask(w, m, [UIAlertAction(title: "Annuler", style: .cancel) { _ in done(nil) }, UIAlertAction(title: "OK", style: .default) { _ in done(box?.text ?? "") }], { $0.addTextField { $0.text = d; box = $0 } }, busy: { done(nil) })
    }

    func webView(_ w: WKWebView, navigationAction a: WKNavigationAction, didBecome d: WKDownload) { d.delegate = self }
    func webView(_ w: WKWebView, navigationResponse r: WKNavigationResponse, didBecome d: WKDownload) { d.delegate = self }
    func download(_ d: WKDownload, decideDestinationUsing r: URLResponse, suggestedFilename n: String, completionHandler: @escaping @MainActor (URL?) -> Void) {
        let dir = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0], x = n as NSString
        var u = dir.appendingPathComponent(n), i = 1
        while FileManager.default.fileExists(atPath: u.path) { u = dir.appendingPathComponent("\(x.deletingPathExtension) (\(i))" + (x.pathExtension.isEmpty ? "" : "." + x.pathExtension)); i += 1 }
 toast("Téléchargement : " + u.lastPathComponent)
        completionHandler(u)
    }
    func downloadDidFinish(_ d: WKDownload) { toast("Téléchargement terminé : appli Fichiers > Nitroxyde") }
    func download(_ d: WKDownload, didFailWithError e: Error, resumeData: Data?) { toast("Téléchargement impossible") }
}
