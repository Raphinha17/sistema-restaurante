# P0-C · Cobro y turno de caja

Contrato de producto: [`checkout-cash-shift-contract.md`](checkout-cash-shift-contract.md). Esta implementación cubre únicamente ventas monetarias (`total > 0`). Los canjes pagados íntegramente con puntos conservan su comportamiento anterior; su política de caja sigue pendiente.

## Persistencia y carrera con el cierre

V6 exige cerrar todos los turnos heredados antes de aplicar la migración. De este modo, el cierre anterior conserva sus totales y no se mezclan ventas sin vínculo con ventas nuevas. V6 agrega `ventas.corte_caja_id` nullable, clave foránea e índice para consultar el corte por asociación. Marca las ventas existentes con `legacy_sin_turno = true` para que sus dumps sigan siendo restaurables; las ventas nuevas usan el valor predeterminado `false`. Una restricción `NOT VALID` exige turno en las nuevas escrituras monetarias. El índice único parcial impide dos turnos `ABIERTO` simultáneos.

La venta conserva la idempotencia de `pos_sale_request`. Tras validar los importes autoritativos y antes de modificar puntos, stock o movimientos, bloquea con `FOR UPDATE` la fila del turno abierto en la misma transacción. El cierre bloquea esa misma fila antes de leer ventas asociadas y cambiar el estado. Si la venta obtiene el bloqueo primero, se confirma en ese turno y el cierre la incluye; si el cierre gana, el cobro se rechaza y la transacción de venta revierte su reserva de idempotencia. El POS muestra «Abre un turno de caja antes de cobrar esta venta». El cierre suma importes solo de ventas vinculadas al turno y descuenta el cambio del efectivo, como en Slice 3. Para conservar el contador visible anterior, la vista añade los tickets sin cobro de su intervalo al número de tickets; no les asigna turno ni ingreso monetario. La política definitiva de canjes 100 % por puntos sigue abierta.

## Históricos y operación

Las ventas anteriores a V6 permanecen con `corte_caja_id = NULL`: no se infiere turno por fechas ni se reasignan al siguiente. Historial de POS y reportes diarios siguen leyendo ventas por fecha y pueden mostrarlas. Los importes guardados de cortes ya cerrados no se reescriben. Ante un turno abierto V6 falla sin cambios; hay que cerrarlo con la versión anterior antes de reintentar el despliegue.

La prueba de migración crea una venta histórica sintética en V5 y comprueba que V6 conserva su fila e importe sin asociación. `scripts/slice1-test.sh` usa una venta sintética nueva asociada para verificar backup/restore. `scripts/slice0-test.sh` prueba cobros, rechazo sin turno, turnos consecutivos, idempotencia y carrera entre venta y cierre sobre PostgreSQL descartable. Los tres scripts de regresión siguen siendo los comandos de verificación.
