# Slice 5B.1 · Persistencia de recepción rápida

Este documento describe únicamente el fundamento persistente del [contrato 5B](slice5b-receipt-contract.md). 5B.1 por sí mismo no modifica stock, cambia costoUnitario ni crea movimientos. El servicio operativo interno se incorpora posteriormente en [5B.2](slice5b2-receipt-service.md); no existe endpoint ni UI y no se ha recibido mercancía real.

## Esquema y dominio

- **V12__inventory_receipt_storage.sql**, posterior a V11 y sin editar migraciones previas, crea `inventory_purchase_presentation`, `inventory_receipt` e `inventory_receipt_line`. Hibernate permanece en `validate`. Tablas nuevas vacías; no hay backfill, unidades inferidas ni recepciones históricas inventadas.
- Presentación: ingrediente ACTIVO_5A y base coincidente; FIJA con factor positivo, VARIABLE sin factor; ACTIVA/INACTIVA. Cambiar ingrediente/modo/familia/base/factor/unidad de compra requiere otra identidad. Nombre/estado pueden cambiar sin afectar snapshots. Una presentación usada no se borra por FK sin cascade.
- Cabecera: UUID único, SHA-256 con formato válido y versión de serialización, actor, fecha del servidor, moneda de tres letras, proveedor/documento opcionales. El fingerprint se **almacena**, no se calcula ni verifica contra un comando operativo todavía.
- Línea: lineNo positivo y único dentro de cabecera, presentación perteneciente al insumo, snapshot de nombre/modo/familia/base/unidad de compra/factor/versión, cantidad original/base y costo real. FIJA exige base = original × factor exacto y sin captura base variable; VARIABLE exige base explícita, efectiva igual a capturada y factor ausente. operationId único se reserva como identidad causal futura: **no hay movimiento asociado en 5B.1**.
- `ReceiptNumbers` reutiliza la política 5A para cantidades/factores y añade costo positivo exacto. Entidades y repositorios JPA almacenan/leen el agregado y sus snapshots; no invocan InventoryChangeApplier ni son una API de confirmación operativa.

## Precisión sin redondeo silencioso

PostgreSQL redondea `NUMERIC(p,s)` antes de evaluar CHECK o triggers; un CHECK sobre una columna con typmod no detectaría, por ejemplo, el original 1.235 convertido a 1.24.

V12 usa dominios sobre `numeric` **sin typmod**, que validan el valor recibido antes de perder decimales:

| Dominio físico | Contrato exacto equivalente | Límite y escala |
|---|---|---|
| inventory_5b_quantity | NUMERIC(19,6) positivo | < 10^13; valor = trunc(valor,6) |
| inventory_5b_factor | NUMERIC(24,12) positivo | < 10^12; valor = trunc(valor,12) |
| inventory_5b_cost | NUMERIC(19,2) positivo | < 10^17; valor = trunc(valor,2) |

La precisión total 19 del costo concreta el diseño físico propuesto; escala monetaria 2 y positividad estaban aprobadas. Cero, negativos, NaN, infinito, exceso de rango y necesidad de redondeo se rechazan. NULL solo se admite en campos opcionales de VARIABLE/FIJA. Los ceros decimales adicionales que no cambian el valor son representables. Java normaliza con `RoundingMode.UNNECESSARY` y el mapeo declara dominio/precisión/escala; `validate` comprueba compatibilidad. El catálogo PostgreSQL muestra el dominio sobre numeric, no un typmod (19,6)/(24,12): es una elección deliberada para garantizar exactitud también en SQL directo.

No se cambian los NUMERIC ni coerciones legacy de otras tablas. Ninguna persistencia puede recuperar precisión si un caller ya redondeó/casteó el valor antes de enviarlo; los nuevos constructores no hacen ese redondeo.

## Atomicidad e inmutabilidad de almacenamiento

