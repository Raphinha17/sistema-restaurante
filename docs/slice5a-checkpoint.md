# Slice 5A · Checkpoint técnico y condiciones operativas

Fecha: 4 de octubre de 2026. Punto de partida revisado: `e549057` (`feat: add reviewed inventory activation`), más las correcciones y pruebas de este checkpoint, sin commit. Alcance: fundamento de unidades, reconciliación, escritura dual y activación; no recepción 5B, lotes, UI nueva ni contrato nuevo de ajustes.

## Dictamen

**5A está implementado y verificado como fundamento técnico para continuar con 5B en datos sintéticos. El cierre técnico no autoriza un despliegue operativo general de `ACTIVO_5A`.** Las tres desviaciones técnicas confirmadas en esta revisión se corrigieron. No queda un P0/P1 técnico confirmado en los escritores actuales examinados; persisten condiciones de producto y operación para activar insumos reales.

En particular, un insumo activo ya no admite entrada, merma ni ajuste desde la pantalla legacy. Una corrección manual y la sustitución de una aprobación obsoleta todavía necesitan contrato y caso de uso autorizados. No se habilita SQL manual sobre saldo/ancla ni una vuelta a LEGACY para sortear esta frontera. Estas condiciones restringen el rollout; no obligan a implementar 5D/5E dentro de 5A.

Fuentes normativas: [decisiones aprobadas](slice5-product-decisions.md), [contrato de inventario](slice5-inventory-contract.md) y [plan 5A](slice5a-plan.md). Este checkpoint describe implementación y límites; no cierra sus decisiones de negocio abiertas.

## Correcciones de cierre

| Desviación confirmada | Corrección mínima y regresión |
|---|---|
| `InventoryReconciliationService.approve` comprobaba usuario activo pero no `INVENTARIO_RECONCILIAR`. | Usa `InventoryPermissionService`, con asignación inicial solo a ADMIN activo. También exige autorización en retry. Pruebas rechazan gerente e inactivo sin ancla ni promoción. |
| `ORIGEN_NO_VERIFICADO` podía aprobarse sin evidencia y quedaba sin posibilidad de activación válida. | Exige evidencia no nula/no vacía después de clasificar y antes de persistir. `RECONCILIABLE` conserva evidencia adicional opcional. |
| Tras V9, el saldo resultante de una entrada/ajuste manual legacy podía superar `NUMERIC(10,2)`, aunque la cantidad individual estuviera dentro del rango. | Reutiliza `LegacyInventoryPrecision` antes de guardar el saldo. Prueba el límite de PostgreSQL, rechazo y rollback en PENDIENTE y RECONCILIADO. No limita la escala/rango 5A del aplicador. |

No se modificó ninguna migración V1–V11 aplicada ni se añadió otra migración.

## Garantías y escritores examinados

| Frontera | Garantía actual / evidencia |
|---|---|
| `InventoryWritePolicy` | PENDIENTE y RECONCILIADO usan LEGACY; ACTIVO_5A exige APPLIER. Estado inválido/nulo se rechaza. No existe promoción automática. |
| `InsumoService.guardar/eliminar` | Alta legacy conserva coerción `NUMERIC(10,2)`. Edición bloquea fila y copia solo metadatos, ignorando stock/unidad base/estado/ancla enviados. Desactivación modifica `activo`, no stock. |
| `MovimientoInventarioService` | Solo inserta movimientos manuales legacy nuevos; rechaza historial existente, identidad causal y cualquier ACTIVO_5A. Cantidad y saldo resultante conservan precisión/rango legacy. |
| `VentaService` | Agrega consumos por insumo y bloquea IDs en orden. Legacy conserva sus movimientos; activo usa un movimiento causal agregado por insumo, `SALIDA_VENTA`, UUID derivado de clave de venta e insumo y referencia al ID de venta. Saldo, venta, caja, cliente y recibo comparten transacción. |
| `ProduccionService` | Bloquea ingredientes/destino en orden; activo usa SALIDA_PRODUCCION/ENTRADA_PRODUCCION y UUID derivado de requestId/insumo/dirección. Legacy mantiene movimientos/coerción y costo actual. RequestId obligatorio en POST, persistido e inmutable. |
| `InventoryChangeApplier` | Cantidad/unidad/rango exactos, saldo no negativo, bloqueo de insumo, recibo causal persistido, payload distinto rechazado. Participa en la transacción del caller; no REQUIRES_NEW. Movimientos causales no se actualizan/eliminan ni se convierten desde legacy por UPDATE. |
| SQL directo | En código productivo, aprobación y activación solo cambian unidad/estado/ancla; el clasificador solo lee. No se encontró otro writer productivo de stock/movimientos. SQL de fixtures está explícitamente separado. |

