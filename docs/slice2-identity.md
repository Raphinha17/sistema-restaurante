# Slice 2 · Identidad y aislamiento inicial

## Contrato de despliegue

Una instancia de Ventro sirve **un restaurante**. El operador le asigna una BD PostgreSQL, credenciales de esa BD, un directorio de uploads y dos UUID estables: `VENTRO_RESTAURANT_ID` y `VENTRO_BRANCH_ID`. Flyway aplica V1 y V2; V2 crea `deployment_identity` con una sola fila posible. Al arrancar, la aplicación vincula la BD vacía a los UUID configurados o comprueba que coincidan con los ya guardados. Una restauración con otros UUID falla, sin rebautizar datos. No hay selector de BD/esquema por petición, `search_path` controlado por header ni fallback a `public`. `Host`, `Forwarded`, `X-Tenant-ID` y parámetros no autorizan identidad; el proxy solo enruta a la instancia elegida por infraestructura. Se debe asignar un rol PostgreSQL con privilegios sobre la BD de esa instancia y no sobre otras BD de clientes.

La sucursal inicial existe por ahora solo como ID estable del despliegue. Los datos de negocio heredados no adquieren `branch_id` todavía; el modelo completo de sucursales y permisos por sucursal corresponde a otro slice. El `ROLE_SUPER_ADMIN` heredado, si ya está en la BD, sigue siendo un rol **local de restaurante**; no es un operador de plataforma ni se genera en una instalación nueva. La administración de plataforma tendrá identidad y entrada separadas cuando se construya.

Configuración requerida para una BD nueva:

```text
DB_URL=jdbc:postgresql://<host>:5432/<bd_del_restaurante>
DB_USER=<rol_de_esa_bd>
DB_PASSWORD=<secreto_externo>
VENTRO_RESTAURANT_ID=<uuid_estable>
VENTRO_BRANCH_ID=<uuid_estable>
UPLOAD_DIR=<ruta_absoluta_exclusiva_del_despliegue>
VENTRO_BOOTSTRAP_ADMIN_USERNAME=<usuario_nuevo>
VENTRO_BOOTSTRAP_ADMIN_PASSWORD=<secreto_unico_de_al_menos_16_caracteres>
```

Los dos valores `VENTRO_BOOTSTRAP_ADMIN_*` se necesitan únicamente si la BD no tiene usuarios. El alta crea una cuenta `ROLE_ADMIN` con BCrypt, una sola vez; en los reinicios con usuarios existentes ya no se requieren. Tras el primer arranque, retirar la contraseña de alta del entorno. Si no hay usuarios y faltan credenciales válidas, el arranque termina con error explícito. No hay contraseña conocida ni clave remember-me en el artefacto.

Si todos los usuarios existentes quedan inactivos, el arranque **no** crea otra cuenta: la recuperación administrativa deberá hacerse mediante un procedimiento operativo controlado sobre una copia/BD propia del restaurante. Este slice no añade una puerta de recuperación web.

`UPLOAD_DIR` apunta **directamente** al directorio servido bajo `/uploads/**`. Para una instalación antigua que guardaba fotos en `<antiguo UPLOAD_DIR>/public`, configurar el nuevo valor como esa ruta `public`; el `docker-compose.yml` incluido hace esto. No se mueve ni renombra ningún archivo. Las nuevas fotos se escriben en esa misma raíz. Para dos restaurantes, usar volúmenes/rutas independientes y hacer backup/restore por despliegue.

Con Compose, usar un `COMPOSE_PROJECT_NAME` distinto por restaurante, `PORT` y `DB_HOST_PORT` distintos si comparten host, y establecer `UPLOADS_HOST_DIR` a una ruta absoluta exclusiva. Los nombres de contenedor ya no son fijos; el puerto PostgreSQL conserva su publicación solo en loopback y puede variar con `DB_HOST_PORT`. Los scripts de prueba no utilizan Compose ni leen `.env`.

## Sesiones y permisos

El login busca usuarios solo en la BD de la instancia. En cada petición autenticada, `ActiveUserFilter` comprueba que el usuario siga activo y conserve el rol de la sesión; si no, invalida la sesión y redirige al login. Logout invalida la sesión. El remember-me de 30 días se **desactiva**: su token stateless anterior no podía revocarse de forma fiable al salir y su clave estaba incluida en el código. El formulario ya no ofrece esa opción; las cookies antiguas no autentican. Permanecen BCrypt, CSRF y la matriz de rutas heredada. La revalidación añade una consulta de usuario por petición autenticada; medir su costo antes de cambiarla, sin optimizarla en este slice.

## Verificación descartable

```bash
./scripts/slice0-test.sh
./scripts/slice1-test.sh
./scripts/slice2-test.sh
```

Los scripts copian solo `pom.xml`, `Dockerfile`, `.dockerignore` y `src/` a staging temporal, usan PostgreSQL 15 en `tmpfs` con datos sintéticos y limpian contenedores/redes. No leen `.env`, Compose, datos ni credenciales reales. Slice 0 repite la suite con migración y `validate`; Slice 1 prueba V1/V2, baseline heredado compatible/incompatible y backup/restore de BD y uploads; Slice 2 crea dos apps y dos PostgreSQL separados, prueba login cruzado, IDs ajenos, `Host`/headers/parámetros, archivos y errores explícitos de configuración.

**Resultado local (27 de septiembre de 2026):** `slice0-test.sh` pasó build limpio, 15 pruebas sin fallas en cada una de dos corridas y `/login` HTTP 200 del JAR. `slice1-test.sh` pasó V1/V2 desde vacío, baseline V1 sintético compatible, rechazo incompatible, repetición y backup → destrucción → restore de BD y archivo. `slice2-test.sh` pasó A/B con BD y credenciales PostgreSQL distintas (la credencial de A fue rechazada por B), usuarios y catálogos distintos, rechazo de login/sesión/ID ajenos, manipulación de `Host`/headers/parámetros sin cambio de datos, uploads aislados y rechazo antes de iniciar Tomcat al faltar el secreto inicial o no coincidir identidad y BD. `docker compose config --quiet` pasó sobre una copia temporal con `.env` y valores enteramente sintéticos. No se ensayaron datos reales ni se volvió a medir rendimiento.

## Límites y comportamiento heredado

La barrera inicial es el **despliegue app + BD + archivos**. No hay hosting compartido, RLS, schema-per-tenant ni identidad global de plataforma. La configuración de UUID y BD pertenece al operador y no se expone como campo editable. Las sesiones anteriores al cambio de código no se preservan; los usuarios vuelven a iniciar sesión. `/uploads/**` conserva su acceso público heredado dentro del despliegue, por lo que ahí solo deben guardarse fotos públicas. Al terminar Slice 2 seguían vigentes los defectos de ventas, caja, KDS y reservas descritos en [slice0-safety-net.md](slice0-safety-net.md); Slice 3 corrigió los de pagos y cambio en caja. `/ia/compras/api` conserva el permiso general de usuario autenticado documentado allí; no se amplía el alcance de cambios de roles en este slice.
