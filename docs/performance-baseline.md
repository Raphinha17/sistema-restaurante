# Línea base reproducible de rendimiento

Fecha: 27 de septiembre de 2026. Alcance: **estado actual del commit `a24124e1a197f1b0c74b792b1c5bbed54886aba0`**, sin cambios de lógica, consultas ni arquitectura. La auditoría de contexto está en [saas-audit.md](saas-audit.md). Todos los datos de esta medición se crearon en una instancia local descartable de PostgreSQL; no se conectó a ninguna base del usuario ni se probaron ataques de aislamiento entre restaurantes.

## Entorno y condiciones

| Elemento | Valor observado |
|---|---|
| Host | CachyOS Linux, kernel `7.2.6-1-cachyos`, x86_64, 12 CPU lógicas, 19 GiB RAM; sin otros contenedores en ejecución al inicio |
| Docker | 29.8.1; contenedores sin límite explícito de CPU/RAM; red bridge local y puertos enlazados a `127.0.0.1` |
| Build | Imagen `maven:3.9.6-eclipse-temurin-21` (`sha256:8d63d4c1902cb12d9e79a70671b18ebe26358cb592561af33ca1808f00d935cb`), JDK Temurin **21.0.3+9**; proyecto Spring Boot 3.2.4; `mvn clean package -DskipTests` del Dockerfile |
| Aplicación | Imagen `restaurante-baseline:head`, ID `sha256:3a72f545047f4f83d0f02a95dea6a979687c4df61d30619bdafccda396825fa3`, construida desde `git archive a24124e1a197f1b0c74b792b1c5bbed54886aba0`; `eclipse-temurin:21-jre-jammy`, JRE **21.0.12.1**, Thymeleaf con caché, un proceso Java/Tomcat, Hibernate 6.4.4 |
| Base | `postgres:15-alpine`, digest/ID `sha256:f7d23353e1b15400d22ebe31189f4d314b87a4c129cc400c8c2d8d4ca127bf81`, servidor PostgreSQL 15.19, base `restaurante_baseline`, `pg_stat_statements`, 18 tablas en `public`; cliente local `psql` 18.6 |
| Generador HTTP | Python 3.14.7 + `requests` 2.34.2, conexión loopback; 20 solicitudes secuenciales por flujo tras tres calentamientos; sin descarga de CSS/JS ni render de navegador |
| Datos principales | 2 usuarios iniciales, 2 categorías, 30 insumos con stock 1000, 30 productos, una receta por producto; luego 21 ventas de una unidad del producto 1, 21 movimientos y 21 detalles KDS; BD de 8.46 MB al final |

Las latencias son de extremo a extremo HTTP local (Spring, SQL, plantilla/JSON, transferencia loopback). `p95` usa rango más cercano: la muestra 19 de 20. No representan un restaurante real, red pública, terminal de baja potencia ni límites de un VPS. Los tiempos de inicio son del log/Actuator y no incluyen descarga o construcción de imágenes. El registro de ventas midió el `POST` sin seguir la redirección a `/pos`; el login midió el `POST` después de obtener el formulario y CSRF, también sin seguir redirección. Las rutas de lectura se midieron ya autenticadas.

## Reproducción desde una base vacía

Se utilizó un archivo limpio del commit para construir, porque el árbol de trabajo tenía cambios previos del usuario (incluidos `docker-compose.yml`, `docs/` y otros archivos). **No ejecutar el Compose existente para este experimento**: usa `.env` y un volumen persistente que podrían apuntar a datos ajenos. Se requieren Docker, `psql`, Python y `requests`; el script de medición usa solamente `127.0.0.1:18080` y la base `restaurante_baseline` en `127.0.0.1:15433`.