La exclusividad es una frontera de los **servicios actuales de la aplicación**, no una restricción a un DBA, `JpaRepository` usado arbitrariamente o futuros writers. PostgreSQL refuerza saldo no negativo, identidad causal, pertenencia/revisión del ancla e inmutabilidad. Un caller nuevo debe usar la política y el aplicador; no basta con que inserte una fila con forma causal.

Regresión: [writers y paridad](../src/test/java/com/tuapp/restaurante/services/InventoryWriterExclusivityIntegrationTest.java), [venta](../src/test/java/com/tuapp/restaurante/services/VentaInventoryPolicyIntegrationTest.java), [producción](../src/test/java/com/tuapp/restaurante/services/ProduccionInventoryPolicyIntegrationTest.java) y [aplicador](../src/test/java/com/tuapp/restaurante/inventory/InventoryChangeApplierIntegrationTest.java). Se añadió disputa entre Venta y Producción sobre la última unidad después de **activación real mediante el servicio**: solo una confirma; no hay pérdida, stock negativo ni efecto parcial.

## Reconciliación y activación

- El clasificador devuelve S/M/D, IDs incluidos/excluidos, unidad demostrada, versión y corte PostgreSQL; lee en lote y páginas de 500. No infiere unidad desde `unidadMedida`, no escribe ni interpreta lo desconocido como cero.
- Aprobar solo admite PENDIENTE → RECONCILIADO; unidad histórica/base coincide, ADMIN activo revisa, procedencia se registra y ORIGEN_NO_VERIFICADO exige evidencia. Desconocidos/discrepancias bloquean. S/M/D se calculan en servidor bajo bloqueos.
- Activar solo admite RECONCILIADO → ACTIVO_5A, por insumo y comando explícito. Requiere permiso separado, ancla actual revisada V8 completa y unidad coincidente; reconstruye el comando y compara **la huella exacta**, no solo su formato. Bloquea insumo/movimientos y vuelve a clasificar.
- RECONCILIABLE debe seguir cuadrando; ORIGEN_NO_VERIFICADO exige movimientos interpretables y D idéntico. Cambiar stock, costo, movimiento o unidad heredada no es efecto de activar.
- V11 congela la aprobación seleccionada y el recibo de activación. V7/V8 históricos permanecen legibles, sin rellenar evidencia ficticia. Huellas antiguas calculadas con nanosegundos ya perdidos en PostgreSQL no son reconstruibles: se rechazan, no se reparan automáticamente. Las nuevas huellas usan la precisión temporal persistida.
- Los servicios son internos; no hay endpoint/UI ni ejecución masiva. El actor del comando es confiable solo cuando el caller lo obtiene de identidad autenticada o de una operación interna expresamente autorizada.

Evidencia: [activación/aprobación](../src/test/java/com/tuapp/restaurante/inventory/InventoryActivationIntegrationTest.java), pruebas de clasificación, paginación de 501 movimientos, anclas históricas y carreras de aprobación en [Slice 0](../src/test/java/com/tuapp/restaurante/Slice0IntegrationTest.java).

## Fallos, recuperación y corrección manual

