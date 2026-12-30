import AVFoundation
import UIKit
import WebKit

/// One web view showing the bundled game: the iOS twin of the Android app's MainActivity.
final class GameViewController: UIViewController, WKNavigationDelegate, UIScrollViewDelegate {
    private let bridge = HostBridge()
    private var web: WKWebView!
    private var otherAudioTimer: Timer?

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = Game.background

        let config = WKWebViewConfiguration()
        config.setURLSchemeHandler(BundleFiles(), forURLScheme: BundleFiles.scheme)
        config.userContentController.add(bridge, name: HostBridge.channel)
        config.allowsInlineMediaPlayback = true
        config.mediaTypesRequiringUserActionForPlayback = []
        // The same page on iPad as on iPhone (iPad would otherwise ask for desktop pages).
        config.defaultWebpagePreferences.preferredContentMode = .mobile

        web = WKWebView(frame: .zero, configuration: config)
        web.navigationDelegate = self
        web.allowsLinkPreview = false
        web.isOpaque = false
        web.backgroundColor = Game.background
        web.scrollView.backgroundColor = Game.background
        web.scrollView.delegate = self
        web.scrollView.bounces = false
        web.scrollView.contentInsetAdjustmentBehavior = .never
        web.scrollView.showsVerticalScrollIndicator = false
        web.scrollView.showsHorizontalScrollIndicator = false
        #if DEBUG
        if #available(iOS 16.4, *) { web.isInspectable = true }
        #endif

        web.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(web)
        // A full-bleed page keeps clear of the notch itself, with env(safe-area-inset-*).
        let area: [NSLayoutConstraint] = Game.fullBleed
            ? [web.topAnchor.constraint(equalTo: view.topAnchor), web.bottomAnchor.constraint(equalTo: view.bottomAnchor),
               web.leadingAnchor.constraint(equalTo: view.leadingAnchor), web.trailingAnchor.constraint(equalTo: view.trailingAnchor)]
            : [web.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor),
               web.bottomAnchor.constraint(equalTo: view.safeAreaLayoutGuide.bottomAnchor),
               web.leadingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.leadingAnchor),
               web.trailingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.trailingAnchor)]
        NSLayoutConstraint.activate(area)

        // iOS scrolls the page to show a focused field and can leave it scrolled.
        NotificationCenter.default.addObserver(forName: UIResponder.keyboardDidHideNotification, object: nil,
                                               queue: .main) { [weak self] _ in
            self?.web.scrollView.setContentOffset(.zero, animated: false)
        }
        load()
    }

    override var prefersStatusBarHidden: Bool { Game.fullBleed }
    override var preferredStatusBarStyle: UIStatusBarStyle { .lightContent }
    override var prefersHomeIndicatorAutoHidden: Bool { true }
    override var preferredScreenEdgesDeferringSystemGestures: UIRectEdge { .all }

    private func load() {
        let content = web.configuration.userContentController
        content.removeAllUserScripts()
        content.addUserScript(bridge.script())
        web.load(URLRequest(url: BundleFiles.start))
    }

    /// The game pauses, saves and falls silent, as when Android pauses the activity.
    func pause() {
        otherAudioTimer?.invalidate()
        otherAudioTimer = nil
        web?.evaluateJavaScript(Game.pause)
        UIApplication.shared.isIdleTimerDisabled = false
    }

    func resume() {
        pushOtherAudio()
        otherAudioTimer?.invalidate()
        // Other music can start or stop while the scene stays active (Split View, Siri); keep the page posted.
        otherAudioTimer = Timer.scheduledTimer(withTimeInterval: 0.5, repeats: true) { [weak self] _ in
            self?.pushOtherAudio()
        }
        web?.evaluateJavaScript(Game.resume)
        UIApplication.shared.isIdleTimerDisabled = bridge.awake
    }

    deinit {
        otherAudioTimer?.invalidate()
    }

    private func pushOtherAudio() {
        let on = AVAudioSession.sharedInstance().isOtherAudioPlaying
        web?.evaluateJavaScript("window.GamePage && GamePage.otherAudio && GamePage.otherAudio(\(on))")
    }

    // MARK: - WKNavigationDelegate

    /// The game never leaves its own page.
    func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction,
                 decisionHandler: @escaping @MainActor @Sendable (WKNavigationActionPolicy) -> Void) {
        decisionHandler(action.request.url?.scheme == BundleFiles.scheme ? .allow : .cancel)
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        Log.shell.notice("web: loaded")
        pushOtherAudio()
        webView.scrollView.pinchGestureRecognizer?.isEnabled = false
    }

    /// iOS may kill the page's process for memory; the game autosaves, so a fresh page picks up from there.
    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        Log.shell.error("web: content process ended; reloading")
        load()
    }

    // MARK: - UIScrollViewDelegate

    func viewForZooming(in scrollView: UIScrollView) -> UIView? { nil }
}
