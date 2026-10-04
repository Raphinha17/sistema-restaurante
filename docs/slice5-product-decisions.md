# Slice 5 · Decisiones de producto

Este documento registra decisiones aceptadas y preguntas todavía abiertas para Slice 5, incluidos los contratos numéricos y de autoridad del saldo aprobados para 5A. Fija el orden obligatorio de 5A.5 sin prescribir endpoints ni diseño interno.

## Decisiones aceptadas

- La recepción rápida será la primera pieza y deberá poder evolucionar posteriormente a compras completas.
- El conteo físico generará ajustes; nunca sobrescribirá silenciosamente las existencias.
- Los lotes serán configurables por ingrediente.
- La caducidad será configurable y requerida según el ingrediente.
- Cuando haya lotes, la rotación seguirá FEFO de forma lógica.
- Cada ingrediente tendrá una unidad base para recetas y podrá tener presentaciones o unidades de compra con conversiones.
- La merma requerirá cantidad y motivo. La nota y la foto serán opcionales.
- Los motivos iniciales de merma serán: caducidad, preparación, dañado, error de cocina, devolución, derrame y otro.
- Cada recepción registrará el costo real de compra.
- No se inventarán fechas de caducidad.
- Slice 5 priorizará la calidad y trazabilidad de los datos antes de entrenar modelos de ML.
- Las discrepancias de conteo físico no se clasificarán automáticamente como merma.
- El pronóstico de demanda se mantendrá separado del riesgo de merma o caducidad.
- En Slice 5 no se permite stock negativo: venta, producción, merma, reverso de recepción y ajustes no pueden dejar el saldo por debajo de cero. Una discrepancia física se registra mediante conteo/ajuste explícito; no hay excepción de administrador.
- El POS conserva el consumo de stock actual, atómico al confirmar la venta. Slice 5 no reserva stock; la reserva vinculada a `Pedido` se decidirá en Slice 6/8.
- Cada insumo tiene unidad base. Las unidades base iniciales normalizadas son **g** (masa), **ml** (volumen) y **unidad** (conteo). Las conversiones son multiplicativas, explícitas y solo dentro de la misma familia, nunca inferidas del texto; por ejemplo kg→g, L→ml y caja de 24→unidad. No se admiten conversiones con desplazamiento. Una presentación variable registra la cantidad real recibida y no un factor fijo ficticio.
- En 5A, cantidades y saldos en unidad base usan `NUMERIC(19,6)` / `BigDecimal` de escala 6; los factores de conversión usan `NUMERIC(24,12)`. Al adaptar un valor al formato persistente se usa `RoundingMode.UNNECESSARY`: se rechaza cualquier valor que no pueda representarse exactamente o exceda el rango. Factores y cantidades operativas deben ser mayores que cero cuando correspondan.
- Durante la transición, `stockActual` es el único saldo materializado autoritativo. En **PENDIENTE**, el flujo nuevo está deshabilitado. En **RECONCILIADO**, la unidad y el ancla están revisadas, pero `stockActual` continúa siendo autoritativo. En **ACTIVO_5A**, `stockActual` sigue siendo autoritativo y solo el servicio de inventario puede modificarlo; cada cambio confirma saldo y movimiento causal en la misma transacción. El punto de reconciliación no es otro saldo ni un movimiento de inventario.
- Existe el permiso conceptual `INVENTARIO_RECONCILIAR`. En la primera versión se asigna únicamente a los administradores existentes; la lógica de dominio debe comprobar el permiso sin dispersar comprobaciones de `ROLE_ADMIN`.
- Una clasificación **RECONCILIABLE** puede aprobarla un usuario activo con `INVENTARIO_RECONCILIAR`. Se registran revisor y procedencia; la evidencia adicional puede ser opcional.
- Una clasificación **ORIGEN_NO_VERIFICADO** requiere un usuario activo con `INVENTARIO_RECONCILIAR`, procedencia obligatoria y evidencia obligatoria no vacía. Son ejemplos válidos un conteo físico validado, un inventario inicial documentado, una factura o recepción histórica y un registro de migración. El sistema registra esa evidencia, sin certificar automáticamente su autenticidad.
- **DISCREPANCIA** y **REQUIERE_INTERVENCION** no se aprueban directamente. No hay doble aprobación en la primera versión. Aprobar una reconciliación solo permite `PENDIENTE` → `RECONCILIADO`; la activación `ACTIVO_5A` es un caso de uso independiente de 5A.5.
- Existe el permiso conceptual `INVENTARIO_ACTIVAR_5A`, distinto de `INVENTARIO_RECONCILIAR`. Inicialmente ambos se asignan solo a los administradores existentes; los casos de uso comprueban permisos sin dispersar comprobaciones directas de `ROLE_ADMIN`. Activar es una operación explícita, individual por insumo e idempotente; la única transición permitida es `RECONCILIADO` → `ACTIVO_5A`. No hay activación masiva automática ni doble aprobación.
- La aprobación de una reconciliación no garantiza su validez indefinida. Para activar se bloquea el insumo, se estabilizan y revalidan sus movimientos, se reconstruye la evidencia desde `reconciliacionActual` persistida y se vuelve a clasificar el estado actual; no se aceptan `S`, `M` o `D` enviados por el cliente. El ancla debe pertenecer al insumo, estar revisada, conservar evidencia V8 completa, unidad histórica igual a su unidad base y huella válida. Las anclas históricas V7 permanecen legibles, pero no habilitan activación hasta revisión mediante el mecanismo nuevo.
- Si el ancla aprobada era **RECONCILIABLE**, el recálculo debe seguir siendo **RECONCILIABLE**. Si era **ORIGEN_NO_VERIFICADO**, todos los movimientos actuales deben ser interpretables, ninguno puede quedar excluido o desconocido, la unidad debe seguir coincidiendo y el `delta_no_explicado` recalculado debe igualar exactamente el aprobado; si cambia, se requiere otra reconciliación y revisión. Cualquier efecto desconocido, discrepancia o incompatibilidad bloquea la activación.
- Activar no modifica `stockActual`, no crea `MovimientoInventario` y no cambia `unidadMedida` ni `costoUnitario`. En `ACTIVO_5A`, el servicio de inventario es el único dueño de los cambios futuros de saldo y movimiento. Antes de permitir esa transición se implementará el aplicador único, se hará compatible con `PENDIENTE`/`RECONCILIADO` sin alterar el comportamiento, se adaptarán Venta y Producción sin doble descuento y se demostrará paridad, bloqueos e idempotencia. Nunca podrá activarse un insumo mientras una ruta heredada pueda modificarlo fuera del aplicador.
- 5A.5 se desarrolla y verifica con datos sintéticos. Ningún insumo real se activa hasta revisar su unidad, movimientos y reconciliación en una copia o entorno expresamente aprobado; no se inventan unidades ni evidencia histórica.
- FEFO ordena la salida física cuando hay lotes; no establece la valoración contable. Cada recepción conserva su costo real y, cuando se conoce el lote causante, su costo se mantiene como dato operativo. Los costos históricos desconocidos permanecen desconocidos. Por ahora no se adopta promedio ponderado, FIFO contable ni una valoración fiscal autoritativa. `Insumo.costoUnitario` permanece temporalmente por compatibilidad y no representa el costo histórico de cada recepción.