1. Un fallo intermedio revierte venta/producción, stock, movimientos y sus claves. Repetir el mismo intento después de rollback puede confirmar una vez. Si hubo commit y se perdió la respuesta, el mismo UUID devuelve el resultado ya persistido. No regenerar UUID por timeout, no borrar recibos.
2. El checkpoint prueba además rollback de activación desde una transacción exterior: vuelve a RECONCILIADO, no queda recibo y el mismo requestId puede reintentarse. PostgreSQL puede abortar una operación por deadlock; el sistema no ofrece retry automático universal. Reintentar requiere la misma identidad y payload.
3. `slice1-test.sh` destruye/restaura BD y archivos descartables, incluyendo fixture ACTIVO_5A de seis decimales, ancla/huellas, movimiento causal y recibos de activación/producción. Compara sus filas completas y comprueba que los triggers restaurados rechazan modificación de ancla y borrado causal. El fixture SQL prueba recuperación del estado persistido, **no sustituye** la prueba de autorización/activación por servicio.
4. Recuperación de infraestructura: detener escritores, conservar backup íntegro de BD + uploads e imagen/configuración compatibles, restaurar el conjunto y validar antes de reabrir. La prueba cubre un snapshot completo; no certifica PITR, failover ni restauración selectiva. Restaurar un backup antiguo puede perder operaciones posteriores y exige conciliarlas antes de volver a cobrar.
5. **ACTIVO_5A con error de saldo:** la pantalla legacy rechaza el ajuste; ni reactivar ni reeditar el ancla corrige stock. El aplicador soporta deltas causales exactos, pero eso no crea por sí solo un flujo autorizado de corrección manual. Motivos, permisos, evidencia, reversos y conteo continúan pendientes en el contrato. Suspender las escrituras afectadas e investigar sobre una copia; no fabricar una venta/producción para compensar y no alterar historia causal.
6. **Unidad incorrecta o aprobación obsoleta:** no hay transición operativa de regreso ni API de sustitución del ancla. `approve` exige PENDIENTE y `activate` RECONCILIADO; si D cambia entre ambas, falla de forma segura. El contrato de una nueva revisión/sustitución debe aprobarse antes de usar esa recuperación en datos reales. No cambiar estado directamente para sortearlo.

## Auditoría y observabilidad mínima

- Ancla: requestId, actor/revisor, procedencia/evidencia, unidad, S/M/D, versión/corte, huella y punto inicial.
- Activación: UUID, insumo, ancla, actor e instante; recibo inmutable.
- Movimiento activo: UUID, fingerprint, actor, tipo, cantidad, origen/referencia, fecha/comentario y saldo resultante. Ese saldo es auditoría, no segunda autoridad. Venta y producción permiten localizar la causa.
- Logs y métricas Spring/Hikari disponibles; no hay alertas nuevas de drift, dashboard operativo de reconciliación ni métricas dedicadas por tipo de rechazo. Rechazos/rollbacks no crean un recibo de éxito ni un registro separado de cada intento fallido.
- Investigar con IDs de operación/ancla/venta y consultas de solo lectura. Para verificar igualdad usar `LegacyInventoryClassifier` con evidencia del ancla; no sumar ciegamente movimientos desde cero ni comparar `fecha` local heredada con `corte_en` timestamptz mediante una conversión implícita. SQL privilegiado y exportaciones requieren un entorno aprobado.

## Rendimiento: medición y límites

Sonda opt-in [Inventory5APerformanceProbeTest](../src/test/java/com/tuapp/restaurante/inventory/Inventory5APerformanceProbeTest.java), Java 21.0.3/Maven 3.9.6, PostgreSQL 15.19 descartable con `pg_stat_statements`, sin límites CPU/RAM, sin SQL de debug. Cada flujo hace tres calentamientos y 20 muestras; p95 es rango cercano (muestra 19). Fixture: 30/60 productos con un insumo/receta cada uno y un destino de producción adicional; venta de una línea, producción de un ingrediente. Todos los activos se aprueban/activan por servicio, sin SQL de promoción.

