# Ventro Resto · Memoria operativa

## Estado actual

- Slices 0–4 completados; el núcleo sigue en Spring Boot 3.2.4 / Java 21, PostgreSQL 15 y despliegues aislados por restaurante.
- Baseline de Slices 0–4: commit `d016430f7ee55721f39fa416da8cdcbac2156a01` (`feat: harden restaurant core through slices 0-4`).
- La arquitectura objetivo está definida en [`docs/target-architecture.md`](docs/target-architecture.md); no se ha elegido una arquitectura futura distinta.
- Slice 5A está implementado y verificado como fundamento técnico; cierre y condiciones operativas en [`docs/slice5a-checkpoint.md`](docs/slice5a-checkpoint.md). 5B.1 aporta [persistencia y dominio](docs/slice5b1-storage.md) con V12; 5B.2 añade el [servicio interno de recepción](docs/slice5b2-receipt-service.md) atómico/idempotente con ENTRADA del aplicador. 5B.3 añade el flujo web; sin habilitación de datos reales. El [contrato 5B](docs/slice5b-receipt-contract.md) conserva decisiones numéricas, moneda y presentaciones cerradas. Las decisiones vigentes están en [`docs/slice5-product-decisions.md`](docs/slice5-product-decisions.md).
- 5B.3 implementa el [flujo operativo](docs/slice5b3-operational-flow.md): catálogo acotado, captura/retry con UUID en sessionStorage e historial de solo lectura; confirmación exclusivamente por ReceiptService. INVENTARIO_GESTIONAR_PRESENTACIONES está aprobado, inicialmente solo ROLE_ADMIN e independiente de INVENTARIO_RECIBIR; recibir permite consultar ACTIVA para captura sin gestión.
- 5B.4 tiene [contrato de reverso seguro](docs/slice5b4-reversal-contract.md); [5B.4a](docs/slice5b4a-reversal-service.md) implementa persistencia V13 y servicio interno completo, inmutable, idempotente y sin stock negativo; sin adaptador/UI. No es solución general de correcciones: saldo insuficiente tras consumo rechaza sin bypass y sigue bloqueando uso real; posible reemplazo atómico futuro, aún sin diseñar. INVENTARIO_RECIBIR permite historial/estado/detalle auditado; INVENTARIO_REVERTIR_RECEPCION es necesario para iniciar/confirmar, sin permiso nuevo de lectura.

## Baselines y checkpoints

- [`docs/manual-qa-2026-09-28.md`](docs/manual-qa-2026-09-28.md) es el baseline del QA manual. La auditoría técnica de B01–B10 y T01–T09 quedó completada y sus resultados, pruebas y backlog están en [`docs/technical-audit-2026-09-29.md`](docs/technical-audit-2026-09-29.md).
- [`docs/performance-baseline.md`](docs/performance-baseline.md) conserva la medición histórica del estado previo a Slices 0–4; [`docs/slice4-critical-queries.md`](docs/slice4-critical-queries.md) documenta la comparación reproducible posterior con catálogos de 30 y 60 productos.
- `./scripts/slice0-test.sh` valida build limpio, suite de integración sobre PostgreSQL descartable, repetición y arranque con `/login` HTTP 200. Los procedimientos de migración/restore y aislamiento A/B están en `scripts/slice1-test.sh` y `scripts/slice2-test.sh`.

## Decisiones y trabajo completado

