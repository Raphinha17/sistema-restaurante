# Slice 5B · Contrato de recepción rápida

**Estado:** alcance y decisiones numéricas/presentaciones aprobados; fundamento persistente [5B.1/V12](slice5b1-storage.md) y servicio interno [5B.2](slice5b2-receipt-service.md) implementados. [5B.3](slice5b3-operational-flow.md) añade catálogo/captura/historial web; sin autorización de datos reales. La documentación del servicio precisa los mecanismos ya ejecutables; las demás propuestas/decisiones pendientes conservan su carácter. Fuente de verdad para recepción 5B dentro del monolito Spring Boot / Java 21 / PostgreSQL. Contrato original: 4 de octubre de 2026; implementación 5B.2: 5 de octubre de 2026.

**Decidido** identifica el contrato solicitado y las invariantes heredadas de 5A. **Propuesto** identifica cómo representarlo técnicamente, sujeto a revisión antes de implementar. **Pendiente** identifica decisiones que este documento no resuelve. Referencias: [inventario](slice5-inventory-contract.md), [decisiones de producto](slice5-product-decisions.md), [plan 5A](slice5a-plan.md) y [checkpoint 5A](slice5a-checkpoint.md).

## 1. Objetivo y alcance decidido

Registrar mercancía efectivamente recibida, su cantidad comprada, cantidad base y costo total real, con trazabilidad hasta el movimiento que aumenta existencias. Es una recepción, no una orden de compra, factura contable, pago ni reconciliación del stock inicial.

- **Solo ACTIVO_5A:** todos los insumos de la recepción deben estar en ese estado al confirmar. PENDIENTE y RECONCILIADO se rechazan; no hay fallback legacy ni activación automática.
- Una recepción contiene cabecera y una o más líneas. Confirma todo o nada: cabecera, líneas, movimientos causales, identidad idempotente y saldos.
- `requestId` y fingerprint proporcionan idempotencia durable. Cada línea conserva su `lineNo` estable dentro de esa recepción.
- Las presentaciones pertenecen a un ingrediente. Las conversiones son explícitas a su unidad base, multiplicativas y dentro de la misma familia; jamás se infieren de nombres, etiquetas o `unidadMedida`.
- Se admiten presentaciones fijas y variables; se conserva cantidad comprada y cantidad base efectiva. Las líneas históricas guardan el snapshot de la conversión aplicada.
- Moneda única configurada por restaurante en v1; sin FX ni multimoneda. `costoTotalReal` es obligatorio y positivo por línea, escala monetaria 2, sin redondeo silencioso. Recepción no sobrescribe automáticamente `Insumo.costoUnitario` ni recalcula el costo legacy de producción.
- Proveedor y documento externo son opcionales. Su ausencia no bloquea 5B; no se inventa ninguno ni se impone un proveedor heredado del insumo.
- Permiso conceptual `INVENTARIO_RECIBIR`, inicialmente solo ADMIN activo. La asignación se centraliza en la frontera de permisos existente; los casos de uso no dispersan `ROLE_ADMIN`. Aprobar/activar no concede implícitamente permiso de recibir.
- Stock cambia únicamente mediante `InventoryChangeApplier`, tipo **ENTRADA**, con origen y referencia de recepción distinguibles. No se añade un tipo ficticio ni se registra una ENTRADA legacy paralela.
- Fuera de 5B: lotes, caducidad/vencimiento, FEFO, compras completas, contabilidad avanzada, ajustes manuales, reversos y activación automática. Su exclusión aquí no revoca el alcance posterior de Slice 5.

El contrato no autoriza operar datos reales: permanecen las condiciones del checkpoint 5A sobre revisión, recuperación, corrección manual y sustitución de anclas.

## 2. Cantidades y conversiones

### Presentación fija — decidido

`cantidadBaseEfectiva = cantidadComprada × factorBasePorPresentacion`.

El factor positivo declara explícitamente cuánta unidad base representa una presentación. Ejemplos: 2 kg × 1.000 g/kg = 2.000 g; 3 L × 1.000 ml/L = 3.000 ml; 2 cajas × 24 unidades/caja = 48 unidades. Una caja de ingrediente medido en masa pertenece a MASS por su contenido declarado, aunque la cantidad de cajas sea un conteo comercial. Ese conteo no permite convertir masa a COUNT.

