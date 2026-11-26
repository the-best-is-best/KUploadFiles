import { useState } from 'react'
import { uploadBytes, uploadFile, UploadResult, type UploadProgress } from 'kuploadfile'

const MB = 1024 * 1024

/** Each button is one library call. */
type Job = { label: string; run: (onProgress: (p: UploadProgress) => void) => Promise<UploadResult> }

const jobs: Job[] = [
  {
    label: 'Upload 20 MB',
    run: (onProgress) =>
      uploadBytes('/test-upload/upload', new Uint8Array(20 * MB), 'report.bin', {
        formFields: { userId: '42' },
        onProgress,
      }),
  },
  {
    label: 'PUT 10 MB raw',
    run: (onProgress) =>
      uploadBytes('/test-upload/upload', new Uint8Array(10 * MB), 'raw.bin', { method: 'PUT', raw: true, onProgress }),
  },
  { label: 'Missing URL (404)', run: (onProgress) => uploadBytes('/test-upload/missing', new Uint8Array(MB), 'a.bin', { onProgress }) },
  { label: 'Server error (500)', run: (onProgress) => uploadBytes('/test-upload/broken', new Uint8Array(MB), 'a.bin', { onProgress }) },
]

export function App() {
  const [running, setRunning] = useState<string | null>(null)
  const [progress, setProgress] = useState<UploadProgress | null>(null)
  const [result, setResult] = useState<{ label: string; value: UploadResult } | null>(null)

  async function start(job: Job) {
    setRunning(job.label)
    setProgress(null)
    setResult(null)
    const value = await job.run(setProgress)
    setResult({ label: job.label, value })
    setRunning(null)
  }

  /** A file from the picker goes straight to the library; it is not read into memory first. */
  function onFilePicked(file: File | undefined) {
    if (file) start({ label: `Upload ${file.name}`, run: (onProgress) => uploadFile('/test-upload/upload', file, { onProgress }) })
  }

  return (
    <main>
      <h1>KUploadFile · Web</h1>
      <p className="hint">The kUploadFile library (Kotlin/JS) called from React, with the upload percentage.</p>

      <div className="buttons">
        <label className={`button${running != null ? ' disabled' : ''}`}>
          Pick a file…
          <input
            type="file"
            hidden
            disabled={running != null}
            onChange={(e) => {
              onFilePicked(e.target.files?.[0])
              e.target.value = ''
            }}
          />
        </label>
        {jobs.map((job) => (
          <button key={job.label} disabled={running != null} onClick={() => start(job)}>
            {job.label}
          </button>
        ))}
      </div>

      {running && <ProgressView label={running} progress={progress} />}
      {result && <ResultView label={result.label} result={result.value} />}
    </main>
  )
}

function ProgressView({ label, progress }: { label: string; progress: UploadProgress | null }) {
  const percent = progress?.percent ?? null
  return (
    <section className="card" aria-live="polite">
      <div className="row">
        <span>{label}</span>
        <strong>{percent != null ? `${percent}%` : '…'}</strong>
      </div>
      {percent != null ? (
        <div className="bar" role="progressbar" aria-valuenow={percent} aria-valuemin={0} aria-valuemax={100}>
          <div className="fill" style={{ width: `${percent}%` }} />
        </div>
      ) : (
        <div className="bar indeterminate" role="progressbar" aria-busy="true">
          <div className="fill" />
        </div>
      )}
      {progress && (
        <small>
          {toMb(progress.bytesSent)} MB{progress.totalBytes != null ? ` / ${toMb(progress.totalBytes)} MB` : ' (size unknown)'}
        </small>
      )}
    </section>
  )
}

function ResultView({ label, result }: { label: string; result: UploadResult }) {
  if (result instanceof UploadResult.Success) {
    return (
      <section className="card ok">
        <span>
          {label}: done (HTTP {result.statusCode})
        </span>
        <code className="path">{result.body}</code>
      </section>
    )
  }
  const text =
    result instanceof UploadResult.HttpError
      ? `Server answered ${result.statusCode}${result.body ? `: ${result.body}` : ''}`
      : result instanceof UploadResult.NoInternet
        ? 'No internet connection'
        : result instanceof UploadResult.Failed
          ? result.message
          : 'Unknown result'
  return (
    <section className="card failed">
      <span>
        {label}: {text}
      </span>
    </section>
  )
}

const toMb = (bytes: number) => (bytes / MB).toFixed(1)