```bash
REPO_BASELINE="$(git rev-parse --show-toplevel)"
BASELINE_COMMIT='a24124e1a197f1b0c74b792b1c5bbed54886aba0'
BASELINE_TMP='/tmp/restaurante-baseline-20260927'
mkdir -p "$BASELINE_TMP/source"
git -C "$REPO_BASELINE" archive "$BASELINE_COMMIT" | tar -x -C "$BASELINE_TMP/source"
docker network create restaurant-baseline-net-20260927
docker run -d --rm --name restaurante-baseline-pg \
  --network restaurant-baseline-net-20260927 \
  -p 127.0.0.1:15433:5432 \
  -e POSTGRES_DB=restaurante_baseline -e POSTGRES_USER=baseline \
  -e POSTGRES_PASSWORD=baseline_local_only \
  postgres:15-alpine -c shared_preload_libraries=pg_stat_statements
until PGPASSWORD=baseline_local_only pg_isready -h 127.0.0.1 -p 15433 -U baseline; do sleep 1; done
PGPASSWORD=baseline_local_only psql -v ON_ERROR_STOP=1 -h 127.0.0.1 -p 15433 \
  -U baseline -d restaurante_baseline -c 'CREATE EXTENSION IF NOT EXISTS pg_stat_statements'
docker build -t restaurante-baseline:head "$BASELINE_TMP/source"
# La comprobación Maven sin saltar tests se hizo con la etapa de build:
docker build --target build -t restaurante-baseline-build:head "$BASELINE_TMP/source"
docker run --rm --entrypoint mvn restaurante-baseline-build:head test
```

Arrancar una vez con `update` **solo contra esta base vacía**. `spring.jpa.hibernate.ddl-auto`/`JPA_DDL_AUTO` por sí solos no llegan a la fábrica JPA manual; la propiedad explícita adicional es el único ajuste requerido para crear o validar el esquema sin modificar código:

```bash
start_baseline_app() {
  docker run -d --rm --name restaurante-baseline-app \
    --network restaurant-baseline-net-20260927 \
    -p 127.0.0.1:18080:8080 \
    -e DB_URL=jdbc:postgresql://restaurante-baseline-pg:5432/restaurante_baseline \
    -e DB_USER=baseline -e DB_PASSWORD=baseline_local_only \
    -e SUPERADMIN_PASSWORD=baseline_admin_only -e ADMIN_PASSWORD=baseline_admin_only \
    -e JPA_DDL_AUTO="$1" \
    -e SPRING_JPA_PROPERTIES_HIBERNATE_HBM2DDL_AUTO="$1" \
    -e THYMELEAF_CACHE=true -e PORT=8080 \
    -e UPLOAD_DIR=/tmp/restaurante-uploads \
    -e MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE=health,info,metrics \
    restaurante-baseline:head
}
start_baseline_app update
# Esperar a "Started RestauranteApplication" y a "Usuario Administrador creado" en docker logs.
docker logs restaurante-baseline-app
PGPASSWORD=baseline_local_only psql -h 127.0.0.1 -p 15433 -U baseline \
  -d restaurante_baseline -Atc "select count(*) from pg_tables where schemaname='public'"
# Resultado: 18. Cargar únicamente la muestra local:
PGPASSWORD=baseline_local_only psql -v ON_ERROR_STOP=1 -h 127.0.0.1 -p 15433 \
  -U baseline -d restaurante_baseline -f "$REPO_BASELINE/scripts/performance-fixture.sql"
docker stop restaurante-baseline-app
start_baseline_app validate
# Esperar otra vez a "Started RestauranteApplication" y a HTTP 200 en /login.
curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1:18080/login
cd "$REPO_BASELINE"
BASELINE_ADMIN_PASSWORD=baseline_admin_only PGPASSWORD=baseline_local_only \
  python scripts/performance-baseline.py
```

La credencial del ejemplo es exclusiva de estos contenedores descartables. En un entorno compartido conviene generarla localmente y no conservarla en comandos/historial. El endpoint `metrics` se expuso **solo durante la medición local** y sigue requiriendo sesión autenticada. El script actual se detiene si no encuentra el tamaño en `EXPECTED_CATALOG_SIZE` (30 por defecto, también permite 60) o si ya existen ventas; cada tamaño se mide desde BD vacía.

Este bloque SQL reproduce la ampliación usada en la comprobación histórica. Para repetir la campaña de Slice 4, iniciar una BD vacía para cada tamaño, aplicar migraciones, cargar `performance-fixture.sql`, y para el caso 60 ejecutar este bloque **antes** del benchmark. El script crea después las 21 ventas en la misma base. Invocaciones:

```bash
EXPECTED_CATALOG_SIZE=30 BASELINE_ADMIN_PASSWORD=... PGPASSWORD=... python scripts/performance-baseline.py
# En una BD nueva ya cargada con fixture + SQL que agrega las filas 31–60:
EXPECTED_CATALOG_SIZE=60 BASELINE_ADMIN_PASSWORD=... PGPASSWORD=... python scripts/performance-baseline.py
```

