# Slice 5 · Decisiones de producto

Este documento registra decisiones aceptadas y preguntas todavía abiertas para Slice 5, incluidos los contratos numéricos y de autoridad del saldo aprobados para 5A. No prescribe endpoints ni una secuencia de implementación.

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
- FEFO ordena la salida física cuando hay lotes; no establece la valoración contable. Cada recepción conserva su costo real y, cuando se conoce el lote causante, su costo se mantiene como dato operativo. Los costos históricos desconocidos permanecen desconocidos. Por ahora no se adopta promedio ponderado, FIFO contable ni una valoración fiscal autoritativa. `Insumo.costoUnitario` permanece temporalmente por compatibilidad y no representa el costo histórico de cada recepción.

## Decisiones abiertas

- Autorización y momento operativo para activar `ACTIVO_5A`; `INVENTARIO_RECONCILIAR` solo autoriza la aprobación que lleva a `RECONCILIADO`.
- Política contable/fiscal de valoración, redondeo monetario y reportes de costo; FEFO físico y conservación del costo real no la resuelven.
- Referencia mínima de proveedor.
- Taxonomía fija o configurable de motivos.
- Conteo total frente a conteo cíclico.
- Ajustes manuales, motivos y auditoría.
- Entradas retroactivas y reversos o correcciones.
- Rendimiento, subrecetas y versionado de recetas; determinar si forman parte de Slice 5 o de un slice posterior.
