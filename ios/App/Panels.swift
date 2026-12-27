import UIKit

/// Panneau du bas aux couleurs du thème : menu, favoris, historique
final class Sheet: UITableViewController {
    struct Row {
        var icon = "", title = "", sub: String?
        var on: Bool?  // interrupteur si présent
 var run: () -> Void = {}
 var delete: (() -> Void)?
    }
    private let th: Theme
    private var sections: [[Row]]

    init(_ title: String, _ th: Theme, _ sections: [[Row]]) {
 self.th = th
        self.sections = sections.filter { !$0.isEmpty }
        super.init(style: .insetGrouped)
        self.title = title
    }
    required init?(coder: NSCoder) { fatalError() }

    static func show(_ s: Sheet, from vc: UIViewController) {
        let n = UINavigationController(rootViewController: s)
        n.overrideUserInterfaceStyle = s.th.light ? .light : .dark
 n.navigationBar.titleTextAttributes = [.foregroundColor: s.th.tx]
        n.navigationBar.tintColor = s.th.ac
 if let p = n.sheetPresentationController { p.detents = [.medium(), .large()]; p.prefersGrabberVisible = true; p.preferredCornerRadius = 26 }
        vc.present(n, animated: true)
    }
    override func viewDidLoad() {
 super.viewDidLoad()
        tableView.backgroundColor = th.bar
        tableView.separatorColor = th.line
        navigationItem.rightBarButtonItem = UIBarButtonItem(barButtonSystemItem: .close, target: self, action: #selector(shut))
    }
    @objc private func shut() { dismiss(animated: true) }

    override func numberOfSections(in t: UITableView) -> Int { sections.count }
    override func tableView(_ t: UITableView, numberOfRowsInSection s: Int) -> Int { sections[s].count }
    override func tableView(_ t: UITableView, cellForRowAt p: IndexPath) -> UITableViewCell {
        let r = sections[p.section][p.row], c = UITableViewCell(style: .subtitle, reuseIdentifier: nil)
        var k = c.defaultContentConfiguration()
        k.text = r.title; k.secondaryText = r.sub
        k.textProperties.color = th.tx; k.textProperties.numberOfLines = 2
        k.secondaryTextProperties.color = th.dim; k.secondaryTextProperties.numberOfLines = 2
 k.image = UIImage(systemName: r.icon); k.imageProperties.tintColor = th.ac
 c.contentConfiguration = k
 c.backgroundColor = th.bg
 c.accessibilityIdentifier = r.title
        if let on = r.on {
     let s = UISwitch()
     s.isOn = on; s.onTintColor = th.ac
     s.addAction(UIAction { _ in r.run() }, for: .valueChanged)
            c.accessoryView = s; c.selectionStyle = .none
        }
        return c
    }
    override func tableView(_ t: UITableView, didSelectRowAt p: IndexPath) {
 let r = sections[p.section][p.row]
        guard r.on == nil else { return }
        dismiss(animated: true) { r.run() }
    }
    override func tableView(_ t: UITableView, trailingSwipeActionsConfigurationForRowAt p: IndexPath) -> UISwipeActionsConfiguration? {
        guard let del = sections[p.section][p.row].delete else { return nil }
        return UISwipeActionsConfiguration(actions: [UIContextualAction(style: .destructive, title: "Retirer") { [weak self] _, _, done in
     del(); self?.sections[p.section].remove(at: p.row); t.deleteRows(at: [p], with: .automatic); done(true)
        }])
    }
}

/// Sélecteur d'onglets : cartes avec aperçu, deux par ligne
final class TabGrid: UIViewController, UICollectionViewDataSource, UICollectionViewDelegateFlowLayout {
    private unowned let b: BrowserVC
    private var grid: UICollectionView!
    private let head = UILabel()

    init(_ b: BrowserVC) { self.b = b; super.init(nibName: nil, bundle: nil); modalPresentationStyle = .fullScreen; modalTransitionStyle = .crossDissolve }
    required init?(coder: NSCoder) { fatalError() }
    override var preferredStatusBarStyle: UIStatusBarStyle { b.th.light ? .darkContent : .lightContent }

