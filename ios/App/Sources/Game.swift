import UIKit

/// What is particular to Redline Labyrinth; the rest of the shell is the same for every bundled web game.
enum Game {
    /// The game's folder in the bundle, compiled from the Android app's Kotlin by web/build.sh.
    static let folder = "web"
    /// Behind the page until it paints, and around it.
    static let background = UIColor(red: 0x0B / 255.0, green: 0x0E / 255.0, blue: 0x13 / 255.0, alpha: 1)
    /// The page fills the screen and keeps clear of the notch itself.
    static let fullBleed = true
    static let pause = "window.GamePage && GamePage.pause()"
    static let resume = "window.GamePage && GamePage.resume()"
    /// What web/android and web/page ask of the phone.
    static let bridge = """
    window.GameHost = {
      load, save,
      haptic: kind => post('haptic', kind),
      keepScreenOn: on => post('awake', on),
      otherAudio: app.otherAudio === true,
    };
    """
}
