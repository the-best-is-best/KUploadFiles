import SwiftUI
import kUploadFileKit

/// The sample screen, in plain SwiftUI: buttons, a progress bar with the %, and the result.
struct UploadView: View {
    @StateObject private var model = UploadModel()
    @State private var pickingFile = false

    var body: some View {
        NavigationStack {
            List {
                Section("Upload") {
                    Button("Upload 900 KB (form)", action: model.uploadForm)
                    Button("PUT 900 KB (raw body)", action: model.uploadRaw)
                    Button("Pick a file…") { pickingFile = true }
                }
                .disabled(model.running != nil)

                Section("Errors") {
                    Button("Server answers 404", action: model.tryNotFound)
                    Button("Server answers 500", action: model.tryServerError)
                    Button("No internet (unreachable host)", action: model.tryNoInternet)
                }
                .disabled(model.running != nil)

                Section("Global listener") {
                    Button("Upload started elsewhere (no onProgress)", action: model.uploadElsewhere)
                    Text(model.lastEvent.isEmpty ? "No events yet" : model.lastEvent)
                        .font(.footnote.monospaced())
                        .foregroundStyle(.secondary)
                }

                if model.running != nil || !model.message.isEmpty {
                    Section("Status") {
                        if let label = model.running {
                            ProgressRow(label: label, progress: model.progress)
                        }
                        if !model.message.isEmpty {
                            Text(model.message)
                                .font(.footnote)
                                .foregroundStyle(model.failed ? .red : .secondary)
                        }
                    }
                }
            }
            .navigationTitle("KUploadFile")
            .fileImporter(isPresented: $pickingFile, allowedContentTypes: [.item]) { result in
                if case .success(let url) = result { model.uploadPicked(url) }
            }
        }
    }
}

/// The bar with the percentage, or a spinner while the size is not known yet.
private struct ProgressRow: View {
    let label: String
    let progress: IosUploadProgress?

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text(label)
                Spacer()
                if let progress, progress.percent >= 0 {
                    Text("\(progress.percent)%").monospacedDigit().bold()
                }
            }
            if let progress, progress.fraction >= 0 {
                ProgressView(value: progress.fraction)
                Text("\(megabytes(progress.bytesSent)) / \(megabytes(progress.totalBytes)) MB")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            } else {
                ProgressView()
            }
        }
        .accessibilityElement(children: .combine)
    }

    private func megabytes(_ bytes: Int64) -> String {
        String(format: "%.1f", Double(bytes) / 1_048_576)
    }
}

#Preview {
    UploadView()
}
