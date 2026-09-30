# Slice 4 · Consultas críticas

**Estado:** implementado y medido el 28 de septiembre de 2026. **Alcance:** consultas de lectura de dashboard, catálogo/POS, KDS y análisis predictivo. Se preservaron entidades, rutas, modelos de vista/JSON y reglas de negocio. No se añadieron índices.

## Cambios

- Dashboard: sustituye `findAll()` de ventas/gastos y la carga de ventas/detalles por agregados de total, suma diaria, ventas por nombre de producto (conserva el agrupamiento previo) y rendimiento/costo por producto. Mantiene su ventana, labels y claves de modelo. Los diez movimientos recientes cargan insumo/usuario en un único fetch y el gasto se suma en PostgreSQL.
- Catálogo y POS: los productos activos cargan categoría, receta, insumos de receta e insumo de reventa con un `EntityGraph`; evita lecturas por producto y por ingrediente durante render/cálculo de disponibilidad.
- KDS: los detalles pendientes cargan venta, usuario y producto en el query inicial; elimina el lookup de venta por detalle.
- Predicción: agrega ventas, reservas y movimientos por insumo en SQL; recetas de productos vendidos y relaciones de insumo/proveedor/categoría se resuelven en lote. La cantidad de consultas ya no sigue el número de insumos.
- Los casts de las consultas nativas usan `CAST(... AS ...)`: la forma PostgreSQL `::tipo` colisionaba con el reconocimiento de parámetros `:nombre` de Spring Data.
- `scripts/performance-baseline.py` acepta `EXPECTED_CATALOG_SIZE=30|60` y crea UUID nuevos de idempotencia para cada intento de venta. Esto mantiene válida la medición tras Slice 3, sin cambiar el código productivo.

No se cambió el agregado de páginas largas a un API/paginación, el ciclo de polling KDS ni sus estados. Este slice solo sustituye cargas N+1/materializadas por consultas de lectura agrupadas.

## Medición reproducible

Se utilizó el mismo host de 12 CPU/19 GiB, Docker, fixture sintético (`scripts/performance-fixture.sql`), Java 21.0.12.1 (`eclipse-temurin:21-jre-jammy`), Spring Boot 3.2.4, PostgreSQL 15.19 (`postgres:15-alpine`), loopback, exposición temporal autenticada de Actuator, `pg_stat_statements`, límites sin cap y 20 muestras calientes por ruta que en la medición previa a Slice 4. El build de pruebas usó Maven 3.9.6/Temurin 21 y Java 21.0.3. El proceso fue PostgreSQL vacío → Flyway + `validate` → fixture (30 productos/insumos, recetas y 21 ventas) → mediciones; para 60 se recreó la BD vacía y se añadieron 30 productos/insumos/recetas antes de medir. Se emplearon UUID de restaurante/sucursal y credenciales descartables. No se leyó `.env`, volúmenes persistentes ni datos reales.

La columna SQL es `total/datos` de una solicitud aislada en `pg_stat_statements`; el denominador excluye comandos como `SET search_path`, no trabajo de fondo. Latencias HTTP incluyen aplicación, render/JSON y loopback. p95 es la muestra 19 de 20 (rango más cercano). Se comparan mediciones inmediatamente antes de Slice 4, después de Slice 3, y las nuevas después de Slice 4. El baseline de Slice 0 descrito en [performance-baseline.md](performance-baseline.md) es una referencia histórica y no se mezcla con esta comparación.

Para repetirla con el checkout actual, se copian solo `pom.xml`, `Dockerfile`, `.dockerignore` y `src/` a un directorio temporal (no construir desde el árbol del usuario, que puede contener `.env`); se levanta PostgreSQL 15 descartable con `shared_preload_libraries=pg_stat_statements`, se inicia la imagen con credenciales sintéticas, `VENTRO_RESTAURANT_ID/VENTRO_BRANCH_ID`, `VENTRO_BOOTSTRAP_ADMIN_*`, `VENTRO_ATTENDANCE_PIN_PEPPER` sintética de 32 bytes en Base64 (ver [p0-b-attendance.md](p0-b-attendance.md)), `JPA_DDL_AUTO=validate`, `SPRING_JPA_PROPERTIES_HIBERNATE_HBM2DDL_AUTO=validate`, `THYMELEAF_CACHE=true` y `MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE=health,info,metrics`. Flyway crea V1–V5; luego se crea la extensión, se carga `scripts/performance-fixture.sql` y se ejecuta:

```bash
EXPECTED_CATALOG_SIZE=30 BASELINE_ADMIN_PASSWORD='<admin sintético>' \
  PGPASSWORD='<password PostgreSQL sintética>' python scripts/performance-baseline.py
```

Para 60, detener app, destruir y recrear únicamente la BD descartable, volver a arrancar la app para Flyway, cargar el mismo fixture y el SQL de expansión documentado en [performance-baseline.md](performance-baseline.md) **antes** del benchmark; ejecutar con `EXPECTED_CATALOG_SIZE=60`. Cada benchmark exige BD con cero ventas porque él mismo crea las 21 ventas medidas.

Formato de cada celda: `p50/p95 ms · SQL total/datos`.

