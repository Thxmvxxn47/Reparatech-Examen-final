import React from 'react'
import ReactDOM from 'react-dom/client'
import { BrowserRouter } from 'react-router-dom'
import App from './App.jsx'
import { loadStore, restoreAdmin } from './data/db.js'
import 'bootstrap/dist/css/bootstrap.min.css'
import 'bootstrap-icons/font/bootstrap-icons.css'
import './index.css'

const root = ReactDOM.createRoot(document.getElementById('root'))
async function start() {
  root.render(<p className="container py-4">Cargando catálogo…</p>)
  try { await loadStore() }
  catch {
    root.render(<main className="container py-4"><p>No se pudo cargar el catálogo.</p><button className="btn btn-primary" onClick={start}>Reintentar</button></main>)
    return
  }
  const admin = await restoreAdmin()
  root.render(
  <React.StrictMode>
    <BrowserRouter>
      <App initialAdmin={admin} />
    </BrowserRouter>
  </React.StrictMode>
)

}
start()