## Contrato aceptado de recepción rápida 5B

- Solo opera sobre ACTIVO_5A, sin fallback legacy ni activación automática; stock por InventoryChangeApplier con ENTRADA causal.
- Cabecera y líneas confirman atómicamente; requestId + fingerprint durable y lineNo estable por recepción.
- Presentaciones por ingrediente, fijas/variables; conversiones explícitas a base, nunca por texto. Conservar cantidad comprada, cantidad base efectiva y snapshot histórico de conversión; variable requiere cantidad real, sin factor comercial ficticio.
- En v1, moneda única configurada por restaurante, sin FX/multimoneda. costoTotalReal obligatorio, positivo y escala monetaria 2 exacta, sin redondeo silencioso; sin sobrescribir automáticamente Insumo.costoUnitario. Proveedor y documento externo opcionales.
- Cantidades originales/base NUMERIC(19,6), factores NUMERIC(24,12) y RoundingMode.UNNECESSARY: valores no representables se rechazan.
- Presentación fija: cantidadBase = cantidadPresentaciones × factor exactamente. Presentación variable: cantidadBaseRecibida explícita en unidad base, sin factor ficticio; conserva además la cantidad comprada.
- Presentaciones ACTIVA/INACTIVA; una usada no se borra. Cambiar factor/familia/ingrediente/modo crea una nueva presentación; la línea conserva snapshot suficiente para histórico.
- Recepción confirmada inmutable. Correcciones/reversos fuera de 5B y requisito antes de recepción con datos reales.
- INVENTARIO_RECIBIR es un permiso conceptual, inicialmente ADMIN activo; sin comprobaciones de rol dispersas.
- Sin lotes, FEFO, vencimiento ni contabilidad avanzada en 5B; preparado para 5C. El [contrato 5B](slice5b-receipt-contract.md) distingue esquema propuesto, criterios de aceptación y pendientes. No autoriza implementación ni datos reales.

## Decisiones abiertas

- Política contable/fiscal de valoración y reportes de costo; FEFO físico y conservación del costo real no la resuelven. Para costoTotalReal de recepción 5B ya se decidió escala 2 exacta sin redondeo silencioso; no fija redondeos contables de otros flujos.
- Obligaciones de proveedor/documento para futuras compras completas; en 5B ambos son opcionales.
- Taxonomía fija o configurable de motivos.
- Conteo total frente a conteo cíclico.
- Ajustes manuales, motivos y auditoría.
- Entradas retroactivas y reversos o correcciones.
- Rendimiento, subrecetas y versionado de recetas; determinar si forman parte de Slice 5 o de un slice posterior.
