import SwiftUI
import WebKit

@main
struct NefesApp: App {
    @StateObject private var model = WebModel()

    var body: some Scene {
        WindowGroup {
            ZStack {
                (model.dark ? Color(red: 0.102, green: 0.102, blue: 0.102)
                            : Color(red: 0.973, green: 0.980, blue: 0.988)).ignoresSafeArea()
                WebView(model: model)
            }
            .preferredColorScheme(model.dark ? .dark : .light)
        }
    }
}

struct WebView: UIViewRepresentable {
    let model: WebModel
    func makeUIView(context: Context) -> WKWebView { model.web }
    func updateUIView(_ view: WKWebView, context: Context) {}
}

/// Uygulamanın içindeki index.html'i gösterir ve sayfadan gelen komutları işler.
@MainActor
final class WebModel: NSObject, ObservableObject, WKScriptMessageHandler, WKNavigationDelegate {
    @Published var dark = false
    let web = WKWebView()
    private let alerts = WalkAlerts()

    override init() {
        super.init()
        web.isOpaque = false
        web.backgroundColor = .clear
        web.navigationDelegate = self
        web.configuration.userContentController.add(self, name: "nefes")
        load()
    }

    private func load() {
        guard let page = Bundle.main.url(forResource: "index", withExtension: "html"),
              let bridgeURL = Bundle.main.url(forResource: "bridge", withExtension: "js"),
              let bridge = try? String(contentsOf: bridgeURL, encoding: .utf8) else {
            fatalError("index.html veya bridge.js pakette yok")
        }
        let script = bridge
            .replacingOccurrences(of: "__STATE__", with: alerts.walk.json)
            .replacingOccurrences(of: "__PHASE_MS__", with: String(Int(WalkAlerts.phaseSeconds * 1000)))
        let content = web.configuration.userContentController
        content.removeAllUserScripts()
        content.addUserScript(WKUserScript(source: script, injectionTime: .atDocumentStart, forMainFrameOnly: true))
        web.loadFileURL(page, allowingReadAccessTo: page.deletingLastPathComponent())
    }

    /// iOS bellek için sayfayı kapattıysa güncel sayaç durumuyla yeniden açılır.
    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        dark = false
        load()
    }

    func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
        guard let body = message.body as? [String: Any], let name = body["name"] as? String else { return }
        switch name {
        case "walk":
            if let walk = Walk(body) { alerts.update(walk) }
        case "dark":
            dark = body["dark"] as? Bool ?? false
        case "notify":
            alerts.send(title: body["title"] as? String ?? "", body: body["body"] as? String ?? "")
        case "requestNotify":
            Task {
                let granted = await alerts.authorize()
                _ = try? await web.evaluateJavaScript("window.onNotifyPermission && onNotifyPermission(\(granted)); true")
            }
        default:
            break
        }
    }
}
