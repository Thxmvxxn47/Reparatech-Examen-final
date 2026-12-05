# Documento de integración

## Arquitectura de 15 servicios

El Gateway recibe las rutas públicas. Catálogo y Taller validan las operaciones y delegan la persistencia a diez servicios HTTP con bases SQLite independientes. Taller consulta Precios durante la compra. Reportes obtiene los importes desde Compras y calcula las ventas netas. El README enumera los puertos y las instrucciones de arranque. En /estado.html se pueden verificar los procesos en vivo.

| Alias desde React | Destino de ejemplo |
|---|---|
| `/api/reparaciones/servicios` | Catálogo, `/interno/catalogo/servicios` |
| `/api/reparaciones/repuestos` | Catálogo, `/interno/catalogo/repuestos` |
| `/api/reparaciones/ordenes` | Taller, `/interno/taller/ordenes` |
| `/api/reparaciones/usuarios` | Taller, `/interno/taller/usuarios` |
| `/api/reparaciones/compras` | Taller, `/interno/taller/compras` |

## Operaciones HTTP

| Pantalla | GET | POST | PUT | DELETE |
|---|---|---|---|---|
| Órdenes, servicios, categorías, clientes, técnicos y usuarios | Listar y consultar | Crear | Editar por ID | Eliminar por ID |
| Repuestos | Listar | | Ajustar por ID mediante `/stock` | |
| Reportes y checkout | Listar compras en reportes | Registrar compra aprobada | Anular por ID mediante `/anulacion` | |

El taller calcula el total en el servidor consultando precios del catálogo. Rechaza compras con precios modificados, referencias en conflicto o servicios que ya no están disponibles. Si llega de nuevo la misma solicitud de pago, devuelve la compra registrada sin duplicarla. La anulación conserva la compra y su motivo. Una orden usa un estado de reparación y una compra un estado de pago. Ambos flujos pueden demostrarse por separado.

## Sesión y roles

El taller guarda contraseñas con BCrypt y emite un JWT firmado en una cookie HttpOnly y SameSite Strict para la demo local. React recupera y renueva la sesión al recargar. El servidor comprueba el usuario y su rol antes de atender el panel. El módulo Usuarios exige el rol administrador. El Gateway pide al taller verificar la sesión antes de permitir escrituras en el catálogo o consultas de inventario. El backend revoca la sesión al cerrar sesión. Reiniciar el backend obliga a ingresar nuevamente y conserva los datos de H2.

## Evidencia reproducible

- Ejecuta `npm run build`.
- Con la aplicación iniciada y una base de demostración, ejecuta `npm test`.
- Revisa en **DevTools → Network** las solicitudes de CRUD. Deben usar `/api/reparaciones/` y mostrar los verbos al listar, crear, editar y eliminar.
- Revisa las definiciones OpenAPI en [Swagger Catálogo](http://127.0.0.1:4101/swagger-ui.html) y [Swagger Taller](http://127.0.0.1:4102/swagger-ui.html). Para ejecutar operaciones protegidas, usa el panel o la API pública a través del Gateway.

La prueba de integración verificó permisos, CRUD, renovación de sesión, estado de órdenes, confirmación idempotente y anulación. En Chromium se comprobó el recorrido de pago aprobado y rechazado, el comprobante, la anulación, la persistencia de una orden y la sesión tras recargar, CRUD de usuarios y la carga de Swagger.