**Son tiempos del servicio/proxy/transacción en una JVM de pruebas, no HTTP ni cifras comparables con el baseline de Slice 4.** SQL suma llamadas PostgreSQL de una invocación, incluidos controles de transacción, excluyendo el medidor; no pretende contar únicamente SELECT/INSERT/UPDATE/DELETE. La muestra aislada final y la primera ejecución con otro build simultáneo se registran abajo. No se estima throughput de restaurantes.

| Flujo / fixture | p50 aislado (ms) | p95 aislado (ms) | SQL | Primera ejecución p50 / p95 (ms) |
|---|---:|---:|---:|---:|
| 30/LEGACY/venta | 11.99 | 22.36 | 11 | 21.24 / 31.36 |
| 30/LEGACY/produccion | 12.04 | 23.58 | 10 | 14.80 / 23.89 |
| 30/ACTIVO/venta | 22.18 | 30.90 | 14 | 16.76 / 27.81 |
| 30/ACTIVO/produccion | 13.09 | 25.30 | 16 | 17.49 / 26.01 |
| 30/ACTIVO/applier | 5.27 | 11.60 | 6 | 5.88 / 15.72 |
| 60/LEGACY/venta | 9.17 | 14.32 | 11 | 7.73 / 18.53 |
| 60/LEGACY/produccion | 6.13 | 16.04 | 10 | 6.25 / 14.09 |
| 60/ACTIVO/venta | 13.18 | 18.58 | 14 | 48.32 / 56.12 |
| 60/ACTIVO/produccion | 12.16 | 22.23 | 16 | 21.81 / 72.19 |
| 60/ACTIVO/applier | 4.26 | 8.55 | 6 | 5.24 / 16.50 |
| 501/clasificacion | 3.20 | 5.29 | 7 | 5.63 / 7.72 |
| 501/aprobacion+activacion+rollback | 8.33 | 14.08 | 26 | 14.10 / 23.61 |
| 5001/clasificacion | 22.96 | 33.46 | 16 | 21.32 / 33.21 |
| 5001/aprobacion+activacion+rollback | 47.10 | 60.09 | 44 | 42.87 / 54.37 |

En ambas ejecuciones el número de llamadas SQL fue idéntico: venta activa añade 3 frente a legacy (14/11), producción activa añade 6 (16/10), sin crecer al pasar de 30 a 60 productos para estas operaciones de una línea. La paginación crece con la historia (clasificación 7/16 llamadas con 501/5.001 movimientos); no es crecimiento por producto.

La primera ejecución coincidió con la compilación Docker de Slice 1; sus tiempos se conservan como muestra con contención. La segunda se ejecutó después de finalizar los scripts, sin compilaciones de este checkpoint simultáneas. La variación impide prometer latencias de producción o atribuir el tiempo únicamente al modo activo. Snapshot final: RSS de la **JVM de pruebas** 496.432 kB (≈485 MiB), 35 threads y 10 conexiones de BD; no es heap ni RSS del artefacto productivo. Primera JVM de pruebas: 496.844 kB, 35 threads, 10 conexiones; incluía además otras clases de prueba. No se midieron aquí CPU/GC, PostgreSQL RSS ni esperas bajo carga sostenida.

Aprobación/activación recorren la historia y bloquean el insumo y movimientos existentes; consumo transaccional y memoria del resultado crecen con el historial, aunque no hay N+1 por insumo. Los IDs del clasificador se retienen en memoria. No se añadieron índices; un fixture de 5.001 movimientos no justifica tuning de meses de historia. Antes de una revisión de gran volumen, medir EXPLAIN/BUFFERS y espera de locks; preferir activación individual fuera de picos. Más muestras, carga mixta prolongada y perfil de CPU/GC son necesarios para un SLO.

El baseline HTTP previo y sus metas siguen en [Slice 4](slice4-critical-queries.md). `performance-baseline.py` permanece intacto; este checkpoint no afirma haber repetido ese benchmark HTTP. No se certifica ausencia de regresión de RSS productivo a partir de la JVM de tests.

### Reproducir la sonda

