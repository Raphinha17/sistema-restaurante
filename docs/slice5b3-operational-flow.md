# Slice 5B.3 · Flujo operativo de recepción

**Estado:** contrato de flujo e implementación 5B.3 del 5 de octubre de 2026; catálogo, captura/retry e historial web implementados y verificados con datos sintéticos. Continúa el monolito MVC/Thymeleaf de Ventro. Fuentes: [contrato 5B](slice5b-receipt-contract.md), [persistencia 5B.1](slice5b1-storage.md) y [servicio 5B.2](slice5b2-receipt-service.md). Este documento no habilita recepción con datos reales.

**Decidido:** alcance solicitado e invariantes ya aprobadas. **Propuesto:** su representación en rutas, pantallas y mensajes. **Pendiente:** detalles de implementación indicados al final. La decisión de permisos registrada aquí está aprobada e implementada en la frontera central.

## 1. Alcance y permisos

- Exponer gestión acotada de presentaciones, Nueva recepción e historial de solo lectura. No modificar pantallas/reglas de ventas, producción ni inventario legacy.
- Confirmar exclusivamente mediante `ReceiptService.confirm`, con INVENTARIO_RECIBIR, inicialmente ADMIN activo. No escribir stock, movimientos ni agregados operativos desde controller/repositorio; conservar la transacción de 5B.2.
- **Decidido:** crear, renombrar, activar y desactivar presentaciones requieren el permiso conceptual INVENTARIO_GESTIONAR_PRESENTACIONES, inicialmente asignado solo a ROLE_ADMIN. INVENTARIO_RECIBIR permanece independiente: ninguno de los dos permisos implica el otro, aunque inicialmente ambos correspondan a los administradores existentes.
- **Decidido:** un usuario autorizado con INVENTARIO_RECIBIR puede consultar las presentaciones ACTIVA necesarias para capturar una recepción sin INVENTARIO_GESTIONAR_PRESENTACIONES. Esa consulta no habilita mutaciones del catálogo.
- **Implementado:** proteger formulario, confirmación, historial y consultas de apoyo a recepción con INVENTARIO_RECIBIR, usando la frontera central de permisos. La vista administrativa del catálogo usa INVENTARIO_GESTIONAR_PRESENTACIONES; la consulta de ACTIVA para captura usa INVENTARIO_RECIBIR sin exigir gestión. No dispersar comprobaciones ROLE_ADMIN ni confiar en botones ocultos.

## 2. Gestión de presentaciones por ingrediente

**Decidido:** listar por insumo; crear solo sobre ACTIVO_5A; renombrar; activar/desactivar. Factor, modo, ingrediente, familia, unidad base y unidad de compra no se editan: otra regla necesita otra presentación. Una presentación usada no se borra y los snapshots de recepciones anteriores no cambian.

**Implementado:** panel contextual «Presentaciones de compra» dentro del flujo del insumo, con lista y formulario en el mismo lugar; no obligar a recorrer pantallas independientes por cada campo.

| Acción | Comportamiento |
|---|---|
| Listar | Mostrar nombre, unidad de compra, FIJA/VARIABLE, base canónica, factor cuando corresponda y ACTIVA/INACTIVA. Administración muestra ambas con INVENTARIO_GESTIONAR_PRESENTACIONES; selector de recepción ofrece solo ACTIVA con INVENTARIO_RECIBIR, sin exigir gestión. |
| Crear | Seleccionar el insumo ACTIVO_5A; tomar su familia/base revisadas desde servidor, sin inferir unidadMedida. Capturar nombre y unidad de compra explícita. FIJA requiere factor positivo/exacto; VARIABLE no muestra ni envía factor. |
| Renombrar | Modificar exclusivamente el nombre; no reinterpretar cantidades o reglas. El nombre histórico de cada línea sigue siendo su snapshot. |
| Activar/desactivar | Solicitud explícita de estado ACTIVA o INACTIVA, validada en servidor. Un cambio de presentación no activa ni degrada el insumo y no afecta stock. |
| Cambiar una regla | Crear otra identidad; si se decide retirar la anterior, desactivarla explícitamente. No reemplazar automáticamente la presentación seleccionada en un intento de recepción. |

Mostrar conversión/base junto a la etiqueta comercial: «Caja · 24 unidades» o «Saco variable · capturar g reales». La etiqueta nunca determina la conversión. Estados de carga, lista vacía, creación rechazada y cambio confirmado deben conservar el contexto del insumo. Un insumo no ACTIVO_5A muestra por qué no admite creación; no ofrece activación desde aquí.

