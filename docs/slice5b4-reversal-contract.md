# Slice 5B.4 · Contrato de reverso seguro de recepciones

**Estado:** contrato de autoridad del 5 de octubre de 2026. [5B.4a](slice5b4a-reversal-service.md) implementa persistencia/servicio interno; adaptador e historial web de reverso pendientes. No autoriza datos reales. **Decidido** recoge las decisiones aprobadas en esta tarea. **Propuesto** concreta su representación técnica para una implementación posterior. **Pendiente** identifica límites que este contrato no resuelve.

Fuentes: [contrato 5B](slice5b-receipt-contract.md), [persistencia 5B.1](slice5b1-storage.md), [servicio 5B.2](slice5b2-receipt-service.md), [flujo web 5B.3](slice5b3-operational-flow.md) y [checkpoint 5A](slice5a-checkpoint.md). Continúa el monolito Spring Boot / Java 21 / PostgreSQL, Flyway y Hibernate `validate`.

## 1. Objetivo y alcance decidido

- Una recepción confirmada nunca se modifica ni elimina. **5B.4 es reverso completo seguro, no una solución general de correcciones.** La corrección v1 disponible cuando el saldo lo permite es **reverso completo + nueva recepción**, con identidades independientes; no edición ni reverso parcial.
- Cada recepción admite como máximo un reverso efectivo. Revertir no borra la recepción ni sus ENTRADA originales: añade compensaciones auditables.
- Permiso conceptual `INVENTARIO_REVERTIR_RECEPCION`, inicialmente solo ROLE_ADMIN activo, centralizado en `InventoryPermissionService`: necesario para iniciar/confirmar reversos, incluidos retries por POST. Es independiente de recibir y gestionar presentaciones; no dispersar comprobaciones de rol.
- `INVENTARIO_RECIBIR` permite consultar historial, estado CONFIRMADA/REVERTIDA y detalle auditado del reverso asociado. Esta lectura no concede permiso de revertir. No se crea otro permiso; requestId nunca concede acceso.
- Actor desde identidad autenticada confiable; motivo obligatorio y no vacío. El usuario no aporta cantidades compensatorias, factores, unidad, stock, huella ni operationIds autoritativos.
- Cantidades y unidades provienen exclusivamente de las líneas históricas originales. Un movimiento compensatorio por línea mediante `InventoryChangeApplier`; nunca stock SQL ni movimiento legacy paralelo.
- Validar saldo agregado por insumo bajo bloqueo; nunca stock negativo. Cualquier línea no reversible aborta todo.
- No modificar `costoUnitario`. Reverso confirmado inmutable, con idempotencia durable y trazabilidad.
- Proveedor, documento o costo incorrectos se corrigen por reverso completo y otra recepción. Una **devolución física real a proveedor** queda fuera: este hecho no certifica salida física, reembolso ni obligación contable.

5B.4 no implementa ajustes genéricos, reverso de reverso, correcciones parciales, lotes, caducidad, FEFO, contabilidad ni sustitución de anclas. No habilita ni degrada estados de inventario.

## 2. Modelo propuesto y estados

### `inventory_receipt_reversal` — cabecera

| Campo conceptual | Responsabilidad / restricción propuesta |
|---|---|
| `id` | Identidad del reverso efectivo. |
| `receipt_id` | FK a recepción original; **UNIQUE** para impedir dos reversos efectivos con claves diferentes. Sin cascade destructiva. |
| `request_id` | UUID obligatorio y UNIQUE en este caso de uso. No sustituye el UNIQUE por recepción. |
| `command_fingerprint`, `fingerprint_version` | SHA-256 canónico/versionado del comando, comprobado en servicio; no solo formato. |
| `actor_usuario_id`, `registrado_en` | Actor autorizado y fecha del servidor, obligatorios. |
| `motivo` | Texto obligatorio, no vacío tras normalización. Límite propuesto de 1.000 caracteres, validado en Java/BD; no taxonomía nueva de merma. |
| `estado` | Único hecho persistido propuesto: CONFIRMADO. No cabeceras parciales/fallidas operativas. |

