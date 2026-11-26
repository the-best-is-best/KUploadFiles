import type { Plugin } from 'vite'
import type { IncomingMessage, ServerResponse } from 'node:http'

/**
 * Upload endpoints served by the dev server itself, so the browser can post to them without CORS.
 * The body is read slowly so the percentage can be seen moving (a local upload is otherwise instant).
 *
 *   POST|PUT /test-upload/upload   reads the body, answers 200 with JSON about what arrived
 *   any      /test-upload/missing  404
 *   any      /test-upload/broken   500
 */
const READ_DELAY_MS = 40

export function testServer(): Plugin {
  return {
    name: 'kuploadfile-test-server',
    configureServer(server) {
      server.middlewares.use('/test-upload', (req, res) => {
        readSlowly(req, (received) => {
          switch (req.url?.split('?')[0]) {
            case '/upload':
              return sendJson(res, 200, {
                method: req.method,
                contentType: req.headers['content-type'] ?? null,
                receivedBytes: received,
              })
            case '/broken':
              return sendJson(res, 500, { error: 'Something broke on the server' })
            default:
              return sendJson(res, 404, { error: 'Not found' })
          }
        })
      })
    },
  }
}

/** Reads the whole body, pausing after each chunk, then calls [done] with the byte count. */
function readSlowly(req: IncomingMessage, done: (received: number) => void) {
  let received = 0
  req.on('data', (chunk: Buffer) => {
    received += chunk.length
    req.pause()
    setTimeout(() => req.resume(), READ_DELAY_MS)
  })
  req.on('end', () => done(received))
}

function sendJson(res: ServerResponse, status: number, body: unknown) {
  res.statusCode = status
  res.setHeader('Content-Type', 'application/json')
  res.end(JSON.stringify(body))
}
