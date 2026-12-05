import {domains,portFor} from './domains.js'
import { createServer } from 'node:http'
import { aliases, ports } from './routes.js'

const local = '127.0.0.1'
const origin = name => 'http://' + local + ':' + ports[name]
const catalogPublic = new Set(['servicios', 'categorias', 'dispositivos', 'blogs'])
const writeMethods = new Set(['POST', 'PUT'])
const reply = (res, status, value) => {
  res.writeHead(status, { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' })
  res.end(JSON.stringify(value))
}

createServer(async (req, res) => {
  try {
    const url = new URL(req.url, origin('gateway'))
    if (url.pathname === '/api/estado' && req.method==='GET') {
      const checks = [...domains,'catalogo','taller'].map(async name=>{
        const port=ports[name] || portFor(name)
        try {
          const path=ports[name]?'/interno/'+name+'/salud':'/health'
          const r=await fetch('http://127.0.0.1:'+port+path,{signal:AbortSignal.timeout(2500)})
          const data=await r.json()
          return {name,port,pid:data.pid,activo:r.ok && data.name===name && Number.isInteger(data.pid)}
        }catch{return {name,port,activo:false}}
      })
      const servicios=[{name:'gateway',port:ports.gateway,pid:process.pid,activo:true},...await Promise.all(checks)]
      return reply(res,200,{fecha:new Date().toISOString(),servicios})
    }
    if(url.pathname === '/api/reparaciones/resumen-ventas' && req.method==='GET'){
      const session=await fetch(origin('taller')+'/interno/taller/sesion',{headers:{cookie:req.headers.cookie||''}})
      if(!session.ok)return reply(res,session.status,{error:'Inicia sesión'})
      const r=await fetch('http://127.0.0.1:'+portFor('reportes')+'/ventas',{headers:{'x-internal-key':process.env.REPARATECH_GATEWAY_SECRET}})
      return reply(res,r.status,await r.json())
    }
    const [prefix, area, resource, ...tail] = url.pathname.split('/').filter(Boolean)
    const route = Object.hasOwn(aliases, resource) && aliases[resource]
    if (prefix !== 'api' || area !== 'reparaciones' || !route || tail.length > 2) {
      return reply(res, 404, { error: 'Ruta no disponible' })
    }
    const [owner, internalName] = route
    const headers = { cookie: req.headers.cookie || '', 'Content-Type': 'application/json' }
    if (owner === 'catalogo' && (req.method !== 'GET' || !catalogPublic.has(internalName))) {
      const session = await fetch(origin('taller') + '/interno/taller/sesion', { headers, signal: AbortSignal.timeout(6000) })
      if (!session.ok) return reply(res, session.status, { error: 'Inicia sesión en el panel' })
      headers['X-Reparatech-Staff'] = process.env.REPARATECH_GATEWAY_SECRET
    }
    let body
    if (writeMethods.has(req.method)) {
      body = ''
      for await (const chunk of req) {
        body += chunk
        if (body.length > 64_000) return reply(res, 413, { error: 'Solicitud demasiado grande' })
      }
      body ||= '{}'
    }
    const internal = '/interno/' + owner + '/' + [internalName, ...tail].join('/')
    const upstream = await fetch(origin(owner) + internal, {
      method: req.method, headers, body, redirect: 'manual', signal: AbortSignal.timeout(12000),
    })
    const cookies = upstream.headers.getSetCookie()
    if (cookies.length) res.setHeader('Set-Cookie', cookies)
    const payload = await upstream.json()
    reply(res, upstream.status, upstream.ok ? payload : { error: upstream.status >= 500 ? 'Servicio temporalmente no disponible' : payload.message || 'No se pudo completar la operación' })
  } catch (error) {
    console.error(error.message)
    if (!res.headersSent) reply(res, 502, { error: 'Servicio temporalmente no disponible' })
  }
}).listen(ports.gateway, local, () => console.log('Gateway: ' + origin('gateway')))
