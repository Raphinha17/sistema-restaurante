# Slice 5B.4a · Persistencia y servicio de reverso completo

Implementación interna del [contrato 5B.4](slice5b4-reversal-contract.md), sobre 5B.1/5B.2. No añade controller, vistas, JS ni navegación. No implementa reemplazo atómico, corrección parcial ni habilita datos reales.

## Persistencia y garantías

- V13 crea `inventory_receipt_reversal` y `inventory_receipt_reversal_line`, sin modificar migraciones anteriores ni filas históricas. Hibernate mantiene `validate`.
- Cabecera: recepción original UNIQUE, requestId UNIQUE, huella/versionado, actor, motivo obligatorio hasta 1.000 caracteres, fecha del servidor y estado CONFIRMADO. Líneas: snapshot base original, lineNo, identidad original y operationId UNIQUE; cantidad positiva exacta con dominio numérico 5B.
- Triggers rechazan UPDATE/DELETE y añadir líneas a un reverso sellado. Pertenencia, lineNo, insumo, unidad y cantidad coinciden con la línea original. Un constraint trigger diferido exige cobertura completa y ENTRADA/SALIDA causales íntegros, y sella antes de commit. No se confirma una cabecera vacía ni sin movimientos compensatorios.
- La recepción original, sus líneas, costos y ENTRADA permanecen intactos. El estado visible REVERTIDA se derivará del reverso; esta tarea no cambia el historial web existente.

## Caso de uso e idempotencia

`ReceiptReversalService.reverse(Command)` recibe requestId, receiptId, actorId confiable y motivo. Exige INVENTARIO_REVERTIR_RECEPCION mediante la frontera central, inicialmente ADMIN activo, también en retry. Un futuro adaptador debe resolver actor desde Authentication; el servicio interno no es un contrato HTTP.

`ReceiptReversalFingerprint` utiliza SHA-256 `receipt-reversal-command-v1`, campos UTF-8 delimitados por longitud: versión, UUID, recepción, actor y motivo normalizado. Recorta extremos del motivo y conserva su contenido interno. Comando distinto con la misma clave rechaza con CONFLICTO_REQUEST_ID; otra clave para una recepción ya revertida rechaza con YA_REVERTIDA.

La verificación histórica de `ReceiptService.confirmedResult` se comparte dentro del paquete: reconstruye la huella de recepción y comprueba cada ENTRADA original sin consultar el catálogo actual. El reverso valida además su propia huella, cobertura y SALIDA compensatoria antes de reconocer un resultado persistido. Un agregado de almacenamiento 5B.1 sin efectos íntegros no se repara ni revierte.

- operationId: UUID v3 de `REVERSO_RECEPCION_RAPIDA|v1|<requestId>|<lineNo>`.
- Tipo SALIDA, origen REVERSO_RECEPCION_RAPIDA, referencia `receipt:<receiptId>/reversal:<reversalId>/line:<lineNo>`, comentario igual al motivo.
- Retry confirmado reconoce historia sin validar nuevamente saldo, moneda configurada, presentación actual o estado de inventario actual. Sigue exigiendo autorización vigente e integridad de los hechos; nunca vuelve a descontar.
- Estado/saldo/unidad vigentes se validan para un reverso **nuevo**. No existe fallback legacy, reinterpretación de factores ni una operación del cliente que elija cantidades.

## Atomicidad y orden

Una transacción READ_COMMITTED / REQUIRED, sin REQUIRES_NEW:

1. Permiso/normalización, advisory lock de requestId en namespace de dos int propio.
2. Resolver retry/conflicto; para una operación nueva, FOR UPDATE sobre cabecera original y comprobar reverso existente. UNIQUE(receipt_id) refuerza dos claves distintas.
3. Verificar ENTRADA originales; reservar todas las claves del aplicador antes de locks de insumos.
4. Agregar cantidades base por insumo, bloquear IDs ascendentes, exigir ACTIVO_5A, misma unidad histórica y stock suficiente para el acumulado completo.
5. Persistir agregado y aplicar una SALIDA por línea mediante `applyAll`; comprobar huella/efectos. Commit conjunto, incluida validación diferida.

Los movimientos repetidos de un insumo conservan causas independientes; no hay descuento agregado paralelo. Si falla cualquier paso, también después de aplicar o al commit, se revierten stock, movimientos y reverso. Stock exacto a cero es válido; costoUnitario y recepción original no cambian.