### `inventory_receipt_reversal_line` — compensación histórica

| Campo conceptual | Responsabilidad / restricción propuesta |
|---|---|
| `id`, `reversal_id` | Identidad y FK a cabecera de reverso. |
| `original_receipt_line_id`, `line_no` | FK a línea original y su lineNo, sin renumerar; únicos dentro del reverso. |
| `insumo_id`, `familia`, `unidad_base_codigo` | Identidad/base histórica de la línea original, no catálogo actual. |
| `cantidad_base_compensada` | Exactamente `cantidad_base_efectiva` original: positiva, escala/rango equivalentes a NUMERIC(19,6), sin redondeo. No otro saldo. |
| `operation_id` | UUID causal determinista UNIQUE; vínculo al movimiento compensatorio. |

**Propuesto:** FKs compuestas o validación relacional garantizan que todas las líneas pertenecen a la recepción de la cabecera y que insumo/lineNo/unidad/cantidad coinciden con el hecho original. Una FK simple al movimiento no basta: verificar identidad causal, tipo, cantidad y actor. No usar CHECK con lecturas de otra tabla.

- Persistir una compensación por **cada** línea original, incluso si varias usan el mismo insumo. Los acumulados se usan para validar saldo, no para fusionar causas.
- Snapshot mínimo de compensación más referencia a la línea original inmutable; no duplicar ni recalcular factor, presentación o costo. Moneda y costos históricos siguen consultables desde la recepción original. No insertar costos negativos ni crear un ledger contable.
- Refuerzo PostgreSQL propuesto: cabecera/líneas sin UPDATE/DELETE, sellado y validación diferida del agregado coherentes con V12. Antes de commit, exigir cobertura exacta de líneas originales y efectos causales completos; impedir añadir líneas después. El sellado interno no autoriza editar hechos.
- Nueva migración posterior a las existentes, sin editar V12 ni hacer backfill. Reversos inicialmente vacíos; recepciones previas continúan legibles. El número de migración se asignará al implementar.

**Estado visible decidido:** recepción CONFIRMADA o REVERTIDA. **Representación propuesta:** derivarlo de la existencia de un reverso confirmado; `inventory_receipt` permanece inmutable y conserva CONFIRMADA como hecho original. No guardar dos fuentes de verdad de ese estado ni cambiar su trigger de inmutabilidad para editarlo.

## 3. Elegibilidad e invariantes

1. Exigir usuario activo con `INVENTARIO_REVERTIR_RECEPCION` para iniciar/confirmar, también en retry por POST. La consulta de historial, estado y detalle auditado del reverso asociado exige `INVENTARIO_RECIBIR`. requestId no otorga acceso ni sustituye estos permisos.
2. Recepción original existente, completa y operativamente confirmada. Verificar sus ENTRADA causales con el patrón de `ReceiptService`: operationIds originales, insumos, actor, tipo, cantidades y referencias íntegros. Un agregado de fixture 5B.1 sin efectos **no** es reversible ni se completa retroactivamente.
3. Nueva reversión solo sobre insumos ACTIVO_5A cuya unidad base coincida exactamente con la histórica. No fallback LEGACY, activación ni reinterpretación desde `unidadMedida`.
4. La presentación puede estar INACTIVA o renombrada: esto no bloquea el reverso. No depender del factor/nombre ni proveedor/moneda configurados actualmente para compensar historia.
5. Por insumo, `Q = suma exacta de cantidad_base_efectiva de sus líneas`; exigir `stockActual >= Q`. Comparar BigDecimal exacto; stock final cero es válido. La acumulación debe ser exacta y estar dentro de los límites de operaciones persistibles; rechazar NaN, redondeo, overflow o unidad incompatible.
6. Cada salida resta su cantidad positiva; no aceptar una ENTRADA negativa ni AJUSTE para simular reverso. La secuencia de saldos resultantes queda auditada, sin convertirse en autoridad adicional.
7. Reverso y sus efectos confirman juntos. UNIQUE por recepción/requestId más locks protege unicidad bajo concurrencia; no confiar solo en una consulta previa.
8. Stock/costos/unidades/estado/ancla solo cambian en lo previsto: stock disminuye mediante el aplicador, pero costoUnitario, unidadMedida, estado 5A y reconciliación permanecen intactos.

