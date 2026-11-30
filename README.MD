<h1 align="center">KUploadFiles</h1><br>

<div align="center">
  <a href="https://opensource.org/licenses/Apache-2.0">
    <img alt="License" src="https://img.shields.io/badge/License-Apache%202.0-blue.svg"/>
  </a>
  <a href="https://android-arsenal.com/api?level=23" rel="nofollow">
    <img alt="API" src="https://img.shields.io/badge/API-23%2B-brightgreen.svg?style=flat" style="max-width: 100%;">
  </a>
  <img src="https://img.shields.io/badge/Platform-Android-brightgreen.svg?logo=android" alt="Badge Android" />
  <img src="https://img.shields.io/badge/Platform-iOS%2013%2B-lightgrey.svg?logo=apple" alt="Badge iOS" />
  <img src="https://img.shields.io/badge/Platform-JVM-8A2BE2.svg?logo=openjdk" alt="Badge JVM" />
  <img src="https://img.shields.io/badge/Platform-JS%20%2F%20TypeScript-yellow.svg?logo=javascript" alt="Badge JS" />
  <a href="https://github.com/the-best-is-best/">
    <img alt="Profile" src="https://img.shields.io/badge/github-%23181717.svg?&style=for-the-badge&logo=github&logoColor=white" height="20"/>
  </a>
</div>