Venta/Producción mantienen su implementación actual, que bloquea filas de insumos antes de llamar a `applyAll`; recepción/reverso reservan claves primero. Esta tarea no modifica esos writers ni promete ausencia universal de deadlocks, incluidas colisiones de advisory keys. Las claves causales de estos casos de uso tienen namespaces de intención distintos; las carreras probadas comparten locks de insumo y preservan atomicidad. Un aborto SQL exige retry con la misma intención, nunca continuar en una transacción abortada.

## Verificación reproducible

Focales: preparación descartable de Slice 0 según [checkpoint 5A](slice5a-checkpoint.md#reproducir-la-sonda), PostgreSQL estándar; ejecutar:

```bash
maven -Dtest=ReceiptReversalIntegrationTest,ReceiptServiceIntegrationTest,ReceiptPersistenceIntegrationTest,ReceiptNumbersTest test
```

`maven` aquí es la función del harness, con Java 21 y red PostgreSQL descartable; no usar configuración/BD real.

- `ReceiptReversalIntegrationTest`: fija/variable/multilínea, insumo repetido, cero final/insuficiencia agregada, catálogo retirado, retry secuencial/otra instancia/respuesta perdida, claves en conflicto, permisos/inactivo, historial causal incompleto, rollback tras primera SALIDA/después de applyAll/al commit, races con venta/producción/otra recepción, restricciones SQL e inmutabilidad. V12→V13 sobre una BD independiente conserva snapshots, stock y movimientos; repetir Flyway no cambia nada.
- `slice0-test.sh`: build limpio, suite completa repetida y artefacto con Flyway + validate, `/login` HTTP 200.
- `slice1-test.sh`: actualizado a V13, con fixture SQL explícitamente sintético de entrada/reverso. Backup → destrucción → restore compara hechos y comprueba protección contra edición/borrado/desellado. Después ejecuta `ReceiptReversalRestoreIntegrationTest` opt-in sobre esa BD restaurada, en nuevo contexto Spring, y reconoce el retry exacto sin escritura adicional. El fixture SQL verifica recuperación de estado, no sustituye las pruebas del caso de uso.
- La prueba opt-in de restore se omite en Slice 0 normal; necesita `ventro.reversal.restore=true` y el entorno restaurado creado por Slice 1. La sonda de rendimiento 5A también sigue opt-in.

Resultados ejecutados el 5 de octubre de 2026 (hora local), Java 21.0.3 / PostgreSQL 15.19 descartable:

| Verificación | Resultado |
|---|---|
| Focales reverso + recepción/persistencia/números | 48 correctas, sin fallos/errores; incluían 18 casos del reverso antes de añadir dos defensas adicionales. |
| Reverso final dentro de Slice 0 | 20 casos correctos en ambas ejecuciones. |
| Slice 0: build limpio y suite completa | 199 contabilizadas: 197 correctas, 2 opt-in omitidas; mismo resultado en repetición. |
| Artefacto real | Flyway V1–V13 + Hibernate validate, /login HTTP 200. |
| Slice 1: migración, baseline/rechazos, repetición y backup/destrucción/restore | Correcto, con protección restaurada del reverso y archivos. |
| Retry tras restore, nuevo contexto Spring | 1 prueba opt-in correcta, sin filas/saldos/movimientos adicionales. |
| Sintaxis de scripts y git diff --check | Correctos. |

Se actualizaron inventarios/conteos de pruebas fijados a V12, manteniendo los controles explícitos de V13. La primera ejecución de Slice 1 comprobó restore/retry pero falló al limpiar target creado por Maven; el harness ahora lo limpia dentro del contenedor como Slice 0. Se reejecutó íntegramente y terminó con salida cero. No se mide rendimiento ni se afirma disponibilidad de un flujo web de reverso.

## Límites y siguiente paso

Persistencia/servicio interno disponibles; adaptador y detalle/historial auditado pendientes. Según contrato, INVENTARIO_RECIBIR permite esa lectura e INVENTARIO_REVERTIR_RECEPCION iniciar/confirmar; no se introduce un permiso de lectura nuevo.

Si el consumo previo impide descontar el total, el servicio rechaza sin bypass. Este cierre no resuelve correcciones generales ni elimina ese bloqueo de uso real: posible reemplazo atómico futuro fuera de alcance. Permanecen también las condiciones de revisión/recuperación de 5A. No operar insumos reales por el mero hecho de disponer del servicio.