El caso de uso del catálogo debe validar pertenencia, permiso y reglas de V12 en servidor. Su controller no permite binding masivo sobre entidades ni aceptar stock, actor, unidad base/familia o fechas como autoridad del formulario. No añadir recepción a la acción de crear una presentación.

## 3. Nueva recepción

1. **Iniciar:** abrir una operación nueva genera un requestId UUID opaco único. Mostrar moneda del despliegue como información, sin selector. Si falta configuración, explicar el bloqueo de nuevas recepciones; no inventar moneda.
2. **Cabecera:** proveedor y documento externo opcionales. No precargar un proveedor como requisito a partir del insumo ni convertir el documento en clave de deduplicación.
3. **Líneas:** añadir una o más; ingrediente ACTIVO_5A → presentaciones ACTIVA de ese ingrediente. Si no existen, mostrar un estado vacío claro; enlace al catálogo administrativo solo con INVENTARIO_GESTIONAR_PRESENTACIONES; consultar ACTIVA para captura no exige ese permiso. No ofrecer fallback legacy.
4. **FIJA:** capturar cantidad comprada y costo total real; mostrar factor y base calculada en unidad canónica, de solo lectura. No enviar una base fija como autoridad: el servicio calcula cantidad × factor exactamente.
5. **VARIABLE:** capturar cantidad comprada, base real medida **total de la línea** y costo total real. Mostrar la unidad base y explicar que la medición no se multiplica otra vez por el número de envases. No factor ficticio.
6. **Revisión:** conservar las líneas separadas, incluso con el mismo insumo; mostrar cantidades/costos, moneda y referencias opcionales. Costos de línea obligatorios/positivos, escala 2; cantidades escala 6, sin redondeo silencioso. No mostrar un cálculo de costoUnitario como si fuera a actualizarse.
7. **Confirmar:** enviar una recepción completa. Bloquear doble acción/edición mientras se resuelve el envío; la protección real permanece en el servicio/BD. No limpiar datos al iniciar el POST.
8. **Éxito comprobado:** mostrar identificador y enlace al detalle. Limpiar únicamente el intento aceptado; otra recepción se inicia explícitamente con otro UUID, no como consecuencia automática de un error.

**Implementado:** lineNo positivo se asigna al añadir cada línea; no renumerar al ordenar/eliminar y no reutilizar números retirados dentro del intento. No fusionar silenciosamente líneas ni usar insumoId como identidad de línea. Las vistas previas usan aritmética decimal exacta; nunca redondear para hacer aceptable un dato. Son informativas: las mismas reglas autoritativas siguen en 5B.2.

## 4. Intento, retry y estados de UI

Los estados siguientes son locales a UI; **no** crean BORRADOR, FALLIDA ni otras filas/estados de recepción en PostgreSQL. La persistencia sigue registrando únicamente el hecho confirmado.

**Implementado:** conservar borrador e intento enviado en sessionStorage por pestaña, separados del POS. Guardar UUID, lineNo, campos y snapshot exacto del comando enviado; no credenciales ni tokens de sesión. Recarga/navegación de regreso retoma ese intento y no sustituye su UUID por uno recién renderizado. No hay borradores servidor, sincronización entre pestañas ni recepción offline.

| Estado | UI y comportamiento de requestId |
|---|---|
| PREPARANDO | Campos editables; UUID estable para la operación; varias líneas. Avisar antes de abandonar datos pendientes. |
| ENVIANDO | Indicador de progreso; confirmar/editar deshabilitados. Conservar UUID y payload completo antes de enviar. |
| RECHAZO_DEFINITIVO | Solo cuando la respuesta identifica rechazo sin efectos. Mantener datos/UUID, mostrar causas y permitir corregir/reintentar. Un intento abortado no consume la clave como recepción aceptada. |
| RESULTADO_DESCONOCIDO | Timeout, desconexión, respuesta inesperada o fallo técnico cuyo commit no se conoce. Congelar payload/UUID originales; ofrecer «Reintentar el mismo envío» y consultar historial. No editarlo, generar otra clave ni afirmar «no se registró». |
| CONFLICTO_REQUEST_ID | La clave corresponde a otra intención. No reenviar automáticamente con otro UUID ni modificar el registro existente. Consultar el resultado asociado; recuperar el envío original cuando esté disponible. |
| CONFIRMADA | Resultado aceptado con receiptId/requestId; detalle de solo lectura. «Nueva recepción» inicia otro UUID. Repetir el intento original devuelve el mismo hecho, no nuevas entradas. |

