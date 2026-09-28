# Slice 3 · Invariantes actuales

Alcance: POS/Venta existente, sin modelo Pedido nuevo ni cambio de tenancy o interfaz. V3 agrega `pos_sale_request` y restricciones `NOT VALID` para saldos, cantidades e importes no negativos. No se editaron V1/V2. `NOT VALID` mantiene datos históricos sin asumir que sean correctos; PostgreSQL verifica escrituras nuevas. Antes de validar estas restricciones sobre datos heredados debe auditarse y corregirse cualquier fila incompatible en una operación separada y autorizada.

## Contrato de venta

- `/pos` genera un UUID oculto por carga de página. El POST exige `idempotencyKey`: mismo UUID y mismo payload devuelve el ticket original; el mismo UUID con otro payload se rechaza. La clave, huella SHA-256 y resultado se confirman en la misma transacción que venta, detalles, movimientos, stock y puntos. Un fallo revierte también la reserva de clave. El cliente debe conservar la clave al reintentar una petición incierta.
- El servidor lee precio, receta, stock y puntos del catálogo; ignora cualquier total enviado por el navegador. Exige cantidades positivas, producto activo, receta o insumo de reventa válido, stock suficiente y cantidades representables en dos decimales de inventario sin redondeo. Bloquea filas de insumo en orden de ID antes de restar el consumo agregado, también en movimientos manuales.
- EFECTIVO exige efectivo al menos igual al total y tarjeta cero; TARJETA exige tarjeta exactamente igual al total y efectivo cero; MIXTO exige ambas partes positivas, tarjeta menor al total y cobertura total. El cambio se calcula del efectivo entregado en exceso. Las cantidades monetarias admiten como máximo dos decimales. Los canjes requieren cliente activo y puntos suficientes; compra y canje actualizan su saldo bajo bloqueo de fila.
- El formulario de clientes preserva puntos, saldo y gasto acumulado al editar. Ajustes de puntos y crédito usan bloqueo de cliente, importes válidos y límites; no se admiten saldos negativos, abonos mayores a la deuda ni consumo de crédito fuera del límite VIP. Aún no existe ledger financiero definitivo.
- El corte cuenta `monto_efectivo - cambio` y no acepta fondos o conteos negativos; así refleja efectivo neto. Mantiene el modelo de caja por intervalo de fechas existente.

## Verificación reproducible

Desde el repositorio, con Docker disponible:

```bash
./scripts/slice0-test.sh
./scripts/slice1-test.sh
./scripts/slice2-test.sh
```

`slice0-test.sh` ejecuta `mvn clean verify`, repite la suite sin limpiar la BD, empaqueta la app y exige `/login` HTTP 200. Sus pruebas de PostgreSQL sintético cubren pagos, split heredado, reintento idempotente, rollback por entradas inválidas, crédito, puntos y dos ventas concurrentes de la última porción. `slice1-test.sh` verifica V1/V2/V3 en BD vacía y heredada sintética, backup/restore y `validate`; `slice2-test.sh` verifica despliegues A/B. Todos usan contenedores descartables, sin `.env` ni bases reales.

Resultado local (28 de septiembre de 2026): `slice0-test.sh` completó build limpio, **20 pruebas/0 fallas** en cada una de dos pasadas y arranque del JAR con Flyway V3, Hibernate `validate` y `/login` HTTP 200. `slice1-test.sh` completó base vacía, baseline V1 heredado compatible, rechazo incompatible, repetición y backup/restore con V3 aplicada. `slice2-test.sh` completó aislamiento A/B, credenciales, IDs, headers/Host y uploads. No se midió rendimiento en este slice.

## Deuda que permanece

- Split continúa como dos ventas; la mesa se marca `SUCIA` tras la primera. No hay entidad Pedido ni asignación de pagos por línea.
- El corte todavía agrupa ventas por hora de apertura, sin asignación persistida de venta a turno ni conciliación con proveedor de tarjeta. Un cierre concurrente con una venta aún necesita un protocolo de turno.
- El formulario de edición de insumo sigue enviando un `stockActual` oculto, pero el servidor lo ignora y conserva el saldo bloqueado; los ajustes se realizan mediante movimientos. Un futuro formulario de ajuste explícito necesitaría control de versión y auditoría del cambio.
- Los ajustes manuales de puntos y crédito no tienen un ledger propio ni clave idempotente; no deben tratarse como pasarela de pago externa. La idempotencia persistida cubre el POST de venta.
- Siguen pendientes los N+1, validación de estados KDS, límites de acceso de flujos heredados y el resto de slices definidos en `target-architecture.md`.