El saldo disponible puede provenir de otras recepciones o producción: sin lotes, este contrato valida saldo agregado, **no** demuestra que siguen físicamente presentes las mismas unidades recibidas. No inventar FIFO/FEFO ni reservar retroactivamente mercancía original.

## 4. Comando, fingerprint e idempotencia

**Propuesto:** servicio dedicado `ReceiptReversalService`, comando mínimo `{requestId, receiptId, actorId confiable, motivo}`. Adaptador acepta solo requestId y motivo, con receiptId de ruta; obtiene actor de Authentication. No aceptar líneas/cantidades del cliente.

- Fingerprint SHA-256 `receipt-reversal-command-v1`, UTF-8 con longitudes y marcadores inequívocos; incluye versión, requestId, receiptId, actorId y motivo normalizado. Motivo se recorta en extremos, conserva contenido interno y debe no estar vacío. No incluir hora, saldo corriente ni IDs generados después.
- La identidad de recepción enlaza líneas/snapshots inmutables; validar su integridad por separado. El fingerprint completo no reemplaza las huellas del aplicador.
- `operationId` propuesto: UUID v3 de `REVERSO_RECEPCION_RAPIDA|v1|<requestId>|<lineNo>`, namespace distinto de recepción/venta/producción.
- Tipo existente **SALIDA**; `causalOrigin = REVERSO_RECEPCION_RAPIDA`; referencia propuesta `receipt:<receiptId>/reversal:<reversalId>/line:<lineNo>`. Vincular además la línea original en persistencia. El clasificador ya interpreta SALIDA como resta; no introducir un tipo desconocido.
- Mismo UUID y mismo comando: devolver el reverso existente y sus movimientos, sin volver a validar saldo para descontar, sin reaplicar ni depender de presentación activa/configuración monetaria actual. Comprobar huella persistida y efectos íntegros antes de reconocerlo.
- Mismo UUID con otra recepción/motivo/actor: conflicto, cero efectos nuevos. Reconstruir intención desde el reverso persistido para comprobar la huella, no desde datos enviados como autoridad.
- Otra clave para una recepción ya revertida: rechazo específico «Recepción ya revertida», con referencia al resultado solo si está autorizado; no reconocerla como otro reverso.
- Si hubo rollback, no queda reverso aceptado y la misma clave puede reintentarse. Si hubo commit pero no respuesta, retry exacto reconoce ese hecho incluso si el saldo luego cambia.
- Mantener soporte para fingerprint v1 en retries históricos al añadir futuras versiones. No deduplicar por texto del motivo/documento ni solo por hash del lock.

## 5. Transacción, locks y concurrencia

**Propuesto:** una transacción READ_COMMITTED / REQUIRED por reverso, incluyendo persistencia y `applyAll`. Sin REQUIRES_NEW, llamadas externas ni commit intermedio.

1. Autorizar actor y normalizar comando antes de reconocer cualquier retry.
2. Advisory lock transaccional de requestId en namespace propio de dos int, separado de recepción y del namespace bigint del aplicador. UNIQUE del UUID completo sigue siendo autoridad: colisiones del hash solo serializan.
3. Resolver mismo requestId y huella. Para operación nueva, bloquear cabecera original con `FOR UPDATE`; comprobar que no exista reverso efectivo. Dos claves distintas para la misma recepción quedan serializadas por esa fila y respaldadas por UNIQUE(receipt_id).
4. Cargar líneas y efectos originales en lote, verificar integridad y determinar operationIds compensatorios. La recepción sellada es inmutable; no bloquear presentaciones para recalcularla.
5. Reservar **todas** las claves causales con `InventoryChangeApplier.reserveOperations` en su orden existente **antes** de tomar locks de insumos. Después bloquear insumos por ID ascendente, validar estado/unidad y saldo agregado. No tomar locks de insumo antes de reservar claves.
6. Persistir cabecera/líneas del reverso y aplicar cada SALIDA con `applyAll` en la misma transacción. El aplicador mantiene su orden determinista; no ejecutar compensaciones paralelas. Verificar exactamente un movimiento íntegro por línea y cobertura completa antes del commit.
7. Confirmar. Excepción en una línea, validación diferida o fallo posterior al aplicador revierte agregado, saldos, movimientos y claves de éxito. Nunca continuar en una transacción SQL abortada.