> **KUploadFile** is a **Kotlin Multiplatform** library that uploads files over HTTP and reports
> the upload progress as a percentage. It is the upload sibling of
> [KDownloadFiles](https://github.com/the-best-is-best/KDownloadFiles).
>
> - 📤 One request per upload, `multipart/form-data` (like an HTML form) or the raw file as the body
> - 📊 Progress (`%`) while the body is sent, on every platform
> - ❗ Typed errors with the HTTP status code (for example 404 or 413)
> - 📁 Bytes in memory, or a file streamed from disk (Android `content://` URIs too)
> - 🌐 Usable from **React / TypeScript**, with generated types

## Contents

- [Installation](#-installation)
- [Quick start](#-quick-start)
- [API](#-api)
- [Configuration](#%EF%B8%8F-configuration)
- [Progress](#-progress)
- [Errors](#-errors)
- [Listening to all uploads (shared code)](#-listening-to-all-uploads-shared-code)
- [iOS: Swift / SwiftUI](#-ios-swift--swiftui)
- [Web: React / TypeScript](#-web-react--typescript)
- [Sample apps](#-sample-apps)

## 📦 Installation

```kotlin
implementation("io.github.the-best-is-best:kupload-file:1.0.0")
```

Nothing else is needed: the library adds the `INTERNET` permission on Android, and iOS needs no
Swift package.

## 🚀 Quick start

```kotlin
@Composable
fun UploadButton(photo: ByteArray) {
    val scope = rememberCoroutineScope()
    var percent by remember { mutableStateOf<Int?>(null) }
    var message by remember { mutableStateOf("") }

    Button(onClick = {
        scope.launch {
            uploadFile(
                url = "https://your-server.com/api/photos",
                bytes = photo,
                fileName = "photo.jpg",
                headers = mapOf("Authorization" to "Bearer $token"),
                onProgress = { percent = it.percent },
            ).fold(
                onSuccess = { response -> message = "Uploaded: ${response.body}" },
                onFailure = { error ->
                    message = when (error) {
                        is KUploadFileHttpException ->
                            if (error.statusCode == 413) "File too large" else "Server error ${error.statusCode}"
                        is KUploadFileNoInternetException -> "No internet connection"
                        else -> "Something went wrong"
                    }
                },
            )
        }
    }) {
        Text(percent?.let { "$it%" } ?: "Upload")
    }
}
```

## 🔧 API

```kotlin
/** Uploads bytes you have in memory. */
suspend fun uploadFile(
    url: String,
    bytes: ByteArray,
    fileName: String,
    configuration: KUploadFileConfiguration = KUploadFileConfiguration(),
    headers: Map<String, String> = emptyMap(),
    onProgress: ((KUploadProgress) -> Unit)? = null,
    id: String? = null,                    // identifies the upload in KUploadEvents
): Result<KUploadResponse>

/** Uploads a file from disk, streaming it, so large files are never loaded into memory. */
suspend fun uploadFileFromPath(
    url: String,
    filePath: String,          // Android: a path or a content:// URI; iOS: a path or file:// URL
    fileName: String? = null,  // null: taken from the path (or the URI's display name)
    configuration: KUploadFileConfiguration = KUploadFileConfiguration(),
    headers: Map<String, String> = emptyMap(),
    onProgress: ((KUploadProgress) -> Unit)? = null,
    id: String? = null,
): Result<KUploadResponse>

/** The server's 2xx answer. */
data class KUploadResponse(val statusCode: Int, val body: String)
```

`body` is the response text, for example the JSON your server sends back; parse it with your own
serializer.

On Android, a file from the system picker can be uploaded as is:

```kotlin
val picker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) scope.launch { uploadFileFromPath(url, uri.toString(), onProgress = { … }) }
}
```

`uploadFileFromPath` is not available on the web (pages cannot read paths); from JavaScript use
`uploadFile(url, file)` with the `File` itself.

## ⚙️ Configuration

```kotlin
data class KUploadFileConfiguration(
    val method: KUploadMethod = KUploadMethod.POST,      // POST or PUT
    val body: KUploadBody = KUploadBody.Multipart(),     // a form, or KUploadBody.Raw
    val mimeType: String? = null,                        // null: guessed from the file name
)

sealed interface KUploadBody {
    data class Multipart(
        val fieldName: String = "file",                  // the file field the server reads
        val formFields: Map<String, String> = emptyMap() // extra text fields, sent before the file
    ) : KUploadBody

    data object Raw : KUploadBody                        // the file is the whole body
}
```

| Your server                                       | Configuration                                                         |
|---------------------------------------------------|-----------------------------------------------------------------------|
| Express + multer `upload.single("file")`          | default                                                               |
| ASP.NET `IFormFile avatar`, plus a `userId` field | `body = KUploadBody.Multipart("avatar", mapOf("userId" to "42"))`     |
| Spring `@RequestParam("document") MultipartFile`  | `body = KUploadBody.Multipart("document")`                            |
| A pre-signed S3 / GCS URL                         | `method = KUploadMethod.PUT, body = KUploadBody.Raw`                  |

Your `headers` win over the library's: passing `Content-Type` in `headers` replaces the guessed one
(for a raw upload).

## 📊 Progress

Pass `onProgress`. It is called on the coroutine you called from (the main thread when you call
from the UI), so you can update the UI directly:

```kotlin
var progress by remember { mutableStateOf<KUploadProgress?>(null) }

scope.launch { uploadFile(url, bytes, "video.mp4", onProgress = { progress = it }) }

when (val p = progress?.percent) {
    null -> CircularProgressIndicator()                 // size not known yet
    else -> {
        LinearProgressIndicator(progress = { p / 100f })
        Text("$p%")
    }
}
```

`KUploadProgress` has `bytesSent`, `totalBytes`, `fraction` (0.0–1.0) and `percent` (0–100). The
sizes are of the whole request body (for multipart, the file plus a few hundred bytes of form). The
last update is always 100% when the upload succeeds.

| Platform | How                                                                                        |
|----------|--------------------------------------------------------------------------------------------|
| Android  | `HttpURLConnection`, body streamed in 64 KB chunks, each one counted                       |
| iOS      | `NSURLSession` upload task, `countOfBytesSent` / `countOfBytesExpectedToSend` every ¼ s    |
| Desktop  | `HttpURLConnection`, body streamed in 64 KB chunks, each one counted                       |
| Web      | `XMLHttpRequest` with `upload.onprogress` (`fetch` cannot report upload progress)          |

The size is always known, so there is always a percentage, except for an Android `content://`
URI whose provider does not tell its size: then `totalBytes` is null and the body is sent in
chunks.

## ❗ Errors

`uploadFile` sends a single request; there is no check request first. When it fails, the
`Result` holds one of these:

| Error                            | When                                                                         |
|----------------------------------|------------------------------------------------------------------------------|
| `KUploadFileHttpException`       | the server answered with an error; see `statusCode` (e.g. 404, 413, 500) and `body` |
| `KUploadFileNoInternetException` | no connection, DNS failure or timeout                                        |
| `KUploadFileException`           | anything else (file not found, bad URL…); the base class of the two above    |

```kotlin
uploadFile(url, bytes, "photo.jpg").onFailure { error ->
    when (error) {
        is KUploadFileHttpException -> showError(error.statusCode, error.body) // body: the server's message
        is KUploadFileNoInternetException -> showNoInternet()
        else -> showError()
    }
}
```

If the server answers before it has read the whole body (for example 413 Payload Too Large), that
answer is still returned as `KUploadFileHttpException`.

## 📡 Listening to all uploads (shared code)

When shared Kotlin code (for example a ViewModel) starts the upload and a native screen (SwiftUI,
React or Compose) shows it, listen to every upload in the app instead of passing `onProgress`
around. Give the call an `id` so the screen knows which upload an event belongs to (one is
generated when you leave it out). The call's own `onProgress` keeps working next to the listener.

```kotlin
// shared code
viewModelScope.launch { uploadFile(url, bytes, "avatar.jpg", id = "avatar") }

// any screen
val registration = KUploadEvents.addListener { event ->
    when (event) {
        is KUploadEvent.Started -> showLoader(event.id)
        is KUploadEvent.Progress -> showPercent(event.id, event.progress.percent)
        is KUploadEvent.Succeeded -> showDone(event.id, event.response.body)
        is KUploadEvent.Failed -> showError(event.id, event.error) // also when the upload is cancelled
    }
}
registration.remove() // when the screen closes
```

Every event has `id`, `fileName` and `url`. `KUploadEvents.events` gives the same events as a
`SharedFlow`. Events are only built while someone listens, and a listener that throws does not
break the upload.

**SwiftUI** (the listener is called on the main thread; `IosUploadOptions.id` sets the id):

```swift
let registration = KUploadFileIos.shared.addListener { event in
    switch event {
    case let p as IosUploadEvent.Progress: self.percent[p.id] = Int(p.progress.percent)
    case let f as IosUploadEvent.Finished: self.result[f.id] = f.result   // an IosUploadResult
    default: break
    }
}
// later: registration.remove()
```

**React** (`addUploadListener` returns the function that removes it, so it fits `useEffect`; the
`id` option sets the id):

```tsx
useEffect(() => addUploadListener((event) => {
  if (event instanceof UploadEvent.Progress) setPercent(event.progress.percent)
  else if (event instanceof UploadEvent.Finished) setResult(event.result)   // an UploadResult
}), [])
```

## 🍏 iOS: Swift / SwiftUI

From Kotlin code (for example a Compose Multiplatform app) use `uploadFile` as above. From Swift,
the library's framework (`kUploadFileKit`) has an API made for Swift, because Kotlin's `Result`
and default arguments do not reach Swift:

```swift
import kUploadFileKit

let options = IosUploadOptions()            // change only what you need
options.headers = ["Authorization": "Bearer \(token)"]
options.fieldName = "avatar"                // also: method ("POST"/"PUT"), raw, formFields, mimeType, id

let result = try await KUploadFileIos.shared.uploadData(
    url: "https://your-server.com/api/avatar",
    data: imageData,                        // Swift Data
    fileName: "avatar.jpg",
    options: options,
    onProgress: { progress in percent = Int(progress.percent) }   // on the main thread
)

if let success = result as? IosUploadResult.Success {
    print(success.statusCode, success.body)
} else if let error = result as? IosUploadResult.HttpError {
    print("Server answered \(error.statusCode): \(error.body)")
} else if result is IosUploadResult.NoInternet {
    print("No internet connection")
} else if let failed = result as? IosUploadResult.Failed {
    print(failed.message)
}
```

- `uploadFile(url:path:fileName:options:onProgress:)` uploads a file from disk (a path or `file://`
  URL), streaming it; `fileName: nil` takes the name from the path.
- Kotlin `suspend` functions are `async` in Swift; call them from the main actor (a SwiftUI view or
  an `@MainActor` class). They only `throw` when the Swift `Task` is cancelled; every other outcome
  is an `IosUploadResult`.
- `IosUploadProgress` has `bytesSent`, `totalBytes`, `percent` (0–100) and `fraction` (0.0–1.0);
  the last three are `-1` while the size is unknown. `ProgressView(value: progress.fraction)` works
  as is.
- Add the framework to Xcode with a Run Script build phase before "Compile Sources":
  `cd "$SRCROOT/.." && ./gradlew :kUploadFile:embedAndSignAppleFrameworkForXcode`, plus
  `FRAMEWORK_SEARCH_PATHS = $(SRCROOT)/../kUploadFile/build/xcode-frameworks/$(CONFIGURATION)/$(SDK_NAME)`,
  `OTHER_LDFLAGS = -framework kUploadFileKit` and `ENABLE_USER_SCRIPT_SANDBOXING = NO`.
  `iosNativeApp/` is set up this way.

## 🌐 Web: React / TypeScript

The library's JS target is a normal **JavaScript library with TypeScript types**, so a React (or
any TypeScript) app can call it directly, with no wrapper. It is the same Kotlin code as on Android
and iOS.

### How it works

```
kUploadFile/src/commonMain     uploadFile, progress, errors (shared with Android/iOS)
kUploadFile/src/jsMain         XMLHttpRequest upload, and KUploadFileWeb.kt with @JsExport
        │
        │  ./gradlew :kUploadFile:jsBrowserProductionLibraryDistribution
        ▼
kUploadFile/build/dist/js/productionLibrary/
        kuploadfile.mjs        the code (ES module)
        kuploadfile.d.mts      the TypeScript types, generated from the Kotlin code
        │
        │  import { uploadFile } from 'kuploadfile'
        ▼
web/ (Vite + React)
```

1. **Kotlin side.** `jsMain/.../KUploadFileWeb.kt` marks the functions and classes meant for
   JavaScript with `@JsExport`. Kotlin's `suspend` functions and `Result` do not exist in
   JavaScript, so these functions return a `Promise` and an `UploadResult` class instead.
2. **Build.** The `js` target uses `binaries.library()` and `generateTypeScriptDefinitions()`, so
   Gradle writes an ES module plus a `.d.mts` file with the types.
3. **Web app.** Vite points the name `kuploadfile` at that module (`resolve.alias` in
   `vite.config.ts`), and TypeScript at the `.d.mts` (`paths` in `tsconfig.json`). React then
   imports it like any npm package.
4. **In the browser** the upload uses `XMLHttpRequest`, because `fetch` cannot report upload
   progress. A multipart body is built by the browser with `FormData`, and a `File` from
   `<input type="file">` is sent as is, without reading it into memory first.

### The TypeScript API (generated)

```ts
function uploadFile(url: string, file: Blob, options?: UploadOptions): Promise<UploadResult>   // a File or Blob
function uploadBytes(url: string, bytes: Uint8Array, fileName: string, options?: UploadOptions): Promise<UploadResult>
function uploadText(url: string, text: string, fileName: string, options?: UploadOptions): Promise<UploadResult>

interface UploadOptions {                        // every field optional
  method?: 'POST' | 'PUT' | string               // default 'POST'
  raw?: boolean                                  // true: the file is the whole body; default multipart
  fieldName?: string                             // default 'file'
  formFields?: Record<string, string>            // e.g. { userId: '42' }
  headers?: Record<string, string>               // e.g. { Authorization: 'Bearer …' }
  mimeType?: string                              // default: the File's type, or a guess from the name
  fileName?: string                              // uploadFile only; default: the File's name
  onProgress?: (p: UploadProgress) => void
  id?: string                                    // identifies the upload in addUploadListener events
}

class UploadProgress { bytesSent: number; totalBytes: number | null; percent: number | null }

// Every call resolves (never rejects) with one of these; check it with instanceof:
UploadResult.Success    { statusCode: number; body: string }
UploadResult.HttpError  { statusCode: number; body: string }  // e.g. 404, 413, 500
UploadResult.NoInternet
UploadResult.Failed     { message: string }                    // e.g. blocked by CORS
```

### Using it in React

The input only hands the file to the library; the library does the rest (sends it, reports
progress, returns the result):

```tsx
import { useState } from 'react'
import { uploadFile, UploadResult, type UploadProgress } from 'kuploadfile'

export function AvatarUpload() {
  const [progress, setProgress] = useState<UploadProgress | null>(null)
  const [message, setMessage] = useState('')

  async function onChange(file: File | undefined) {
    if (!file) return
    const result = await uploadFile('/api/avatar', file, {
      fieldName: 'avatar',
      headers: { Authorization: `Bearer ${token}` },
      onProgress: setProgress,
    })
    if (result instanceof UploadResult.Success) setMessage('Uploaded')
    else if (result instanceof UploadResult.HttpError) setMessage(result.statusCode === 413 ? 'File too large' : 'Server error')
    else if (result instanceof UploadResult.NoInternet) setMessage('No internet connection')
    else setMessage('Something went wrong')
  }

  return (
    <>
      <input type="file" onChange={(e) => onChange(e.target.files?.[0])} />
      {progress?.percent != null && <progress max={100} value={progress.percent} />}
      {message && <p>{message}</p>}
    </>
  )
}
```

### Web notes

- **CORS:** the browser can only upload to another site if that site allows it
  (`Access-Control-Allow-Origin`, and `Access-Control-Allow-Headers` for headers such as
  `Authorization`). Your own API usually does. A blocked request comes back as
  `UploadResult.Failed`, because the browser does not tell the page why.
- **Methods:** `POST` and `PUT`.

### Try the web sample

```bash
cd web
npm install
npm run shared   # builds the library for JS (Gradle); run again after changing Kotlin code
npm run dev      # http://localhost:5175
```

The page has a file picker and buttons to upload 20 MB as a form, 10 MB as a raw `PUT`, and to
try a 404 and a 500. The upload endpoints are served by Vite itself (`web/testServer.ts`), reading
slowly so the percentage can be seen moving. More in [web/README.md](web/README.md).

## 📱 Sample apps

- `sharedUI`: the Compose screen (Android, iOS, desktop) with upload buttons, a progress bar with
  the %, and 404 / 500 tests against `httpbin.org`. On Android and desktop a "Pick a file" button
  uploads a file chosen in the system picker with `uploadFileFromPath`.
- `androidSimple`: the Android app that shows it.
- `iosNativeApp`: an iPhone app in **plain SwiftUI** (no Compose) that calls the library from Swift:
  the same buttons, a `ProgressView` with the %, the errors, and "Pick a file…" from the Files app.
  Open `iosNativeApp/iosNativeApp.xcodeproj` in Xcode 16+ on a Mac, choose your team under
  Signing, and run; the build phase compiles the Kotlin framework with Gradle first (needs a JDK,
  and `gradlew` must be executable: `chmod +x gradlew`).
- `web`: the React app above.

Run the desktop sample with `./gradlew :sharedUI:run`.
