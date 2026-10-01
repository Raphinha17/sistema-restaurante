# Checkpoint previo a Slice 5 · Ventro Resto

**Estado del checkout:** Slices 0–4 completados; Slice 5 sin iniciar. B01–B10 están corregidos en el estado actual del checkout. El baseline de Slices 0–4 es `d016430f7ee55721f39fa416da8cdcbac2156a01`. Al preparar este documento, `HEAD` es `33178b37aa62a43b012ec08490f09af109a38086` (B10). B05 y B07–B09 están implementados y verificados en el árbol de trabajo, **todavía sin commit**. Los archivos locales ajenos a estas tareas no forman parte del checkpoint. Este documento describe el estado actual; [la auditoría técnica](technical-audit-2026-09-29.md) conserva la evidencia histórica de los defectos antes de corregirlos.

## Funcionalidad cerrada y contratos vigentes

| Área | Estado actual |
|---|---|
| Núcleo y operación | Spring Boot 3.2.4/Java 21 + PostgreSQL 15; Flyway V1–V6 y Hibernate `validate`. Cada restaurante usa despliegue, BD y uploads aislados; identidad fijada por configuración, sin selección de tenant desde la petición. Hay prueba de migración, backup/restore y aislamiento A/B. |
| POS, inventario y clientes | B01/B02: notas vacías alineadas por línea, notas persistidas y render seguro; un rechazo conserva carrito/subcuenta e idempotencia. B03: carritos por mesa y sin mesa en `sessionStorage`, con liberación explícita si hay carrito. Slice 3 valida cantidades, precios, pagos, stock, puntos y crédito en servidor. |
| Caja | B06: todo cobro monetario requiere turno abierto y queda vinculado a él; venta/cierre compiten por el mismo bloqueo. B05: panel abierto muestra total **provisional** mediante la fórmula del cierre, sin alterar el total persistido hasta cerrar. |
| Mesas y reservas | B04/T03: resumen y tarjetas comparten regla de disponibilidad; reserva pendiente no bloquea, confirmada bloquea dentro de la ventana configurada, y ocupación actual tiene prioridad. Edición y transiciones validan conflictos. |
| Usuarios y asistencia | B10: alta inválida informa el error sin HTTP 500; alta válida y edición de contraseña siguen cubiertas. T07: PIN protegidos con HMAC, rate limit de fallos, marca idempotente por `requestId` y una sola asistencia abierta por usuario reforzada en BD. B09 formatea los mensajes sin fracciones de segundo; B08 recarga el reporte cada 30 segundos y muestra la hora de consulta. |
| Historial POS y consultas | B07 enlaza cada venta de historial al ticket existente. Slice 4 redujo el crecimiento de consultas en dashboard, catálogo/POS, KDS y predicción; ver [mediciones](slice4-critical-queries.md). |

## Invariantes actuales que Slice 5 debe conservar

- El servidor calcula importes desde producto/receta y rechaza cantidades, productos o pagos inválidos. Efectivo, tarjeta, mixto, split y canje actuales tienen pruebas de regresión; **split todavía son ventas separadas**, sin `Pedido` persistente.
- Una venta aceptada confirma en una transacción ticket, movimientos de `SALIDA_VENTA`, stock, puntos y clave idempotente. Stock y saldos de cliente se bloquean para evitar sobreventa y actualizaciones perdidas. El mismo UUID/payload devuelve la venta original; otro payload con la misma clave se rechaza.
- Cada venta monetaria nueva pertenece al turno abierto bloqueado durante el cobro. Un cierre concurrente la incluye o el cobro falla; las ventas anteriores a V6 siguen sin atribución retrospectiva. El corte cuenta efectivo recibido menos cambio y tarjeta vinculados al turno. La política para canjes 100 % por puntos sigue abierta.
- Una marca de asistencia aceptada se guarda con su `requestId` en la misma transacción; repetirlo devuelve el mismo resultado. El índice parcial impide dos asistencias abiertas por usuario. El reporte refleja `horaSalida == null` como turno abierto; el formato visible no reduce la precisión almacenada.
- Flyway versiona cambios nuevos sin editar migraciones aplicadas. El esquema heredado desconocido no recibe baseline automático. Un despliegue no puede cambiar restaurante, BD ni ruta de uploads mediante Host, headers o parámetros.

## Pruebas y reproducibilidad