Para añadir los 30 insumos/productos/recetas al fixture de 30:

```sql
INSERT INTO insumo(nombre, unidad_medida, costo_unitario, stock_actual, stock_minimo, activo, categoria_id)
SELECT 'Insumo baseline '||n, 'unidad', 5, 1000, 10, true,
       (SELECT id FROM categoria WHERE nombre='Ingredientes baseline')
FROM generate_series(31,60) n;
INSERT INTO producto(nombre, precio_venta, puntos_otorgados, puntos_precio, activo, es_reventa, categoria_id)
SELECT 'Producto baseline '||n, 25, 0, 0, true, false,
       (SELECT id FROM categoria WHERE nombre='Bebidas baseline')
FROM generate_series(31,60) n;
INSERT INTO receta(cantidad, insumo_id, producto_id)
SELECT 1, i.id, p.id FROM generate_series(31,60) n
JOIN insumo i ON i.nombre='Insumo baseline '||n
JOIN producto p ON p.nombre='Producto baseline '||n;
```

Reiniciar `pg_stat_statements` antes de una solicitud autenticada por ruta, y consultar `sum(calls)` como lo hace el script. Las cifras de 60 se tomaron en la primera ejecución local, con 22 ventas tras una venta adicional para medir SQL; el cambio de una venta no explica el incremento lineal de las consultas por producto/insumo.

Comandos de observación sin instrumentación de la aplicación:

```bash
docker exec restaurante-baseline-app sh -c 'grep -E "VmRSS|VmHWM|VmSize|Threads" /proc/1/status; cat /sys/fs/cgroup/memory.current'
docker exec restaurante-baseline-pg sh -c 'grep -E "VmRSS|VmHWM|VmSize|Threads" /proc/1/status; cat /sys/fs/cgroup/memory.current'
docker stats --no-stream restaurante-baseline-app restaurante-baseline-pg
docker image inspect restaurante-baseline:head --format '{{.Size}}'
PGPASSWORD=baseline_local_only psql -h 127.0.0.1 -p 15433 -U baseline \
  -d restaurante_baseline -c 'select state,count(*) from pg_stat_activity where datname=current_database() group by state'
# CPU ociosa: dos lecturas de cpu.stat separadas 10 s; delta usage_usec / (10 s * 10 000) = % de un núcleo.
docker exec restaurante-baseline-app cat /sys/fs/cgroup/cpu.stat
sleep 10
docker exec restaurante-baseline-app cat /sys/fs/cgroup/cpu.stat
```

Para heap/GC/pool, autenticar una sesión y consultar `/actuator/metrics/jvm.memory.used?tag=area:heap`, `jvm.memory.committed?tag=area:heap`, `jvm.gc.pause`, `jvm.threads.live` y `hikaricp.connections.*`. Para contar SQL: `pg_stat_statements_reset()` → una solicitud autenticada → `sum(calls)` filtrado por `dbid`/`userid`, excluyendo las propias consultas a `pg_stat_statements`; [performance-baseline.py](../scripts/performance-baseline.py) contiene la consulta exacta. El total incluye `SET search_path`; la columna «datos» cuenta solo `SELECT/INSERT/UPDATE/DELETE`. El medidor no usó `hibernate.show_sql`, que añadiría E/S de logs y cambiaría las latencias.

## Arranque, conexión y flujo funcional

| Comprobación | Evidencia medida |
|---|---|
| Build limpio | `docker build` finalizó con `BUILD SUCCESS`; imagen desde el commit indicado, sin `.env`, `uploads` ni volumen del usuario |
| Pruebas Maven | `docker run --rm --entrypoint mvn restaurante-baseline-build:head test`: `BUILD SUCCESS`, **“No tests to run”**; no hay `src/test` |
| PostgreSQL | Hikari abrió conexión y se creó `pg_stat_statements`; 18 tablas generadas con la propiedad explícita `update` |
| Validación | Segundo arranque con `hibernate.hbm2ddl.auto=validate` alcanzó estado listo y `/login` 200 |
| Login | `admin` local recibió 302 a `/dashboard`; dashboard, catálogo, POS, KDS, inventario e IA respondieron 200 autenticados |
| Venta/POS | 21 `POST /pos/venta-multiple` crearon 21 ventas, 21 detalles y 21 movimientos; stock del insumo 1 bajó de 1000 a 979 |
| KDS | `/kds/api/datos` mostró 21 pendientes. En la primera ejecución se pasó un detalle a `LISTO`: la API pasó de 22 a 21 visibles, con 302 a `/kds` |
| Inicio | Arranques observados con `update`: 20.032 y 15.788 s; con `validate`: 16.531 y 16.591 s. Último `application.ready.time`: 16.986 s |

