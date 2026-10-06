# Slice 5 · Contrato técnico de inventario

**Estado:** contrato incremental; fundamento 5A implementado y verificado en [su checkpoint](slice5a-checkpoint.md). Recepción 5B tiene su [contrato acotado](slice5b-receipt-contract.md), [persistencia 5B.1/V12](slice5b1-storage.md) y [servicio interno 5B.2](slice5b2-receipt-service.md) atómico/idempotente; todavía sin endpoint/UI ni datos reales. El resto conserva sus propuestas y decisiones abiertas; este documento no autoriza siguientes tareas ni activar datos reales por sí solo. El core sigue en el monolito Spring Boot 3/Java 21 con PostgreSQL, un despliegue y una BD por restaurante. El alcance incremental y sus criterios de aceptación vienen de [arquitectura objetivo, Slice 5](target-architecture.md#8-secuencia-incremental-slices-ejecutables); las decisiones de producto aceptadas y abiertas están en [slice5-product-decisions.md](slice5-product-decisions.md). El [checkpoint previo](pre-slice5-readiness.md) describe la regresión disponible.

**Lectura normativa:** **Decidido** significa producto aprobado o invariante actual que debe preservarse. **Propuesto** es un contrato técnico candidato para desarrollar dentro del slice; requiere revisión antes de convertirlo en esquema o API. **Pendiente** necesita una decisión explícita de producto. Ninguna propuesta de este documento elige por sí sola un comportamiento de negocio pendiente. Los nombres siguientes son conceptos de dominio, no nombres de tablas, clases ni endpoints.

## 1. Objetivo del módulo

- **Decidido:** obtener saldos y movimientos de insumos trazables para operación y, después, análisis de demanda y riesgo de merma/caducidad. Slice 5 prioriza calidad de datos y capacidad de reconciliar existencias antes de entrenar ML; esos dos análisis tendrán objetivos y datos separados.
- **Decidido:** conservar los resultados actuales de venta, producción, inventario, caja y puntos mientras se introducen recepción, unidades, lotes, merma y conteos. Un conteo no equivale a una merma.
- **Decidido para ACTIVO_5A:** solo el servicio de inventario modifica `stockActual` y confirma cada cambio con su movimiento causal en la misma transacción PostgreSQL. POS y producción se adaptarán a esta frontera dentro del monolito; no se necesita un servicio externo ni un broker para este slice.

## 2. Alcance y frontera de Slice 5

| Estado | Alcance |
|---|---|
| **Decidido** | Primera operación de compra: **recepción rápida**, extensible a compras completas; cada recepción registra costo real. Unidad base por ingrediente y presentaciones de compra con conversiones. Lotes configurables por ingrediente; caducidad configurable y requerida según ingrediente; FEFO lógico cuando existan lotes. Merma con cantidad y motivo obligatorios, nota/foto opcionales. Conteo físico produce ajustes explícitos. |
| **Decidido: compatibilidad** | Mantener POS/Venta, `SALIDA_VENTA`, recetas, producción y movimientos ya existentes durante la transición. El POS consume stock atómicamente al confirmar venta; Slice 5 no reserva stock. No introducir aún el nuevo `Pedido`/`Venta` ni cambiar cuándo se cobra. Preservar idempotencia de venta y bloqueo de stock de Slice 3. La reserva de `Pedido` corresponde a Slice 6/8. |
| **Decidido para 5A** | `stockActual` sigue siendo el único saldo materializado autoritativo en todos los estados de transición; reconciliar no crea otro saldo. Al activar 5A, el servicio de inventario es su único escritor y cada cambio confirma saldo y movimiento causal juntos. |
| **Propuesto después de 5A** | Atribuir los movimientos y saldos conocidos por lote cuando se implemente su rastreo, sin duplicar la autoridad del saldo durante la transición. |
| **Fuera de alcance por ahora** | Compra completa, automatización de proveedor/factura, entrenamiento de ML, pedido telefónico, hosting compartido y reconstrucción ficticia de lotes o caducidades históricos. Rendimiento, subrecetas y versionado de recetas quedan sujetos a la decisión pendiente de alcance. |

## 3. Conceptos y responsabilidades

| Concepto | Estado y responsabilidad |
|---|---|
| **Insumo** | **Actual/decidido:** ingrediente o material con saldo, costo unitario y unidad de texto en el esquema actual. **Propuesto:** declarar una unidad base y las reglas de lote/caducidad por insumo; no inferir conversiones a partir de nombres como “kg” o “pieza”. |
| **Presentación de compra / conversión** | **Decidido:** conversión multiplicativa explícita y positiva a unidad base, nunca inferida del texto; familias masa, volumen y conteo, sin desplazamiento ni cruce de familia. Factor `NUMERIC(24,12)`. La presentación variable captura la cantidad real recibida, sin factor fijo ficticio. **Decidido para 5B:** conservar cantidad comprada, cantidad base efectiva y snapshot de la conversión aplicada; la variable captura cantidadBaseRecibida explícita, sin factor ficticio. Presentaciones ACTIVA/INACTIVA; usada no borrable; cambio de factor/familia/ingrediente/modo crea nueva presentación. |
| **Recepción rápida y renglón** | **Decidido para 5B:** cabecera + líneas atómicas, requestId/fingerprint durable y lineNo estable; cantidades originales/base NUMERIC(19,6), costoTotalReal obligatorio/positivo/escala 2 exacta, moneda única por restaurante y actor autorizado. Confirmada inmutable; correcciones/reversos fuera de 5B y requeridos antes de datos reales. Proveedor/documento externo opcionales. Solo ACTIVO_5A, ENTRADA causal mediante aplicador, sin fallback; [detalle y esquema propuesto](slice5b-receipt-contract.md). |
| **Lote** | **Decidido:** existe solo para insumos configurados para rastrearlo; la caducidad se captura o se exige según la configuración del insumo. **Propuesto:** identidad estable dentro del insumo/sucursal, cantidad disponible y fecha conocida cuando exista. No se generan fechas desconocidas. |
| **Saldo de inventario** | **Decidido para 5A:** `Insumo.stockActual` sigue siendo el único saldo materializado autoritativo, en `NUMERIC(19,6)` para cantidad en unidad base al activar 5A. Ningún efecto de venta, producción, merma, reverso de recepción o ajuste puede dejarlo negativo; sin excepción administrativa. El punto inicial de reconciliación es una referencia histórica, no otro saldo ni un movimiento. En 5C, los lotes rastreados deberán cuadrar con la parte atribuida del saldo. |
| **Movimiento** | **Actual:** `MovimientoInventario` registra insumo, actor, tipo, cantidad, fecha y comentario; `SALIDA_VENTA` y movimientos de producción se escriben por otros servicios. **Propuesto:** registro causal inmutable de una variación en unidad base, con referencia a su operación de origen y lote cuando corresponda. |
| **Merma** | **Decidido:** pérdida observada con cantidad positiva y motivo obligatorio; nota y foto opcionales. **Propuesto:** hecho de negocio que origina un movimiento de salida, conservando la evidencia y el motivo; no reutilizar un ajuste de conteo como merma. |
| **Conteo físico / discrepancia** | **Decidido:** lo observado físicamente se compara con saldo y genera ajuste visible; jamás sobrescribe el saldo en silencio. **Propuesto:** conservar medición, saldo de referencia, diferencia, autor y movimiento resultante. Conteo total/cíclico y resolución de conflictos durante el conteo: **pendientes**. |
| **Receta y producción** | **Actual:** receta/subreceta tienen cantidades sin una conversión versionada; producción consume insumos y acredita otro, recalculando su costo. **Propuesto:** adaptarlas a unidades base sin cambiar su resultado actual hasta resolver rendimiento, versionado y costo. |

`Proveedor` ya existe como entidad relacionada con `Insumo`. En **5B**, proveedor y documento externo son opcionales; esto no fija obligaciones de futuras compras completas.

**Estados conceptuales de transición 5A (decididos):**

| Estado | Autoridad y escritura |
|---|---|
| `PENDIENTE` | `stockActual` es autoritativo; el flujo nuevo está deshabilitado. |
| `RECONCILIADO` | Unidad y ancla revisadas; `stockActual` sigue siendo autoritativo. La revisión no cambia el saldo ni crea un movimiento. |
| `ACTIVO_5A` | `stockActual` sigue siendo el saldo materializado autoritativo; únicamente el servicio de inventario puede modificarlo y confirma saldo + movimiento causal en la misma transacción. |

**Aprobación de ancla, decidida para 5A:** requiere usuario activo con el permiso conceptual `INVENTARIO_RECONCILIAR`, inicialmente asignado solo a administradores existentes; el dominio comprueba el permiso sin depender de comprobaciones dispersas de `ROLE_ADMIN`. `RECONCILIABLE` exige revisor y procedencia y admite evidencia adicional opcional. `ORIGEN_NO_VERIFICADO` exige además evidencia no vacía, que se conserva sin certificación automática de autenticidad. `DISCREPANCIA` y `REQUIERE_INTERVENCION` no se aprueban directamente. No hay doble aprobación. Aprobar solo efectúa `PENDIENTE` → `RECONCILIADO`; activar `ACTIVO_5A` corresponde a un caso de uso distinto en 5A.5. Véanse los [criterios y ejemplos aprobados](slice5-product-decisions.md#decisiones-aceptadas).

**Activación 5A.5, decidida:** requiere `INVENTARIO_ACTIVAR_5A`, separado de `INVENTARIO_RECONCILIAR`; inicialmente ambos permisos pertenecen solo a administradores existentes y los casos de uso no dispersan comprobaciones de `ROLE_ADMIN`. Es una operación explícita, individual e idempotente, sin activación masiva automática ni doble aprobación. Solo admite `RECONCILIADO` → `ACTIVO_5A`; `PENDIENTE` no puede activarse. Antes de habilitarla, el aplicador único debe ser dueño de todas las futuras escrituras de saldo/movimiento, incluidas Venta y Producción; ninguna ruta heredada puede seguir modificando un insumo activo fuera de él.

**Revalidación al activar:** dentro de la operación se bloquea el insumo y se estabilizan sus movimientos. La evidencia tipada se reconstruye desde `reconciliacionActual` persistida (unidad histórica y punto inicial, si existe); el clasificador se ejecuta de nuevo contra el estado actual, sin confiar en `S/M/D` del cliente. Se verifica que el ancla pertenezca al mismo insumo, esté revisada, tenga evidencia V8 completa y huella válida, y que su unidad histórica coincida con la unidad base del insumo. Una ancla V7 sin esos datos sigue legible, pero requiere revisión mediante el mecanismo nuevo antes de poder activar. Si el ancla aprobada era `RECONCILIABLE`, el nuevo resultado debe seguir siéndolo. Si era `ORIGEN_NO_VERIFICADO`, todos los movimientos deben ser interpretables, ninguno excluido/desconocido, la unidad debe coincidir y `D` debe ser exactamente igual al delta aprobado. Un cambio de `D`, discrepancia o efecto desconocido exige investigar y, cuando corresponda, una nueva reconciliación/revisión; no se activa.

**Efecto de la transición:** cambia únicamente el estado de autoridad: no modifica `stockActual`, no crea movimiento y no altera `unidadMedida` ni `costoUnitario`. Desde `ACTIVO_5A` el aplicador de inventario confirma saldo y movimiento causal juntos. La activación se verifica solo con datos sintéticos; ningún insumo real se activa antes de revisar unidad, movimientos y reconciliación sobre una copia o entorno expresamente aprobado. No se inventa evidencia histórica. Véase el [orden de implementación 5A.5](slice5a-plan.md#k-descomposicion-de-5a5).

## 4. Modelo de movimientos

- **Decidido:** toda recepción y merma nueva, todo consumo por venta y todo ajuste de conteo deben dejar una causa distinguible. El movimiento de venta continúa siendo parte de la misma transacción e intento idempotente de venta. No reclasificar discrepancias como merma.
- **Propuesto:** expresar cada cambio nuevo como cantidad en unidad base y sentido de entrada/salida (o delta firmado equivalente), tipo causal, insumo, sucursal, lote si se rastrea, instante de registro, actor/origen y referencia estable a la operación que lo generó. La referencia permite demostrar que un reintento no aplicó dos veces el mismo efecto. Conservar cantidad y presentación originales cuando hubo conversión.
- **Propuesto:** tipos distinguibles para recepción, consumo de venta, producción (entrada/salida), merma y ajuste de conteo. Ajuste manual y reverso necesitarán reglas propias antes de habilitarse. Una corrección futura debe preservar el hecho anterior y explicar la diferencia, no editar silenciosamente el historial.
- **Compatibilidad actual:** `MovimientoInventario.cantidad` es positiva para `ENTRADA`, `SALIDA`, `MERMA`, `SALIDA_VENTA` y producción; `AJUSTE` puede ser firmado. El tipo, no solo el signo, determina su efecto. Las filas previas pueden carecer de referencia causal, lote, motivo formal o costo histórico. La migración no debe reinterpretarlas como hechos conocidos sin evidencia.

## 5. Invariantes y transacciones

| Estado | Contrato verificable |
|---|---|
| **Decidido** | Cantidades de recepción, consumo y merma válidas y positivas; merma con motivo; costo real capturado en cada recepción; fecha de caducidad requerida cuando así esté configurado el insumo y nunca inventada. El conteo genera un ajuste explícito, separado de merma. |
| **Decidido** | El saldo posterior nunca es negativo en Slice 5, incluso para reverso de recepción y ajuste; no existe override de administrador. Una discrepancia observada solo se registra como conteo/ajuste explícito. Cantidades/saldos base `NUMERIC(19,6)` y factores `NUMERIC(24,12)`; `BigDecimal` usa `RoundingMode.UNNECESSARY` al adaptar a persistencia y rechaza valores no representables o fuera de rango. Factores y cantidades operativas deben ser > 0 cuando correspondan. |
| **Actual a preservar** | Venta aceptada valida stock, bloquea insumos en orden estable y confirma saldo, movimientos y venta juntos; un error revierte todo. Reintentar el mismo cobro no duplica descuento ni movimiento. El formulario de edición de insumo no puede restablecer un saldo obsoleto. |
| **Decidido en `ACTIVO_5A`** | Solo el servicio de inventario confirma saldo y movimiento causal en una transacción; un fallo no deja un efecto parcial. **Propuesto para etapas posteriores:** balance por lote cuando exista rastreo. Dos operaciones concurrentes sobre el mismo saldo no deben perder cambios; los bloqueos siguen un orden estable. |
| **Propuesto** | La recepción y otros comandos reintentables tienen identidad de operación y la misma identidad no aplica dos veces un cambio. La suma histórica de movimientos reconciliados más un punto inicial explícito explica el saldo; una diferencia se señala para investigación, sin crear una recepción/merma ficticia. |
| **Pendiente** | Reserva de stock de futuros pedidos (Slice 6/8), cómo se asignan lotes sin caducidad conocida y reglas de reversos/entradas retroactivas. El consumo de venta actual permanece al confirmar la venta. |

## 6. Flujos

### 6.1 Recepción de mercancía

**Contrato acotado decidido para 5B:** [recepción rápida](slice5b-receipt-contract.md). Solo ACTIVO_5A, permiso INVENTARIO_RECIBIR inicialmente ADMIN activo, cabecera/líneas y efectos atómicos, idempotencia durable, snapshot de conversión y costoTotalReal positivo/escala 2 exacta por línea sin sobrescribir costoUnitario; moneda única por restaurante, sin FX. Cantidades originales/base NUMERIC(19,6), factor NUMERIC(24,12), UNNECESSARY. Fija por multiplicación exacta; variable por captura directa de base sin factor ficticio. Presentaciones ACTIVA/INACTIVA, usada no borrable y nueva identidad al cambiar regla; recepción confirmada inmutable. Correcciones/reversos fuera de 5B son requisito antes de recibir datos reales. Proveedor/documento opcionales. Sin lotes, vencimiento ni FEFO en 5B; los pasos generales siguientes abarcan etapas posteriores cuando esas capacidades existan.

1. **Decidido:** capturar insumo, cantidad en presentación/unidad de compra, costo real y datos de lote/caducidad exigidos por ese insumo. La recepción rápida debe poder ser referencia de una compra futura.
2. **Propuesto:** validar presentación/conversión vigente y obtener cantidad en unidad base sin redondeo silencioso; confirmar renglón, movimiento de entrada, lote si corresponde y nuevo saldo atómicamente. Conservar valores originales, actor y referencia causal.
3. **Pendiente para etapas correspondientes:** obligaciones de proveedor/documento en compras completas, entradas retroactivas y corrección/reverso; en 5B proveedor/documento son opcionales. Si la caducidad no es requerida y se desconoce, queda desconocida.

### 6.2 Consumo por venta

1. **Actual a preservar:** el POS calcula requerimientos por receta o insumo de reventa; al confirmar venta, descuenta el saldo con bloqueos y escribe `SALIDA_VENTA` en la misma transacción. Split sigue siendo ventas separadas; la clave idempotente evita un segundo consumo.
2. **Decidido:** para insumos con lotes confiables, el orden lógico de consumo es FEFO. Los movimientos deben permitir saber qué cantidad salió de cada lote, sin alterar precio, puntos ni caja.
3. **Propuesto:** resolver la asignación FEFO bajo el mismo bloqueo/transacción del consumo y comprobar que la suma asignada iguala el requerimiento en unidad base. **Pendiente:** criterio para lotes sin fecha conocida y stock no rastreado previo a lotes. La reserva de futuros pedidos se tratará en Slice 6/8; no anticiparla aquí.

### 6.3 Ajustes

1. **Decidido:** un ajuste cambia existencias de forma explícita; un conteo físico nunca sobrescribe el saldo. La discrepancia de conteo no se clasifica como merma.
2. **Propuesto:** registrar delta, saldo previo/posterior, causa, actor y referencia, en la misma transacción que el cambio. Diferenciar `AJUSTE_CONTEO` del `AJUSTE` heredado y de una merma real sin borrar registros anteriores.
3. **Pendiente:** si habrá ajustes manuales fuera del conteo, motivos exigidos, autorizaciones, efecto sobre lotes y forma de revertirlos.

### 6.4 Merma

1. **Decidido:** exigir cantidad y motivo. Los motivos iniciales son caducidad, preparación, dañado, error de cocina, devolución, derrame y otro; aún no se decide si la taxonomía será fija o configurable. Nota y foto son opcionales.
2. **Propuesto:** validar insumo/unidad y lote cuando se rastrea, registrar la evidencia y aplicar una salida causal atómica. No asumir que “otro” exige o no nota: **pendiente de política** junto con taxonomía fija/configurable. La foto, si existe, se guarda en el almacenamiento aislado del restaurante y se vincula al hecho.
3. **Decidido:** una merma que excede el saldo se rechaza; no hay excepción administrativa. **Pendiente:** reglas de motivo configurable, reverso y valoración contable de la pérdida.

### 6.5 Conteo físico

1. **Decidido:** capturar lo observado y generar un ajuste por la diferencia; no convertirla automáticamente en merma ni sobrescribir `stockActual` sin historial.
2. **Propuesto:** registrar alcance/instante del conteo, saldo de referencia, cantidad contada y delta. Al confirmar, bloquear y verificar el saldo para evitar que una venta concurrente sea anulada por una lectura vieja; si cambió, exigir un resultado explícito de conflicto/reconciliación en vez de aplicar una cifra obsoleta.
3. **Pendiente:** conteo total o cíclico, tratamiento de operaciones concurrentes durante el conteo, permisos, razones de ajuste y conteo por lote cuando haya rastreo.

## 7. Costos

- **Decidido:** cada recepción conserva su **costo real de compra**. FEFO ordena salida física de lotes, no valoración contable. Conservar como dato operativo el costo del lote de origen cuando se conozca; un costo histórico desconocido permanece desconocido. No adoptar aún promedio ponderado, FIFO contable ni valoración fiscal autoritativa.
- **Actual/compatibilidad:** `Insumo.costoUnitario` es mutable y producción lo recalcula; permanece temporalmente para contratos existentes, sin pretender que represente costos históricos de recepción o pérdida. El movimiento heredado no guarda costo de evento.
- **Propuesto:** separar el dato capturado de compra del costo usado para valoración/reportes y preservar el costo de origen junto con la conversión aplicada. Las salidas no modifican retrospectivamente el costo de recepciones previas.
- **Decidido para 5B:** moneda única configurada por restaurante en v1, sin FX/multimoneda; costoTotalReal > 0, BigDecimal escala 2 exacta con UNNECESSARY. **Pendiente para otros flujos:** valoración contable/fiscal (incluidos venta, merma y producción), sus redondeos/prorrateos y obligaciones de futuras compras completas.

## 8. Unidades y conversiones

- **Decidido:** cada insumo declara unidad base para receta y saldo: inicialmente **g** (masa), **ml** (volumen) o **unidad** (conteo). La conversión a esa unidad es multiplicativa, explícita, solo dentro de la misma familia y no inferida de `Insumo.unidadMedida` (texto libre); ejemplos kg→g, L→ml y caja de 24→unidad. Sin conversiones con desplazamiento. Una presentación variable registra la cantidad real recibida; no recibe un factor fijo inventado.
- **Decidido para 5B:** cantidades originales y base NUMERIC(19,6); factores NUMERIC(24,12); conversiones exactas con UNNECESSARY. Presentación fija: cantidadPresentaciones × factor; variable: cantidadBaseRecibida explícita sin factor ficticio.
- **Decidido para 5A:** cantidades y saldos base `NUMERIC(19,6)` / `BigDecimal` escala 6; factores `NUMERIC(24,12)`. Al adaptar al formato persistente se usa `RoundingMode.UNNECESSARY`; un producto no representable exactamente o fuera de rango se rechaza. Factor y cantidad operativa > 0 cuando corresponda. **Propuesto:** conservar cantidad/presentación originales y factor aplicado para auditoría. Las cantidades heredadas de recetas/subrecetas se interpretan solo tras reconciliar su unidad existente.
- **Pendiente fuera de la política numérica 5A:** cambios de unidad base después de existir movimientos, rendimiento de preparación y versionado de recetas. El esquema actual combina saldo/movimiento con escala 2 y receta/subreceta con escala 4; su adaptación puede detectar datos incompatibles y debe rechazarlos explícitamente, sin cambiar la escala aprobada por inferencia.

## 9. Auditoría e historial

- **Decidido:** recepción, merma y conteo deben dejar datos trazables; fotos/notas son opcionales solo donde el acuerdo lo indica. La información histórica desconocida no se completa con valores inventados. El despliegue y los uploads pertenecen a un solo restaurante.
- **Propuesto:** mostrar por insumo una línea temporal de movimientos con origen, actor, momento de registro, cantidad/unidad original y base, saldo resultante, motivo cuando aplica, lote y costo conocido cuando corresponda. Conservar relación con venta, recepción, producción, merma o conteo para distinguir causas. Separar fecha del hecho de fecha de registro si se autorizan entradas retroactivas.
- **Pendiente:** permisos y motivo exigido para ajustes manuales, política de reversos/retención de fotos y reglas para registrar hechos retroactivos. Un historial antiguo sin estos campos debe indicarse como incompleto, no presentarse como si hubiera sido capturado hoy.

## 10. Migraciones y verificación esperadas

- **Decidido/actual:** usar nuevas migraciones Flyway posteriores a V6; no editar V1–V6 ni usar Hibernate `update`. BD vacía y legado sintético deben arrancar con `validate`. Respaldar y ensayar restore de BD y archivos persistentes con fixtures descartables.
- **Propuesto:** expansión compatible primero, luego reconciliación/backfill verificable de saldos y movimientos heredados, activación gradual de escrituras/lecturas nuevas y retiro de compatibilidad solo después de pasar paridad. Conservar IDs, venta y movimientos históricos. El punto de reconciliación documenta un corte y su incertidumbre: **no** es saldo materializado adicional, movimiento, recepción ni merma inventada. No asignar lote, caducidad, proveedor ni costo real retroactivo sin evidencia.
- **Propuesto:** probar inventarios sin movimiento inicial, ajustes firmados, ventas y producción históricas, insumos con/sin lote, caducidad requerida/desconocida, conversiones, concurrencia, reintentos, rollback y restauración. Exigir la igualdad acordada entre saldo viejo y nuevo y explicar discrepancias antes de activar el nuevo cálculo. Ejecutar `slice0-test.sh`, `slice1-test.sh`, `slice2-test.sh` y la medición comparable de flujos afectados en PostgreSQL sintético.
- **Decidido para 5A.5:** autorización, transición, revalidación y orden de implementación constan arriba y en el [plan 5A](slice5a-plan.md#k-descomposicion-de-5a5). **Pendiente para 5C:** tratamiento de lotes iniciales. La aprobación de saldos históricos ambiguos conserva sus [criterios aceptados](slice5-product-decisions.md#decisiones-aceptadas).

## 11. Riesgos y límites

| Riesgo | Control propuesto o decisión requerida |
|---|---|
| Doble descuento o falta de movimiento al adaptar POS/producción | Un único caso de uso aplica saldo y movimiento dentro de la transacción existente; pruebas de reintento y dos ventas concurrentes. |
| Pérdida de cantidad al convertir escala 4 de receta hacia escala 2 de stock | Adaptar a `NUMERIC(19,6)` con `RoundingMode.UNNECESSARY`; rechazar incompatibilidades y probar límites con fixtures fraccionarios. |
| Saldo histórico no explicable por movimientos | Registrar diferencia de conciliación de forma explícita, sin inventar causa ni tocar el saldo en silencio; aprobación de la regla pendiente. |
| FEFO con caducidad ausente o stock previo sin lote | Mantener el dato como desconocido y decidir orden/consumo antes de activar asignación de lotes. |
| Costo real de compra confundido con `costoUnitario` mutable | Guardar costo recibido y conservar costo conocido de lote como dato operativo; `costoUnitario` solo compatibilidad. Producción actual lo modifica, por lo que requiere prueba de paridad. |
| Conteo simultáneo con venta o recepción | Detectar saldo cambiado y resolver según política aprobada; no sobrescribir el resultado concurrente. |
| Fotos de merma y datos auditables | Usar almacenamiento aislado, respaldo/restore y permisos actuales; acordar retención antes de prometer historial indefinido. |
| IA entrenada con causas mezcladas | Diferenciar ventas, merma real y ajustes de conteo; no llamar “riesgo de merma” a una simple discrepancia ni mezclarlo con pronóstico de demanda. |

## 12. Decisiones pendientes de aprobación

Estas preguntas provienen de [las decisiones de producto de Slice 5](slice5-product-decisions.md). Stock no negativo, consumo al confirmar venta, semántica multiplicativa y separación FEFO/costo ya están decididos. Antes de implementar un flujo dependiente, registrar la respuesta restante o excluirlo explícitamente:

1. Valoración contable/fiscal y reportes de costo; redondeos de otros flujos. El costoTotalReal de recepción 5B ya exige escala 2 exacta, sin redondeo silencioso.
2. Obligaciones de proveedor/documento para compras completas posteriores; en recepción rápida 5B ambos son opcionales.
3. Motivos de merma fijos o configurables, incluido el uso de “otro”.
4. Conteo total o cíclico y alcance por lote.
5. Ajustes manuales fuera de conteo: motivos, permisos y auditoría.
6. Entradas retroactivas y reversos/correcciones.
7. Rendimiento, subrecetas y versionado de recetas: dentro de Slice 5 o posterior.
8. Asignación de stock inicial o sin caducidad conocida a lotes futuros.

La implementación empieza por la porción cuyas decisiones estén cerradas. Los criterios de salida siguen siendo saldo reconciliado, merma nueva con motivo, lotes conocidos que cuadren y datos desconocidos que permanezcan desconocidos; el sistema debe seguir ejecutable entre cambios pequeños.