### Presentación variable — decidido

Una etiqueta como «saco variable» no determina su contenido. Se registra `cantidadComprada` en la presentación comercial y se captura explícitamente `cantidadBaseRecibida`, **total de la línea en la unidad base del insumo**. No existe factor por envase ni factor de conversión ficticio.

Ejemplo: 2 sacos recibidos y 47.500 g reales: guardar `cantidadComprada = 2` y `cantidadBaseRecibida = 47500`; `cantidadBaseEfectiva = cantidadBaseRecibida`. No multiplicar nuevamente por los 2 sacos. El servidor valida unidad/rango/positividad de esa medición declarada; no certifica automáticamente su exactitud física. Esta decisión sustituye la propuesta previa de recibir una medición variable en kg y convertirla mediante otra regla.

**Política numérica decidida para 5B:** cantidades originales/compradas y base `NUMERIC(19,6)` / BigDecimal escala 6; factores de presentaciones fijas `NUMERIC(24,12)`. Adaptar con `RoundingMode.UNNECESSARY`; rechazar overflow, redondeo necesario y cantidades/factores no positivos. La conversión fija es exactamente `cantidadBase = cantidadPresentaciones × factor`, sin inferencia de texto ni cruce de familia. El servidor calcula la base fija; una cifra derivada enviada por cliente no es autoritativa. En VARIABLE se admite la cantidad base explícita como medición recibida, nunca un stock absoluto ni un factor implícito calculado a partir del envase.

### Ciclo de vida de presentaciones — decidido

- Estados **ACTIVA / INACTIVA**; únicamente ACTIVA es seleccionable para una nueva recepción.
- Una presentación usada no se borra, incluso si está INACTIVA; historial y referencia se conservan.
- Cambiar **factor, familia, ingrediente o modo FIJA/VARIABLE** crea una **nueva presentación con otro ID**; no se reescribe la regla de la existente ni se reutiliza su identidad. La anterior conserva su historia y puede pasar a INACTIVA.
- Cada línea guarda un snapshot suficiente: identidad/nombre de presentación, modo, ingrediente, familia/unidad base, cantidades originales/base y factor aplicado en FIJA; en VARIABLE consta la captura directa de base y ausencia de factor. Incluye la versión de cálculo usada.
- Un retry confirmado devuelve el hecho histórico aunque su presentación esté ahora INACTIVA; no consulta otra presentación para reinterpretarlo.

## 3. Esquema conceptual propuesto — sin DDL

Los nombres siguientes son candidatos; no crean tablas ni fijan todavía una migración. No se introduce tenancy compartida, otro saldo ni un ledger contable.

### `inventory_purchase_presentation`

Responsabilidad: regla explícita de compra por insumo; no representa mercancía ni saldo.

| Campo conceptual | Responsabilidad |
|---|---|
| `id`, `insumo_id` | Identidad y pertenencia al ingrediente. |
| `nombre` | Etiqueta comercial; no determina conversiones. |
| `tipo` | FIJA / VARIABLE. |
| `familia`, `unidad_base_codigo` | Familia y destino canónico g/ml/unidad compatibles con el insumo. |
| `unidad_compra_codigo` | Identificador explícito de presentación/origen; no interpretar texto libre. |
| `factor_base` | Positivo NUMERIC(24,12) para FIJA; NULL/ausente para VARIABLE, sin factor ficticio. |
| `estado`, actor/instante de registro | ACTIVA / INACTIVA y auditoría de la presentación. |

**Decidido:** modificación de factor/familia/ingrediente/modo significa nueva identidad, no nueva versión mutable del mismo ID. La representación física debe proteger esta regla y el no borrado de presentaciones usadas. **Propuesto:** implementar el catálogo sin motor universal de unidades ni tabla adicional de versiones de presentación. 5B.3 fija `INVENTARIO_GESTIONAR_PRESENTACIONES`, inicialmente ADMIN activo e independiente de `INVENTARIO_RECIBIR`; recibir permite consultar ACTIVA para captura sin gestión.

### `inventory_receipt`

Responsabilidad: identidad durable del acto completo recibido.