    override func viewDidLoad() {
 super.viewDidLoad()
 view.backgroundColor = b.th.bg
        head.textColor = b.th.tx; head.font = .systemFont(ofSize: 22, weight: .semibold)
        let l = UICollectionViewFlowLayout()
        l.minimumInteritemSpacing = 12; l.minimumLineSpacing = 14
        l.sectionInset = UIEdgeInsets(top: 6, left: 14, bottom: 20, right: 14)
        grid = UICollectionView(frame: .zero, collectionViewLayout: l)
        grid.backgroundColor = .clear; grid.dataSource = self; grid.delegate = self
        grid.register(Card.self, forCellWithReuseIdentifier: "c")
        func button(_ title: String, _ icon: String, _ f: @escaping () -> Void) -> UIButton {
     var c = UIButton.Configuration.plain()
     c.title = title; c.image = UIImage(systemName: icon); c.imagePadding = 6; c.baseForegroundColor = b.th.ac
     return UIButton(configuration: c, primaryAction: UIAction { _ in f() })
        }
        let all = button("Tout fermer", "trash") { [weak self] in
     guard let s = self else { return }
            let n = s.b.tabs.count, a = UIAlertController(title: n > 1 ? "Fermer les \(n) onglets ?" : "Fermer l'onglet ?", message: "Un nouvel onglet vide restera ouvert.", preferredStyle: .alert)
     a.addAction(UIAlertAction(title: "Annuler", style: .cancel))
     a.addAction(UIAlertAction(title: "Tout fermer", style: .destructive) { _ in s.b.closeAll(); s.dismiss(animated: true) })
     s.present(a, animated: true)
 }
        let add = button("Nouvel onglet", "plus") { [weak self] in self?.b.openTab(nil); self?.dismiss(animated: true) }
        let done = button("OK", "checkmark") { [weak self] in self?.dismiss(animated: true) }
        let foot = UIStackView(arrangedSubviews: [all, add, done])
        foot.distribution = .equalSpacing
        for v in [head, grid!, foot] as [UIView] { v.translatesAutoresizingMaskIntoConstraints = false; view.addSubview(v) }
        let g = view.safeAreaLayoutGuide
        NSLayoutConstraint.activate([
     head.topAnchor.constraint(equalTo: g.topAnchor, constant: 14), head.leadingAnchor.constraint(equalTo: g.leadingAnchor, constant: 20),
     grid.topAnchor.constraint(equalTo: head.bottomAnchor, constant: 10), grid.leadingAnchor.constraint(equalTo: g.leadingAnchor), grid.trailingAnchor.constraint(equalTo: g.trailingAnchor),
     grid.bottomAnchor.constraint(equalTo: foot.topAnchor),
     foot.leadingAnchor.constraint(equalTo: g.leadingAnchor, constant: 8), foot.trailingAnchor.constraint(equalTo: g.trailingAnchor, constant: -8),
     foot.bottomAnchor.constraint(equalTo: g.bottomAnchor), foot.heightAnchor.constraint(equalToConstant: 52)])
        count()
    }
    private func count() { let n = b.tabs.count; head.text = n > 1 ? "\(n) onglets" : "1 onglet" }

    func collectionView(_ c: UICollectionView, numberOfItemsInSection s: Int) -> Int { b.tabs.count }
    func collectionView(_ c: UICollectionView, layout: UICollectionViewLayout, sizeForItemAt p: IndexPath) -> CGSize {
 let n: CGFloat = c.bounds.width > 700 ? 4 : 2, w = floor((c.bounds.width - 28 - 12 * (n - 1)) / n)
        return CGSize(width: w, height: w * 1.35)
    }
    func collectionView(_ c: UICollectionView, cellForItemAt p: IndexPath) -> UICollectionViewCell {
        let k = c.dequeueReusableCell(withReuseIdentifier: "c", for: p) as! Card, t = b.tabs[p.item]
        k.fill(t, b.th, p.item == b.cur)
        k.close = { [weak self, weak t] in
     guard let s = self, let t, let i = s.b.tabs.firstIndex(where: { $0 === t }) else { return }
     s.b.closeTab(i); s.count(); s.grid.reloadData()
        }
        return k
    }
    func collectionView(_ c: UICollectionView, didSelectItemAt p: IndexPath) { b.select(p.item); dismiss(animated: true) }

    final class Card: UICollectionViewCell {
 private let img = UIImageView(), name = UILabel(), x = UIButton(type: .system)
        var close: () -> Void = {}
        override init(frame: CGRect) {
     super.init(frame: frame)
     contentView.layer.cornerRadius = 18; contentView.clipsToBounds = true
     img.contentMode = .scaleAspectFill; img.clipsToBounds = true
            name.font = .systemFont(ofSize: 13, weight: .medium)
     x.setImage(UIImage(systemName: "xmark"), for: .normal); x.accessibilityLabel = "Fermer l'onglet"
     x.addAction(UIAction { [weak self] _ in self?.close() }, for: .touchUpInside)
     for v in [img, name, x] as [UIView] { v.translatesAutoresizingMaskIntoConstraints = false; contentView.addSubview(v) }
     NSLayoutConstraint.activate([
  name.topAnchor.constraint(equalTo: contentView.topAnchor), name.heightAnchor.constraint(equalToConstant: 40),
  name.leadingAnchor.constraint(equalTo: contentView.leadingAnchor, constant: 12), name.trailingAnchor.constraint(equalTo: x.leadingAnchor),
         x.topAnchor.constraint(equalTo: contentView.topAnchor), x.trailingAnchor.constraint(equalTo: contentView.trailingAnchor),
         x.widthAnchor.constraint(equalToConstant: 44), x.heightAnchor.constraint(equalToConstant: 40),
         img.topAnchor.constraint(equalTo: name.bottomAnchor), img.leadingAnchor.constraint(equalTo: contentView.leadingAnchor),
  img.trailingAnchor.constraint(equalTo: contentView.trailingAnchor), img.bottomAnchor.constraint(equalTo: contentView.bottomAnchor)])
        }
        required init?(coder: NSCoder) { fatalError() }
 func fill(_ t: Tab, _ th: Theme, _ on: Bool) {
     contentView.backgroundColor = th.bar
     contentView.layer.borderWidth = on ? 2 : 1
     contentView.layer.borderColor = (on ? th.ac : th.line).cgColor
     img.image = t.thumb; img.backgroundColor = th.bg
     name.text = t.title; name.textColor = th.tx; x.tintColor = th.dim
 }
    }
}