**Bloqueo de reproducción encontrado:** el primer arranque limpio con solo `JPA_DDL_AUTO=update` conectó a PostgreSQL y registró “Started” en 16.719 s, pero `DataInitializer` terminó con `relation "configuracion_sistema" does not exist`; había cero tablas y el contenedor salió con código 1. [MultiTenantConfig.java](../src/main/java/com/tuapp/restaurante/tenant/MultiTenantConfig.java) construye manualmente la fábrica Hibernate desde `jpaProperties.getProperties()` y no pasa el ajuste `spring.jpa.hibernate.ddl-auto` definido en [application.properties](../src/main/resources/application.properties). `SPRING_JPA_PROPERTIES_HIBERNATE_HBM2DDL_AUTO=update|validate` sí llega a Hibernate. No se corrigió el código porque la configuración explícita basta para esta línea base; la falta de migraciones versionadas sigue siendo una limitación de despliegue, especialmente con el `validate` del Compose.

## Recursos en reposo

Captura posterior a los 20 recorridos por ruta, con los contenedores sin carga HTTP durante 10 s. Las métricas de heap son una instantánea y pueden variar con GC; no equivalen al conjunto de objetos vivos. `VmSize` virtual no es RAM consumida.

| Métrica | Valor observado | Fuente / lectura correcta |
|---|---:|---|
| Java RSS proceso | 481,156 kB ≈ **470 MiB** | `/proc/1/status`; pico observado igual en esta captura; primera ejecución: 488,816 kB |
| Java memoria de contenedor | 451.7 MiB en `docker stats`; 475,451,392 B ≈ 453 MiB en cgroup | Incluye/corrige caché de forma distinta al RSS; no sumar a RSS |
| Heap usado / comprometido | 114,813,480 B ≈ **109.5 MiB** / 146,800,640 B = **140 MiB** | Actuator JVM; otra captura tras GC: ≈55 MiB usados |
| Heap máximo ergonómico | 5,196,742,654 B ≈ 4.84 GiB | Límite potencial elegido por JVM al ver RAM del host, **no reservado ni usado** |
| No heap usado | 161,676,304 B ≈ **154 MiB** | Actuator: clases, metaspace, código, etc. |
| Threads | 47 hilos del proceso Linux; `jvm.threads.live=24`, pico JVM 25 | `/proc` y Actuator tienen ámbitos distintos |
| JDBC/Hikari | 10 conexiones totales, 10 ociosas, 0 activas, 0 pendientes; máximo configurado/observado 10 | Actuator; PostgreSQL mostró 10 sesiones `idle` de la aplicación |
| GC | 7 pausas acumuladas, 77 ms totales, máximo 14 ms; métrica de asignación acumulada 469,762,048 B | Actuator, desde el arranque; **no** tasa en reposo |
| PostgreSQL RSS principal | 29,204 kB ≈ **28.5 MiB** | `/proc/1/status` del postmaster; existen procesos backend adicionales. La suma bruta de RSS de sus 16 procesos fue ≈221 MiB, **no memoria física exclusiva**, pues cuenta varias veces las páginas compartidas |
| PostgreSQL contenedor | 57.71 MiB de `docker stats`; `memory.current` 113,266,688 B ≈ 108 MiB | `docker stats` muestra working set, cgroup incluye caché/páginas compartidas. No sumar RSS de backends: duplica páginas compartidas |
| CPU ociosa | Java **0.432 %** de un núcleo; PostgreSQL **0.264 %** de un núcleo | Diferencia de `cpu.stat usage_usec`/10 s, sin solicitudes HTTP; una muestra, no promedio diario |
| Imágenes | App 513,816,116 B ≈ **490 MiB**; PostgreSQL 416,397,492 B ≈ **397 MiB** | `docker image inspect .Size`, tamaño descomprimido de imagen, no RAM ni transferencia de registro |

