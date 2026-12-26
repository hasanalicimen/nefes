import XCTest

final class WalkUITests: XCTestCase {
    private let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")

    private func shot(_ name: String) {
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        a.name = name
        a.lifetime = .keepAlways
        add(a)
    }

    private func waitForBanner(_ title: String, _ timeout: TimeInterval) -> Bool {
        springboard.descendants(matching: .any)
            .matching(NSPredicate(format: "label CONTAINS %@", title)).firstMatch.waitForExistence(timeout: timeout)
    }

    /// Bölümler 8 saniyeye kısaltılır: 5 set = 80 saniye.
    func testAlertsArriveOutsideTheApp() {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchEnvironment["PHASE_SECONDS"] = "8"
        app.launch()
        XCTAssertTrue(app.webViews.links["Yürüme"].waitForExistence(timeout: 60))
        shot("1-nefes")
        app.webViews.links["Yürüme"].tap()
        XCTAssertTrue(app.webViews.buttons["Başlat"].waitForExistence(timeout: 10))
        app.webViews.buttons["Başlat"].tap()

        let permission = springboard.alerts.firstMatch
        XCTAssertTrue(permission.waitForExistence(timeout: 15))
        permission.buttons.element(boundBy: 1).tap()
        XCTAssertTrue(app.webViews.buttons["Duraklat"].waitForExistence(timeout: 5))
        shot("2-yurume")

        XCUIDevice.shared.press(.home)
        XCTAssertTrue(waitForBanner("Hafif Yürü", 25))
        shot("3-arka-planda-uyari")

        // Uygulama tamamen kapatılınca sayaç sürmeli
        app.terminate()
        XCTAssertTrue(waitForBanner("Tempolu Yürü", 25))
        app.launch()
        XCTAssertTrue(app.webViews.buttons["Duraklat"].waitForExistence(timeout: 20))
        shot("4-yeniden-acilis")

        XCUIDevice.shared.press(.home)
        XCTAssertTrue(waitForBanner("Egzersiz Tamamlandı", 90))
        app.activate()
        XCTAssertTrue(app.webViews.staticTexts["5/5"].waitForExistence(timeout: 10))
        shot("5-bitti")

        app.webViews.buttons["Sıfırla"].tap()
        XCTAssertTrue(app.webViews.staticTexts["0/5"].waitForExistence(timeout: 5))
    }
}