| Campo conceptual | Responsabilidad |
|---|---|
| `id`, `request_id` | ID persistido y UUID único por intento lógico, en el despliegue. |
| `command_fingerprint`, `fingerprint_version` | Huella canónica y versión de serialización. |
| `estado` | Propuesta mínima: CONFIRMADA; el hecho confirmado es inmutable. |
| `moneda` | Snapshot de la moneda única configurada por restaurante al confirmar; no selección de moneda por línea. |
| `actor_usuario_id`, `registrado_en` | Usuario autenticado autorizado y fecha del servidor. |
| `proveedor_id` opcional | Referencia al proveedor existente, si se aporta. |
| `documento_externo` opcional | Referencia informativa, no prueba automática de autenticidad ni clave idempotente. |

No guardar automáticamente un borrador, una recepción fallida o una cabecera parcial como hecho recibido. Proveedor no equivale a nueva gestión de proveedores. No añadir edición retroactiva de fechas. Moneda tomada de configuración confiable del restaurante, nunca inferida del proveedor. Si no está configurada, rechazar la nueva recepción con un error claro; no inventar una moneda por defecto.

### `inventory_receipt_line`

Responsabilidad: hecho histórico de cantidad/costo convertido y vinculado a su causa.

| Campo conceptual | Responsabilidad |
|---|---|
| `id`, `receipt_id`, `line_no` | Identidad persistida y número positivo único dentro de la recepción. |
| `insumo_id`, `presentation_id` | Pertenencia del ingrediente y presentación concreta usada. |
| `cantidad_comprada` | Cantidad original en presentación, positiva, NUMERIC(19,6). |
| `cantidad_base_recibida` | Para VARIABLE, cantidad positiva capturada explícitamente en base, NUMERIC(19,6), total de la línea. |
| `cantidad_base_efectiva` | NUMERIC(19,6): producto exacto para FIJA; cantidad base recibida para VARIABLE. No es un saldo. |
| snapshot de nombre/tipo/unidades/familia/factor/versión de cálculo | Regla aplicada, suficiente para reproducir la conversión sin leer la configuración actual. En VARIABLE, captura directa de base y factor ausente, sin inventar conversión. |
| `costo_total_real` | Costo real obligatorio, > 0, BigDecimal escala 2 exacta; moneda de cabecera, separado de costo unitario actual. |
| `operation_id`, vínculo al movimiento causal | Identidad y trazabilidad del único efecto de entrada de esa línea. |

**Restricciones propuestas:** `UNIQUE(request_id)` en cabecera; `UNIQUE(receipt_id, line_no)`; claves foráneas cabecera/insumo/presentación/movimiento; pertenencia presentación↔insumo reforzada relacionalmente; combinación FIJA/VARIABLE coherente, cantidades/factores positivos y familias/códigos válidos. Huella válida y versión de serialización obligatorias; estado de presentación ACTIVA/INACTIVA y factor ausente en VARIABLE. Cantidades originales/base respetan NUMERIC(19,6) y factores fijos NUMERIC(24,12). Una cabecera confirmada no puede carecer de líneas o tener efectos incompletos; la transacción/caso de uso garantiza esa relación y debe probarla en BD.

**Decidido:** recepción confirmada inmutable, incluidas cabecera y líneas; proteger contra UPDATE/DELETE de intención, snapshots, cantidades, moneda y costo. La baja de una presentación/proveedor/insumo no borra recepciones ni provoca cascada destructiva. No resolver invariantes entre tablas mediante CHECK que PostgreSQL no pueda garantizar. El mecanismo concreto de protección y los índices mínimos FK/identidad se revisarán con la implementación; índices adicionales requieren medición.

## 4. Estados e invariantes

**Decidido:** solo hay éxito total o rechazo sin efectos. Recibir no cambia el estado de inventario ni el ancla. Una mezcla con cualquier insumo no ACTIVO_5A aborta toda la recepción.

**Propuesto:** no existe ciclo de aprobación ni estados parciales. CONFIRMADA es el único estado persistido de 5B; preparación/validación sucede antes del commit y un fallo no es otra recepción. Cancelación/devolución/reverso necesita contrato propio; nunca editar cantidades de una CONFIRMADA para compensarla. No añadir BORRADOR/ANULADA/REVERTIDA sin requerimiento.

`lineNo` identifica la intención de línea, no la posición temporal en pantalla. Es único y estable para el mismo requestId, incluso al ordenar visualmente las líneas. No renumerar en retry, fusionar silenciosamente líneas ni identificar por producto: un mismo insumo puede aparecer en varias líneas con presentaciones/costos distintos. Este caso debe confirmarse atómicamente sin duplicar ningún efecto.

