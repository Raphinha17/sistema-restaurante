# P0-B · Asistencia: operación y migración

## Contrato vigente

- El PIN de asistencia es de 4 a 6 dígitos ASCII. Se guarda como HMAC-SHA-256 con una clave exclusiva del despliegue; el índice único sobre el digest impide que dos usuarios, incluso inactivos, compartan PIN. El reloj responde igual ante PIN desconocido y usuario inactivo.
- El reloj público recibe el PIN en el formulario; servirlo por HTTPS en producción y evitar registrar cuerpos de peticiones.
- La clave `VENTRO_ATTENDANCE_PIN_PEPPER` es obligatoria: Base64 de al menos 32 bytes aleatorios. Generarla para cada despliegue con `openssl rand -base64 32`, guardarla en el gestor de secretos y respaldarla junto con la BD. No reutilizar la clave sintética de los scripts. El arranque rechaza una clave ausente, inválida o diferente de la usada por esa BD. Perderla obliga a restablecer todos los PIN.
- El reloj admite hasta 10 intentos de PIN inválido o usuario inactivo por dirección remota en una ventana de 10 minutos; después bloquea nuevas marcas durante esa ventana. Las marcas válidas no aumentan el contador ni lo reinician. El contador y su bloqueo concurrente viven en PostgreSQL. El controlador usa la dirección remota que entrega el servidor, sin leer headers arbitrarios. Configurar el proxy de confianza para atribuir correctamente el origen; una IP compartida también comparte el presupuesto de fallos.
- Cada GET del reloj genera un `requestId` opaco nuevo en el formulario. V5 guarda las marcas aceptadas por ID en `attendance_mark_request`, en la misma transacción que la entrada/salida. Reenviar el mismo ID y PIN devuelve el resultado confirmado sin marcar de nuevo, incluso ante dos POST concurrentes. Una nueva carga permite una marca posterior con otro ID. No purgar estos registros sin definir antes el plazo de reintentos que se debe garantizar.
- El fichaje bloquea la fila del usuario hasta confirmar la entrada o salida. Un índice único parcial de PostgreSQL impide más de una asistencia sin salida por usuario, también ante escrituras ajenas a la aplicación. Dos IDs distintos siguen representando dos marcas deliberadas y pueden producir entrada seguida de salida.

## Antes de aplicar V4 a una instalación heredada

1. Planificar una ventana de mantenimiento; detener la aplicación y hacer backup de BD, uploads y clave de despliegue mediante el procedimiento de `docs/slice1-migrations.md`. No usar credenciales ni datos reales en pruebas automatizadas.
2. Revisar asistencias abiertas duplicadas: `SELECT usuario_id, count(*) FROM asistencia WHERE hora_salida IS NULL GROUP BY usuario_id HAVING count(*) > 1;`. V4 aborta completamente si las encuentra; no inventa horas de salida. Conciliar cada caso con evidencia operativa y registrar la corrección de forma auditada antes de reintentar.
3. Exportar para uso interno únicamente la lista de empleados que requieren un nuevo PIN, sin copiar PIN antiguos. V4 elimina `usuario.pin` y crea `usuario.pin_digest` vacío para todos. **Los PIN heredados dejan de funcionar inmediatamente**; no se convierten porque su baja entropía y su posible reutilización/duplicación impiden una migración segura y unívoca.
4. Generar y resguardar el pepper; ejecutar el despliegue y comprobar que Flyway V4/V5 e Hibernate `validate` arrancan. Un administrador debe asignar a cada empleado activo un PIN nuevo y único desde Gestión de Usuarios antes de usar el reloj. El formulario de edición deja el PIN vacío para conservarlo, permite sustituirlo y ofrece revocación explícita. Comunicar los PIN nuevos por un canal apropiado, sin publicarlos en informes ni capturas.
5. Verificar en el reloj entrada y salida con un empleado sintético o de prueba autorizado; comprobar que el reporte histórico anterior continúa legible. Conservar el backup previo según la política de retención: puede contener los PIN antiguos en claro y requiere protección acorde.

La migración también se aplica a una BD vacía; la verificación de secreto se registra al primer arranque. En un restore se debe restaurar el mismo pepper. Nunca cambiarlo silenciosamente en una BD con PIN configurados.

## Verificación descartable

`./scripts/slice0-test.sh` ejecuta build, suite repetida y arranque sobre PostgreSQL 15 temporal. Incluye V3→V4/V5 con datos sintéticos, rechazo de duplicados, reloj, límite de fallos, colisión de PIN, usuario inactivo y dos POST concurrentes con el mismo ID. `./scripts/slice1-test.sh` verifica BD vacía, baseline heredado y restore con V4/V5. Ambos scripts usan una clave sintética exclusiva de pruebas.
