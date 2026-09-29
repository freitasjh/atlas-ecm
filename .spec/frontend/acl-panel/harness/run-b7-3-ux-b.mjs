// B7.3-UX-B — single-shot harness runner: boots the backend on :8081 and the static/proxy server on
// :5176, runs the browser checks, then cleans up by PID (never pkill -f).
// The backend must live inside the SAME process invocation as the browser run, otherwise the
// session reaper takes it down between tool calls.
import { spawn } from 'node:child_process'
import { mkdirSync, writeFileSync, readFileSync, openSync } from 'node:fs'
import { execSync } from 'node:child_process'

const ROOT = '/home/joao/fusionlf/wsProjeto/atlas-ecm'
const OUT = `${ROOT}/.spec/frontend/acl-panel/harness`
const PORT_API = 8081
const PORT_WEB = 5176
mkdirSync(OUT, { recursive: true })

const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

// The B8.3 proxy, with the host pinned to 127.0.0.1: the backend binds IPv4 only and `localhost`
// resolves to ::1 here, which surfaces as a 502 that looks like an app bug and is not one.
const serverSrc = readFileSync(`${ROOT}/.spec/backend/acl-secure-by-default/harness/harness-server.mjs`, 'utf8')
  .replace('const API = \'http://localhost:8081\'', `const API = 'http://127.0.0.1:${PORT_API}'`)
  .replace('const PORT = 5176', `const PORT = ${PORT_WEB}`)
  .replace(/host: 'localhost:8081'/, `host: '127.0.0.1:${PORT_API}'`)
writeFileSync(`${OUT}/harness-server.mjs`, serverSrc)

// The Atlas database, for THIS project, provisioned by its own compose (`docker/docker-compose-postgresql.yml`)
// on :5434. No migration was touched and no `flyway repair` was run: the backend applies all of them on boot.
//
// The port moved twice, for reasons that are environment, not code:
//  - :5433 is `atlas-pg16`, whose volume holds a 6-migration database from an older build; Flyway refuses it
//    with a checksum mismatch on 20260907001. Pointing the harness there measures a stale schema.
//  - :5432 was a container belonging to `/opt/programas/docker/docker-compose-vetor.yml` (not this repo). It was
//    REMOVED from Docker mid-run of this batch — the round died with `relação "folders" não existe` on 14 of the
//    21 `/folders/tree` calls — and the port was then taken by a native PostgreSQL 9.4 that someone opened in
//    DBeaver, which has no Atlas schema and is not ours to touch. A harness that measures a schema it does not own
//    is not a harness. So the instance is this project's own, isolated, and freshly migrated by the boot.
//    :5433 stays forbidden; the 25-migration constraint is satisfied by Flyway applying them, not by borrowing a volume.
const env = {
  ...process.env,
  SPRING_DATASOURCE_URL: 'jdbc:postgresql://localhost:5434/atlas_ecm',
  SPRING_DATASOURCE_USERNAME: 'postgres',
  SPRING_DATASOURCE_PASSWORD: 'postgres',
}

const backendLog = `${OUT}/backend.log`
const webLog = `${OUT}/harness-server.log`
const bOut = openSync(backendLog, 'w')
const wOut = openSync(webLog, 'w')

console.log('booting backend :8081 ...')
// Free a listener left by an earlier run of this same harness before we bind, so we never measure
// a stale server that proxies somewhere else.
for (const port of [PORT_WEB, PORT_API]) {
  for (const pid of execSync(`lsof -ti :${port} 2>/dev/null || true`).toString().trim().split('\n').filter(Boolean)) {
    const cmd = execSync(`ps -o command= -p ${pid} 2>/dev/null || true`).toString().trim()
    const cwd = execSync(`ls -l /proc/${pid}/cwd 2>/dev/null || true`).toString()
    if (cmd.includes(ROOT) || cmd.includes('harness-server.mjs') || cwd.includes(ROOT)) {
      console.log(`freeing stale :${port} pid=${pid} (${cmd.slice(0, 90)})`)
      try { process.kill(Number(pid), 'SIGKILL') } catch { /* gone */ }
    } else {
      console.log(`:${port} held by another project, not touching: ${cmd.slice(0, 90)}`)
    }
  }
}
await sleep(1200)