`stockActual` continúa siendo la única autoridad del saldo. La recepción conserva cantidades, no inventario paralelo; el saldo resultante del movimiento es auditoría. Costos/snapshots no se recalculan desde datos maestros modificados.

## 5. Idempotencia durable

**Decidido:** mismo requestId + misma intención devuelve la recepción confirmada original sin nuevas entradas; mismo requestId + intención diferente se rechaza. Sobrevive reinicio y pérdida de respuesta tras commit. Un nuevo requestId representa otro acto: el documento externo opcional no evita duplicados de negocio por sí mismo.

**Propuesto para canonicalización:** SHA-256 con serialización inequívoca y versionada, coherente con el patrón 5A. Ordenar líneas por `lineNo`; normalizar BigDecimal sin perder valor y opcionales con regla única; no concatenar texto ambiguamente. La intención incluye actor autenticado, proveedor/documento, lineNo, insumo, presentación, cantidad comprada, cantidad base explícita de VARIABLE, costo real y cualquier otro campo del comando que se decida admitir. La moneda del contexto original queda preservada en cabecera/huella. No incluir timestamps/IDs generados por el servidor ni el saldo corriente. No aceptar huella, actor ni factor enviados como autoridad. En FIJA no confiar en base derivada por cliente; en VARIABLE la base recibida es la medición explícita que se valida.

- Comparar el retry con la intención originalmente registrada; no reconstruirla leyendo la presentación **actual**. Una configuración posterior no cambia una recepción previa ni su resultado idempotente, incluida su moneda. Reconstruir el retry con el contexto original guardado, no con otra moneda configurada posteriormente.
- Resolver primero autorización actual y clave de operación. Para un retry ya confirmado, validar identidad/intención y devolver el resultado histórico; no exigir que la presentación siga seleccionable ni aplicar de nuevo el saldo. Esto no habilita una nueva recepción con una presentación INACTIVA.
- Implementado en 5B.2: `operationId` por línea es UUID v3 de `RECEPCION_RAPIDA|v1|requestId|lineNo`, distinto de los namespaces de Venta/Producción. El fingerprint del comando incluye insumoId y presentación. `causalOrigin = RECEPCION_RAPIDA`; referencia `receipt:<id>/line:<lineNo>`. Cada línea tiene exactamente una ENTRADA causal, no además un movimiento manual.
- La huella de recepción valida el comando completo; la huella existente del aplicador valida cada movimiento. No sustituir una por la otra.
- Dos solicitudes iguales concurrentes deben reconocer un solo commit; con payload distinto una gana y la otra obtiene conflicto. Serializar la clave en PostgreSQL y conservar UNIQUE durable. Si una transacción aborta por conflicto, no continuar consultando dentro de una transacción SQL abortada.
- Un rollback no consume la clave como recepción aceptada: mismo requestId/payload permite retry. Tras éxito, una nueva recepción recibe otro requestId; nunca generar uno nuevo solo por timeout.

## 6. Transacción y concurrencia

**Propuesto sobre las garantías decididas:** un caso de uso de recepción, una transacción PostgreSQL, sin `REQUIRES_NEW` para efectos o recibos.

1. Obtener actor del contexto confiable y exigir `INVENTARIO_RECIBIR` antes de cualquier efecto o devolución de un retry.
2. Validar estructura (cabecera, líneas, UUID, lineNo, cantidades/costos obligatorios); serializar requestId y resolver retry/conflicto.
3. Para un comando nuevo, estabilizar las presentaciones seleccionadas y adquirir locks de insumos en orden de ID. Revalidar ACTIVO_5A, unidad base, presentación ACTIVA y pertenencia bajo la misma transacción. Las nuevas presentaciones no activan el insumo.
4. Calcular conversiones fijas en servidor, validar la captura base variable y guardar snapshots exactos. Prevalidar acumulados para evitar overflow al recibir varias líneas del mismo insumo; no perder las líneas ni sus costos originales.
5. Persistir cabecera/líneas y aplicar ENTRADA mediante el aplicador; vincular movimientos y resultado. Respetar también el orden de reservas de claves causales del aplicador y su orden de locks, no solo ordenar el formulario. La forma concreta de coordinación debe probarse junto a Venta/Producción para evitar inversiones de locks.
6. Confirmar todo junto. Cualquier línea inválida, unidad incompatible, falta de permiso, overflow o fallo posterior al inventario revierte saldos, movimientos, cabecera, líneas y claves confirmadas.