- Mantener por ahora un monolito modular Spring Boot + PostgreSQL. El primer restaurante opera en despliegue aislado app + BD + uploads; no hay tenancy compartida.
- Flyway versiona el esquema; Hibernate arranca con `validate`. Venta/POS, pagos, stock y saldos tienen validaciones, transacción e idempotencia según Slice 3.
- P0-C cierra B06: V6 vincula cada cobro monetario al turno abierto y coordina venta/cierre mediante bloqueo transaccional. Exige cerrar turnos heredados antes de migrar y conserva ventas previas sin atribución; ver [`docs/p0-c-cash-shift.md`](docs/p0-c-cash-shift.md) y el [`contrato aprobado`](docs/checkout-cash-shift-contract.md). `slice0-test.sh` pasó 35 + 35 pruebas, arranque y `/login`; `slice1-test.sh` y `slice2-test.sh` pasaron. Los canjes 100 % por puntos siguen pendientes de decisión.
- Slice 4 reduce consultas críticas sin cambiar contratos funcionales ni añadir índices. El mapa de slices y sus dependencias sigue en [`docs/target-architecture.md`](docs/target-architecture.md).
- P0-A POS cerró B01 y B02: las notas vacías conservan una entrada por línea; carrito y subcuenta permanecen hasta confirmar la venta; los reintentos del mismo payload conservan idempotencia. Las notas se persisten al editar y se renderizan sin interpolarlas con `innerHTML`. `./scripts/slice0-test.sh` pasó con 23 pruebas y 23 en repetición; `scripts/pos-client-smoke.py` valida notas, fallo/reintento, split e idempotencia.
- P0-B Asistencia cerró T07 y sus dos correcciones: V4 invalida PIN heredados en claro, exige restablecimiento con clave del despliegue, impone unicidad de PIN y una sola asistencia abierta mediante transacción e índice único; V5 guarda cada marca aceptada por `requestId` para que dos POST del mismo intento devuelvan el mismo resultado. El límite persistido cuenta solo PIN inválidos/inactivos. Historiales conservados; operación en [`docs/p0-b-attendance.md`](docs/p0-b-attendance.md). `./scripts/slice0-test.sh` pasó con 29 pruebas y 29 en repetición, arranque y `/login` HTTP 200; `scripts/slice1-test.sh` y `scripts/slice2-test.sh` también pasaron.
- P1-A cerró B03: el POS guarda en `sessionStorage` un contexto por mesa y otro sin mesa; conserva notas, cliente, split e idempotencia al navegar o recargar. Una venta aceptada limpia solo su contexto. Liberar o limpiar una mesa con carrito pendiente exige volver al POS o descartarlo explícitamente; el estado antiguo `pos_cart` requiere adopción o descarte consciente. `scripts/pos-client-smoke.py` pasó los flujos de cambio, recarga y liberación; `./scripts/slice0-test.sh` pasó 36 pruebas + 36 en repetición, arranque y `/login` HTTP 200.
- P1-B cerró B04/T03 según el [contrato de mesas y reservas](docs/table-reservation-contract.md): resumen y tarjetas calculan la misma disponibilidad; solo una reserva confirmada en ventana bloquea una mesa libre, y el consumo actual tiene prioridad. La ventana se configura por despliegue/restaurante con `VENTRO_RESERVAS_VENTANA_BLOQUEO_MINUTOS` (30 por defecto). Alta, edición, horario y transiciones de reservas validan conflictos en transacción; `./scripts/slice0-test.sh` pasó 40 pruebas + 40 en repetición, arranque y `/login` HTTP 200. Se conserva el margen heredado de ±2 horas para conflictos entre reservas confirmadas; tolerancia de llegada y expiración siguen decisiones abiertas.
- B10 quedó corregido: errores de binding en `/usuarios/guardar` redirigen a la lista con un mensaje de validación, y el modal restablece `name=password` al volver de edición a creación. Alta y edición con `nuevaPassword` tienen regresión PostgreSQL; `./scripts/slice0-test.sh` pasó 42 pruebas + 42 en repetición, build, arranque y `/login` HTTP 200.
- B05 y B07–B09 quedaron integrados y verificados en el checkpoint previo a Slice 5: caja abierta muestra ventas provisionales con la fórmula del cierre; historial POS enlaza tickets; mensajes de asistencia muestran `HH:mm:ss` y el reporte se recarga cada 30 segundos. `./scripts/slice0-test.sh` pasó 44 pruebas + 44 en repetición, build, arranque y `/login` HTTP 200. El checkpoint y sus límites están en [`docs/pre-slice5-readiness.md`](docs/pre-slice5-readiness.md).

- 5A: unidades exactas, clasificación S/M/D de solo lectura, anclas revisadas, política dual, aplicador causal y adaptación de Venta/Producción con idempotencia. Activación individual revalida ancla/huella/historia sin cambiar saldo. Base revisada `e549057`; este checkpoint corrige permiso/evidencia de aprobación y rango legacy manual, y verifica recuperación de estado activo. Ver [`docs/slice5a-checkpoint.md`](docs/slice5a-checkpoint.md) para pruebas y mediciones.

## Comportamiento conocido y trabajo abierto

