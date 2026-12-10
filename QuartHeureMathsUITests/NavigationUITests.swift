import XCTest
import UIKit

final class NavigationUITests: XCTestCase {
    // Sample the margin, away from text, cards and glass, so a checkmark alone
    // cannot make the test pass when the visible background did not change.
    private func backgroundBrightness(_ app: XCUIApplication) -> Double {
        let screenshot = app.screenshot().image
        guard let image = screenshot.cgImage,
              let pixel = image.cropping(to: CGRect(x: max(1, image.width / 100), y: image.height * 35 / 100, width: 1, height: 1)) else {
            XCTFail("Capture inaccessible"); return -1
        }
        var rgba = [UInt8](repeating: 0, count: 4)
        rgba.withUnsafeMutableBytes { buffer in
            if let context = CGContext(data: buffer.baseAddress, width: 1, height: 1, bitsPerComponent: 8, bytesPerRow: 4, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue | CGBitmapInfo.byteOrder32Big.rawValue) {
                context.draw(pixel, in: CGRect(x: 0, y: 0, width: 1, height: 1))
            }
        }
        return (Double(rgba[0]) + Double(rgba[1]) + Double(rgba[2])) / (3 * 255)
    }
    private func expectAppearance(_ app: XCUIApplication, dark: Bool, label: String) {
        var brightness = -1.0
        for _ in 0..<20 {
            brightness = backgroundBrightness(app)
            if dark ? brightness < 0.30 && brightness >= 0 : brightness > 0.65 { break }
            Thread.sleep(forTimeInterval: 0.35)
        }
        print("Apparence \(label) : luminosité du fond = \(brightness)")
        if dark { XCTAssertTrue(brightness >= 0 && brightness < 0.30, "Le fond devrait être sombre : \(label)") }
        else { XCTAssertGreaterThan(brightness, 0.65, "Le fond devrait être clair : \(label)") }
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = label
        attachment.lifetime = .keepAlways
        add(attachment)
    }
    // Fait défiler jusqu'à ce que l'élément soit visible ; remonte si besoin.
    @discardableResult
    private func scrollToHittable(_ element: XCUIElement, app: XCUIApplication, maxSwipes: Int = 8) -> Bool {
        for _ in 0..<maxSwipes {
            if element.exists && element.isHittable { return true }
            app.swipeUp()
        }
        for _ in 0..<maxSwipes {
            if element.exists && element.isHittable { return true }
            app.swipeDown()
        }
        return element.exists && element.isHittable
    }

    func testTabsSettingsAndLegalSheets() {
        let app = XCUIApplication()
        app.launch()
        let tabs = app.tabBars.firstMatch
        XCTAssertTrue(tabs.waitForExistence(timeout: 20))
        let space = tabs.buttons["Mon espace"]
        XCTAssertTrue(space.waitForExistence(timeout: 10))
        space.tap()
        XCTAssertTrue(app.staticTexts["Mes favoris"].waitForExistence(timeout: 10))
        app.swipeUp()
        XCTAssertTrue(app.staticTexts["Compte élève"].waitForExistence(timeout: 10))
        XCTAssertTrue(app.staticTexts["Ma progression"].exists)
        tabs.buttons["Réglages"].tap()
        let automatic = app.buttons["theme.automatic"]
        let light = app.buttons["theme.light"]
        let dark = app.buttons["theme.dark"]
        XCTAssertTrue(light.waitForExistence(timeout: 10))
        light.tap()
        XCTAssertTrue(light.isSelected)
        expectAppearance(app, dark: false, label: "01-reglages-clair")
        dark.tap()
        XCTAssertTrue(dark.isSelected)
        expectAppearance(app, dark: true, label: "02-reglages-sombre")
        space.tap()
        XCTAssertTrue(app.staticTexts["Mes favoris"].exists || app.staticTexts["Compte élève"].exists)
        expectAppearance(app, dark: true, label: "03-espace-sombre")
        tabs.buttons["Accueil"].tap()
        XCTAssertTrue(app.buttons["level.6e"].waitForExistence(timeout: 10))
        expectAppearance(app, dark: true, label: "04-accueil-sombre")
        tabs.buttons["Réglages"].tap()
        XCTAssertTrue(dark.waitForExistence(timeout: 10))
        automatic.tap()
        expectAppearance(app, dark: false, label: "05-automatique-systeme-clair")
        dark.tap()
        expectAppearance(app, dark: true, label: "06-retour-sombre")
        app.terminate()
        app.launch()
        XCTAssertTrue(tabs.buttons["Réglages"].waitForExistence(timeout: 15))
        tabs.buttons["Réglages"].tap()
        XCTAssertTrue(dark.waitForExistence(timeout: 10))
        XCTAssertTrue(dark.isSelected, "Le choix du thème doit rester enregistré après un redémarrage.")
        expectAppearance(app, dark: true, label: "07-sombre-apres-redemarrage")
        let legal = app.buttons["settings.mentions"]
        XCTAssertTrue(legal.waitForExistence(timeout: 10))
        XCTAssertTrue(scrollToHittable(legal, app: app), "Mentions légales doit être atteignable")
        legal.tap()
        XCTAssertTrue(app.staticTexts["Éditeurs du site"].waitForExistence(timeout: 10))
        expectAppearance(app, dark: true, label: "08-mentions-sombre")
        app.buttons["Fermer"].tap()
        let privacy = app.buttons["settings.privacy"]
        XCTAssertTrue(privacy.waitForExistence(timeout: 10))
        XCTAssertTrue(scrollToHittable(privacy, app: app), "Données personnelles doit être atteignable")
        privacy.tap()
        XCTAssertTrue(app.staticTexts["Dans cette application"].waitForExistence(timeout: 10))
        app.buttons["Fermer"].tap()
        if scrollToHittable(automatic, app: app, maxSwipes: 10) { automatic.tap() }
        tabs.buttons["Accueil"].tap()
        let level = app.buttons["level.6e"]
        XCTAssertTrue(level.waitForExistence(timeout: 10))
        level.tap()
        XCTAssertTrue(app.staticTexts["Maths en 6ème"].waitForExistence(timeout: 10))
        let chapter = app.buttons["chapter.6e|Nombres et calculs|N1. Nombres entiers"]
        XCTAssertTrue(chapter.waitForExistence(timeout: 10))
        chapter.tap()
        XCTAssertTrue(app.staticTexts["Les notions du chapitre"].waitForExistence(timeout: 10))
        let favorite = app.buttons["chapter.favorite"]
        XCTAssertTrue(favorite.waitForExistence(timeout: 10))
        if favorite.label == "Retirer des favoris" { favorite.tap() }
        favorite.tap()
        XCTAssertEqual(favorite.label, "Retirer des favoris")
        tabs.buttons["Mon espace"].tap()
        let saved = app.buttons["favorite.6e|Nombres et calculs|N1. Nombres entiers"]
        if !saved.isHittable { app.swipeDown() }
        XCTAssertTrue(saved.waitForExistence(timeout: 10))
        app.terminate()
        app.launch()
        XCTAssertTrue(tabs.buttons["Mon espace"].waitForExistence(timeout: 15))
        tabs.buttons["Mon espace"].tap()
        XCTAssertTrue(saved.waitForExistence(timeout: 10), "Le favori doit persister après redémarrage")
        saved.tap()
        XCTAssertTrue(favorite.waitForExistence(timeout: 10))
        XCTAssertEqual(favorite.label, "Retirer des favoris")
        favorite.tap()
        XCTAssertEqual(favorite.label, "Ajouter aux favoris")
    }

