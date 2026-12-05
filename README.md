# Examen Final Full Stack 2 · ReparaTech

Requisitos locales: Java 17 y Node.js 24. Desde la carpeta que contiene package.json ejecuta npm ci y npm run dev. Abre http://127.0.0.1:5173 y deja la terminal abierta. Para revisar los procesos abre http://127.0.0.1:5173/estado.html. En otra terminal ejecuta npm test.

El Gateway (4100) publica las máscaras del frontend. Catálogo (4101) y Taller (4102) aplican las reglas de acceso, coordinan los registros y validan las operaciones. Cada dominio de datos tiene su proceso HTTP y archivo SQLite independiente: servicios (4103), categorías (4104), dispositivos (4105), blogs (4106), repuestos (4107), órdenes (4108), técnicos (4109), clientes (4110), usuarios (4111) y compras (4112). Precios (4113) calcula el valor de los artículos para el pago simulado. Reportes (4114) consulta Compras y calcula la venta neta. La pantalla de estado vuelve a consultar los procesos cada tres segundos. Vite se ejecuta por separado y queda fuera del conteo.

En el primer arranque de cada dominio se importan sus registros de la base H2 local o de la semilla inicial. Los datos de la instalación se guardan en .reparatech. Para ingresar al panel de demostración usa maximiliano.navarrete@reparatech.cl con la clave 1234.
