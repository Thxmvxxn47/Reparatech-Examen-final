import {test} from 'node:test'
import assert from 'node:assert/strict'
test('15 servicios HTTP simultáneos con puertos y PID distintos',async()=>{
 const origin=process.env.REPARATECH_TEST_URL||'http://127.0.0.1:5173'
 const response=await fetch(origin+'/api/estado')
 assert.equal(response.status,200)
 const {servicios}=await response.json()
 assert.equal(servicios.length,15)
 assert.equal(new Set(servicios.map(s=>s.pid)).size,15)
 assert.equal(new Set(servicios.map(s=>s.port)).size,15)
 for(const s of servicios){assert.ok(s.activo,s.name);assert.ok(s.pid>0,s.name)}
})