La mayor parte del footprint de la aplicación no está en el heap usado: JRE/JVM, metadatos JPA/Spring/Thymeleaf, clases compiladas, memoria nativa, stacks y heap comprometido contribuyen al RSS. En PostgreSQL, los diez backends abiertos por Hikari explican parte del consumo del contenedor; el conjunto de datos es diminuto. No se hizo perfil de asignaciones ni de CPU por método, por lo que no hay atribución causal más fina.

## Latencias y consultas por flujo

Segunda ejecución desde base nueva con 30 productos/insumos y 21 ventas, 20 muestras calientes por fila. SQL = llamadas registradas por `pg_stat_statements` de **una** solicitud adicional aislada; «datos» = DML/SELECT, «total» agrega también `SET search_path` u otros comandos. En las rutas de lectura, las consultas repetidas de [ConfiguracionService.java](../src/main/java/com/tuapp/restaurante/services/ConfiguracionService.java), seguridad e interceptor forman parte del costo real de la solicitud. Un valor diferente por ±1 puede depender del trabajo de fondo del pool.

| Flujo HTTP | p50 ms | p95 ms | SQL datos / total | Respuesta medida |
|---|---:|---:|---:|---:|
| Login `POST /login` | 74.38 | 77.99 | 1 / 2 | 302 |
| Dashboard `GET /dashboard` | 206.24 | 262.91 | 84 / 85 | 74,516 B |
| Catálogo `GET /productos` | 99.78 | 134.37 | 36 / 38 | 145,169 B |
| POS `GET /pos` | 61.33 | 84.08 | 66 / 68 | 134,220 B |
| Registrar venta `POST /pos/venta-multiple` | 39.09 | 57.52 | 11 / 13 | 302; una unidad, receta de un insumo |
| KDS `GET /kds` | 27.30 | 40.86 | 26 / 28 | 55,445 B |
| Sondeo KDS `GET /kds/api/datos` | 26.00 | 32.85 | 26 / 28 | 3,639 B |
| Inventario `GET /insumos` | 26.75 | 41.67 | 6 / 8 | 145,839 B |
| Predicción `GET /ia/compras` | 98.50 | 138.99 | 42 / 44 | 160,261 B |
| Predicción JSON `GET /ia/compras/api` | 68.88 | 89.27 | 42 / 44 | 19,127 B |

**Concurrencia pequeña:** cinco sesiones autenticadas independientes hicieron dos lecturas de `/kds/api/datos` por sesión en paralelo (10 solicitudes, cinco workers). Tiempo total de la ráfaga: 95.98 ms; latencia p50 34.03 ms y p95 46.37 ms. No hubo respuestas fallidas. Este caso solo prueba que una ráfaga pequeña de lectura funciona con la muestra local; no estima usuarios máximos ni throughput de producción. No se ejecutaron ventas concurrentes por el riesgo de carreras del inventario descrito en la auditoría.

## N+1 y cargas completas observadas

`pg_stat_statements` se reinició antes de cada petición. Las consultas normalizadas repetidas y el código señalan:

| Ruta | Evidencia con 30 entidades | Comprobación de escala a 60 | Lectura |
|---|---|---|---|
| `/productos` | 30 `SELECT ... FROM receta WHERE producto_id=?`; 36 consultas de datos | 66 consultas de datos (+30) | Una carga de recetas por producto durante render de catálogo ([ProductoController.java](../src/main/java/com/tuapp/restaurante/controllers/ProductoController.java), plantilla de productos) |
| `/pos` | 30 cargas de receta y 30 de insumo; 66 consultas de datos | 126 (+60) | El controlador recorre todos los productos y calcula disponibilidad por receta ([VentaController.java](../src/main/java/com/tuapp/restaurante/controllers/VentaController.java)); también transmite el catálogo entero |
| `/ia/compras` | 30 consultas de movimientos por `insumo_id`, 42 datos | 72 (+30) | `generarDiagnostico()` llama `analizarInsumo()` por cada insumo, que consulta sus movimientos ([PredictiveAnalysisService.java](../src/main/java/com/tuapp/restaurante/services/PredictiveAnalysisService.java)); carga también mermas/reservas globales |
| `/dashboard` | 84 datos con 21 ventas; 21 cargas de detalles, 30 búsquedas de movimientos por insumo, 8 consultas de ventas por día de semana | 114 (+30 insumos, mismos tickets) | Combina `findAll()` de ventas, ventanas de 7/30 días materializadas y diagnóstico predictivo en cada carga ([DashboardController.java](../src/main/java/com/tuapp/restaurante/controllers/DashboardController.java)); la muestra pequeña ya triplica el costo del POS |
| `/kds/api/datos` | 21 búsquedas de `Venta` para 21 detalles, 26 datos | 26 al aumentar solo productos/insumos | Crece con pendientes, no con tamaño de menú; el controlador trae todos los detalles pendientes en cada sondeo ([KdsController.java](../src/main/java/com/tuapp/restaurante/controllers/KdsController.java)). La plantilla sondea cada 10 s |