- Un GET de historial sin coincidencia **no prueba** rechazo: el primer POST puede seguir en curso. Resolver incertidumbre mediante retry exacto por el servicio, que serializa la clave y reconoce el commit existente.
- Nunca considerar éxito cualquier HTTP 200/redirect: una página de login, HTML inesperado o error de proxy no son confirmación. Conservar el intento hasta recibir respuesta de aceptación inequívoca.
- Una presentación puede desactivarse durante la captura: nueva recepción se rechaza sin sustituirla. Tras rechazo definitivo puede corregirse la selección conservando el UUID; un retry ya confirmado conserva sus snapshots aunque el catálogo cambie.
- Conservar moneda del intento original durante incertidumbre. El servicio valida una nueva recepción contra configuración y un retry contra la intención histórica; el adaptador no cambia su moneda silenciosamente al recargar ni después de un redeploy.
- Si expira sesión, conservar el intento y pedir autenticación. No enviar como otro actor ni confiar en el actor guardado en navegador; el usuario autenticado actual determina la identidad. Otra identidad puede provocar conflicto/denegación y debe consultar el resultado, no reemplazar la clave automáticamente.
- Descartar un borrador local no cancela una recepción enviada o confirmada. En incertidumbre, no ofrecer un descarte que sugiera revertir stock.

## 5. Rutas y adaptador

Una superficie dentro de la app actual; GET para vistas/consultas, POST para acciones, sin una API pública/versionada paralela. Estas rutas ya existen en 5B.3; no sustituyen `/insumos` o `/movimientos`.

| Método/ruta implementada | Responsabilidad |
|---|---|
| GET `/insumos/{insumoId}/presentaciones` | Lista contextual; ACTIVA para captura con INVENTARIO_RECIBIR, sin permiso de gestión; ambas para administración con INVENTARIO_GESTIONAR_PRESENTACIONES. |
| POST `/insumos/{insumoId}/presentaciones` | Crear presentación mediante caso de uso del catálogo; requiere INVENTARIO_GESTIONAR_PRESENTACIONES. |
| POST `/insumos/{insumoId}/presentaciones/{id}/nombre` | Renombrar exclusivamente; validar pertenencia; requiere INVENTARIO_GESTIONAR_PRESENTACIONES. |
| POST `/insumos/{insumoId}/presentaciones/{id}/estado` | ACTIVA/INACTIVA explícito; no activar insumo; requiere INVENTARIO_GESTIONAR_PRESENTACIONES. |
| GET `/inventario/recepciones/nueva` | Formulario, contexto confiable de moneda y nuevo UUID si es operación nueva. |
| POST `/inventario/recepciones` | DTO de captura → comando confiable → ReceiptService.confirm. |
| GET `/inventario/recepciones` | Historial paginado de solo lectura; filtro propuesto `requestId` para resolver intentos. |
| GET `/inventario/recepciones/{id}` | Detalle histórico de solo lectura. |

No proponer DELETE, edición de recibos, endpoint de ajuste ni cálculo de stock desde UI.

### Frontera de confianza y errores

- Resolver usuario/ID desde Authentication y la identidad vigente en BD; ignorar/rechazar actorId enviado. Exigir permiso en servidor, incluida lectura/retry según la política aprobada. Mantener sesiones/CSRF existentes; UUID no es autorización ni token CSRF.
- DTO explícito con campos permitidos; parsear UUID/IDs/decimales sin convertir a double/float. No hacer binding directo a Insumo, presentación o recepción. El eco de moneda mostrado en UI no autoriza otra moneda: su contexto viene de configuración/historia confiable y su validación final sigue en ReceiptService.
- Controller maneja binding/transporte y traducción de errores; delega cantidades, conversiones, pertenencia, estado, fingerprint, idempotencia, locks y efectos al servicio. No calcula otro fingerprint ni escribe antes/después efectos independientes.
- Para resolver un retry no reconstruir moneda/factor/presentación desde la configuración actual: usar la intención preservada y el contexto histórico confiable. No interpretar nombres/unidadMedida ni enviar factor, base fija, operationId, actor o referencia causal como autoridad del cliente.
- Consultas de historial no llaman a confirm ni reparan movimientos. Si necesitan una lectura dedicada, debe ser de solo lectura y respetar permiso; no duplicar reglas de confirmación en queries/controllers.

