# Slice 5B.2 · Servicio de recepción rápida

Implementa el caso de uso interno `ReceiptService.confirm`, sobre [V12/5B.1](slice5b1-storage.md) y el [contrato 5B](slice5b-receipt-contract.md). No añade migración, endpoint, UI ni administración de presentaciones. Solo datos sintéticos; correcciones/reversos siguen siendo requisito antes de recibir con datos reales.

## Comando, permiso y moneda

- Cabecera: requestId UUID, actorId confiable, moneda, proveedor opcional y documento externo opcional. Cada línea lleva lineNo estable, insumoId, presentationId, cantidad comprada, base real opcional de VARIABLE y costo total real.
- `InventoryPermissionService` asigna INVENTARIO_RECIBIR únicamente a ROLE_ADMIN activo. Se comprueba antes de resolver cualquier retry. Un futuro adaptador debe obtener actorId del usuario autenticado; el comando no es un contrato HTTP ni permite confiar en un actor enviado por cliente.
- Configurar `VENTRO_INVENTORY_CURRENCY` / `ventro.inventory.currency` con un código de tres letras mayúsculas por despliegue. No hay moneda por defecto: una recepción nueva se rechaza si falta o no coincide. No cambia el arranque ni los módulos anteriores que no usan recepción.
- Un retry conserva la moneda original, aunque posteriormente cambie/falte la configuración; no crea una recepción en otra moneda ni reexpresa costos. No habilita cambios de moneda operativos ni FX.
- Cantidades y factores reutilizan la política exacta 5A/5B.1. FIJA calcula base en servidor y rechaza base capturada; VARIABLE exige base real total de la línea. Costo obligatorio/positivo/escala 2 exacta; nunca se modifica costoUnitario.

## Identidad y snapshots

- SHA-256 `receipt-command-v1`: UTF-8 con longitud por campo y marcador explícito de NULL. Incluye versión, requestId, actor, moneda, proveedor/documento, número de líneas y todos los campos de cada línea.
- Orden canónico por lineNo; cantidades/costos se normalizan exactamente y se serializan sin ceros redundantes. Documento se recorta; blanco equivale a ausencia. Reordenar líneas o añadir ceros representables no crea otra intención. Cambiar cualquier campo significativo con el mismo requestId se rechaza.
- operationId por línea: UUID v3 determinista del texto `RECEPCION_RAPIDA|v1|<requestId>|<lineNo>`. Namespace diferente de Venta/Producción; no fusiona líneas del mismo ingrediente.
- Cada efecto es ENTRADA del aplicador, `causalOrigin=RECEPCION_RAPIDA`, referencia `receipt:<id>/line:<lineNo>`. UUID persistido enlaza la línea al movimiento causal existente sin otra entrada legacy.
- Retry reconstruye la intención desde el agregado persistido y comprueba su huella/versionado y efectos causales; no recalcula desde el catálogo actual ni vuelve a aplicar stock. Una presentación INACTIVA/renombrada posteriormente no cambia el snapshot ni impide recuperar el resultado original.
- Un agregado de almacenamiento 5B.1 sin efectos causales no se reconoce como recepción operativa aceptada ni se completa retroactivamente. No hay backfill ni modificación de fixtures/historia existentes.

## Transacción y orden de bloqueos

Una transacción READ_COMMITTED, con propagación habitual REQUIRED; participa en la transacción del caller, sin REQUIRES_NEW.

1. Autorizar y normalizar el comando.
2. Advisory lock transaccional de requestId en namespace PostgreSQL de **dos int**, distinto del namespace bigint del aplicador. Su hash puede serializar incidentalmente claves distintas; la identidad durable completa sigue siendo el UUID UNIQUE, nunca el hash del lock.
3. Resolver retry/conflicto. Para nueva recepción, validar moneda/proveedor y reservar **todas** las claves del aplicador en su orden existente, antes de bloquear filas.
4. Leer pertenencia de presentaciones en lote; bloquear insumos por ID ascendente y exigir política APPLIER. Bloquear presentaciones por ID ascendente; exigir ACTIVA, misma familia/base y pertenencia.
5. Calcular y preservar cada línea; prevalidar saldo final por ingrediente, incluyendo cantidades repetidas y overflow. Persistir agregado/snapshots con sus identities y aplicar todas las entradas mediante applyAll.
6. Verificar un efecto íntegro por línea y confirmar todo. Cualquier fallo, incluso después del primer movimiento, en el caller o al commit, revierte recepción, líneas, movimientos y stock. Las secuencias SQL pueden dejar huecos tras rollback; no representan hechos recibidos.

`InventoryChangeApplier.reserveOperations` requiere una transacción existente (MANDATORY); centraliza las mismas claves/orden usados por applyAll. No modifica su política, tipos, saldos ni comportamiento de Venta/Producción. Presentación/insumo permanecen bloqueados durante snapshots y aplicación. No se promete ausencia universal de deadlocks: un fallo de BD aborta y el caller puede reintentar la misma intención; no se añade retry automático.

## Verificación reproducible

Focales mediante la preparación descartable de [Slice 0/sonda 5A](slice5a-checkpoint.md#reproducir-la-sonda), PostgreSQL estándar y sin pg_stat_statements: `maven -Dtest=ReceiptServiceIntegrationTest,ReceiptPersistenceIntegrationTest,ReceiptNumbersTest test`. Suite completa/repetición/arranque: `./scripts/slice0-test.sh`. Migraciones y recuperación: `./scripts/slice1-test.sh`.

Las pruebas observan el servicio y los hechos PostgreSQL, sin mocks de colaboradores ni datos reales. Incluyen fija/variable/múltiples líneas, una causa por línea, costo intacto, precisión/overflow, moneda/proveedor/permisos, retry/conflicto, inmutabilidad, rollback parcial/externo/al commit y concurrencia recepción–recepción/producción. Los fallos del aplicador/commit se inyectan mediante triggers temporales solo en la BD sintética y se retiran en finally.

Resultados del 5 de octubre de 2026, Java 21 / PostgreSQL 15 descartable:

| Verificación | Resultado |
|---|---|
| ReceiptServiceIntegrationTest + persistencia/números 5B.1 | 30 pruebas correctas; 19 del servicio |
| Slice 0: build limpio y suite completa | 167 contabilizadas: 166 correctas, 1 sonda de rendimiento opt-in omitida |
| Slice 0: repetición sobre la misma BD | Mismo resultado: 166 correctas, 1 omitida |
| Artefacto real con Flyway V1–V12 + Hibernate validate | Arranque y `/login` HTTP 200 |
| Slice 1: vacío, legado compatible/incompatible, repetición y backup/destrucción/restore | Correcto; Flyway V1–V12 |
| git diff --check | Sin errores |

No se añaden dependencias ni se editan migraciones anteriores. Las pruebas de retry incluyen otra instancia del servicio y nuevas transacciones; no se hizo una prueba específica de reinicio completo durante un retry ni un benchmark de rendimiento.

## Límites y siguiente paso

El servicio no es una interfaz de usuario ni habilita datos reales. Siguen pendientes autorización/gestión del catálogo de presentaciones, adaptador con actor confiable y manejo de errores/retry, correcciones/reversos y contratos 5C–5E. No se crean lotes, FEFO, vencimientos ni otra autoridad de saldo. El fingerprint v1 debe preservarse para retries históricos si una tarea posterior añade otra versión. La recuperación de almacenamiento de V12 y los movimientos causales mantiene el procedimiento Slice 1; sus fixtures no prueban una recepción operativa real.
