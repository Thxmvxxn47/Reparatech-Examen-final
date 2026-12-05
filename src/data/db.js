const cache = {}
const localPhotos = {"D007":"/catalogo/D007.jpg","D008":"/catalogo/D008.jpg","D011":"/catalogo/D011.jpg","D012":"/catalogo/D012.webp","D013":"/catalogo/D013.jpg","D014":"/catalogo/D014.jpg"}

export async function request(resource, method = 'GET', body) {
  const headers = {}
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  const response = await fetch('/api/reparaciones/' + resource, {
    method, headers, body: body === undefined ? undefined : JSON.stringify(body),
  })
  const data = await response.json()
  if (!response.ok) throw new Error(data.error || 'No se pudo completar la operación')
  return data
}

const load = async resource => { const rows=await request(resource); cache[resource]=resource==='dispositivos'?rows.map(row=>({...row,imagen:localPhotos[row.id]||row.imagen})):rows }
const publicResources = ['servicios', 'categorias', 'dispositivos', 'blogs']
const adminResources = ['ordenes', 'tecnicos', 'clientes', 'repuestos', 'compras']
export const loadStore = () => Promise.all(publicResources.map(load))
export const logoutAdmin = async () => {
  await request('sesion', 'DELETE')
  for (const resource of [...adminResources, 'usuarios']) delete cache[resource]
}

function collection(resource, related = []) {
  const rows = () => cache[resource] || []
  const mutate = async (suffix, method, data) => {
    const result = await request(resource + suffix, method, data)
    if (method === 'DELETE') {
      const id = decodeURIComponent(suffix.split('/')[1])
      cache[resource] = rows().filter(row => String(row.id) !== id)
    } else {
      cache[resource] = rows().some(row => row.id === result.id)
        ? rows().map(row => row.id === result.id ? result : row)
        : [...rows(), result]
    }
    await Promise.all(related.map(load))
    return result
  }
  return {
    getAll: rows,
    getById: id => rows().find(row => row.id === id),
    create: data => mutate('', 'POST', data),
    update: (id, data) => mutate('/' + encodeURIComponent(id), 'PUT', data),
    delete: id => mutate('/' + encodeURIComponent(id), 'DELETE'),
    action: (id, action, data) => mutate('/' + encodeURIComponent(id) + '/' + action, 'PUT', data),
  }
}

export const clientesDB = collection('clientes')
clientesDB.login = (correo, password) => request('clientes/login', 'POST', { correo, password })
clientesDB.register = data => request('clientes/registro', 'POST', data)
export const tecnicosDB = collection('tecnicos')
export const categoriasDB = collection('categorias')
export const blogsDB = collection('blogs')
export const dispositivosDB = collection('dispositivos')
dispositivosDB.getByCategoria = categoria => dispositivosDB.getAll().filter(d => d.categoria === categoria)
export const serviciosDB = collection('servicios')
serviciosDB.getByCategoria = categoria => serviciosDB.getAll().filter(s => s.categoria === categoria)
serviciosDB.getEnOferta = () => serviciosDB.getAll().filter(s => s.enOferta)
serviciosDB.precioConDescuento = s => s.enOferta ? Math.round(s.precio * (1 - s.descuento / 100)) : s.precio
export const repuestosDB = collection('repuestos')
repuestosDB.ajustarStock = (id, delta) => repuestosDB.action(id, 'stock', { delta })
export const ordenesDB = collection('ordenes', ['tecnicos'])
ordenesDB.getByCliente = id => ordenesDB.getAll().filter(o => o.clienteId === id)
ordenesDB.cambiarEstado = (id, estado) => ordenesDB.action(id, 'estado', { estado })
ordenesDB.getStats = () => {
  const rows = ordenesDB.getAll()
  const porEstado = {}
  let ingresos = 0
  for (const orden of rows) {
    porEstado[orden.estado] = (porEstado[orden.estado] || 0) + 1
    if (orden.estado === 'Listo para retirar') ingresos += orden.costoTotal || 0
  }
  return { total: rows.length, porEstado, ingresos }
}
export const comprasDB = collection('compras')
comprasDB.anular = (id, motivo) => comprasDB.action(id, 'anulacion', { motivo })
comprasDB.refresh = () => load('compras')
export const authDB = collection('usuarios')
async function loadAdmin(user) {
  await Promise.all([...adminResources, ...(user.rol === 'administrador' ? ['usuarios'] : [])].map(load))
  return user
}
authDB.login = async (correo, password) => loadAdmin(await request('usuarios/login', 'POST', { correo, password }))
export const updateProfile = data => request('sesion/perfil', 'PUT', data)
export async function restoreAdmin() {
  try { return await loadAdmin(await request('sesion/renovar', 'POST', {})) }
  catch { return null }
}

export const ESTADOS = ['Recibido', 'En diagnóstico', 'En reparación', 'Listo para retirar', 'Cancelado']
export const formatCLP = n => '$' + Number(n).toLocaleString('es-CL')
export const estadoBadgeClass = e => ({ Recibido:'badge-recibido', 'En diagnóstico':'badge-diagnostico', 'En reparación':'badge-reparacion', 'Listo para retirar':'badge-listo', Cancelado:'badge-cancelado' }[e] || 'badge-recibido')
export const estadoIcono = e => ({ Recibido:'📥', 'En diagnóstico':'🔍', 'En reparación':'🔧', 'Listo para retirar':'✅', Cancelado:'❌' }[e] || '📋')
