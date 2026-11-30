import Foundation
import kUploadFileKit

/// Calls the Kotlin library (the kUploadFileKit framework) and keeps what the screen shows.
@MainActor
final class UploadModel: ObservableObject {
    /// httpbin echoes what it receives, so any upload succeeds; /status/<code> answers with that code.
    /// Set the KUPLOAD_TEST_SERVER environment variable (for example http://127.0.0.1:8765) to use
    /// a local server with the same paths instead.
    private static let server = ProcessInfo.processInfo.environment["KUPLOAD_TEST_SERVER"] ?? "https://httpbin.org"
    private let uploadURL = "\(server)/anything/upload"
    private let notFoundURL = "\(server)/status/404"
    private let serverErrorURL = "\(server)/status/500"
    /// httpbin answers 413 above 1 MiB, so the test body stays under it.
    private let testSize = 900 * 1024

    @Published private(set) var running: String?
    @Published private(set) var progress: IosUploadProgress?
    @Published private(set) var message = ""
    @Published private(set) var failed = false
    /// What the global listener saw last: every upload in the app, also ones started without onProgress.
    @Published private(set) var lastEvent = ""

    private var registration: KUploadListenerRegistration?

    init() {
        registration = KUploadFile.shared.addListener { [weak self] event in
            // The library calls listeners on the main thread.
            MainActor.assumeIsolated { self?.lastEvent = UploadModel.describe(event) }
        }
    }

    deinit { registration?.remove() }

    nonisolated private static func describe(_ event: IosUploadEvent) -> String {
        switch event {
        case is IosUploadEvent.Started:
            return "[\(event.id)] started \(event.fileName)"
        case let p as IosUploadEvent.Progress:
            return "[\(event.id)] \(p.progress.percent)%"
        case let f as IosUploadEvent.Finished:
            if let s = f.result as? IosUploadResult.Success { return "[\(event.id)] finished: HTTP \(s.statusCode)" }
            if let e = f.result as? IosUploadResult.HttpError { return "[\(event.id)] finished: HTTP error \(e.statusCode)" }
            if f.result is IosUploadResult.NoInternet { return "[\(event.id)] finished: no internet" }
            if let e = f.result as? IosUploadResult.Failed { return "[\(event.id)] finished: \(e.message)" }
            return "[\(event.id)] finished"
        default:
            return "[\(event.id)] event"
        }
    }

    /// Starts an upload with no onProgress callback, as shared code would: only the global listener sees it.
    func uploadElsewhere() {
        let options = IosUploadOptions()
        options.id = "elsewhere"
        Task { [testSize, uploadURL] in
            _ = try? await KUploadFile.shared.uploadData(
                url: uploadURL, data: Data(count: testSize), fileName: "elsewhere.bin",
                options: options, onProgress: nil)
        }
    }

    /// A host that does not resolve fails like a device with no connection.
    func tryNoInternet() {
        run("Offline test", IosUploadOptions()) { options, onProgress in
            try await KUploadFile.shared.uploadData(
                url: "https://no-such-host.invalid/upload", data: Data(count: 1024), fileName: "a.bin",
                options: options, onProgress: onProgress)
        }
    }

    func uploadForm() {
        let options = IosUploadOptions()
        options.formFields = ["note": "sample"]
        run("Upload 900 KB", options) { [testSize, uploadURL] options, onProgress in
            try await KUploadFile.shared.uploadData(
                url: uploadURL, data: Data(count: testSize), fileName: "test.bin",
                options: options, onProgress: onProgress)
        }
    }

    func uploadRaw() {
        let options = IosUploadOptions()
        options.method = "PUT"
        options.raw = true
        run("PUT 900 KB raw", options) { [testSize, uploadURL] options, onProgress in
            try await KUploadFile.shared.uploadData(
                url: uploadURL, data: Data(count: testSize), fileName: "raw.bin",
                options: options, onProgress: onProgress)
        }
    }

    /// Uploads a file chosen in the Files picker. It is copied into the app's temporary folder
    /// first, because files outside the app can only be read while their access is open.
    func uploadPicked(_ url: URL) {
        let copy = FileManager.default.temporaryDirectory.appendingPathComponent(url.lastPathComponent)
        do {
            let accessing = url.startAccessingSecurityScopedResource()
            defer { if accessing { url.stopAccessingSecurityScopedResource() } }
            try? FileManager.default.removeItem(at: copy)
            try FileManager.default.copyItem(at: url, to: copy)
        } catch {
            show(failed: true, "Could not read the file: \(error.localizedDescription)")
            return
        }
        run("Upload \(url.lastPathComponent)", IosUploadOptions()) { [uploadURL] options, onProgress in
            defer { try? FileManager.default.removeItem(at: copy) }
            return try await KUploadFile.shared.uploadFile(
                url: uploadURL, path: copy.path, fileName: nil,
                options: options, onProgress: onProgress)
        }
    }

    func tryNotFound() {
        run("404 test", IosUploadOptions()) { [notFoundURL] options, onProgress in
            try await KUploadFile.shared.uploadData(
                url: notFoundURL, data: Data(count: 1024), fileName: "a.bin",
                options: options, onProgress: onProgress)
        }
    }

    func tryServerError() {
        run("500 test", IosUploadOptions()) { [serverErrorURL] options, onProgress in
            try await KUploadFile.shared.uploadData(
                url: serverErrorURL, data: Data(count: 1024), fileName: "a.bin",
                options: options, onProgress: onProgress)
        }
    }

    private func run(
        _ label: String,
        _ options: IosUploadOptions,
        _ upload: @escaping (IosUploadOptions, @escaping (IosUploadProgress) -> Void) async throws -> IosUploadResult
    ) {
        running = label
        progress = nil
        show(failed: false, "\(label)…")
        Task {
            do {
                // The library calls onProgress on the main thread.
                let result = try await upload(options) { progress in self.progress = progress }
                describe(label, result)
            } catch {
                show(failed: true, "\(label) stopped: \(error.localizedDescription)")
            }
            running = nil
        }
    }

    private func describe(_ label: String, _ result: IosUploadResult) {
        if let success = result as? IosUploadResult.Success {
            show(failed: false, "\(label) done: HTTP \(success.statusCode), \(success.body.count) characters back")
        } else if let error = result as? IosUploadResult.HttpError {
            show(failed: true, "\(label) failed: server answered \(error.statusCode)")
        } else if result is IosUploadResult.NoInternet {
            show(failed: true, "\(label) failed: no internet connection")
        } else if let error = result as? IosUploadResult.Failed {
            show(failed: true, "\(label) failed: \(error.message)")
        }
    }

    private func show(failed: Bool, _ text: String) {
        self.failed = failed
        message = text
    }
}
