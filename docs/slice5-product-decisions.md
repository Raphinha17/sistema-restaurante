# Slice 5 · Decisiones de producto

Este documento registra decisiones de producto aceptadas y preguntas todavía abiertas para Slice 5. No define el diseño técnico ni prescribe tablas, endpoints o una secuencia de implementación.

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

## Decisiones abiertas

- Política de stock negativo.
- Momento exacto en que se reserva o consume el stock.
- Precisión decimal y semántica de las conversiones.
- Valoración contable del costo frente a la rotación física FEFO.
- Referencia mínima de proveedor.
- Taxonomía fija o configurable de motivos.
- Conteo total frente a conteo cíclico.
- Ajustes manuales, motivos y auditoría.
- Entradas retroactivas y reversos o correcciones.
- Rendimiento, subrecetas y versionado de recetas; determinar si forman parte de Slice 5 o de un slice posterior.
