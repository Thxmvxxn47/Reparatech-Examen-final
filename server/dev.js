import {domains} from './domains.js'
import { spawn } from 'node:child_process'
import { randomBytes } from 'node:crypto'
import { existsSync } from 'node:fs'
import { setTimeout as delay } from 'node:timers/promises'
import { fileURLToPath } from 'node:url'
import { ports } from './routes.js'

const path = file => fileURLToPath(new URL(file, import.meta.url))
const suppliedJar = path('../backend/reparatech-backend.jar')
const jar = existsSync(suppliedJar) ? suppliedJar : path('../backend/target/reparatech-backend-1.0.0.jar')
if (!existsSync(jar)) {
  console.error('Falta el JAR. Compila con mvn -f backend/pom.xml package.')
  process.exit(1)
}
const env = { ...process.env, REPARATECH_GATEWAY_SECRET: randomBytes(32).toString('hex') }
const children = []
let stopping = false
function stop(code) {
  if (stopping) return
  stopping = true
  for (const child of children) child.kill()
  process.exitCode = code
}
function start(command, ...args) {
  const child = spawn(command, args, { stdio: 'inherit', env })
  children.push(child)
  child.on('exit', code => stop(code ?? 1))
  child.on('error', error => {
    console.error(error.message)
    stop(1)
  })
}
process.on('SIGINT', () => stop(0))
process.on('SIGTERM', () => stop(0))
for (const name of domains) start(process.execPath,path('./domain.js'),name)
for (const domain of ['catalogo', 'taller']) {
  start('java', '-jar', jar, '--server.port=' + ports[domain], '--reparatech.domain=' + domain)
}
start(process.execPath, path('./index.js'))
const root = 'http://127.0.0.1:' + ports.gateway + '/api/reparaciones/'
for (let attempt = 0; attempt < 90 && !stopping; attempt++) {
  const results = await Promise.all([
    fetch(root + 'servicios', { signal: AbortSignal.timeout(700) }).then(response => response.ok).catch(() => false),
    fetch(root + 'sesion', { signal: AbortSignal.timeout(700) }).then(response => response.status === 401).catch(() => false),
  ])
  if (results.every(Boolean)) {
    start(process.execPath, path('../node_modules/vite/bin/vite.js'), '--host', '127.0.0.1', '--strictPort')
    break
  }
  if (attempt === 89) {
    console.error('Los servicios no respondieron. Revisa Java y los puertos 4100–4102.')
    stop(1)
  }
  await delay(500)
}
