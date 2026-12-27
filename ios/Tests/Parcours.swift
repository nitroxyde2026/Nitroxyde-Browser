import XCTest

/// Parcours réel dans le simulateur, avec captures d'écran enregistrées par GitHub Actions
final class Parcours: XCTestCase {
    private let app = XCUIApplication()
    override func setUp() { continueAfterFailure = true }

    private func start(_ env: [String: String]) {
        app.terminate()
        app.launchEnvironment = env
        app.launch()
    }
    private func shot(_ n: String) {
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        a.name = n; a.lifetime = .keepAlways; add(a)
        // Ce qui est réellement affiché, en texte
        let t = XCTAttachment(string: app.debugDescription)
 t.name = n; t.lifetime = .keepAlways; add(t)
    }
    private func text(_ s: String, _ t: TimeInterval = 20) -> Bool { app.webViews.staticTexts.containing(NSPredicate(format: "label CONTAINS[c] %@", s)).firstMatch.waitForExistence(timeout: t) }

    func test1Lancement() {
 start(["NX_RAZ": "1"])
        sleep(3); shot("01-lancement")
        XCTAssertTrue(app.webViews.buttons["Réglages"].waitForExistence(timeout: 25), "nouvel onglet absent")
        sleep(14); shot("02-nouvel-onglet")
    }
    func test2ReglagesEtTheme() {
        start(["NX_SANSINTRO": "1"])
        XCTAssertTrue(app.webViews.buttons["Réglages"].waitForExistence(timeout: 20))
 app.webViews.buttons["Réglages"].tap()
 XCTAssertTrue(text("Mise à jour"), "réglages non ouverts")
        sleep(1); shot("03-reglages")
        start(["NX_SANSINTRO": "1", "NX_THEME": "tron"]); sleep(4); shot("04-theme-tron")
        start(["NX_SANSINTRO": "1", "NX_THEME": "dark"])
    }
    func test3RechercheEtOnglets() {
        start(["NX_SANSINTRO": "1", "NX_THEME": "dark"])
 let f = app.textFields["adresse"]
        XCTAssertTrue(f.waitForExistence(timeout: 20))
        f.tap(); f.typeText("nitroxyde"); sleep(3); shot("05-suggestions")
        f.typeText(".fr\n"); sleep(8); shot("06-site")
        app.buttons["nx-Menu"].tap()
        XCTAssertTrue(app.staticTexts["Historique"].waitForExistence(timeout: 5), "menu absent")
        sleep(1); shot("07-menu")
        app.staticTexts["Nouvel onglet"].tap(); sleep(2)
        app.buttons["nx-Onglets"].tap()
 XCTAssertTrue(app.staticTexts["2 onglets"].waitForExistence(timeout: 8), "sélecteur d'onglets absent")
        sleep(1); shot("08-onglets")
    }
    func test4Google() {
 start(["NX_SANSINTRO": "1", "NX_URL": "https://accounts.google.com/ServiceLogin?service=youtube&hl=fr&continue=https%3A%2F%2Fm.youtube.com%2F"])
 let f = app.webViews.textFields.firstMatch
        XCTAssertTrue(f.waitForExistence(timeout: 40), "page Google absente")
 f.tap(); sleep(1); f.typeText("nxtest.essai.navigateur@gmail.com\n"); sleep(9); shot("09-google")
 XCTAssertFalse(text("ne sont peut-être pas sécurisés", 2), "Google refuse le navigateur")
    }
    func test5Bloqueur() {
        start(["NX_SANSINTRO": "1"]); sleep(45)   // première compilation des règles
        app.buttons["nx-Menu"].tap()
        XCTAssertTrue(app.staticTexts["Historique"].waitForExistence(timeout: 8), "menu absent sur le nouvel onglet")
        app.tables.firstMatch.swipeUp(); sleep(2); shot("10-bloqueur")
        XCTAssertTrue(app.staticTexts.containing(NSPredicate(format: "label CONTAINS 'règles actives'")).firstMatch.exists, "règles non chargées")
 start(["NX_SANSINTRO": "1", "NX_URL": "https://adblock-tester.com/"]); sleep(30)
 let s = app.webViews.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS 'points out of'")).firstMatch
        NSLog("NX score : %@", s.exists ? s.label : "introuvable"); shot("11-adblock-tester")
        XCTAssertTrue(s.exists && s.label.contains("100 points out of 100"), "score du bloqueur insuffisant")
        start(["NX_SANSINTRO": "1", "NX_URL": "https://www.lefigaro.fr/"]); sleep(15); shot("12-lefigaro")
        start(["NX_SANSINTRO": "1", "NX_URL": "https://m.youtube.com/watch?v=dQw4w9WgXcQ"]); sleep(18); shot("13-youtube")
    }
}