Orden parcial obligatorio: clave de reverso → recepción original → claves del aplicador → insumos ascendentes. Recepción/reverso reservan claves antes de insumos; Venta/Producción conservan su orden actual de filas antes de applyAll, documentado en [5B.4a](slice5b4a-reversal-service.md). Ningún writer debe empezar a bloquear la recepción original después de retener un insumo. Revisar esto al implementar y probarlo junto a confirmación, ventas y producción; no prometer ausencia universal de deadlocks.

- Venta/producción/reverso concurrentes comparten lock de insumo: cada operación decide sobre el saldo estabilizado, sin pérdidas ni negativos. Si el consumo gana y deja saldo insuficiente, el reverso falla íntegro; si el reverso gana, el consumo debe respetar el nuevo saldo.
- Recepciones nuevas concurrentes pueden aumentar saldo antes o después del reverso según locks; no esperar una recepción futura ni asignarle retroactivamente efectos.
- Deadlock/timeout/caída: abortar sin éxito parcial; retry conserva UUID/payload. No añadir retry automático ilimitado ni afirmar rechazo definitivo ante una respuesta incierta.
- Responder aceptación solo después del commit; si un caller exterior conserva la transacción, el adaptador no puede anunciar aceptación antes de que termine esa transacción.

## 6. Límites de corrección v1 y casos límite

**Decidido:** 5B.4 mantiene reverso completo y stock no negativo. Cuando el saldo permite compensar íntegramente, corregir proveedor/documento/costo/cantidad utiliza reverso completo y nueva recepción, no UPDATE. **Propuesto para 5B.4:** dos operaciones explícitas, cada una atómica y con UUID propio; este contrato no ofrece una transacción compuesta que cree automáticamente el reemplazo.

**Futuro, fuera de 5B.4:** puede ser necesaria una corrección por **reemplazo atómico**, con reverso + nueva recepción evaluados como una sola operación neta. Su contrato, diseño e implementación quedan pendientes; no se diseñan aquí ni habilitan un bypass del reverso actual. 5B.4 por sí solo no elimina el bloqueo de uso real cuando el consumo previo impide compensar la recepción completa.

- Si el reverso confirma y la nueva recepción falla, la original sigue revertida. Conservar el intento de reemplazo y reintentar; no deshacer el reverso ni reutilizar su UUID como recepción.
- No copiar automáticamente datos incorrectos ni presentar el reemplazo como confirmado antes de `ReceiptService`. Una referencia durable específica «reemplaza a» no se introduce aquí; si se necesita, requiere diseño posterior.
- Si ya se consumió stock y no alcanza para reverso completo, incluso una corrección solo documental/costo **queda bloqueada** por el contrato v1. No permitir saldo negativo, reverso parcial, recepción ficticia para habilitarlo ni modificación manual. 5B.4 rechaza íntegramente sin bypass. Un procedimiento para esa situación, posiblemente el futuro reemplazo atómico, sigue pendiente antes de un rollout que deba atenderla.
- Dos líneas de un insumo pueden superar saldo conjuntamente aunque cada una lo permita aisladamente: rechazar antes del primer efecto; el aplicador también protege cada saldo.
- Cantidades fraccionarias de seis decimales y presentaciones variables se revierten por base efectiva histórica exacta; nunca por recompra/factor actual.
- Reversar una recepción cuyo efecto original falta o no cuadra es conflicto de integridad, no reparación automática.
- No reversar dos veces ni reversar el reverso. Una nueva recepción confirmada es otro hecho y puede tener su propio reverso.
- Saldo suficiente no certifica inventario físico correcto ni costo contable. No cancelar ventas/pagos/puntos/producción anteriores como efecto lateral.

