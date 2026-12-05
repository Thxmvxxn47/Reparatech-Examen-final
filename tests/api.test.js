import assert from 'node:assert/strict'
import { test } from 'node:test'
import { randomUUID } from 'node:crypto'

const base = (process.env.REPARATECH_TEST_URL || 'http://127.0.0.1:5173') + '/api/reparaciones/'
const tag = randomUUID().slice(0, 8)
let cookie = ''
async function api(path, method = 'GET', body, expected = 200, authenticated = true) {
  const headers = { 'Content-Type': 'application/json' }
  if (cookie && authenticated) headers.Cookie = cookie
  const response = await fetch(base + path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) })
  const payload = await response.json()
  assert.equal(response.status, expected, JSON.stringify(payload))
  if (response.headers.getSetCookie().length) cookie = response.headers.getSetCookie().at(-1).split(';')[0]
  return payload
}

test('Gateway, CRUD, roles y pago simulado', async () => {
  const services = await api('servicios')
  assert.ok(services.length > 0)
  await api('usuarios', 'GET', undefined, 401)
  await api('servicios', 'POST', { nombre: 'Demo' }, 401)
  await api('usuarios/login', 'POST', { correo: 'dafne.vargas@reparatech.cl', password: '1234' })
  await api('usuarios', 'GET', undefined, 403)
  await api('sesion', 'DELETE')
  await api('usuarios/login', 'POST', { correo: 'maximiliano.navarrete@reparatech.cl', password: '1234' })
  await api('sesion/renovar', 'POST', {})
  assert.ok(cookie.startsWith('rt_sesion='))
  const user = { nombre: 'Usuario', apellido: 'Demo', correo: tag + '@example.com', rol: 'tecnico', password: 'demo123' }
  const created = await api('usuarios', 'POST', user, 201)
  assert.equal(created.password, undefined)
  assert.equal((await api('usuarios/' + created.id)).nombre, 'Usuario')
  assert.equal((await api('usuarios/' + created.id, 'PUT', { nombre: 'Actualizado' })).nombre, 'Actualizado')
  await api('usuarios/' + created.id, 'DELETE')
  await api('usuarios/' + created.id, 'GET', undefined, 404)
  const service = await api('servicios', 'POST', { nombre: 'Servicio ' + tag, descripcion: 'Demo', precio: 1234, descuento: 0 }, 201)
  assert.equal((await api('servicios/' + service.id, 'PUT', { precio: 2345 })).precio, 2345)
  const order = await api('ordenes', 'POST', { clienteId: 1, tecnicoId: 1, dispositivo: 'Notebook', servicioId: service.id, falla: 'Demo', costoTotal: 2345 }, 201)
  const updated = await api('ordenes/' + order.id + '/estado', 'PUT', { estado: 'Listo para retirar' })
  assert.equal(updated.estado, 'Listo para retirar')
  await api('ordenes/' + order.id, 'DELETE')
  await api('ordenes/' + order.id, 'GET', undefined, 404)
  const devices = await api('dispositivos')
  const phone = devices.find(device => device.categoria === 'Smartphones' && device.precio > 0)
  assert.ok(phone)
  const total = 2345 + phone.precio
  const input = { referencia: tag, correo: user.correo, servicios: [service.id, phone.id], total }
  const purchase = await api('compras', 'POST', input, 201, false)
  assert.equal((await api('compras', 'POST', input, 201, false)).id, purchase.id)
  await api('compras', 'POST', { ...input, total: 1 }, 409, false)
  assert.equal(purchase.total, total)
  assert.ok(purchase.items.some(item => item.id === phone.id && item.precio === phone.precio))
  assert.ok((await api('compras')).some(row => row.id === purchase.id))
  assert.equal((await api('compras/' + purchase.id + '/anulacion', 'PUT', { motivo: 'Prueba de integración' })).estado, 'Anulada')
  await api('compras/' + purchase.id + '/anulacion', 'PUT', { motivo: 'Duplicada' }, 409)
  await api('servicios/' + service.id, 'DELETE')
  await api('sesion', 'DELETE')
  await api('ordenes', 'GET', undefined, 401)
})
