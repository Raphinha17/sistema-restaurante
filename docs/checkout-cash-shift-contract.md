# Contrato de caja para checkout

Este documento registra la decisión de producto aceptada para cobros monetarios del restaurante. Define el comportamiento esperado, sin elegir esquema de datos, migraciones, endpoints ni implementación.

## Contrato aceptado

- Todo cobro monetario requiere un turno de caja abierto.
- Cada venta monetaria queda asociada explícitamente al turno que estaba activo al cobrar.
- Si no hay turno abierto, el POS bloquea el cobro y muestra un mensaje claro para la persona usuaria.
- Una venta nunca se reasigna retroactivamente al siguiente turno.
- Si una venta y el cierre concurren, el resultado debe ser atómico: la venta queda dentro del turno que aún seguía abierto o se rechaza. Nunca puede quedar huérfana.
- Los canjes pagados al 100 % con puntos quedan fuera de este contrato monetario. Su tratamiento se decidirá por separado.

## Alcance

Este acuerdo resuelve la política de producto pendiente de B06 en la auditoría técnica. B06 puede pasar a diseño e implementación P0. El diseño técnico deberá materializar el contrato y demostrar sus resultados en pruebas concurrentes, sin ampliar este acuerdo a ventas pagadas completamente con puntos.