**Respuesta implementada para confirmación:** POST aceptado devuelve JSON HTTP 200 con `estado: CONFIRMADA`, receiptId, requestId y URL de detalle generada por servidor; nuevo/retry comparten el mismo contrato. Aceptación solo después del commit del servicio. El cliente valida el resultado esperado antes de limpiar/navegar. GET puede seguir renderizando Thymeleaf; no se necesita otro endpoint de confirmación.

| Resultado/adaptación | Presentación |
|---|---|
| Binding inválido (400) | Campo/línea y mensaje legible; conservar UUID/datos. |
| Validación de dominio (422) | Motivo claro, sin efectos; detalle de línea cuando el servicio lo proporcione. |
| Conflicto de clave/estado cambiado (409) | Código que distinga conflicto idempotente de presentación/insumo no seleccionable; no reemplazar datos automáticamente. |
| Sesión/permiso (403 o flujo de login existente) | Pedir acceso; conservar intento; nunca tratar el login como éxito. |
| Moneda no configurada | Bloqueo explícito de nueva recepción; historial conserva moneda histórica. |
| Fallo técnico (5xx) | Mensaje de resultado no confirmado y retry exacto; no exponer SQL, stacktrace ni detalles internos. |

**Adaptación implementada:** DTO JSON explícito y estricto; campos ajenos (actor o reglas estructurales) se rechazan con CAPTURA_INVALIDA/400. VALIDACION/422 conserva el mensaje de rechazo de dominio. ReceiptException distingue CONFLICTO_REQUEST_ID/409, NO_SELECCIONABLE/409 y MONEDA_NO_CONFIGURADA/503 con sinEfectos=true. SIN_PERMISO/403 rechaza antes de actuar. Fallo técnico devuelve RESULTADO_DESCONOCIDO/500, sinEfectos=false y mensaje genérico, registrando diagnóstico en servidor. No interpretar substrings ni exponer SQL.

La modificación mínima de ReceiptService solo tipa esos rechazos esperados, incluido LEGACY; no altera comando, huella v1, orden de locks, snapshots, cálculos ni idempotencia. Las consultas no llaman a confirm. Una sesión expirada o CSRF rechazado puede seguir el flujo HTML de seguridad existente: el cliente lo considera sin confirmación y conserva el envío. No se cambia la seguridad global de los demás módulos.

## 6. Historial y detalle

**Decidido:** solo lectura, sin editar/eliminar. **Implementado:** lista paginada por fecha de registro e ID descendentes y filtro requestId, sin cargar todo el historial. Filtros por fecha/proveedor siguen como propuestas posteriores.

Detalle muestra receiptId/requestId, fecha del servidor, actor, moneda **histórica**, proveedor/documento opcionales y líneas por lineNo. Para cada línea: ingrediente/presentación identificados, nombre de presentación snapshot, FIJA/VARIABLE, unidad de compra/base, factor histórico cuando existe, cantidad comprada, base medida/efectiva y costo total real. Mostrar suma de costos como información en moneda de cabecera, sin valoración contable ni actualización de costoUnitario.

Mostrar movementId/operationId y `RECEPCION_RAPIDA` / `receipt:<id>/line:<lineNo>` para trazabilidad, sin afirmar que resultingStock es saldo actual. No recalcular historia desde factor/nombre/moneda actuales. Proveedor e ingrediente se identifican por sus referencias existentes: V12 no guarda snapshot de razón social ni nombre del ingrediente; no prometerlos como datos inmutables históricos. Los opcionales ausentes se muestran como «Sin proveedor» / «Sin documento».

Los fixtures/agrupaciones de almacenamiento 5B.1 pueden existir sin efecto causal. No presentarlos como mercancía recibida operativamente por tener estado CONFIRMADA u operationId: señalar falta de verificación causal y no completarla/reasignarla al abrir el detalle. No inventar otro estado persistido ni backfill.

## 7. Responsive y accesibilidad básica