- Cabecera y líneas son inmutables ante UPDATE/DELETE, incluidos snapshots, cantidades, costo, moneda e identidad.
- Un indicador interno `sealed` se fuerza a false al insertar y el trigger diferido lo pone en true antes del commit. Solo se admiten líneas mientras está sin sellar; ninguna cabecera sin sellar puede confirmar. El único UPDATE interno permitido sella sin alterar el hecho, y no se puede deshacer. No depende de IDs de transacción que podrían repetirse tras restaurar en otro clúster.
- Un trigger de restricción diferido exige al menos una línea al confirmar la transacción. Se permite insertar primero la cabecera y después sus líneas; una vacía no puede hacer commit. Un fallo revierte el agregado entero.
- Las líneas validan bajo locks la presentación ACTIVA/snapshot y el insumo ACTIVO_5A/unidad; la FK compuesta garantiza pertenencia. Los índices nuevos sirven a FK y acceso por ingrediente/presentación; no optimizan consultas existentes.
- No se crean borradores ni estados operativos parciales. `CONFIRMADA` es el estado del hecho persistente usado en fixtures. **Guardar este agregado no equivale a recibir stock**: no se debe exponer como operación aceptada hasta que la próxima tarea vincule ENTRADA causal y saldos en la misma transacción.
- FK de proveedor/actor y formato de moneda no sustituyen autorización ni configuración: el futuro caso de uso debe comprobar INVENTARIO_RECIBIR, usuario activo y moneda confiable del despliegue. No se implementan esos flujos en esta tarea.

SQL privilegiado/TRUNCATE fuera de servicios no constituye una vía operativa de corrección. No hay reversos, degradación a legacy, lote, vencimiento ni FEFO. Las condiciones para datos reales del contrato/checkpoint 5A siguen vigentes.

## Verificación reproducible

- `ReceiptPersistenceIntegrationTest`: PostgreSQL real, migración desde vacío y fixture V11, repetición Flyway, dominio numérico directo, fija/variable, snapshot, presentación usada, clave de request/lineNo/operationId, atomicidad/inmutabilidad y JPA. Verifica stock, costo y movimientos intactos.
- `ReceiptNumbersTest`: formatos exactos, límites y rechazo de redondeo/ceros/negativos.
- `./scripts/slice0-test.sh`: build limpio, toda la suite repetida y arranque `/login` con `validate`.
- `./scripts/slice1-test.sh`: vacío, baseline heredado, incompatibles, repetición y backup/destrucción/restore. Añade fixture explícitamente **solo persistente** de 5B.1; compara cabecera/línea/presentación completas y vuelve a comprobar inmutabilidad después del restore, sin variar el stock activo del fixture 5A.

Para focales, usar la preparación descartable de Slice 0 documentada en [la sonda 5A](slice5a-checkpoint.md#reproducir-la-sonda): conservar PostgreSQL estándar, sin pg_stat_statements, y sustituir la invocación final por `maven -Dtest=ReceiptPersistenceIntegrationTest,ReceiptNumbersTest test`. No ejecutar contra configuración/BD/volumen real. No se añaden dependencias.

Resultados ejecutados el 4 de octubre de 2026 con Java 21 / PostgreSQL 15 descartable:

| Verificación | Resultado |
|---|---|
| Focales: ReceiptPersistenceIntegrationTest + ReceiptNumbersTest | 11 pruebas, cero fallos/errores |
| Slice 0: build limpio + suite completa | 148 contabilizadas: 147 correctas, 1 sonda de rendimiento opt-in omitida |
| Slice 0: repetición completa | Mismo resultado: 147 correctas, 1 omitida |
| Artefacto real: Flyway V1–V12 + Hibernate validate | Arranque y `/login` HTTP 200 |
| Slice 1: vacío, baseline legado, incompatibles, repetición | Correcto |
| Slice 1: backup → destrucción → restore de datos/archivos | Correcto; snapshots 5B.1 intactos y rechazo de edición/desellado tras restore |
| Sintaxis de scripts y git diff --check | Correcto |

Las pruebas y fixtures se ejecutaron sin datos reales. No se mide rendimiento nuevo ni se afirma idempotencia operativa de recepción: en 5B.1 se verifican almacenamiento, claves y atomicidad del agregado.

## Paso siguiente

El servicio interno con moneda configurada, permiso, fingerprint canónico, retry concurrente y ENTRADA por línea se implementó en [5B.2](slice5b2-receipt-service.md). No usar un `operationId` guardado por sí solo como prueba de que ya se recibió inventario. Administración de presentaciones y correcciones/reversos requieren sus acuerdos correspondientes; las recepciones reales siguen bloqueadas hasta disponer de recuperación/corrección segura.