const backend = spawn(`${ROOT}/backend/mvnw`, ['-o', 'spring-boot:run', '-pl', 'bootstrap',
  `-Dspring-boot.run.arguments=--server.port=${PORT_API}`],
  { cwd: `${ROOT}/backend`, env, stdio: ['ignore', bOut, bOut], detached: false })

const web = spawn(process.execPath, [`${OUT}/harness-server.mjs`], { stdio: ['ignore', wOut, wOut] })

const ownedPids = new Set([web.pid])

// wait for both
let apiUp = false, webUp = false
for (let i = 0; i < 120; i++) {
  if (!apiUp) {
    try {
      const r = await fetch(`http://127.0.0.1:${PORT_API}/actuator/health`)
      if (r.ok) apiUp = true
    } catch { /* not up yet */ }
  }
  if (!webUp) {
    try {
      const r = await fetch(`http://127.0.0.1:${PORT_WEB}/`)
      if (r.ok) webUp = true
    } catch { /* not up yet */ }
  }
  if (apiUp && webUp) break
  await sleep(2000)
}
console.log(`backend=${apiUp ? 'UP' : 'DOWN'} web=${webUp ? 'UP' : 'DOWN'}`)
if (!apiUp || !webUp) {
  console.log(readFileSync(backendLog, 'utf8').slice(-3000))
  backend.kill('SIGKILL'); web.kill('SIGKILL')
  process.exit(1)
}

// the real java process is a grandchild of maven; record it for the PID-scoped cleanup below
const javaPid = execSync(`pgrep -f 'AtlasEcmApplication.*${PORT_API}' || true`).toString().trim()
if (javaPid) javaPid.split('\n').forEach((p) => ownedPids.add(p.trim()))

let harnessCode = 1
try {
  const proc = spawn(process.execPath, [`${OUT}/b7-3-ux-b.mjs`], { stdio: 'inherit', cwd: ROOT })
  harnessCode = await new Promise((res) => proc.on('exit', (c) => res(c ?? 1)))
} finally {
  // ── cleanup: by PID, by port, after confirming the owner. NEVER pkill -f.
  const evidence = []
  for (const port of [PORT_API, PORT_WEB]) {
    const before = execSync(`lsof -i :${port} -sTCP:LISTEN -P -n 2>/dev/null || true`).toString().trim()
    const pids = execSync(`lsof -ti :${port} 2>/dev/null || true`).toString().trim().split('\n').filter(Boolean)
    for (const pid of pids) {
      const cmd = execSync(`ps -o command= -p ${pid} 2>/dev/null || true`).toString().trim()
      evidence.push(`:${port} pid=${pid} owner=${cmd.slice(0, 160)}`)
      // Only kill what belongs to THIS project.
      const cwd = execSync(`ls -l /proc/${pid}/cwd 2>/dev/null || true`).toString()
      if (cmd.includes(ROOT) || cmd.includes('harness-server.mjs') || cmd.includes('atlas-ecm') || cwd.includes(ROOT)) {
        try { process.kill(Number(pid), 'SIGKILL') } catch { /* already gone */ }
      } else {
        evidence.push(`  -> NOT OURS, left running`)
      }
    }
    if (!before) evidence.push(`:${port} was already free`)
  }
  try { backend.kill('SIGKILL') } catch { /* gone */ }
  try { web.kill('SIGKILL') } catch { /* gone */ }
  await sleep(1500)
  const after = []
  for (const port of [PORT_API, PORT_WEB]) {
    const left = execSync(`lsof -ti :${port} 2>/dev/null || true`).toString().trim()
    after.push(`:${port} ${left ? 'STILL LISTENING ' + left : 'free'}`)
  }
  writeFileSync(`${OUT}/port-evidence.txt`,
    `# B7.3-UX-B port evidence — cleanup by PID after confirming the owner (harness-continuous.md H5.1)\n\n## BEFORE\n${evidence.join('\n')}\n\n## AFTER\n${after.join('\n')}\n`)
  console.log('\n' + evidence.join('\n'))
  console.log(after.join('\n'))
  console.log(`evidence -> ${OUT}/port-evidence.txt`)
}
process.exit(harnessCode)
