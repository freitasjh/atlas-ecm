// Harness-only static server + API reverse proxy.
// Serves the PRODUCTION build (frontend/dist) and forwards /api/* to the backend with the
// /api prefix stripped — exactly what vite's dev proxy does, minus the HMR websocket.
// Needed because backend has no CORS config, so the browser must be same-origin with the API.
import http from 'node:http'
import { readFile } from 'node:fs/promises'
import { existsSync, statSync } from 'node:fs'
import { join, extname, normalize } from 'node:path'

const DIST = '/home/joao/fusionlf/wsProjeto/atlas-ecm/frontend/dist'
const API = 'http://127.0.0.1:8081'
const PORT = 5176
const MIME = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8',
  '.svg': 'image/svg+xml', '.json': 'application/json', '.png': 'image/png', '.ico': 'image/x-icon', '.woff2': 'font/woff2' }

const server = http.createServer(async (req, res) => {
  if (req.url.startsWith('/api/')) {
    const target = API + req.url.slice(4)
    const chunks = []
    for await (const c of req) chunks.push(c)
    const body = chunks.length ? Buffer.concat(chunks) : undefined
    const headers = { ...req.headers, host: '127.0.0.1:8081' }
    delete headers['accept-encoding']
    try {
      const up = await fetch(target, { method: req.method, headers, body, redirect: 'manual' })
      const buf = Buffer.from(await up.arrayBuffer())
      const out = {}
      up.headers.forEach((v, k) => { if (!/^(transfer-encoding|content-encoding|content-length)$/i.test(k)) out[k] = v })
      out['content-length'] = buf.length
      res.writeHead(up.status, out)
      res.end(buf)
    } catch (e) {
      res.writeHead(502, { 'content-type': 'application/json' })
      res.end(JSON.stringify({ message: 'harness-proxy-error: ' + String(e) }))
    }
    return
  }
  // static + SPA fallback
  const urlPath = decodeURIComponent(req.url.split('?')[0])
  let file = join(DIST, normalize(urlPath).replace(/^(\.\.[/\\])+/, ''))
  if (!existsSync(file) || statSync(file).isDirectory()) file = join(DIST, 'index.html')
  try {
    const data = await readFile(file)
    res.writeHead(200, { 'content-type': MIME[extname(file)] ?? 'application/octet-stream', 'cache-control': 'no-store' })
    res.end(data)
  } catch {
    res.writeHead(404); res.end('not found')
  }
})
server.listen(PORT, () => console.log(`harness server on http://localhost:${PORT} -> dist, /api -> ${API}`))