- Desktop: cabecera y tabla de líneas, totales y acción de confirmar visibles. Mobile: líneas en tarjetas con etiquetas, unidad/modo junto a cantidades y controles alcanzables; sin depender de scroll horizontal para capturar o corregir.
- Objetivo de prueba: 360 px y escritorio; zoom 200 %, lectura/reflow y operación con teclado sin pérdida de campos/acciones. No ocultar errores ni información de conversión en móvil.
- Labels asociados, indicación textual de obligatorios/opcionales y unidad en cada cantidad; inputmode decimal, ayudas de formato y precisión. Errores asociados con aria-describedby/aria-invalid y resumen enfocado tras rechazo. No corregir/redondear automáticamente por máscara de entrada.
- Estado de carga/resultado anunciado con región live; no comunicar ACTIVA/INACTIVA, error o éxito solo con color. Confirmación mantiene foco predecible; evitar saltos al actualizar líneas.
- Añadir/eliminar líneas y activar/desactivar usan botones accesibles con nombre específico. Si se emplea modal para catálogo, gestionar título, foco, cierre por teclado y devolución de foco al control de apertura; no es obligatorio añadir un modal.
- Textos de nombre/proveedor/documento tratados como texto escapado, nunca interpolados con innerHTML. Formato humano de fecha/decimales conserva el valor real y moneda histórica.

## 8. Criterios de aceptación de 5B.3

1. Catálogo autorizado: lista por insumo, creación solo ACTIVO_5A, FIJA/VARIABLE correctas, renombre/estado y rechazo servidor de modificación de regla/pertenencia. Snapshots previos intactos; cero cambios de saldo al gestionar presentación. Probar que crear/renombrar/activar/desactivar exigen INVENTARIO_GESTIONAR_PRESENTACIONES y que INVENTARIO_RECIBIR permite consultar ACTIVA para captura sin gestión; ningún permiso implica el otro.
2. Recepción fija, variable y multilínea, incluidas líneas repetidas de un insumo: captura completa, base/costo exactos, una ENTRADA causal por línea; costoUnitario intacto.
3. requestId generado una vez al iniciar; conservar UUID/lineNo/datos ante error, recarga y navegación. No limpiar formulario antes de aceptación explícita; otra operación después de éxito obtiene otro UUID.
4. Doble click/POST simultáneo, timeout después de commit y retry: misma recepción/movimientos/stock. Reordenar líneas sin renumerar no cambia intención; clave con payload distinto muestra conflicto sin crear otra recepción.
5. Rechazo de cantidad/costo/precisión, base variable ausente, proveedor inexistente, presentación inactiva/de otro insumo, insumo legacy y moneda incorrecta: errores claros y nada parcial. Probar moneda ausente, login inesperado y respuesta no reconocida.
6. Actor manipulado en input no cambia identidad; sesión expirada, usuario inactivo o sin permiso rechaza, también en retry. GET no muta y POST mantiene CSRF. No selección de otro restaurante por headers/Host.
7. Historial/detalle usan snapshots/moneda histórica; opcionales y referencias causales visibles; ningún control/ruta de editar/eliminar o reparación automática.
8. Verificar teclado, foco, errores, estados vacío/carga/rechazo/incertidumbre/éxito y tamaños indicados; pruebas de texto con caracteres especiales sin HTML ejecutable.
9. Conservar las pruebas PostgreSQL 5B.1/5B.2 y gates Slice 0 (repetición/arranque), Slice 1 y git diff --check. Añadir integración de adaptador/autorización y prueba de navegador del ciclo de UUID/retry; no sustituir idempotencia transaccional por pruebas JS.

Los resultados ejecutados y sus límites están en §10.

## 9. Límites y pendientes antes de implementación/rollout

- **Fuera:** reversos/correcciones, lotes/FEFO/vencimiento, activación de insumos, compras completas/contabilidad y multimoneda/FX. Cambiar estado de una presentación no habilita ACTIVO_5A.
- Catálogo implementado con INVENTARIO_GESTIONAR_PRESENTACIONES y lectura de captura independiente. No extender INVENTARIO_RECIBIR a mutaciones.
- Adaptador implementado con transporte JSON y recuperación local. Filtros por fecha/proveedor y extensiones de captura no forman parte de esta entrega; historial implementa paginación de 20 y filtro requestId.
- **Antes de recepción real en producción:** definir, aprobar y disponer de reversos/correcciones seguros y condiciones de recuperación/revisión del checkpoint 5A. Definir reversos por sí solo no equivale a tener un mecanismo operativo disponible. 5B.3 se desarrolla/verifica sobre entornos descartables y datos sintéticos; no autoriza el rollout real.

## 10. Implementación y verificación