- Las decisiones de producto aún no asentadas no deben convertirse en invariantes por suposición. Slice 3 conserva split como ventas separadas; su descripción de caja por intervalo corresponde al comportamiento anterior a P0-C. Ver [`docs/slice3-invariants.md`](docs/slice3-invariants.md) y [`docs/p0-c-cash-shift.md`](docs/p0-c-cash-shift.md).
- El QA manual y la auditoría técnica describen hallazgos; las decisiones abiertas de producto no deben convertirse en invariantes por suposición. Consultar el informe técnico para causas, cobertura y riesgos; el estado de 5A y sus límites operativos están en el checkpoint nuevo.
- Los carritos siguen siendo locales a cada pestaña: no hay persistencia en servidor ni sincronización entre dispositivos o pestañas.

## Siguiente paso y posteriores

1. Revisar el cierre de [5B.4a](docs/slice5b4a-reversal-service.md) y preparar adaptador/historial en una tarea acotada con datos sintéticos; no habilitar datos reales. Verificación: 48 focales; Slice 0 final 197 correctas + 2 opt-in omitidas por ejecución, repetido (20 casos de reverso); Slice 1 incluyó restore y retry del servicio en nuevo contexto. Conservar ReceiptService, aplicador y permisos separados.
2. Antes de activar inventario o recibir con datos reales, aprobar y disponer del flujo seguro de correcciones/reversos y nueva revisión de ancla obsoleta, revisar unidades/recetas sobre copia autorizada y ensayar recuperación del despliegue. No hay permiso implícito de activar datos reales ni volver a LEGACY.
3. Mantener gates 0/1 y exclusividad del aplicador al introducir recepción; 5C–5E, canjes 100 % por puntos, T06 y T09 siguen decisiones separadas.

## Fuentes de verdad

- Arquitectura y dependencias: [`docs/target-architecture.md`](docs/target-architecture.md).
- QA manual: [`docs/manual-qa-2026-09-28.md`](docs/manual-qa-2026-09-28.md).
- Auditoría técnica B01–B10/T01–T09 y backlog P0/P1/P2: [`docs/technical-audit-2026-09-29.md`](docs/technical-audit-2026-09-29.md).
- Contrato de cobro monetario y turno de caja: [`docs/checkout-cash-shift-contract.md`](docs/checkout-cash-shift-contract.md).
- Implementación y operación P0-C: [`docs/p0-c-cash-shift.md`](docs/p0-c-cash-shift.md).
- Operación, clave y migración de asistencia P0-B: [`docs/p0-b-attendance.md`](docs/p0-b-attendance.md).
- Baseline y resultados de rendimiento: [`docs/performance-baseline.md`](docs/performance-baseline.md) y [`docs/slice4-critical-queries.md`](docs/slice4-critical-queries.md).
- Contratos y verificación por slice: [`docs/slice0-safety-net.md`](docs/slice0-safety-net.md), [`docs/slice1-migrations.md`](docs/slice1-migrations.md), [`docs/slice2-identity.md`](docs/slice2-identity.md), [`docs/slice3-invariants.md`](docs/slice3-invariants.md) y [`docs/slice4-critical-queries.md`](docs/slice4-critical-queries.md).
- Procedimiento para agentes: [`AGENTS.md`](AGENTS.md). Ante discrepancias, contrastar documentación con código y migraciones actuales antes de cambiar comportamiento
- Contrato de mesas y reservas: [`docs/table-reservation-contract.md`](docs/table-reservation-contract.md).
- Checkpoint previo a Slice 5: [`docs/pre-slice5-readiness.md`](docs/pre-slice5-readiness.md).

- Fundamento 5A, verificación y rollout: [`docs/slice5a-checkpoint.md`](docs/slice5a-checkpoint.md).

- Recepción rápida 5B: [contrato, esquema conceptual y pendientes](docs/slice5b-receipt-contract.md). Solo ACTIVO_5A, atomicidad e idempotencia; proveedor/documento opcionales.

- Persistencia 5B.1 y verificación: [V12, dominio exacto, inmutabilidad y límites](docs/slice5b1-storage.md).

- Servicio interno 5B.2 y verificación: [recepción atómica, permiso/moneda y retry durable](docs/slice5b2-receipt-service.md).

- Flujo operativo 5B.3: [implementación web, catálogo, captura/retry, historial y verificación](docs/slice5b3-operational-flow.md).

- Reverso seguro 5B.4: [contrato y condiciones pendientes de uso real](docs/slice5b4-reversal-contract.md), persistencia/servicio en [5B.4a](docs/slice5b4a-reversal-service.md), adaptador pendiente.
