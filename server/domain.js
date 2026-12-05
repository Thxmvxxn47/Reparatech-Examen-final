import {createServer} from 'node:http'
import {mkdirSync} from 'node:fs'
import {DatabaseSync} from 'node:sqlite'
import {domains,portFor} from './domains.js'
const name = process.argv[2]
if (!domains.includes(name)) throw Error('Dominio desconocido')
const secret = process.env.REPARATECH_GATEWAY_SECRET
if (!secret) throw Error('Falta la clave interna')
mkdirSync('.reparatech',{recursive:true})
const db = new DatabaseSync('.reparatech/'+name+'.sqlite')
db.exec('CREATE TABLE IF NOT EXISTS items(id TEXT PRIMARY KEY, data TEXT NOT NULL); CREATE TABLE IF NOT EXISTS meta(k TEXT PRIMARY KEY)')
const list = db.prepare('SELECT data FROM items ORDER BY id')
const save = db.prepare('INSERT OR REPLACE INTO items VALUES(?,?)')
createServer(async(req,res)=>{
 const send=(status,data)=>{res.writeHead(status,{'Content-Type':'application/json','Cache-Control':'no-store'});res.end(JSON.stringify(data))}
 try {
  if(req.url==='/health') return send(200,{name,pid:process.pid,port:portFor(name)})
  if(req.headers['x-internal-key']!==secret) return send(403,{error:'Acceso interno'})
  let body='';for await(const chunk of req) body+=chunk
  const value=body?JSON.parse(body):null
  if(name==='precios' && req.url==='/cotizar' && req.method==='POST') return send(200,Math.round(value.precio*(value.enOferta?1-Number(value.descuento||0)/100:1)))
  if(name==='reportes' && req.url==='/ventas'){
   const response=await fetch('http://127.0.0.1:'+portFor('compras')+'/items',{headers:{'x-internal-key':secret}})
   if(!response.ok) return send(503,{error:'Compras no disponible'})
   const rows=await response.json()
   return send(200,{ventas:rows.length,anuladas:rows.filter(x=>x.estado==='Anulada').length,neto:rows.reduce((s,x)=>s+(x.estado==='Anulada'?0:x.total),0)})
  }
  if(req.url==='/importar' && req.method==='POST'){
   db.exec('BEGIN');try{
    if(!db.prepare('SELECT k FROM meta LIMIT 1').get()){
     for(const row of value)save.run(String(row.id),JSON.stringify(row))
     db.exec("INSERT INTO meta VALUES('importado')")
    }
    db.exec('COMMIT')
   }catch(err){db.exec('ROLLBACK');throw err}
   return send(200,true)
  }
  if(req.url==='/items' && req.method==='GET') return send(200,list.all().map(x=>JSON.parse(x.data)))
  if(req.url==='/items' && req.method==='PUT'){save.run(String(value.id),body);return send(200,true)}
  if(req.url.startsWith('/items/')){
   const id=decodeURIComponent(req.url.slice(7))
   if(req.method==='GET'){const row=db.prepare('SELECT data FROM items WHERE id=?').get(id);return send(200,row?JSON.parse(row.data):null)}
   if(req.method==='DELETE'){db.prepare('DELETE FROM items WHERE id=?').run(id);return send(200,true)}
  }
  send(404,{error:'Ruta desconocida'})
 }catch(err){console.error(err.message);send(500,{error:'Error de servicio'})}
}).listen(portFor(name),'127.0.0.1')