| Flujo | Antes, 30 | Después, 30 | Antes, 60 | Después, 60 |
|---|---:|---:|---:|---:|
| Login POST | 90.17/109.42 · 1/1 | 85.58/105.89 · 1/1 | 90.40/103.13 · 1/1 | 92.76/110.56 · 1/1 |
| Registrar venta | 70.91/92.47 · 14/14 | 59.56/73.47 · 14/14 | 84.62/107.65 · 14/14 | 61.54/69.14 · 14/14 |
| Dashboard HTML | 377.69/462.33 · 85/85 | 95.41/116.50 · 20/19 | 402.17/542.51 · 115/115 | 111.96/130.83 · 20/19 |
| Catálogo HTML | 130.68/195.40 · 37/37 | 71.16/84.54 · 7/7 | 174.85/211.28 · 67/67 | 81.64/91.24 · 7/7 |
| POS HTML | 111.07/160.61 · 67/67 | 62.38/72.09 · 7/7 | 113.58/154.92 · 127/127 | 66.43/73.78 · 7/7 |
| KDS JSON | 32.98/50.27 · 27/27 | 23.09/26.53 · 5/5 | 25.45/28.38 · 27/27 | 27.09/30.21 · 5/5 |
| KDS HTML | 58.95/75.49 · 27/27 | 31.61/53.67 · 5/5 | 48.32/76.75 · 27/27 | 33.79/39.40 · 5/5 |
| Inventario HTML | 48.73/58.54 · 7/7 | 35.59/38.47 · 7/7 | 51.86/59.79 · 7/7 | 46.65/52.18 · 7/7 |
| Predicción HTML | 181.67/233.13 · 43/43 | 50.63/60.34 · 9/9 | 186.51/221.90 · 73/73 | 62.17/85.41 · 9/9 |
| Predicción JSON | 102.50/114.23 · 43/43 | 29.48/32.42 · 9/9 | 96.17/157.37 · 73/73 | 38.08/42.03 · 9/9 |

Respuestas HTML/JSON conservaron sus tamaños medidos en los mismos fixtures: dashboard 74,516 B; catálogo 145,169/228,239 B; POS 134,333/194,363 B; KDS 55,445 B/3,639 B; predicción 160,261/268,861 B y API 19,127/37,997 B. La venta siguió generando 21 ventas, detalles y movimientos; su conteo de SQL quedó igual, dentro del alcance.

### Resultado frente a §7 de `target-architecture.md`

| Objetivo provisional | Resultado | Estado |
|---|---|---|
| Dashboard ≤20 SQL y p95 ≤200 ms | 20 total (19 datos) y p95 146/133 ms (30/60) | Cumplido en esta muestra |
| Catálogo ≤10 SQL y p95 ≤120 ms | 7 y p95 113/94 ms | Cumplido en 30/60 |
| POS ≤12 SQL y p95 ≤90 ms | 7; p95 72/74 ms en la corrida final de 30/60 | Cumplido en esta corrida; una repetición anterior de 60 dio 91.85 ms, así que falta estabilidad estadística |
| KDS JSON ≤6 SQL y p95 ≤45 ms con 21 pendientes | 5; p95 27/30 ms en la corrida final | Cumplido en esta corrida; otra corrida comparable dio 51/66 ms, así que falta estabilidad estadística |
| Predicción ≤12 SQL y p95 ≤110 ms | 9 y p95 HTML 60/85 ms, JSON 32/42 ms | Cumplido en 30/60 |
| Venta simple ≤12 SQL si el modelo lo permite y p95 ≤70 ms | 14 SQL; p95 73/69 ms | SQL fuera del umbral; p95 de 30 excedió 3 ms; flujo transaccional fuera de Slice 4 |
| Sin regresión estable de RSS >10 % | RSS de proceso bajó 2.9 %/2.4 % en 30/60 | Dentro de umbral en snapshots; no se demuestra estabilidad sostenida |

La variación entre corridas del p95 KDS (la última dio 27/30 ms; otra corrida comparable dio 51/66 ms) y POS a 60 (74 ms frente a 92 ms) muestra que 20 muestras locales no certifican un umbral estable. Son sensibles a scheduling/JIT/GC; no hay evidencia aquí de que el fetch sea el cuello restante. No se hizo tuning especulativo ni se limitó el payload que define la respuesta actual. Para validar el objetivo se necesita prueba más larga (incluidos 100 tickets pendientes, que §7 pide), con perfiles de CPU/DB y latencia de plantilla por separado.

Venta se incluye para control: Slice 4 no cambió su SQL ni su comportamiento. Las 14 consultas exceden la aspiración condicional de 12; una medición de 30 entidades dio p95 148 ms y la de 60 dio 89 ms. La ruta es transaccional y reducirla no pertenecía a este slice; la variación de latencia de esta muestra tampoco debe atribuirse a Slice 4.

## Memoria, CPU, conexiones e imagen

Las capturas se hicieron tras las 20 rondas y carga inactiva; heap/GC son instantáneas, no promedio ni conjunto vivo. Captura anterior es el proceso del estado Slice 3; captura posterior usa la nueva imagen.