Estas son pruebas de crecimiento de **cantidad de consultas** en dos tamaños pequeños, no una curva validada de p95. No se activó `EXPLAIN ANALYZE` ni se probaron meses de ventas; tampoco se cuantificaron lecturas de disco, locks o transferencias por consulta. El producto 1 tuvo stock suficiente para todas las ventas. La venta medida ejecutó 11 operaciones SQL de datos, incluidas las inserciones de venta/detalle/movimiento y actualización de insumo; el controlador devolvió 302 y la fila de venta efectivamente se creó.

## Limitaciones, bloqueos y siguientes experimentos

- **Reproducción:** no hay migraciones versionadas ni pruebas automatizadas. El entorno Compose con `JPA_DDL_AUTO=validate` no puede inicializar una base vacía sin un paso de creación del esquema. La fábrica JPA manual ignora el ajuste habitual; se documentó la propiedad de arranque que sí funciona. No se modificó código para ocultar este problema.
- **Tamaño/datos:** fixture uniforme de 30/60 productos y una receta por producto; 21 ventas recientes, una categoría de cada tipo, sin clientes, mesas ocupadas, proveedores, reservas, gastos ni historial estacional. La IA actual es heurística local, sin proveedor externo. Las cifras miden software y SQL, no calidad predictiva.
- **Medición:** 20 repeticiones locales no bastan para SLO ni intervalos de confianza sólidos. El host de 12 CPU/19 GiB, caché caliente, conexiones persistentes y ausencia de TLS/proxy/red real reducen latencias frente a un VPS pequeño. Las respuestas HTML no incluyen carga de recursos de CDN ni tiempo de navegador. `pg_stat_statements` da conteos agregados normalizados, no traza transaccional perfecta.
- **Posibles errores no medidos:** ventas con varios renglones/recetas grandes, falta de stock, cierre de caja, archivos, meses de datos y dos cajeros vendiendo el mismo inventario. No se evaluó seguridad multi-tenant con datos reales ni se ejecutaron pruebas de explotación.
- **Oportunidades a experimentar después, sin implementar aún:** consultas agregadas/paginadas para dashboard; cargar recetas/insumos en lote para POS y catálogo; agregación por insumo para predicción; límite/paginación o cambio de sondeo de KDS; medición de Hikari antes de reducir pool; límite de heap/CPU del contenedor y arranque; índices solo a partir de planes `EXPLAIN (ANALYZE, BUFFERS)` con datos representativos. Priorizar por p95 real y costo de SQL, no por el lenguaje del runtime.
- **Comparación justa con Node/Go/otro:** primero obtener volumen y distribución reales por restaurante (tamaño de menú/recetas, tickets por día, pendientes KDS, concurrencia POS, ventanas predictivas), objetivos de latencia/disponibilidad y precio de hosting. Después ejecutar el **mismo contrato funcional**, esquema, SQL/índices, datos, autenticación, vistas/API equivalentes, límites de CPU/RAM, conexiones, TLS y carga mixta. Medir RSS estable y pico, heap/GC, CPU, I/O, p50/p95/p99, consultas, throughput y costo operativo durante horas, con reinicios/frío y picos. Separar el eventual adaptador de voz/LLM de este benchmark: hoy no existe un flujo telefónico ejecutable. Una reescritura que use consultas diferentes no aislaría el efecto del runtime.

### Cambios de la campaña original

En la primera campaña solo se añadieron este documento, [performance-fixture.sql](../scripts/performance-fixture.sql) y [performance-baseline.py](../scripts/performance-baseline.py); esa tabla inicial representa el baseline histórico de Slice 0. La campaña posterior de Slice 4 —documentada abajo— extendió el script para tamaños 30/60 y claves idempotentes únicas, y cambió las consultas de lectura productivas. Todos los contenedores/credenciales/fixtures siguieron siendo descartables. No se usaron datos reales ni se hizo commit.
