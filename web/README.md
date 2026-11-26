# KUploadFile Web (React)

A React test page on top of the **same Kotlin library** used by Android and iOS.
The library's `jsMain` exports its API with `@JsExport`, Gradle compiles it to a JS library with
TypeScript definitions, and Vite + React import it.

```
kUploadFile ──(Gradle, Kotlin/JS)──▶ kUploadFile/build/dist/js/productionLibrary/kuploadfile.mjs (+ .d.mts)
                                                       │
web ──(Vite, React)──── import 'kuploadfile' ◀────────┘
```

## Run it

```bash
cd web
npm install
npm run shared   # builds :kUploadFile for JS (Gradle); run again after changing Kotlin code
npm run dev      # http://localhost:5175
```

While `npm run dev` runs, rebuilding with `npm run shared` reloads the page by itself.

## What is where

- `../kUploadFile/src/jsMain/.../KUploadFileWeb.kt`: the exported API, used from TypeScript as is,
  with no wrapper:

  ```ts
  import { uploadFile, UploadResult } from 'kuploadfile'

  // file: a File from <input type="file">, or any Blob
  const result = await uploadFile('/api/upload', file, { onProgress: (p) => setPercent(p.percent) })
  if (result instanceof UploadResult.Success) console.log(result.body)
  else if (result instanceof UploadResult.HttpError) showError(result.statusCode)
  ```

  Also `uploadBytes(url, Uint8Array, fileName, …)` and `uploadText(url, string, fileName, …)`.
  Every call resolves (never rejects) with an `UploadResult`: `Success`, `HttpError`, `NoInternet`
  or `Failed`.
- `../kUploadFile/src/jsMain/.../internal/Xhr.kt`: the `XMLHttpRequest` with `upload.onprogress`.
- `src/App.tsx`: the file picker, the buttons, the progress bar and the result.
- `testServer.ts`: upload endpoints served by the dev server (`/test-upload/upload` answers 200
  with JSON about what arrived, `/test-upload/missing` 404, `/test-upload/broken` 500). The body
  is read slowly so the percentage can be seen moving; a local upload is otherwise instant.