## 7. Rutas futuras y estados de UI — propuestos

| Ruta | Responsabilidad |
|---|---|
| GET `/inventario/recepciones/{id}/reverso/nuevo` | Mostrar original, compensaciones solo lectura, motivo y UUID al iniciar; requiere INVENTARIO_REVERTIR_RECEPCION. No muta. |
| POST `/inventario/recepciones/{id}/reversos` | Binding estricto, actor confiable, CSRF e INVENTARIO_REVERTIR_RECEPCION; delegar exclusivamente al servicio de reverso. |
| GET `/inventario/recepciones/{id}/reversos/{reversalId}` | Detalle auditado con INVENTARIO_RECIBIR, solo lectura y pertenencia a recepción validada. |

No endpoints DELETE/edición de recepción o reverso. Historial existente muestra estado derivado, enlace al reverso, actor/motivo/fecha y referencias originales/compensatorias, sin recalcular historia. **Decidido:** INVENTARIO_RECIBIR permite consultar historial, estado CONFIRMADA/REVERTIDA y detalle auditado del reverso asociado. INVENTARIO_REVERTIR_RECEPCION es necesario para iniciar/confirmar reversos; disponer solo de INVENTARIO_RECIBIR no habilita esas acciones. No crear otro permiso ni usar requestId como autorización.

- PREPARANDO: motivo editable y UUID estable; cantidades no editables. Mostrar que compensará toda la recepción y que no es devolución real.
- ENVIANDO: bloquear edición/doble acción, conservar intento exacto. La protección real permanece en BD.
- RECHAZO_DEFINITIVO: error explícito sin efectos de este intento; conservar datos/UUID para corregir lo permitido y retry. Saldo insuficiente identifica insumos sin ofrecer bypass.
- RESULTADO_DESCONOCIDO: congelar UUID/payload, ofrecer retry exacto/consulta autorizada; ausencia en historial no demuestra rollback.
- CONFLICTO_REQUEST_ID / YA_REVERTIDA: distinguir causas; no generar otra clave automáticamente.
- CONFIRMADO: devolver reversalId/receiptId/requestId y estado explícito tras commit; original visible como REVERTIDA. Nueva recepción se inicia por decisión explícita con otro UUID.

Propuesta de respuestas: 400 binding, 422 motivo inválido, 403 permiso (o flujo de sesión existente), 409 saldo/estado/integridad/clave/ya revertida. Fallo técnico: resultado incierto y mensaje genérico, sin SQL/stacktrace. No considerar cualquier HTTP 200 o redirect a login como éxito. Labels, foco, región live y presentación móvil coherentes con 5B.3; motivo escapado como texto, no innerHTML.

## 8. Auditoría y recuperación

Conservar recepción/ENTRADA originales, reverso/actor/motivo/fecha/requestId/huella y una SALIDA causal por línea, con referencia a su origen y saldo resultante de auditoría. Consultas de historial no escriben ni reparan efectos. Correlacionar logs por receiptId/reversalId/requestId; no registrar secretos.

Backup/restore debe incluir el agregado, constraints/triggers y movimientos compensatorios. Ensayar destrucción/restore en PostgreSQL descartable y verificar igualdad de filas, unicidad e inmutabilidad, más retry reconocido sin salida adicional. No borrar recibos para recuperar una operación ni volver un insumo a LEGACY.

## 9. Criterios de aceptación para implementación

