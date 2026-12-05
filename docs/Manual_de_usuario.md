# Manual de usuario de ReparaTech

Inicia la aplicación con los pasos del [README](../README.md). Para la demo usa datos ficticios.

## Solicitar una reparación

1. En Inicio, presiona **Agregar al carrito** en un servicio.
2. En el carrito, presiona **Solicitar reparación**.
3. Ingresa nombre, apellido, correo y dirección de entrega. Presiona **Continuar al pago**.
4. En la confirmación revisa los servicios y el total. Presiona **Confirmar pago** para registrar la compra. **Simular rechazo** permite demostrar la pantalla de rechazo y volver al carrito.
5. En el comprobante revisa la referencia y el total. **Imprimir comprobante** abre el diálogo de impresión del navegador.


## Crear y seguir una orden de trabajo

1. En el pie de la tienda, abre **Admin** e inicia sesión.
2. En **Órdenes/Boletas**, selecciona **Nueva orden**. Elige cliente, técnico y servicio. Completa dispositivo, marca y falla.
3. Presiona **Crear** y comprueba que la nueva orden aparece en la tabla.
4. Abre el lápiz de la fila. Selecciona **En reparación** para cambiar el estado, o edita los datos y presiona **Guardar**.
5. Recarga y vuelve al módulo para comprobar la sesión y la persistencia de la orden. El icono de recibo abre el detalle imprimible. El icono de papelera elimina una orden después de confirmar.


## Administrar usuarios

1. Inicia sesión con la cuenta de administrador y abre **Usuarios**.
2. Presiona **Nuevo usuario** y completa nombre, apellido, correo, rol y contraseña.
3. Usa el lápiz para cambiar los datos. La contraseña nueva es opcional en edición.
4. Usa la papelera para eliminar un usuario de prueba. El sistema protege al último administrador.
5. Si ingresas con la cuenta de recepción, la pantalla de **Usuarios** queda fuera del menú y el servidor responde con acceso denegado a ese recurso.


## Revisar ventas y anular una compra

1. En el panel, abre **Reportes**.
2. Encuentra en **Compras y anulaciones** la referencia del comprobante.
3. Escribe el motivo y presiona **Anular compra**.
4. La fila pasa a **Anulada**, conserva el motivo y el total deja de sumar en las ventas netas simuladas.
5. Debajo de las compras también puedes revisar órdenes por estado, productividad por técnico e ingresos de órdenes listas para retirar.


## Ajustar el inventario

Abre **Repuestos**, selecciona el ajuste del repuesto y escribe la cantidad a sumar o restar. El sistema valida que el stock resultante sea mayor o igual a cero.
