import Foundation
import os
import WebKit

enum Log {
    /// `log show --predicate 'subsystem == "<bundle id>"'` collects these.
    static let shell = Logger(subsystem: Bundle.main.bundleIdentifier ?? "game", category: "shell")
}

/// Serves the bundled game at app://game/, the part Android's asset loader plays: a real origin, so ES modules, fonts
/// and localStorage work, with nothing behind it but the files in `Game.folder`. A missing file is a 404, never a request.
final class BundleFiles: NSObject, WKURLSchemeHandler {
    static let scheme = "app"
    static let start = URL(string: "app://game/index.html")!

    private static let types = [
        "html": "text/html; charset=utf-8", "js": "text/javascript; charset=utf-8", "css": "text/css; charset=utf-8",
        "txt": "text/plain; charset=utf-8", "json": "application/json", "svg": "image/svg+xml", "png": "image/png",
        "woff2": "font/woff2",
    ]
    private let root = Bundle.main.bundleURL.appendingPathComponent(Game.folder, isDirectory: true)

    func webView(_ webView: WKWebView, start task: WKURLSchemeTask) {
        guard let url = task.request.url else { return }
        let parts = url.path.split(separator: "/")
        var body = Data()
        var status = 404
        if url.host == "game", !parts.contains(".."),
           let data = try? Data(contentsOf: root.appendingPathComponent(parts.joined(separator: "/")), options: .mappedIfSafe) {
            body = data
            status = 200
        } else {
            Log.shell.error("files: no \(url.absoluteString, privacy: .public)")
        }
        let headers = [
            "Content-Type": Self.types[url.pathExtension.lowercased()] ?? "application/octet-stream",
            "Content-Length": String(body.count),
            "Cache-Control": "no-cache",
        ]
        task.didReceive(HTTPURLResponse(url: url, statusCode: status, httpVersion: "HTTP/1.1", headerFields: headers)!)
        task.didReceive(body)
        task.didFinish()
    }

    /// Every response is complete before `start` returns, so there is nothing to stop.
    func webView(_ webView: WKWebView, stop task: WKURLSchemeTask) {}
}
