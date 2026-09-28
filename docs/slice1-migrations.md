# Slice 1 · Migraciones y recuperación

> Estado posterior: Slice 2 añade V2 (`deployment_identity`), retira la fábrica JPA manual y las cuentas con contraseña por defecto. Slice 3 añade V3 (`pos_sale_request` y restricciones). El inventario heredado y el baseline de esta página siguen describiendo **V1**; las pruebas actuales migran también a V2/V3. Consultar [slice3-invariants.md](slice3-invariants.md).

## Decisión y alcance

Spring Boot 3.2.4 gestiona Flyway **9.22.3**. `V1__legacy_schema.sql` contiene el DDL de las 18 tablas de negocio, 17 secuencias, claves e índices obtenido con `pg_dump --schema-only` de un PostgreSQL 15.19 descartable inicializado por el binario heredado (`a24124e1a197f1b0c74b792b1c5bbed54886aba0`, Hibernate 6.4.4). No contiene datos, cuentas ni secretos. El fixture independiente `src/test/resources/legacy-schema.sql` conserva el dump de esa instancia para ensayar el baseline. No editar V1 tras desplegarlo: crear V2 en un cambio posterior.

Flyway migra **solo `public`** antes de que JPA cree la fábrica de entidades. `MultiTenantConfig` fuerza `hibernate.hbm2ddl.auto=validate` porque la fábrica manual no recibe `spring.jpa.hibernate.ddl-auto` de Boot; Hibernate ya no crea ni modifica tablas. El inicializador de usuarios existente sigue ejecutándose después del arranque y no fue alterado. La versión esperada se registra en `public.flyway_schema_history`; en base nueva el registro V1 es `SQL`, en heredada aprobada es `BASELINE`.

La comparación estricta de `db/legacy-schema-manifest.sql` y `db/legacy-schema-manifest.txt` comprueba PostgreSQL 15, nombre exacto de BD, esquema `public` sin historial, codificación/collation, tablas/vistas/secuencias, columnas (orden, tipos, `NULL`, defaults), tipos públicos, constraints, índices, triggers, funciones y extensiones. Se excluye únicamente el propio historial Flyway cuando ya existe para comparar el resultado de V1. Un objeto o diferencia no inventariada bloquea el baseline; puede haber **falsos rechazos** por cambios legítimos en instalaciones históricas. No se fuerza `repair` ni se normaliza una BD desconocida. Se requiere revisar una copia y preparar una migración específica para cada diferencia confirmada.

## Arranque y baseline heredado

- BD vacía: iniciar la aplicación con acceso a esa BD. Flyway ejecuta V1 y, desde Slice 2, V2; Hibernate valida y el login queda disponible tras configurar identidad, uploads y credenciales de alta. No se necesita `update` ni SQL manual.
- BD existente sin historial: el arranque ordinario falla. `baselineOnMigrate=true`, incluso si llega como variable de entorno, también se rechaza.
- Para una instalación heredada: identificar su BD, hacer y **restaurar** una copia aislada de BD y archivos, revisar esquema y conteos/totales sobre esa copia y probar allí el arranque de baseline. Solo después, en una ventana de mantenimiento y con la copia ya validada, iniciar **una vez** con `VENTRO_LEGACY_BASELINE_REQUESTED=true` y `VENTRO_LEGACY_BASELINE_DATABASE=<nombre exacto>`. La app comprueba el catálogo V1 antes de invocar `flyway.baseline()`; si difiere, sale sin crear historial. Flyway aplica V2 después del baseline. Quitar ambas variables tras el primer éxito y reiniciar: Flyway debe reportar versiones 1 y 2 sin nuevas migraciones.
- El inventario está certificado para PostgreSQL 15 y el esquema de negocio en `public`. Esquemas de tenant, otras versiones mayores, objetos extra o diferencias de collation requieren investigación y plan específico. Este slice **no** migra esquemas de otros tenants ni cambia su resolución.

El verificador compara estructura, **no prueba la exactitud de datos históricos**, permisos de roles PostgreSQL, calidad financiera ni integridad de archivos externos. El operador debe reconciliar datos y revisar el backup antes de aprobar un entorno real. Slice 2 retiró las credenciales de respaldo heredadas y exige un alta explícita si la BD no tiene usuarios.

## Backup y restore mínimo ensayado

`./scripts/slice1-test.sh` usa únicamente una red y BD PostgreSQL 15 descartables (datos en `tmpfs`, sin volumen de BD persistente), datos sintéticos y un directorio temporal de archivos. El procedimiento es:

1. Detener escrituras; crear `pg_dump -Fc --no-owner --no-privileges` a un archivo temporal. Validar el archivo con `pg_restore -l` **antes** de publicarlo. Archivar el árbol de uploads con `tar`, listar el archivo y registrar hash. En operación real, cifrar y guardar fuera del host; definir retención y RPO/RTO por restaurante.
2. Destruir el contenedor de PostgreSQL y los archivos de prueba. Crear una BD limpia; restaurar con `pg_restore --no-owner --no-privileges` y extraer el tar en un directorio vacío con los permisos adecuados. El respaldo contiene también `flyway_schema_history` y los valores de secuencias.
3. Comparar hash de archivo, conteos del catálogo, suma de ventas y versión de Flyway. Arrancar el JAR con `validate`; verificar `/login` HTTP 200, login autenticado y acceso HTTP al archivo restaurado.

Los comandos exactos y las aserciones ejecutables están en `scripts/slice1-test.sh`. La prueba de restore no equivale a PITR, cifrado, backups remotos ni restauración selectiva de tenant.

## Verificación reproducible

```bash
./scripts/slice0-test.sh   # build limpio, suite de negocio sobre PostgreSQL real, repetición y smoke
./scripts/slice1-test.sh   # V1/V2 vacío, fixture heredado, rechazo, repetición y backup/restore
```

Ambos scripts copian solo `pom.xml`, `Dockerfile`, `.dockerignore` y `src/` a un staging temporal; no leen `.env`, Compose, volúmenes o credenciales existentes. El primero ejecuta `mvn clean verify` y `mvn test` en Java 21. El segundo construye el JAR con Java 21 y verifica arranque HTTP en cada estado. PostgreSQL no publica puerto. Los contenedores y la red se eliminan al salir; Docker puede conservar caché de construcción. El benchmark anterior en `docs/performance-baseline.md` describe el commit heredado, y `scripts/performance-baseline.py` permanece sin cambios.

**Resultado local, 27 de septiembre de 2026:** `slice0-test.sh` terminó con `BUILD SUCCESS`, **12 pruebas/0 fallas** en cada una de dos corridas y `/login` HTTP 200 con `validate`. La prueba adicional ejecutó una migración sintética que falla después de crear una tabla en un esquema temporal: PostgreSQL revirtió el DDL y Flyway pudo aplicar una versión corregida en el reintento. `slice1-test.sh` terminó correctamente: V1 desde vacío produjo el mismo inventario de 308 entradas que el esquema heredado; el arranque heredado sin aprobación y la opción insegura `baselineOnMigrate` fueron rechazados sin historial; la columna eliminada en el fixture incompatible también fue detectada sin historial; el fixture compatible se marcó `1:BASELINE` conservando datos y repitió sin crear una segunda versión. Después de destruir PostgreSQL y el árbol de uploads de prueba, `pg_restore`/`tar` recuperaron el catálogo, el total sintético de ventas, el archivo con el mismo SHA-256, el historial V1 y un login autenticado. No se halló una diferencia entre el esquema heredado sintético y V1; esto no demuestra compatibilidad de instalaciones reales no inspeccionadas.