Desde la raíz, con Docker y Python, reutilizar **solo** la preparación descartable de Slice 0 y activar la extensión/sonda:

```bash
python3 - <<'PY'
from pathlib import Path
import subprocess, tempfile
source = Path('scripts/slice0-test.sh').read_text().split("echo '== Build limpio")[0]
old = 'repo_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"'
assert old in source and 'postgres:15-alpine >/dev/null' in source
source = source.replace(old, 'repo_dir="' + str(Path.cwd()) + '"')
source = source.replace('postgres:15-alpine >/dev/null',
    'postgres:15-alpine -c shared_preload_libraries=pg_stat_statements >/dev/null')
source += 'maven -Dtest=Inventory5APerformanceProbeTest -Dventro.inventory.performance=true test\n'
with tempfile.TemporaryDirectory(prefix='ventro-5a-probe-') as folder:
    runner = Path(folder) / 'probe.sh'
    runner.write_text(source)
    subprocess.run(['bash', str(runner)], check=True)
PY
```

No usa Compose, `.env`, volúmenes reales ni puertos de BD publicados. La sonda se omite deliberadamente en la suite normal; exige ejecución explícita con PostgreSQL configurado para la extensión.

## Condiciones para 5B y datos operativos

- **Para empezar 5B:** aprobar su contrato acotado de recepción/presentaciones/costo real y resolver las preguntas que afecten ese primer flujo (p. ej. referencia mínima de proveedor y política de corrección/reverso). Las decisiones abiertas de 5C–5E no se dan por resueltas. Desarrollar sobre datos sintéticos; extender el aplicador y probar rollback/idempotencia junto a ventas/producción, conservando los gates de 5A.
- Una recepción no puede modificar stock por otra vía, activar automáticamente ni usar la reconciliación como entrada. Nuevos tipos causales deben actualizar interpretación, validaciones Java/SQL y auditoría; no dejar el clasificador tratando una recepción como efecto desconocido sin decidir su semántica.
- Presentación y cantidad real variable respetan familias/factores y precisión. Costo real recibido no redefine retrospectivamente `costoUnitario`; su valoración contable sigue pendiente. Lotes/caducidad/FEFO no se improvisan dentro de 5B.
- **Antes de activar insumos reales:** copia/aprobación expresa del entorno, revisión humana de unidad histórica, saldos, movimientos, cantidades de recetas/subrecetas y semántica de costo compatible; evidencia verificable registrada; backup/restore del despliegue; un procedimiento autorizado para correcciones y nueva revisión si el ancla queda obsoleta. No se infiere que una receta heredada está en g/ml solo por asignar ese código al insumo.
- Mantener PENDIENTE/RECONCILIADO donde los flujos manuales actuales sean necesarios. Las conversiones 5A existen como dominio testeado, pero la UI legacy no convierte cantidades de compra ni muestra una unidad base nueva.

## Verificación final

| Verificación ejecutada | Resultado |
|---|---|
| Focales: activación/aprobación + exclusividad + sonda opt-in | 24 pruebas, 0 fallos/errores. |
| Repetición aislada de la sonda | 1 prueba, 0 fallos/errores; tabla anterior. |
| `./scripts/slice0-test.sh` | Build limpio; 137 pruebas contabilizadas por ejecución: 136 pasaron y 1 sonda opt-in omitida deliberadamente; mismo resultado en repetición. Incluye la nueva carrera Venta/Producción. |
| Arranque del artefacto | Flyway V1–V11 + Hibernate `validate`; `/login` HTTP 200. |
| `./scripts/slice1-test.sh` | Vacía, legado compatible/incompatible, repetición y backup → destrucción → restore de datos/archivos, ahora con estado activo y protecciones; arranque/login OK. |
| `git diff --check` | Sin errores. |

No se ejecutó Slice 2 A/B en este checkpoint: no cambió identidad, tenancy, archivos productivos ni configuración de seguridad general. La recuperación de archivos sí se reensayó en Slice 1. No se accedió a BD, `.env`, credenciales o volúmenes reales. No se hizo commit.
