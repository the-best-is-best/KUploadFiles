import Foundation
import kUploadFileKit

/// Calls the Kotlin library (the kUploadFileKit framework) and keeps what the screen shows.
@MainActor
final class UploadModel: ObservableObject {
    /// httpbin echoes what it receives, so any upload succeeds; /status/<code> answers with that code.
    private let uploadURL = "https://httpbin.org/anything/upload"
    private let notFoundURL = "https://httpbin.org/status/404"
    private let serverErrorURL = "https://httpbin.org/status/500"
    private let testSize = 2 * 1024 * 1024

    @Published private(set) var running: String?
    @Published private(set) var progress: IosUploadProgress?
    @Published private(set) var message = ""
    @Published private(set) var failed = false

    func uploadForm() {
        let options = IosUploadOptions()
        options.formFields = ["note": "sample"]
        run("Upload 2 MB", options) { [testSize, uploadURL] options, onProgress in
            try await KUploadFileIos.shared.uploadData(
                url: uploadURL, data: Data(count: testSize), fileName: "test.bin",
                options: options, onProgress: onProgress)
        }
    }

    func uploadRaw() {
        let options = IosUploadOptions()
        options.method = "PUT"
        options.raw = true
        run("PUT 2 MB raw", options) { [testSize, uploadURL] options, onProgress in
            try await KUploadFileIos.shared.uploadData(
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
            return try await KUploadFileIos.shared.uploadFile(
                url: uploadURL, path: copy.path, fileName: nil,
                options: options, onProgress: onProgress)
        }
    }

    func tryNotFound() {
        run("404 test", IosUploadOptions()) { [notFoundURL] options, onProgress in
            try await KUploadFileIos.shared.uploadData(
                url: notFoundURL, data: Data(count: 1024), fileName: "a.bin",
                options: options, onProgress: onProgress)
        }
    }

    func tryServerError() {
        run("500 test", IosUploadOptions()) { [serverErrorURL] options, onProgress in
            try await KUploadFileIos.shared.uploadData(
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
                let result = try await upload(options) { [weak self] progress in self?.progress = progress }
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