- InventoryReceiptController obtiene actor desde Authentication y usuario vigente. Usa ReceiptService para confirmar; PurchasePresentationService para el catálogo y ReceiptQueryService para proyecciones de solo lectura. No hay endpoints DELETE/edición de recepciones ni nuevas migraciones/dependencias.
- Las rutas de presentaciones se autorizan por permisos conceptuales dentro de los casos de uso, antes de depender de las reglas generales de /insumos. GET con captura=true devuelve solo ACTIVA y requiere recibir; vista administrativa sin ese parámetro y todas las mutaciones requieren gestionar. Reglas de conversión se toman del insumo revisado al crear; renombre/estado no admiten binding de regla. Locks de catálogo: insumo y después presentación.
- receipt-client.js usa sessionStorage por restaurante/actor/pestaña, conserva UUID y lineNo e inmoviliza payload ante resultado desconocido. Recarga de ENVIANDO se trata como desconocida. Reintento exacto no reconstruye moneda/regla desde el catálogo actual. Solo CONFIRMADA con receiptId/requestId/URL esperados limpia el intento; Nueva recepción genera otro UUID. Vista previa FIJA usa multiplicación decimal con BigInt, sin float ni redondeo; la autoridad sigue siendo el servicio.
- Historial/detalle usan snapshots y referencias de movimientos, sin reparar nada. Un registro de almacenamiento sin efecto causal íntegro se advierte en detalle. Nombres actuales de proveedor/ingrediente no se presentan como snapshots históricos inmutables.

### Verificaciones ejecutadas

Java 21, PostgreSQL 15 descartable; sin .env, datos reales ni volúmenes existentes.

| Verificación | Resultado |
|---|---|
| Focales ReceiptWebIntegrationTest + ReceiptServiceIntegrationTest + ReceiptPersistenceIntegrationTest + ReceiptNumbersTest | 41 correctas; 11 nuevas del adaptador web |
| slice0-test.sh final: clean verify + repetición | 178 contabilizadas por ejecución: 177 correctas, 1 sonda opt-in omitida |
| slice1-test.sh | V1–V12, baseline compatible/rechazo incompatible, repetición, backup/destrucción/restore correctos |
| Sintaxis de ambos scripts cliente + git diff --check | Correctos |

Las pruebas web cubren catálogo, campos estructurales/actor manipulados, permisos/CSRF, fija/variable/multilínea, rechazo/retry, rollback y fallo técnico sin SQL en respuesta. La separación de concesiones se prueba sustituyendo únicamente la frontera de permisos; servicios y PostgreSQL siguen reales. La asignación real v1 se prueba aparte: ADMIN activo recibe/gestiona y GERENTE no. No se añade un sistema de concesiones por usuario.

### Chrome DevTools MCP

Validación sobre otra BD sintética del artefacto real, Flyway/validate:
- Alta FIJA/VARIABLE, renombre, desactivación (desaparece de consulta ACTIVA) y reactivación; regla histórica intacta.
- Recepción de dos líneas (FIJA ×24 y VARIABLE medida), proveedor/documento opcionales capturados. Costo 25.235 produjo 422 sin recepción y conservó datos/UUID; corregir a 25.23 permitió continuar. Texto con <>& se presentó como texto.
- UUID inicial 5398511b-4781-4ce3-a238-72cab30cb66c conservado tras error/recarga. Pérdida sintética de respuesta después de POST 200 congeló captura; retry por teclado recuperó recepción #1. Stock 59.623456, una recepción y dos ENTRADA de recepción antes/después del retry. Nueva recepción obtuvo 757a8f5d-ea66-4625-a791-f854e8df2d81.
- Retry del mismo envío tras reinicio del artefacto y presentación renombrada/INACTIVA volvió a reconocer #1, sin duplicar efectos. El puerto efímero cambió al reiniciar Docker: se trasladó explícitamente una copia del intento sintético al nuevo origen para esta comprobación; no prueba continuidad automática entre orígenes distintos.
- Network: POST envía requestId y CSRF; éxito se reconoce por JSON CONFIRMADA, no por HTTP 200 aislado. 422 fue esperado en validación; recursos y flujos válidos 200, sin errores JavaScript observados.
- 360×800 y 1440×900, sin desbordamiento horizontal; labels asociados, Tab por proveedor/documento/ingrediente, foco visible y Enter para retry/activación. Encontrado y corregido contraste de inputs deshabilitados (Bootstrap usaba fondo claro); verificado nuevamente sobre el artefacto actualizado. No se ejecutó auditoría exhaustiva WCAG ni lector de pantalla.

No se midió rendimiento nuevo ni se habilita operación real. Reversos/correcciones y las condiciones de recuperación del checkpoint 5A siguen siendo requisitos antes de datos operativos.
