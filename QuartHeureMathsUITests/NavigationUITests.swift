import XCTest

final class NavigationUITests: XCTestCase {
    func testTabsSettingsAndLegalSheets() {
        let app = XCUIApplication()
        app.launch()
        let tabs = app.tabBars.firstMatch
        XCTAssertTrue(tabs.waitForExistence(timeout: 20))
        let space = tabs.buttons["Mon espace"]
        XCTAssertTrue(space.waitForExistence(timeout: 10))
        space.tap()
        XCTAssertTrue(app.staticTexts["Connexion à venir"].waitForExistence(timeout: 10))
        XCTAssertTrue(app.staticTexts["Ma progression"].exists)
        tabs.buttons["Réglages"].tap()
        let dark = app.buttons["theme.dark"]
        XCTAssertTrue(dark.waitForExistence(timeout: 10))
        dark.tap()
        XCTAssertTrue(dark.isSelected)
        app.terminate()
        app.launch()
        XCTAssertTrue(tabs.buttons["Réglages"].waitForExistence(timeout: 15))
        tabs.buttons["Réglages"].tap()
        XCTAssertTrue(dark.waitForExistence(timeout: 10))
        XCTAssertTrue(dark.isSelected, "Le choix du thème doit rester enregistré après un redémarrage.")
        app.swipeUp()
        let legal = app.buttons["settings.mentions"]
        if !legal.isHittable { app.swipeUp() }
        XCTAssertTrue(legal.waitForExistence(timeout: 10))
        legal.tap()
        XCTAssertTrue(app.staticTexts["Éditeurs du site"].waitForExistence(timeout: 10))
        app.buttons["Fermer"].tap()
        let privacy = app.buttons["settings.privacy"]
        if !privacy.isHittable { app.swipeUp() }
        XCTAssertTrue(privacy.waitForExistence(timeout: 10))
        privacy.tap()
        XCTAssertTrue(app.staticTexts["Dans cette application"].waitForExistence(timeout: 10))
        app.buttons["Fermer"].tap()
        app.swipeDown()
        let automatic = app.buttons["theme.automatic"]
        if !automatic.isHittable { app.swipeDown() }
        if automatic.waitForExistence(timeout: 5) && automatic.isHittable { automatic.tap() }
        tabs.buttons["Accueil"].tap()
        let level = app.buttons["level.6e"]
        XCTAssertTrue(level.waitForExistence(timeout: 10))
        level.tap()
        XCTAssertTrue(app.staticTexts["Maths en 6ème"].waitForExistence(timeout: 10))
        let chapter = app.buttons["chapter.6e|Nombres et calculs|N1. Nombres entiers"]
        XCTAssertTrue(chapter.waitForExistence(timeout: 10))
        chapter.tap()
        XCTAssertTrue(app.staticTexts["Les notions du chapitre"].waitForExistence(timeout: 10))
    }
}
