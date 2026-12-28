import XCTest

/// Plays the real app in the simulator. Screenshots go to SHOTS_DIR (CI uploads them).
final class GameUITests: XCTestCase {
    private let app = XCUIApplication()

    override func setUp() {
        continueAfterFailure = false
        XCUIDevice.shared.orientation = .landscapeLeft
    }

    /// The game is one drawing without labelled elements, so it is touched by place: points on a screen 874 wide and 402 high.
    private func at(_ x: CGFloat, _ y: CGFloat) -> XCUICoordinate {
        app.coordinate(withNormalizedOffset: CGVector(dx: x / 874, dy: y / 402))
    }

    private func tap(_ x: CGFloat, _ y: CGFloat) { at(x, y).tap() }

    private func drag(_ x: CGFloat, _ y: CGFloat, to x2: CGFloat, _ y2: CGFloat, hold: TimeInterval) {
        at(x, y).press(forDuration: 0.05, thenDragTo: at(x2, y2), withVelocity: .fast, thenHoldForDuration: hold)
    }

    private func shot(_ name: String, after wait: TimeInterval = 1.5) throws {
        Thread.sleep(forTimeInterval: wait)
        guard let folder = ProcessInfo.processInfo.environment["SHOTS_DIR"] else { return }
        try XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: folder).appendingPathComponent("\(name).png"))
    }

    func testRoomIsPlayed() throws {
        app.launch()
        try shot("1-title", after: 6)
        tap(180, 325)
        try shot("2-room")
        drag(200, 250, to: 290, 250, hold: 1.5)
        try shot("3-moved")

        XCUIDevice.shared.press(.home)
        app.activate()
        try shot("4-paused")

        app.terminate()
        app.launch()
        try shot("5-title-again", after: 6)
    }
}
