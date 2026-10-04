# Slice 5A · Unidades base y reconciliación del inventario heredado

**Estado al 4 de octubre de 2026:** 5A implementado y verificado; cierre técnico y restricciones de activación real en [slice5a-checkpoint.md](slice5a-checkpoint.md). 5B no está iniciado. Las tareas siguientes conservan la planificación original.

**Origen del documento:** planificación de 5A anterior a su implementación; el estado vigente es el checkpoint enlazado arriba. Las decisiones aprobadas están en [decisiones de producto](slice5-product-decisions.md); el [contrato técnico de inventario](slice5-inventory-contract.md) define la frontera completa de Slice 5. La [arquitectura objetivo](target-architecture.md#8-secuencia-incremental-slices-ejecutables) y el [checkpoint previo](pre-slice5-readiness.md) son referencias históricas; sus listas de decisiones abiertas anteriores a este acuerdo deben leerse con la actualización de producto. Este plan no fija tablas, endpoints ni migraciones concretas.

**Etiquetas:** **Decidido** = contrato aprobado o invariante del sistema actual; **Propuesto** = diseño para revisión antes de implementarlo; **Pendiente** = decisión o evidencia necesaria. El monolito Spring Boot 3/Java 21 + PostgreSQL, Flyway y `validate` permanece.

## A. Objetivo de 5A

Introducir una unidad base explícita por insumo, conversiones de presentación verificables y un punto de reconciliación auditable para el stock heredado. Al terminar, el saldo operativo previo debe conservarse exactamente o quedar bloqueado para activación nueva con una discrepancia visible; nunca se fabrican entradas, mermas, costos ni lotes para explicar la historia. El POS y la producción siguen funcionando durante una expansión compatible.

5A **no** entrega todavía recepción rápida operativa, lotes/caducidad, FEFO, nueva merma ni conteos físicos. Su salida es una base de datos y pruebas sobre las que esos flujos puedan escribirse con causalidad fiable.

## B. Secuencia y límites de Slice 5

| Etapa | Resultado acotado | Dependencia |
|---|---|---|
| **5A · ahora, propuesto** | Unidad base, conversión explícita y reconciliación del stock existente; paridad de escrituras actuales. | Slices 0–4, decisiones aprobadas, fixture heredado. |
| **5B · después** | Recepción rápida con costo real y camino para enlazar compra completa. | 5A; decidir referencia mínima de proveedor y precisión final de costos. |
| **5C · después** | Lotes/caducidad configurables y asignación física FEFO. | 5B; decidir tratamiento del stock inicial sin lote y de fechas desconocidas. |
| **5D · después** | Merma nueva con cantidad, motivo y evidencia opcional. | 5A; coordinar lotes si 5C está activo y decidir taxonomía. |
| **5E · después** | Conteo físico y ajuste explícito, sin clasificar diferencia como merma. | 5A; decidir conteo total/cíclico, permisos y conflictos concurrentes. |

El orden 5C–5E puede revisarse por necesidad operativa; ninguna etapa anticipa el modelo `Pedido` ni reserva de stock. Cerrar 5A no equivale a declarar terminado Slice 5.

## C. Modelo de datos propuesto, sin SQL

- **Insumo:** conservar ID, `stockActual`, `stockMinimo`, `unidadMedida` y `costoUnitario` durante compatibilidad. Declarar unidad base normalizada **g** (masa), **ml** (volumen) o **unidad** (conteo), y uno de los estados conceptuales `PENDIENTE`, `RECONCILIADO`, `ACTIVO_5A`. `unidadMedida` es texto heredado informativo hasta validación humana: no se traduce automáticamente a kg, L o piezas. `costoUnitario` no se reinterpreta como costo histórico.
- **Presentación/conversión:** identificar insumo, unidad/presentación de origen, familia compatible, factor multiplicativo positivo `NUMERIC(24,12)` hacia la unidad base y vigencia/versionado de la regla aplicada. Ejemplos aprobados: kg→g, L→ml, caja de 24→unidad. Para presentación variable se captura la cantidad real recibida; una etiqueta comercial no se convierte en factor fijo supuesto. No hay conversiones con desplazamiento ni entre familias incompatibles.
- **Cantidades:** cantidades y saldos base `NUMERIC(19,6)` / `BigDecimal` escala 6. Al adaptar al formato persistente usar `RoundingMode.UNNECESSARY`; rechazar todo valor no representable exactamente o fuera de rango. Factores y cantidades operativas deben ser > 0 cuando corresponda. Los fixtures validarán el impacto sobre datos heredados, sin reabrir la escala aprobada ni redondear silenciosamente. Las cantidades actuales de recetas/subrecetas y movimientos solo adquieren semántica de unidad base tras validar su unidad heredada.
- **Punto inicial de reconciliación:** por insumo, registrar saldo observado en el corte, suma de efectos históricos interpretables, delta no explicado, fecha/corte, versión del cálculo, estado de clasificación, actor que revisó y evidencia/fuente. Es evidencia del ancla y su procedencia, **no** otro saldo materializado ni un movimiento de inventario (tampoco recepción, merma o ajuste ficticio). `stockActual` conserva la autoridad en toda la transición. Conservar el saldo original y los movimientos tal como están. La identidad de insumo/sucursal del despliegue actual se mantiene; no se rediseña tenancy.
- **Auditoría e idempotencia:** la operación de asignar unidad, aprobar un punto inicial o activar nueva escritura necesita identidad estable, actor, instante, valores previos/nuevos y resultado repetible. Proponer una clave de operación única para no duplicar reconciliaciones o conversiones aplicadas en reintentos; el mecanismo concreto se decide al implementar. Ninguna segunda representación puede descontar stock otra vez.
- **Restricciones esperadas:** unidad base obligatoria para insumos nuevos **al activar el flujo nuevo**; en filas heredadas puede permanecer sin resolver durante la expansión. Factor/cantidad operativa positivos cuando corresponda, familia compatible, precisión/rango aprobados, clave de operación única cuando se aplique y saldo resultante ≥ 0. Un estado de conciliación no debe certificar datos sin revisión. Las restricciones físicas se introducirán cuando los datos históricos lo permitan, sin alterar V1–V6.

**Autoridad decidida durante la transición:**

| Estado | Regla |
|---|---|
| `PENDIENTE` | `stockActual` es autoritativo; flujo nuevo deshabilitado. |
| `RECONCILIADO` | Unidad y ancla revisadas; `stockActual` sigue siendo autoritativo. El punto de reconciliación no modifica el saldo ni crea movimiento. |
| `ACTIVO_5A` | `stockActual` sigue siendo el saldo materializado autoritativo; solo el servicio de inventario puede modificarlo, confirmando saldo + movimiento causal en una transacción. |

## D. Migración compatible y recuperación

1. **Propuesto:** una migración Flyway posterior a V6 expande el esquema; Hibernate continúa en `validate`. No cambiar V1–V6, no usar `update`, no activar restricciones `NOT NULL` sobre legados sin clasificar. Una PostgreSQL vacía debe migrar y arrancar; un fixture heredado sintético debe conservar IDs, recetas, saldos, movimientos, ventas y costos tal como estaban.
2. Inventariar `unidadMedida`, escala y valores de stock/receta/movimiento por insumo en un entorno sintético o copia aprobada en una fase operativa posterior. **No inferir** unidades, factores, lotes, caducidades, proveedores, costos de recepción ni hechos causales a partir del texto o del saldo. Detectar y listar insumos no migrables automáticamente: unidad ambigua, familias mezcladas, fracciones fuera de escala, movimientos desconocidos, cantidades incoherentes o saldo negativo heredado.
3. En `PENDIENTE` el flujo nuevo está deshabilitado; en `RECONCILIADO` la unidad y el ancla ya están revisadas. En ambos, `stockActual` conserva la autoridad. Solo en `ACTIVO_5A` el servicio de inventario pasa a ser su único escritor. Las vistas antiguas leen ese mismo saldo; no hay segunda proyección autoritativa ni doble escritura que aplique dos veces una salida.
4. El saldo actual puede incluir stock inicial o ediciones que no aparecen como movimientos. La migración no exige falsamente `stockActual = suma(movimientos)` desde cero; registra el punto de corte y la incertidumbre. Ningún movimiento antiguo se modifica para forzar la igualdad.
5. Ensayar backup/restore de BD y archivos persistentes con fixtures descartables antes de activación. Antes de activar, puede deshabilitarse el nuevo camino y mantenerse la compatibilidad sin borrar campos suplementarios. Un insumo ya `ACTIVO_5A` no debe volver a una ruta legacy de escritura por simple cambio de configuración: cualquier reversión posterior a nuevos movimientos requiere procedimiento y prueba de paridad propios. No se promete una migración destructiva hacia atrás ni se borra historia nueva.

## E. Reconciliación por insumo

**Propuesto:** ejecutar por insumo bajo una vista consistente del punto de corte, con escrituras concurrentes detenidas o bloqueadas durante captura/activación. Registrar la versión del algoritmo y nunca actualizar el saldo por el mero cálculo.

1. Leer `S = stockActual` y sus atributos originales; leer todos los movimientos históricos de ese insumo hasta el corte. Si `S` es inválido o la unidad es ambigua, clasificar como **requiere intervención**.
2. Calcular `M = Σ efecto conocido` en la unidad heredada **solo si** la misma unidad es demostrable para ese insumo: `ENTRADA` y `ENTRADA_PRODUCCION` suman; `SALIDA`, `MERMA`, `SALIDA_VENTA` y `SALIDA_PRODUCCION` restan; `AJUSTE` aporta su cantidad firmada. Otros tipos, signo inesperado, cantidad inválida o unidad no demostrable se registran como **efecto desconocido**, no como cero. Conservar conteo e IDs de los movimientos que entraron en la suma y de los excluidos. Si existe un punto inicial fiable anterior, `M` abarca solo movimientos posteriores a ese punto; de otro modo abarca los conocidos hasta el corte.
3. Calcular `D = S − M` únicamente como **candidato matemático de saldo inicial/no explicado**. Si hay un punto inicial fiable previo `I`, verificar `I + M = S`; si no coincide, clasificar **discrepancia** y exigir investigación. Sin `I`, `D` no prueba que los movimientos sean completos ni que se recibió mercancía: clasificar **origen no verificado** y requerir aprobación explícita del ancla para pasar a `RECONCILIADO`. La activación posterior es independiente.
4. Caso sin movimientos: `M = 0`, pero `S > 0` es stock observado de origen desconocido, no recepción. `S = 0` tampoco demuestra historia completa. Con movimientos de efecto desconocido, no certificar reconciliación aunque una suma parcial coincida casualmente.
5. La intervención revisa unidad, presentaciones, recetas y evidencia del saldo. Puede aprobar un **punto inicial** marcado con su procedencia e incertidumbre, corregir datos mediante un flujo explícito aprobado posteriormente o posponer ese insumo. No crear recepción/merma ni lote/costo/caducidad retrospectivo. Registrar quién aceptó el corte. Si existe punto inicial fiable, comprobar `punto inicial + movimientos reconciliados posteriores = saldo actual` en la precisión aprobada antes de activar; si el origen sigue no verificado, aplicar la condición de delta idéntico definida para 5A.5, sin presentar `D` como causa demostrada.

**Decidido para aprobar:** usuario activo con permiso conceptual `INVENTARIO_RECONCILIAR`, asignado inicialmente solo a administradores existentes; el dominio comprueba ese permiso sin dispersar `ROLE_ADMIN`. `RECONCILIABLE` requiere revisor y procedencia, con evidencia adicional opcional. `ORIGEN_NO_VERIFICADO` requiere también evidencia no vacía; ejemplos y límite de autenticidad constan en [decisiones de producto](slice5-product-decisions.md#decisiones-aceptadas). `DISCREPANCIA` y `REQUIERE_INTERVENCION` no se aprueban directamente. No hay doble aprobación. La aprobación solo permite `PENDIENTE` → `RECONCILIADO`; 5A.5 activará `ACTIVO_5A` mediante otro caso de uso.

**Decidido para 5A.5:** `INVENTARIO_ACTIVAR_5A` es un permiso distinto de `INVENTARIO_RECONCILIAR`; inicialmente ambos se asignan solo a administradores existentes, sin comprobaciones directas de `ROLE_ADMIN` dispersas. Activar es un caso de uso explícito, individual e idempotente que solo permite `RECONCILIADO` → `ACTIVO_5A`, sin activación masiva ni doble aprobación. Debe ir después del aplicador único, la adaptación de Venta/Producción y las pruebas de paridad, bloqueos e idempotencia; véase [la descomposición](#k-descomposicion-de-5a5). Falta investigar volumen y distribución de unidades/deltas heredados. Un insumo no clasificado no debe bloquear el arranque de toda la aplicación, pero sí su entrada al flujo nuevo dependiente de unidad base.

## F. Paridad funcional que 5A debe conservar

- Venta simple, efectivo, tarjeta, mixto, split y canje conservan precio, ticket, caja y puntos actuales. Split continúa generando ventas separadas. Cobro monetario mantiene asociación al turno abierto.
- Al confirmar una venta, `SALIDA_VENTA`, saldo, venta y efectos de cliente/caja siguen en una transacción e intento idempotente. No reservar antes ni volver a consumir al crear la representación nueva. El stock se bloquea en orden estable como hoy.
- Producción sigue descontando entradas, acreditando salida y registrando sus movimientos según el comportamiento vigente. La introducción de unidades exige validar cada ingrediente y evitar pérdida de precisión; su `costoUnitario` mutable se conserva temporalmente por compatibilidad, sin conferirle autoridad histórica.
- Movimientos heredados, incluido `AJUSTE` firmado, permanecen legibles. El nuevo punto inicial no se cuenta como recepción ni como merma en reportes o análisis predictivo. No cambiar endpoints o UX de operación por esta fase.

## G. Concurrencia e invariantes de ejecución

- **Decidido:** venta, producción, merma, reverso de recepción y ajuste de Slice 5 no dejan saldo negativo; no existe override administrativo. En 5A se protegen los caminos actuales que toque la adaptación. Antes de aplicar, validar cantidad base exacta (`NUMERIC(19,6)`), factor `NUMERIC(24,12)`, rango, saldo suficiente y unidad conocida; `RoundingMode.UNNECESSARY` impide adaptar un valor inexacto. En `ACTIVO_5A` solo el servicio de inventario confirma o revierte saldo y movimiento juntos.
- **Propuesto:** adquirir bloqueos de insumos por ID estable antes de leer/calcular/aplicar varios saldos; si después existen lotes, definir orden adicional estable. Revisar producción, que hoy no sigue necesariamente el mismo patrón de bloqueo del POS, antes de compartir el nuevo aplicador. Una violación de precisión o un dato heredado incoherente aborta la operación sin efectos parciales.
- Un reintento de venta conserva el mismo resultado y una sola salida. La idempotencia nueva para conciliación/conversión se persiste junto con sus efectos. En un conflicto de activación o dos ajustes concurrentes, una operación espera y revalida o falla explícitamente; no se calcula desde un saldo obsoleto.
- La igualdad de control es `saldo al corte + suma de movimientos posteriores aplicables = saldo actual` por insumo (y por lote solo en 5C). Diferencias, movimientos sin unidad verificable y cantidades fuera de rango se exponen como excepciones auditables, nunca se corrigen automáticamente con un movimiento ficticio.

## H. Pruebas y criterios de aceptación de 5A

| Prueba con PostgreSQL descartable | Criterio |
|---|---|
| Unidad base/presentación | Insumo nuevo exige unidad al activar flujo; legado ambiguo queda pendiente; familias compatibles y conversiones exactas (kg→g, L→ml, caja de 24→unidad) funcionan. |
| Fracciones y límites | Factor/cantidad operativa cero o negativa, familia incompatible, overflow y producto no representable se rechazan con `RoundingMode.UNNECESSARY`; fixtures comparan escala 2 de stock/movimiento y escala 4 de receta con `NUMERIC(19,6)` y factor `NUMERIC(24,12)`. |
| Autoridad por estado | `PENDIENTE` deshabilita flujo nuevo; `RECONCILIADO` no crea saldo ni movimiento; `ACTIVO_5A` mantiene `stockActual` como único saldo autoritativo y obliga a que toda escritura pase por el servicio de inventario con movimiento causal en la misma transacción. |
| Reconciliación | Fixture con punto previo fiable cuadra; saldo sin punto previo queda no verificado; saldo con movimientos ausentes conserva procedencia desconocida; movimiento/tipo/unidad inválido y discrepancia bloquean aprobación sin alterar historial. Usuario activo con `INVENTARIO_RECONCILIAR` y procedencia para aprobaciones válidas; `ORIGEN_NO_VERIFICADO` exige evidencia no vacía, `RECONCILIABLE` admite evidencia adicional opcional. Repetición no duplica ancla y aprobar no activa `ACTIVO_5A`. |
| Activación 5A.5 | Permiso `INVENTARIO_ACTIVAR_5A`; solo `RECONCILIADO` → `ACTIVO_5A`, por insumo e idempotente. Bloqueo del insumo y estabilización de movimientos; evidencia reconstruida de ancla revisada con campos V8 completos, huella válida y unidad coincidente. Recalcular sin `S/M/D` del cliente: ancla `RECONCILIABLE` sigue `RECONCILIABLE`; ancla `ORIGEN_NO_VERIFICADO` conserva exactamente `D`, sin movimientos excluidos. Ancla V7 sin revisión nueva, cambio de delta, discrepancia y efecto desconocido bloquean. La activación no cambia saldo, movimientos, unidad heredada ni costo. |
| Paridad POS | Venta simple, efectivo/tarjeta/mixto, split, canje, puntos, caja y `SALIDA_VENTA` mantienen total/saldo y una sola salida por reintento; dos ventas simultáneas disputando stock no lo vuelven negativo. |
| Producción | Entradas/salidas y costo compatible permanecen; concurrencia con venta no pierde actualizaciones ni genera saldo negativo; falla de una línea revierte toda la producción. |
| Ciclo de vida | PostgreSQL vacía migra y arranca con `validate`; fixture legado V6 conserva IDs/historia; migración repetida es inocua; backup, destrucción del entorno, restore y arranque comprueban saldos y archivos sintéticos. |

**Gates existentes:** `./scripts/slice0-test.sh`, `./scripts/slice1-test.sh` y `./scripts/slice2-test.sh` completos y repetibles; añadir pruebas focalizadas de 5A a la suite. Repetir `scripts/performance-baseline.py` con 30 y 60 productos después de 5A **si** el nuevo acceso a unidades/reconciliación toca las lecturas o escrituras medidas; comparar SQL, p50/p95, RSS y conexiones con [Slice 4](slice4-critical-queries.md), sin atribuir al runtime diferencias del fixture. Si solo se expandió esquema y no hay camino crítico nuevo, registrar esa razón y diferir el benchmark hasta la activación.

## I. Fuera de 5A

Recepción rápida operativa y compras completas; proveedor obligatorio; lotes, caducidad y FEFO; merma nueva y fotos; conteos físicos y ajustes manuales nuevos; entradas retroactivas, reversos/correcciones de negocio; `Pedido`, reserva de stock y checkout nuevo; rendimiento, subrecetas y versionado de recetas; entrenamiento ML y cambios de IA/voz. Los movimientos actuales se mantienen por compatibilidad, sin presentar estos flujos pendientes como completados.

## J. Tareas pequeñas sugeridas para futura implementación

| Orden | Objetivo y módulos probables | Dependencia, aceptación y riesgo |
|---|---|---|
| 1 | Validar compatibilidad de la política numérica ya aprobada con fixtures; `Insumo`, `Receta`, `SubReceta`, `MovimientoInventario`, pruebas y V1–V6 como referencia de solo lectura. | Detectar y clasificar valores heredados no representables sin cambiarlos silenciosamente. Riesgo alto: fracciones actuales y overflow. |
| 2 | Expandir con Flyway >V6 y mapeos compatibles; migraciones, `models`, `repositories`. | Tarea 1. BD vacía y legado arrancan con `validate`; IDs/historia intactos. Riesgo medio: validación Hibernate y datos ambiguos. |
| 3 | Clasificador/reconciliación de solo lectura y revisión de ancla; servicio de inventario, repositorio, fixtures/reportes internos. | Tarea 2. Cada insumo se clasifica reproduciblemente sin alterar saldos; repetición auditable. Riesgo alto: historia incompleta. |
| 4 | 5A.5 en tareas ordenadas: aplicador único, compatibilidad, Venta, Producción, paridad y solo después activación individual. | Tareas 1–3 y aprobación del ancla; [detalle y criterios de cada tarea](#k-descomposicion-de-5a5). Riesgo alto: doble descuento o ruta legacy sobre un insumo activo. |
| 5 | Gate de recuperación/rendimiento y cierre de 5A; scripts 0/1/2, fixture legado, backup/restore, benchmark si aplica. | Tarea 4 completa. Suites repetidas, arranque, paridad y discrepancias documentadas; ninguna reversión de un insumo ya activo vuelve a escribir por una ruta legacy. Riesgo medio: reversión operativa y carga real no medida. |

Esta tabla conserva la planificación original de 5A, ya ejecutada mediante solicitudes específicas. No autoriza decisiones ni implementación de 5B–5E; consultar el checkpoint para los límites operativos.

## K. Descomposición de 5A.5

El orden siguiente es **decidido**; la forma concreta de implementar cada frontera permanece por diseñar. Solo se usan fixtures sintéticos. Ningún insumo real se activa hasta revisar unidad, movimientos y reconciliación sobre una copia o entorno expresamente aprobado; no se inventan unidades ni evidencia histórica.

| Tarea | Objetivo | Invariantes | Dependencias | Criterio de aceptación | Riesgo |
|---|---|---|---|---|---|
| 5A.5a | Diseñar e implementar un único aplicador de cambios de inventario dentro del monolito. | Un cambio futuro de saldo y su movimiento causal se confirman juntos; saldo no negativo; cantidad/unidad exactas; bloqueos en orden estable e idempotencia de la operación que lo invoca. | Política numérica 5A.1, esquema 5A.2 y comportamiento actual de saldo/movimientos. | Pruebas PostgreSQL muestran efecto único, rollback íntegro y ausencia de actualizaciones perdidas. | Crear una segunda autoridad del saldo o una transacción parcial. |
| 5A.5b | Hacer que el aplicador sirva a `PENDIENTE`/`RECONCILIADO` sin activar aún el flujo nuevo ni alterar los resultados actuales. | `stockActual` sigue siendo autoritativo; revisión no crea movimiento; ninguna escritura duplicada. | 5A.5a. | Fixtures heredados mantienen saldos, tipos de movimiento y comportamiento previo; ambos estados siguen sin activarse automáticamente. | Cambiar semántica de cantidades heredadas o descontar dos veces. |
| 5A.5c | Adaptar Venta para usar el aplicador una sola vez por efecto de venta. | Persisten atomicidad de venta, stock, puntos y caja; idempotencia, bloqueo y `SALIDA_VENTA` únicos; no hay doble descuento. | 5A.5b. | Pruebas de cobros válidos, split, reintento, rollback y ventas concurrentes mantienen paridad con el comportamiento actual. | Romper pagos o producir ventas sin movimiento/stock coherente. |
| 5A.5d | Adaptar Producción para usar el mismo aplicador en entradas y salidas. | Una producción confirma todos sus saldos y movimientos o ninguno; no deja stock negativo ni pierde cambios ante venta concurrente. | 5A.5c y reglas vigentes de Producción; no reinterpretar receta/subreceta sin evidencia. | Pruebas de entrada/salida, error intermedio y concurrencia con venta demuestran paridad. | Orden de bloqueos distinto, precisión o costo heredado alterado. |
| 5A.5e | Demostrar la exclusividad del aplicador antes de permitir cualquier activación. | Toda ruta capaz de modificar un insumo `ACTIVO_5A` usa el aplicador; locks, idempotencia y saldo/movimiento causal se mantienen. | 5A.5a–d. | Inventario de escritores y pruebas PostgreSQL de paridad, reintentos y concurrencia prueban que no queda ruta legacy de escritura sobre activos. | Un escritor omitido permitiría un `ACTIVO_5A` con saldo no trazable. |
| 5A.5f | Habilitar la activación individual con `INVENTARIO_ACTIVAR_5A`. | Solo `RECONCILIADO` → `ACTIVO_5A`, idempotente; bloquear insumo y estabilizar movimientos; reconstruir `Evidence` desde `reconciliacionActual` revisada, V8 completa, misma unidad y huella válida; recalcular sin `S/M/D` del cliente. Ancla `RECONCILIABLE` debe seguir siéndolo; ancla `ORIGEN_NO_VERIFICADO` exige todos los movimientos interpretables, ninguno excluido y `D` idéntico. No modificar stock, movimientos, `unidadMedida` ni `costoUnitario`. | 5A.5e, aprobación 5A.4 y permiso separado de `INVENTARIO_RECONCILIAR`. | Pruebas PostgreSQL aceptan una activación válida y su reintento; rechazan `PENDIENTE`, ancla V7 sin revisión nueva, unidad/huella inválida, discrepancia, efecto desconocido y cambio de `D`, sin efectos parciales. | Activar con evidencia obsoleta o mientras persiste una ruta legacy de escritura. |