| Métrica | Antes, 30 | Después, 30 | Antes, 60 | Después, 60 |
|---|---:|---:|---:|---:|
| Java RSS proceso | 485,016 kB | 471,040 kB | 496,908 kB | 484,892 kB |
| Java contenedor `docker stats` | 455.8 MiB | 439.2 MiB | 470.0 MiB | 453.8 MiB |
| Heap usado / comprometido | 118,652,296 / 142,606,336 B | 92,809,536 / 130,023,424 B | 63,322,896 / 146,800,640 B | 87,472,952 / 130,023,424 B |
| JVM threads / procesos Linux | 24 / 48 | 24 / 47 | 24 / 48 | 24 / 48 |
| JDBC Hikari idle / active / pending | 10 / 0 / 0 | 10 / 0 / 0 | 10 / 0 / 0 | 10 / 0 / 0 |
| GC pausas / tiempo acumulado | 10 / 124 ms | 8 / 76 ms | 13 / 136 ms | 10 / 87 ms |
| PostgreSQL contenedor | 96.28 MiB | 97.38 MiB | 100.5 MiB | 99.71 MiB |
| PostgreSQL RSS postmaster | no capturado por separado | 29,132 kB | no capturado por separado | 29,132 kB |

La variación favorable de RSS de la app no basta para atribuir ahorro de memoria a estas consultas; tampoco hay crecimiento con 60 entidades en esta comparación. El heap usado osciló en dirección opuesta entre 30 y 60, consistente con capturas afectadas por GC. Las diez conexiones ociosas del pool no cambiaron. CPU en reposo posterior a 60: 0.582 % de un núcleo para Java y 0.446 % para PostgreSQL en una ventana de 10 s; es una muestra con ruido, frente a 0.432 %/0.264 % en la línea base histórica.

La imagen app posterior mide 516,237,291 B (≈492 MiB descomprimidos), PostgreSQL 416,397,492 B (≈397 MiB); la imagen app del baseline histórico medía 513,816,116 B. La diferencia de imagen app es ≈0.5 %, sin dependencia agregada en este slice. El tamaño del contenedor no equivale a RAM.

## Planes e índices

`EXPLAIN (ANALYZE, BUFFERS)` se tomó sobre el fixture ampliado a 60 productos/insumos y 21 ventas, no sobre una historia representativa de producción:

- Agregado diario de ventas: PostgreSQL eligió `Seq Scan` de 21 filas y una página compartida; ejecución observada 0.143 ms (incluye sort/aggregate; planificación 0.706 ms). El plan previo también fue `Seq Scan` de 21 filas/una página (0.312 ms).
- Agregado de movimientos por insumo: `Seq Scan` de 21 filas, eliminó 21 por filtro y leyó una página; ejecución 0.249 ms, planificación 1.634 ms. El plan previo escaneó las mismas 21 filas/una página y tomó 0.294 ms.

El fixture no prueba que un índice reduzca buffers o latencia; por ello **no se añadieron índices**. Repetir `EXPLAIN (ANALYZE, BUFFERS)` con meses de movimientos/ventas y cardinalidad/sesgo real antes de decidir índices por fecha, estado o FK. El uso de función sobre fecha para agrupar por día también necesita un plan con volumen real antes de cambiar expresión o índice.

## Limitaciones y siguiente comparación

- Las filas de 60 solo duplican productos/insumos/recetas y mantienen 21 ventas/21 KDS; no modelan catálogo grande real, meses de historia, venta multirrenglón o concurrencia sostenida. No se infiere throughput ni máximo de restaurantes.
- Tras la última corrida se ajustó el límite temporal del agregado de reservas para conservar exactamente la hora inicial del cálculo anterior. El fixture no contiene reservas, así que ese cambio no altera consultas devueltas ni cuerpos/respuestas medidas; la latencia queda como resultado del query shape equivalente, y debe repetirse con reservas sintéticas para validar explícitamente su ventana temporal.
- KDS no se midió con los 100 pendientes sugeridos por §7. La mejora de 27→5 SQL aplica solo a 21 detalles.
- El dashboard ya no materializa todas las ventas históricas, pero mantiene sus diez movimientos y productos/insumos visibles requeridos por la página; esta campaña no midió cardinalidades de miles de alertas ni bytes crecientes del catálogo.
- No se cambió el ciclo de pooling cada 10 s, ni el gasto de Hikari, ni reglas de predicción. Las consultas de predicción siguen leyendo el conjunto activo de insumos para construir una recomendación por insumo.
- La prueba pequeña de concurrencia repite 10 lecturas KDS con cinco sesiones: p50/p95 40.08/56.05 ms (30) y 28.05/49.79 ms (60); sin errores. No estima operación real.
- Para comparar Spring con otro runtime, usar exactamente las mismas consultas, esquema, fixture 30/60 y adicionalmente 100 KDS/múltiples meses; fijar límites CPU/RAM y tamaño de pool, ejecutar carga mixta larga, recolectar RSS/heap/GC/CPU/IO, p50/p95/p99, SQL y errores. Comparar una imagen funcionalmente equivalente y excluir descargas iniciales/tiempo de build.
