import AVFoundation
import UIKit
import WebKit

/// The object the page calls (`Game.bridge`), under the name and with the methods the Android app gives it. Its calls
/// are synchronous on Android; here reads are answered in the page from a copy of the saved records handed over at
/// document start, and everything else is a message to `receive`.
final class HostBridge: NSObject, WKScriptMessageHandler {
    static let channel = "host"
    private static let prefix = "record."

    private let store = UserDefaults.standard
    private let light = UIImpactFeedbackGenerator(style: .light)
    private let medium = UIImpactFeedbackGenerator(style: .medium)
    private let heavy = UIImpactFeedbackGenerator(style: .heavy)
    private let notice = UINotificationFeedbackGenerator()
    /// The page wants the screen to stay on; `GameViewController` lifts it while the app is not in front.
    private(set) var awake = false

    /// Rebuilt before every page load, because the records in it are as old as the script.
    func script() -> WKUserScript {
        var records: [String: String] = [:]
        for (key, value) in store.dictionaryRepresentation() where key.hasPrefix(Self.prefix) {
            records[String(key.dropFirst(Self.prefix.count))] = value as? String
        }
        let facts: [String: Any] = [
            "records": records,
            "version": Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "",
            "otherAudio": AVAudioSession.sharedInstance().isOtherAudioPlaying,
        ]
        let json = (try? JSONSerialization.data(withJSONObject: facts)).flatMap { String(data: $0, encoding: .utf8) } ?? "{}"
        let source = """
        (function () {
          const app = \(json);
          const post = (call, a, b) => window.webkit.messageHandlers.\(Self.channel)
            .postMessage([call, a === undefined ? '' : a, b === undefined ? '' : b]);
          const load = key => Object.prototype.hasOwnProperty.call(app.records, key) ? app.records[key] : '';
          const save = (key, value) => { app.records[key] = value; post('save', key, value); return true; };
          const clear = key => { delete app.records[key]; post('clear', key); };
          window.addEventListener('error', e => post('error', String(e.message) + ' ' + e.filename + ':' + e.lineno));
          window.addEventListener('unhandledrejection', e => post('error', 'rejection: ' + String(e.reason)));
          \(Game.bridge)
        })();
        """
        return WKUserScript(source: source, injectionTime: .atDocumentStart, forMainFrameOnly: true)
    }

    func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
        guard let parts = message.body as? [Any], parts.count == 3, let call = parts[0] as? String else { return }
        switch call {
        case "save":
            guard let key = parts[1] as? String, let value = parts[2] as? String else { return }
            store.set(value, forKey: Self.prefix + key)
        case "clear":
            guard let key = parts[1] as? String else { return }
            store.removeObject(forKey: Self.prefix + key)
        case "haptic":
            haptic(parts[1] as? String ?? "")
        case "awake":
            awake = (parts[1] as? NSNumber)?.boolValue ?? false
            UIApplication.shared.isIdleTimerDisabled = awake
        case "error":
            Log.shell.error("page error: \(parts[1] as? String ?? "", privacy: .public)")
        default:
            Log.shell.error("bridge: unknown call \(call, privacy: .public)")
        }
    }

    /// The games' own names for a buzz. iPads have no haptic motor and ignore these.
    private func haptic(_ kind: String) {
        switch kind {
        case "heavy": heavy.impactOccurred()
        case "medium", "confirm": medium.impactOccurred()
        case "victory", "unlock", "success": notice.notificationOccurred(.success)
        case "defeat", "death", "error": notice.notificationOccurred(.error)
        default: light.impactOccurred()
        }
    }
}