    func testAutomaticFollowsDarkSystem() {
        let app = XCUIApplication()
        app.launch()
        let settings = app.tabBars.buttons["Réglages"]
        XCTAssertTrue(settings.waitForExistence(timeout: 20))
        settings.tap()
        let light = app.buttons["theme.light"], automatic = app.buttons["theme.automatic"]
        XCTAssertTrue(light.waitForExistence(timeout: 10))
        light.tap()
        expectAppearance(app, dark: false, label: "09-force-clair-systeme-sombre")
        automatic.tap()
        XCTAssertTrue(automatic.isSelected)
        expectAppearance(app, dark: true, label: "10-auto-systeme-sombre")
    }

    func testPersonalizationPersist() {
        let app = XCUIApplication()
        app.launch()
        let settings = app.tabBars.buttons["Réglages"]
        XCTAssertTrue(settings.waitForExistence(timeout: 20))
        settings.tap()
        let ocean = app.buttons["accent.ocean"]
        XCTAssertTrue(ocean.waitForExistence(timeout: 10))
        XCTAssertTrue(scrollToHittable(ocean, app: app), "Le choix de couleur doit être atteignable")
        ocean.tap()
        XCTAssertTrue(ocean.isSelected)
        let dusk = app.buttons["background.dusk"]
        XCTAssertTrue(dusk.waitForExistence(timeout: 5))
        XCTAssertTrue(scrollToHittable(dusk, app: app), "Le choix de fond doit être atteignable")
        dusk.tap()
        XCTAssertTrue(dusk.isSelected)
        let decorations = app.buttons["setting.decorations"]
        XCTAssertTrue(decorations.waitForExistence(timeout: 5))
        XCTAssertTrue(scrollToHittable(decorations, app: app), "L'option de décoration doit être atteignable")
        if decorations.isSelected { decorations.tap() }
        XCTAssertFalse(decorations.isSelected)
        app.terminate()
        app.launch()
        XCTAssertTrue(settings.waitForExistence(timeout: 20))
        settings.tap()
        XCTAssertTrue(ocean.waitForExistence(timeout: 10))
        XCTAssertTrue(ocean.isSelected, "La couleur choisie doit rester après redémarrage")
        XCTAssertTrue(dusk.waitForExistence(timeout: 5))
        XCTAssertTrue(dusk.isSelected, "Le fond choisi doit rester après redémarrage")
        // Retour aux réglages d'origine pour les autres tests de la suite.
        XCTAssertTrue(scrollToHittable(ocean, app: app))
        let indigo = app.buttons["accent.indigo"]
        XCTAssertTrue(scrollToHittable(indigo, app: app), "La couleur par défaut doit être atteignable")
        indigo.tap()
        let aurora = app.buttons["background.aurora"]
        XCTAssertTrue(scrollToHittable(aurora, app: app), "Le fond par défaut doit être atteignable")
        aurora.tap()
        let decorationsAfter = app.buttons["setting.decorations"]
        XCTAssertTrue(scrollToHittable(decorationsAfter, app: app))
        if !decorationsAfter.isSelected { decorationsAfter.tap() }
        XCTAssertTrue(decorationsAfter.isSelected)
    }
}