Recepciones distintas sobre el mismo insumo se serializan y suman sin pérdida. Venta/Producción concurrentes usan los mismos locks y mantienen sus invariantes. Una fecha de documento externa no retrofecha el movimiento ni la hora de registro. Llamadas externas/archivos/proveedor no introducen una transacción distribuida.

## 7. Costos y errores

**Decidido:** moneda única configurada por restaurante en v1, sin FX ni multimoneda. `costoTotalReal` obligatorio y **positivo** en cada línea, BigDecimal **escala 2**, adaptación con `RoundingMode.UNNECESSARY`, sin redondeo silencioso. Cero, negativos y valores que necesitan redondeo se rechazan: 1,23 es válido; 1,235 no lo es. Ceros decimales adicionales que no cambian el valor pueden normalizarse exactamente. 5B.1 concreta la precisión total del costo como NUMERIC(19,2) equivalente mediante un dominio exacto, según [el esquema persistente](slice5b1-storage.md#precision-sin-redondeo-silencioso), sin relajar escala 2/positividad ni redondear. Cantidades/factores usan asimismo dominios con los rangos/escala aprobados para rechazar coerciones SQL silenciosas.

La moneda se conserva en la recepción histórica; el cliente no puede elegir otra por línea. No se inventa una moneda ni se implementan cambios/reexpresión de moneda del restaurante dentro de 5B. El costo declarado se guarda tal cual, no se reconstruye desde precio de lista/costoUnitario. No hay cálculo automático de impuestos, descuentos, prorrateos, promedio ponderado, FIFO contable ni valoración fiscal; esas capacidades siguen fuera de alcance. Proveedor/documento opcionales no implican autenticidad certificada ni unicidad comercial.

| Error a distinguir | Resultado esperado |
|---|---|
| Usuario sin permiso o inactivo | Rechazo autorizado, cero efectos; también en retry. |
| requestId ausente/malformado, sin líneas, lineNo repetido/inválido | Validación clara, cero efectos. |
| Misma clave con distinta intención | Conflicto idempotente, se conserva el resultado original. |
| Insumo no ACTIVO_5A | Rechazo de toda la recepción; no activar ni escribir legacy. |
| Presentación inexistente/INACTIVA o de otro ingrediente para comando nuevo | Conflicto/validación explícitos, no sustituir regla silenciosamente. |
| Familia incompatible, cantidad/factor inválido, cantidad base variable ausente, redondeo u overflow | Identificar línea y causa, rollback íntegro. |
| costoTotalReal ausente, cero/negativo o no representable exactamente con escala 2 | Validación de línea, rollback íntegro. |
| Moneda no configurada o intento de usar otra moneda | Validación clara, cero efectos; no fallback ni FX. |
| Timeout/respuesta perdida | Resultado desconocido para cliente: retry con la misma clave/intención; no duplicar. |
| Deadlock/fallo de BD | Abortada sin éxito parcial; retry seguro con la misma intención. No prometer retry automático universal. |

No se fijan endpoints ni códigos HTTP aquí. Cuando haya interfaz, debe distinguir validación/conflicto de fallo técnico sin mostrar SQL, hashes sensibles o detalles internos.

## 8. Preparación para 5C

La cabecera y lineNo estables permiten que 5C vincule lotes con una línea o distribuya su cantidad base entre varios lotes. Snapshot de conversión, costo real y causa deben mantenerse independientes de esa asignación. Se preserva el mismo saldo/aplicador e idempotencia al ampliar el contrato.

5B no crea lotes ficticios, fechas por defecto, columnas de lote como autoridad adicional ni FEFO incompleto. El stock recibido antes de 5C seguirá sin atribución a lote: su incorporación al rastreo requiere contrato explícito; no reconstruir lotes/caducidades desde recepción o saldo. Distribución de cantidades/costos entre lotes y tratamiento de stock sin lote siguen pendientes de 5C.

## 9. Criterios de aceptación de la futura implementación

Todas las pruebas usan PostgreSQL descartable y datos sintéticos; conservar gates 0/1 y `validate`.

1. Recepción válida de una y varias líneas: cabecera única, cantidades originales/base y costo reales preservados; cada línea enlaza una ENTRADA causal; suma de incrementos exacta. `costoUnitario`, unidad heredada, ancla y estado intactos.
2. Rechazo PENDIENTE/RECONCILIADO, incluso mezcla con ACTIVO_5A: ninguna fila nueva ni saldo cambiado; sin fallback/activación.
3. Fija kg→g, L→ml, caja 24→unidad; variable con cantidadBaseRecibida total explícita, sin factor: cálculos exactos y snapshots completos. No convertir por etiqueta.
4. Rechazo de unidad incompatible, cero/negativo, precisión excesiva, overflow, presentación de otro insumo, base variable ausente y costo ausente/cero/negativo/no representable a escala 2. Probar cantidades originales y base NUMERIC(19,6), factores NUMERIC(24,12), moneda única configurada y rechazo de otra moneda.
5. Mismo insumo en varias líneas: conserva lineNo/costos y aplica la suma una vez, sin duplicados. Reordenar las mismas líneas no cambia el fingerprint; cambiar cantidad, costo, presentación o lineNo sí representa distinta intención.
6. Retry secuencial, tras reinicio y tras pérdida de respuesta: misma recepción/movimientos/saldos; presentación sustituida por otra identidad o pasada a INACTIVA después no altera el resultado original.
7. Dos requests iguales concurrentes confirman una recepción; igual UUID con intención distinta produce conflicto; rollback seguido de retry permite éxito único.
8. Error en última línea o excepción después del aplicador: rollback total. Concurrencia recepción↔recepción/venta/producción no pierde saldo ni rompe operación mixta.
9. Permiso conceptual ADMIN activo: acepta; usuario inactivo u otro rol rechaza, incluyendo retries. Sin comprobaciones de rol dispersas.
10. Proveedor/documento ausentes funcionan; si se aportan, se conservan. No activar deduplicación automática por documento ni sobrescribir datos del insumo.
11. Recepción confirmada/cabecera/líneas inmutables; presentación usada no borrable; cambios de factor/familia/ingrediente/modo crean otro ID. Snapshot histórico reproducible sin configuración actual; claves/FK/constraints probadas directamente en PostgreSQL. Restore conserva cantidades, costos, cabeceras, líneas y recibos causales.
12. Nueva migración futura compatible con V1–V11, sin inventar recepciones históricas; BD vacía/legado arrancan con Flyway + `validate`. Gates Slice 0/1 y medición de SQL/locks con líneas repetidas/distintas; no prometer SLO sin resultados.

## 10. Cierre de decisiones y límites restantes

**Cerrado para 5B:** moneda única por restaurante en v1 sin FX; costo real obligatorio/positivo/escala 2 exacta; cantidades originales/base NUMERIC(19,6); factores NUMERIC(24,12); conversiones exactas con UNNECESSARY; presentaciones ACTIVA/INACTIVA, no borrado tras uso y nueva identidad al cambiar regla; fija por producto exacto, variable por captura explícita en base sin factor; recepción confirmada inmutable. Proveedor/documento opcionales ya estaban decididos.

El esquema persistente y sus protecciones están implementados en 5B.1; 5B.2 implementa el fingerprint canónico y coordinación con stock en el caso de uso interno. Guardar directamente el agregado de 5B.1 no demuestra efectos causales: el servicio verifica esa integridad antes de devolver un resultado aceptado. La autorización para administrar el catálogo está definida e implementada en [5B.3](slice5b3-operational-flow.md); no se deriva de INVENTARIO_RECIBIR.

**Correcciones/reversos quedan fuera de 5B y son requisito antes de recibir con datos reales.** Debe aprobarse y existir el procedimiento/caso de uso seguro correspondiente, preservando el hecho confirmado y su historia; no corregir mediante UPDATE/DELETE, stock SQL, entrada ficticia ni descuento negativo de una recepción. La sustitución de anclas obsoletas y las condiciones de revisión/recuperación del checkpoint 5A siguen vigentes. Entradas retroactivas y restantes decisiones 5C–5E tampoco se cierran aquí.

5B puede diseñarse y verificarse sobre datos sintéticos bajo este contrato; documentarlo no autoriza implementación ni recepción operativa real. Las obligaciones de proveedor/documento en futuras compras completas son una decisión aparte.
