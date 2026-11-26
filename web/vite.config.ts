import { defineConfig, type Plugin } from 'vite'
import react from '@vitejs/plugin-react'
import { resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { testServer } from './testServer.ts'

// The kUploadFile library compiled to JS by Gradle (its jsMain exports the API with @JsExport):
//   ./gradlew :kUploadFile:jsBrowserProductionLibraryDistribution   (or: npm run shared)
const sharedLib = fileURLToPath(
  new URL('../kUploadFile/build/dist/js/productionLibrary/kuploadfile.mjs', import.meta.url),
)

const samePath = (a: string, b: string) => resolve(a).toLowerCase() === resolve(b).toLowerCase()

/** The Kotlin library lives outside web/, so Vite does not watch it: reload the page when Gradle rebuilds it. */
function reloadOnSharedRebuild(): Plugin {
  return {
    name: 'kuploadfile-reload',
    configureServer(server) {
      server.watcher.add(sharedLib)
      server.watcher.on('change', (file) => {
        if (!samePath(file, sharedLib)) return
        server.moduleGraph.getModulesByFile(sharedLib)?.forEach((m) => server.moduleGraph.invalidateModule(m))
        server.config.logger.info('kuploadfile rebuilt → reloading', { timestamp: true })
        server.ws.send({ type: 'full-reload' })
      })
    },
  }
}

export default defineConfig({
  plugins: [react(), reloadOnSharedRebuild(), testServer()],
  resolve: { alias: { kuploadfile: sharedLib } },
  server: {
    port: 5175,
    host: '127.0.0.1',
    fs: { allow: ['..'] },
  },
})