1. Migración nueva desde vacío/esquema vigente y Hibernate validate; ninguna recepción previa modificada, sin reversos inventados.
2. Reverso fijo, variable, multilínea y mismo insumo repetido: cantidad exacta histórica, una SALIDA por línea, origen/referencia correctos y costoUnitario intacto.
3. Saldo exactamente suficiente admite cero final; insuficiencia agregada o en otro insumo revierte todo. Probar precisión/rango y unidad alterada sin reinterpretar conversiones.
4. Presentación INACTIVA/renombrada y cambios de configuración monetaria no reinterpretan ni bloquean un hecho histórico íntegro; insumo no ACTIVO_5A rechaza operación nueva.
5. Misma clave/comando secuencial, concurrente, tras reinicio y respuesta perdida devuelve mismo reverso/movimientos; payload/actor/recepción distintos rechazan. Dos claves para la misma recepción confirman como máximo una.
6. Fallos inyectados tras primer movimiento, después de `applyAll` y al commit producen rollback completo; retry posterior válido. Sin duplicación causal ni escrituras legacy.
7. Carrera con venta/producción/recepción distinta: stock correcto, ausencia de negativos/pérdidas/efectos parciales; locks en orden y rechazo claro cuando consume primero otro flujo.
8. Usuario sin permiso/inactivo rechaza también retries. Actor/cantidades/unidad/operationIds manipulados y CSRF faltante no permiten efectos. Permisos recibir/gestionar/revertir separados. Un usuario con INVENTARIO_RECIBIR puede consultar historial, estado y detalle auditado del reverso, pero sin INVENTARIO_REVERTIR_RECEPCION no puede iniciar/confirmar ni reenviar el POST. requestId conocido no concede acceso; no añadir permiso de lectura nuevo.
9. BD rechaza UPDATE/DELETE y líneas adicionales tras confirmar; UNIQUE por recepción, requestId, lineNo/identidad original y operationId, FKs de pertenencia y cobertura exacta del agregado verificadas directamente.
10. Fixture 5B.1 sin ENTRADA causal no se revierte ni se completa. Cambios externos de integridad bloquean reconocimiento; original/snapshots quedan intactos.
11. Historial distingue CONFIRMADA/REVERTIDA sin UPDATE original, muestra enlaces/evidencia causal y sigue solo lectura. Rechazo/timeout no se muestra como éxito.
12. Reverso seguido de nueva recepción, con éxito y fallo del reemplazo, conserva la independencia de ambas transacciones y UUIDs. Documentar bloqueo si se consumió saldo.
13. Gates Slice 0 repetido, Slice 1 con restore/retry/protecciones nuevos y `git diff --check`; browser de retry/error/éxito, móvil/teclado cuando exista UI. Medir SQL/locks para líneas repetidas/distintas, sin afirmar resultados todavía.

## 10. Condiciones y pendientes de uso real

**Este documento fija el contrato base de reverso; su persistencia y servicio interno están en [5B.4a](slice5b4a-reversal-service.md).** 5B.4a aporta persistencia/servicio interno con verificación de concurrencia, rollback y restore. El uso real sigue bloqueado por el adaptador autorizado pendiente y las condiciones de corrección/recuperación que siguen abajo; 5B.3 por sí solo no cumple esa condición.

Además permanecen las condiciones 5A: revisión expresa de unidad/historia/recetas sobre copia aprobada, reconciliación y activación válidas, backup/restore y recuperación autorizada de saldo/unidad/ancla obsoleta. Este reverso solo corrige recepciones íntegramente compensables; no resuelve errores de reconciliación, ajustes/conteos ni merma activa.

**Pendiente de producto/operación:** corrección cuando consumo previo impide el reverso completo; 5B.4 rechaza sin bypass y por sí solo no elimina este bloqueo de uso real. Puede ser necesario el futuro reemplazo atómico (reverso + nueva recepción evaluados como una sola operación neta), fuera del diseño e implementación actuales; no se inventa una excepción v1. Antes de habilitar datos reales se necesita un procedimiento aprobado para ese caso o una restricción operativa expresamente aceptada. Una devolución real, lotes/FEFO y contabilidad conservan contratos propios posteriores.

El siguiente paso tras verificar 5B.4a es implementar el adaptador/historial en una tarea acotada, con datos sintéticos. Las rutas y el futuro reemplazo atómico quedan fuera de 5B.4a; este contrato no habilita datos reales.