| Comando / evidencia | Cobertura y último resultado conocido |
|---|---|
| `./scripts/slice0-test.sh` | PostgreSQL 15 descartable, build limpio, suite de integración repetida y arranque del JAR con `/login` HTTP 200. **44 pruebas + 44 en repetición, ambas sin fallas**, ejecutadas tras B08 sobre el árbol de trabajo actual. Incluye POS/caja/stock, concurrencia, asistencia, mesas/reservas, migraciones, historial y reporte. |
| `./scripts/slice1-test.sh` | BD vacía y legado sintético, migración/baseline compatible, rechazo incompatible y backup/restore de BD y uploads. Última ejecución documentada tras P0-C; **no repetida para este checkpoint**. |
| `./scripts/slice2-test.sh` | Dos despliegues sintéticos A/B, credenciales/IDs/headers/Host y uploads aislados. Última ejecución documentada tras P0-C; **no repetida para este checkpoint**. |
| `scripts/pos-client-smoke.py` | Navegador/cliente sintético para notas, fallo/reintento, split, contextos de carrito y liberación. Última ejecución documentada tras P1-A; **no repetida para este checkpoint**. |
| `scripts/performance-baseline.py` | Medición comparativa de Slice 4 con 30/60 productos; no se volvió a medir tras los cambios funcionales posteriores. |

Los scripts de integración usan datos sintéticos y no consultan `.env`, bases o volúmenes reales. Una suite verde verifica el comportamiento cubierto; no sustituye el ensayo operativo con el primer restaurante.

## Decisiones abiertas y riesgos conocidos

- [Decisiones de producto de Slice 5](slice5-product-decisions.md): stock negativo; momento de reserva/consumo; precisión y semántica de conversiones; valoración contable frente a FEFO físico; referencia mínima de proveedor; motivos fijos o configurables; conteo total o cíclico; ajustes manuales y auditoría; retroactividad/reversos; rendimiento, subrecetas y versión de recetas dentro o fuera de Slice 5. Las decisiones ya aceptadas allí gobiernan recepción rápida, ajustes por conteo, lotes/caducidad configurables, merma con motivo y trazabilidad previa a ML.
- Fuera de Slice 5 siguen abiertas la política de caja de canjes 100 % por puntos, la semántica de gasto contable frente a retiro (T09), y unicidad/formato de datos CRM (T06). No convertirlas en reglas nuevas por inferencia. Llegadas tardías/expiración de reservas también requieren definición; el margen heredado de conflicto entre reservas confirmadas es de ±2 horas.
- El carrito sigue siendo local a una pestaña; no sincroniza dispositivos. El servidor no puede inspeccionar `sessionStorage` al liberar una mesa. KDS todavía opera sobre detalles de venta y conserva estados heredados flexibles. El reporte de asistencia puede tener hasta 30 segundos de antigüedad entre recargas.
- La base histórica puede contener saldos, movimientos, PIN o ventas de etapas anteriores con semántica distinta. V3 usa restricciones `NOT VALID` para algunas filas heredadas; V4 invalida PIN antiguos y V6 no reatribuye ventas. La reconciliación de inventario de Slice 5 necesita detectar diferencias y preservar lo desconocido, no fabricar lotes, caducidades ni movimientos.
- Las cifras de [rendimiento](slice4-critical-queries.md) provienen de fixtures; p95 y capacidad no son garantías de producción. La vista provisional de caja carga ventas del turno abierto; medir volumen real si llega a ser un camino costoso.

## Condiciones para iniciar Slice 5

1. **Congelar una base revisable.** Revisar los cambios pendientes B05/B07/B08/B09 junto con el checkpoint, conservar los archivos locales ajenos fuera del entregable y registrar un punto de partida inequívoco antes de tocar inventario. Repetir los gates pertinentes cuando se fije ese punto.
2. **Cerrar las decisiones que condicionan el primer cambio de datos.** Acordar política de stock negativo, momento de consumo/reserva para el POS actual, unidad base y precisión/semántica de conversiones, y tratamiento de costos frente a FEFO. Para las demás preguntas del [acuerdo](slice5-product-decisions.md), decidir su alcance o aplazamiento explícito antes de diseñar sus flujos. No suponer que el modelo objetivo de Pedido ya existe.
3. **Definir reconciliación comprobable.** Preparar inventario sintético con saldos y movimientos actuales, discrepancias, recetas y ventas históricas; especificar cómo demostrar que el saldo anterior cuadra con los movimientos reconciliados y el saldo nuevo, y cómo señalar datos desconocidos sin inventar fechas o costos. Diseñar migraciones Flyway nuevas y recuperación desde backup, preservando V1–V6.
4. **Fijar pruebas de paridad y salida del slice.** Mantener venta simple/mixta/split/canje, stock concurrente, caja, puntos y merma existentes; añadir recepción, conversión, lote opcional, FEFO lógico, conteo como ajuste y motivo de merma. Verificar rollback y repetición sobre PostgreSQL descartable. Los criterios de aceptación del Slice 5 están en [arquitectura objetivo §8](target-architecture.md#8-secuencia-incremental-slices-ejecutables).

Slice 5 sigue **sin iniciar**. Este checkpoint no elige tablas ni endpoints; la secuencia de implementación se diseñará tras resolver las condiciones anteriores.
