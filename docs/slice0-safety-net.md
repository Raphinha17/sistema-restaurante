# Slice 0 · Red de seguridad

> Estado posterior: Slice 2 añade identidad de despliegue y retira cuentas conocidas; Slice 3 corrige pagos, stock concurrente, puntos/crédito y cambio en caja. Los bugs y cifras de abajo describen el estado de Slice 0. La suite actual incluye las pruebas nuevas; consultar [slice3-invariants.md](slice3-invariants.md).

## Reproducción

Desde la raíz: `./scripts/slice0-test.sh`. Requiere Docker y `curl`; la primera ejecución descarga imágenes/dependencias. Copia **solo** `pom.xml`, `Dockerfile`, `.dockerignore` y `src/` a un directorio temporal. Crea una red Docker y PostgreSQL 15 sin publicar su puerto ni usar volúmenes persistentes; ejecuta Maven con JDK 21, desmonta todo al salir y no consulta `.env` ni `docker-compose.yml`. `application-slice0.properties` apunta únicamente al alias de red `ventro-slice0-pg` y a una base sintética `ventro_slice0`. Cada prueba trunca las 18 tablas y crea usuarios/datos sintéticos; el orden no afecta el resultado. El script repite la suite en la misma BD descartable, crea una imagen de la app y verifica `/login` tras arrancar con `validate`.

La suite de `src/test/java/com/tuapp/restaurante/Slice0IntegrationTest.java` usa `MockMvc` con filtros de Spring Security, servicios/repositorios reales y PostgreSQL real. El login se prueba con contraseña y sesión reales; las otras solicitudes inyectan usuarios de prueba por `spring-security-test`, cuyos nombres también existen en la BD. Las altas y efectos principales se comprueban mediante SQL. `MockMvc` evita la red del servidor durante cada caso, pero el smoke final sí arranca el JAR en Tomcat. No es una prueba de navegador ni de concurrencia.

Inventario de las 18 tablas de negocio: `asistencia`, `auditoria`, `categoria`, `clientes`, `configuracion_sistema`, `corte_caja`, `gastos`, `insumo`, `mesas`, `movimiento_inventario`, `producto`, `proveedor`, `receta`, `reservas`, `sub_receta`, `usuario`, `venta_detalles` y `ventas`. Desde Slice 1, Flyway crea estas tablas y añade `flyway_schema_history`; Slice 2 añade `deployment_identity`; Slice 3 añade `pos_sale_request`. La limpieza entre pruebas excluye las tablas de control y reinicia la tabla idempotente. La BD descartable recibe una cuenta ADMIN inicial con credenciales sintéticas explícitas; cada prueba trunca los datos de negocio y crea cuatro usuarios de prueba con roles `ADMIN`, `GERENTE`, `MESERO` y `COCINERO`. Los demás registros se crean dentro de cada caso y no salen del contenedor descartable.

Verificación local del 27 de septiembre de 2026: `mvn clean verify` en Java 21 terminó `BUILD SUCCESS` con **10 pruebas, 0 fallas**; la repetición `mvn test` sobre la misma BD descartable obtuvo **10 pruebas, 0 fallas**. La imagen construida desde la copia positiva arrancó con `hibernate.hbm2ddl.auto=validate` y `/login` devolvió HTTP 200. El script de rendimiento no se volvió a correr: no se cambió ningún archivo de `src/main`, ni `scripts/performance-baseline.py` o su fixture; la única dependencia nueva de `pom.xml` tiene alcance `test`.

| Área | Contrato cubierto |
|---|---|
| Auth/roles | login, contraseña incorrecta, CSRF, ADMIN/MESERO/COCINERO y accesos prohibidos |
| Catálogo | categorías por tipo, validación, alta de insumo/producto/receta, receta inválida |
| POS/pagos | efectivo, tarjeta, mixto, total/cambio, stock insuficiente y rollback |
| Split/puntos | dos ventas de una misma mesa, canje, acumulación y ausencia de cliente |
| Inventario/KDS | `SALIDA_VENTA`, cantidad descontada, detalle pendiente y cambio de estado |
| Sala/CRM | alta/duplicado de mesa, reservas, conflictos, estado de mesa, cliente/puntos |
| Caja/merma/IA | apertura/cierre, efectivo, merma válida/inválida y diagnóstico JSON básico |

## Comportamientos heredados detectados o confirmados antes de Slice 3

- `VentaService` registra una venta con `total > 0` y `montoEfectivo = montoTarjeta = 0`; no reconcilia pago con total.
- El split actual son **dos ventas**. La primera marca la mesa `SUCIA` aunque la segunda subcuenta todavía no se haya cobrado.
- `KdsController` acepta un texto de estado arbitrario; al no ser `PENDIENTE`/`PREPARANDO`, el detalle deja de aparecer en `/kds/api/datos`.
- `ReservaRepository.findConflictosMesa` solo considera `CONFIRMADA` y `EN_CURSO`: dos reservas `PENDIENTE` de la misma mesa/hora se guardan. Una confirmada sí bloquea una tercera.
- El cierre de caja suma `montoEfectivo` entregado, incluido el cambio. Una venta de $20 pagada con $25 genera $25 de efectivo para el corte y una diferencia de −$5 si se cuentan $120 sobre fondo inicial de $100.
- Los accesos prohibidos por rol devuelven HTTP 403 en las rutas probadas. El control de CSRF rechaza un POST de login sin token.
- `/ia/compras/api` queda accesible para `MESERO` por la regla general de usuario autenticado; esta ruta no tiene una restricción específica por rol.

Son aserciones de caracterización, **no** reglas de negocio deseadas. Resolverlas en slices posteriores con pruebas nuevas y una decisión explícita de producto. Esta red no cubre concurrencia, aislamiento multi-tenant, restauración, procesamiento de voz ni métricas de producción. El baseline de rendimiento anterior permanece en `docs/performance-baseline.md` y `scripts/performance-baseline.py`.
