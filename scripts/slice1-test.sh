#!/usr/bin/env bash
# Prueba aislada de V1, baseline heredado, rechazo y restore (datos sintéticos).
set -euo pipefail

repo_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
run_id="$(date +%s)-$$"
stage_dir="$(mktemp -d /tmp/ventro-slice1.XXXXXX)"
network="ventro-slice1-${run_id}"
pg="ventro-slice1-pg-${run_id}"
image="ventro-slice1:${run_id}"
apps=()

cleanup() {
  for name in "${apps[@]}"; do docker rm -f "$name" >/dev/null 2>&1 || true; done
  docker rm -fv "$pg" >/dev/null 2>&1 || true
  docker network rm "$network" >/dev/null 2>&1 || true
  docker image rm "$image" >/dev/null 2>&1 || true
  # La prueba Maven de retry restaurado escribe target como root; limpiar dentro del contenedor.
  docker run --rm -v "$stage_dir:/cleanup" --entrypoint sh \
    maven:3.9.6-eclipse-temurin-21 -c 'rm -rf /cleanup/target' >/dev/null 2>&1 || true
  rm -rf "$stage_dir"
}
trap cleanup EXIT

fail() { echo "ERROR: $*" >&2; exit 1; }

# Contexto positivo: Docker no recibe .env, volumen, credencial ni uploads reales.
cp "$repo_dir/pom.xml" "$repo_dir/Dockerfile" "$repo_dir/.dockerignore" "$stage_dir/"
cp -a "$repo_dir/src" "$stage_dir/"
docker network create "$network" >/dev/null
docker build --quiet -t "$image" "$stage_dir" >/dev/null

start_pg() {
  docker run -d --rm --name "$pg" --network "$network" \
    --network-alias ventro-slice1-pg \
    --tmpfs /var/lib/postgresql/data:rw,size=256m \
    -e POSTGRES_DB="$1" -e POSTGRES_USER=slice1 \
    -e POSTGRES_PASSWORD=slice1_disposable_only postgres:15-alpine >/dev/null
  for _ in $(seq 1 60); do
    # El servidor temporal del entrypoint solo escucha en socket Unix; esperar
    # TCP evita restaurar justo durante su parada y el arranque definitivo.
    if docker exec "$pg" pg_isready -h 127.0.0.1 -U slice1 -d "$1" >/dev/null 2>&1; then return; fi
    sleep 1
  done
  fail "PostgreSQL descartable no arranco"
}

sql() {
  docker exec "$pg" psql -X -v ON_ERROR_STOP=1 -U slice1 -d "$1" -At -c "$2"
}

start_app() {
  local name="$1" database="$2"
  shift 2
  apps+=("$name")
  docker run -d --name "$name" --network "$network" -p 127.0.0.1::8080 \
    -v "$stage_dir/uploads:/uploads" \
    -e DB_URL="jdbc:postgresql://ventro-slice1-pg:5432/$database" \
    -e DB_USER=slice1 -e DB_PASSWORD=slice1_disposable_only \
    -e VENTRO_BOOTSTRAP_ADMIN_USERNAME=admin \
    -e VENTRO_BOOTSTRAP_ADMIN_PASSWORD=slice1_disposable_only \
    -e VENTRO_ATTENDANCE_PIN_PEPPER=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY= \
    -e VENTRO_RESTAURANT_ID=00000000-0000-4000-8000-000000000011 \
    -e VENTRO_BRANCH_ID=00000000-0000-4000-8000-000000000012 \
    -e UPLOAD_DIR=/uploads "$@" "$image" >/dev/null
}

wait_login() {
  local name="$1" port
  port="$(docker port "$name" 8080/tcp | sed -n 's/.*://p')"
  for _ in $(seq 1 90); do
    if curl --silent --fail --output /dev/null "http://127.0.0.1:${port}/login"; then
      echo "$port"
      return
    fi
    if [ "$(docker inspect -f '{{.State.Running}}' "$name")" = false ]; then break; fi
    sleep 1
  done
  docker logs --tail 60 "$name" >&2
  fail "$name no llego a /login HTTP 200"
}

stop_app() { docker rm -f "$1" >/dev/null; }

mkdir -p "$stage_dir/uploads"
start_pg ventro_fresh

echo '== Inventario V1 sobre BD descartable =='
docker exec "$pg" createdb -U slice1 ventro_v1_inventory
docker exec -i "$pg" psql -X -v ON_ERROR_STOP=1 -U slice1 -d ventro_v1_inventory -f - \
  < "$repo_dir/src/main/resources/db/migration/V1__legacy_schema.sql" >/dev/null
docker exec -i "$pg" psql -X -v ON_ERROR_STOP=1 -U slice1 -d ventro_v1_inventory -At -f - \
  < "$repo_dir/src/main/resources/db/legacy-schema-manifest.sql" > "$stage_dir/v1.manifest"
diff -u "$repo_dir/src/main/resources/db/legacy-schema-manifest.txt" \
  "$stage_dir/v1.manifest" || fail 'V1 difiere del esquema heredado inventariado'

echo '== Sin clave de asistencia: fallo antes de migrar =='
no_pin_secret="ventro-slice1-no-pin-secret-${run_id}"
start_app "$no_pin_secret" ventro_fresh -e VENTRO_ATTENDANCE_PIN_PEPPER=
exited=false
for _ in $(seq 1 60); do
  if [ "$(docker inspect -f '{{.State.Running}}' "$no_pin_secret")" = false ]; then exited=true; break; fi
  sleep 1
done
[ "$exited" = true ] || fail 'La app sin clave de asistencia no fue detenida'
[ "$(docker inspect -f '{{.State.ExitCode}}' "$no_pin_secret")" != 0 ] || fail 'La app sin clave arranco'
[ "$(sql ventro_fresh "select to_regclass('public.flyway_schema_history') is null")" = t ] \
  || fail 'Se migró sin la clave de asistencia'
stop_app "$no_pin_secret"

echo '== BD vacía: Flyway V1–V13 + Hibernate validate =='
fresh="ventro-slice1-fresh-${run_id}"
start_app "$fresh" ventro_fresh
wait_login "$fresh" >/dev/null
[ "$(sql ventro_fresh "select string_agg(version || ':' || type, ',' order by installed_rank) from flyway_schema_history where success")" = '1:SQL,2:SQL,3:SQL,4:SQL,5:SQL,6:SQL,7:SQL,8:SQL,9:SQL,10:SQL,11:SQL,12:SQL,13:SQL' ] || fail 'V1–V13 no aplicadas'
stop_app "$fresh"

echo '== Clave de PIN incorrecta: rechazo de BD existente =='
wrong_pepper="$(printf 'abcdefghijklmnopqrstuvwxyzABCDEF' | base64 -w0)"
wrong_secret="ventro-slice1-wrong-pin-secret-${run_id}"
start_app "$wrong_secret" ventro_fresh -e VENTRO_ATTENDANCE_PIN_PEPPER="$wrong_pepper"
exited=false
for _ in $(seq 1 60); do
  if [ "$(docker inspect -f '{{.State.Running}}' "$wrong_secret")" = false ]; then exited=true; break; fi
  sleep 1
done
[ "$exited" = true ] || fail 'La app con clave incorrecta no fue detenida'
[ "$(docker inspect -f '{{.State.ExitCode}}' "$wrong_secret")" != 0 ] || fail 'La app con clave incorrecta arranco'
[ "$(sql ventro_fresh 'select count(*) from flyway_schema_history')" = 13 ] || fail 'La clave incorrecta alteró las migraciones'
stop_app "$wrong_secret"

echo '== Fixture heredado independiente y caso incompatible =='
docker exec "$pg" createdb -U slice1 ventro_legacy
docker exec "$pg" createdb -U slice1 ventro_incompatible
for database in ventro_legacy ventro_incompatible; do
  docker exec -i "$pg" psql -X -v ON_ERROR_STOP=1 -U slice1 -d "$database" -f - \
    < "$repo_dir/src/test/resources/legacy-schema.sql" >/dev/null
done
sql ventro_legacy "insert into categoria(nombre,tipo,activo) values ('Menu sintetico','MENU',true)" >/dev/null
sql ventro_legacy "insert into insumo(nombre,unidad_medida,costo_unitario,stock_actual,stock_minimo,activo) values ('Insumo legado','caja ambigua',5,12.25,0,true)" >/dev/null
legacy_insumo_id="$(sql ventro_legacy "select id from insumo where nombre='Insumo legado'")"
sql ventro_incompatible 'alter table insumo drop column stock_minimo' >/dev/null

unapproved="ventro-slice1-unapproved-${run_id}"
start_app "$unapproved" ventro_legacy
exited=false
for _ in $(seq 1 60); do
  if [ "$(docker inspect -f '{{.State.Running}}' "$unapproved")" = false ]; then exited=true; break; fi
  sleep 1
done
[ "$exited" = true ] || fail 'El heredado sin aprobacion no fue detenido'
[ "$(docker inspect -f '{{.State.ExitCode}}' "$unapproved")" != 0 ] || fail 'El heredado sin aprobacion arranco'
[ "$(sql ventro_legacy "select to_regclass('public.flyway_schema_history') is null")" = t ] \
  || fail 'Se creo historial sin aprobacion'
stop_app "$unapproved"

unsafe="ventro-slice1-unsafe-${run_id}"
start_app "$unsafe" ventro_legacy -e SPRING_FLYWAY_BASELINE_ON_MIGRATE=true
exited=false
for _ in $(seq 1 60); do
  if [ "$(docker inspect -f '{{.State.Running}}' "$unsafe")" = false ]; then exited=true; break; fi
  sleep 1
done
[ "$exited" = true ] || fail 'baselineOnMigrate externo no fue rechazado'
[ "$(docker inspect -f '{{.State.ExitCode}}' "$unsafe")" != 0 ] || fail 'baselineOnMigrate externo arranco'
[ "$(sql ventro_legacy "select to_regclass('public.flyway_schema_history') is null")" = t ] \
  || fail 'baselineOnMigrate creo historial sin verificacion'
stop_app "$unsafe"

bad="ventro-slice1-bad-${run_id}"
start_app "$bad" ventro_incompatible \
  -e VENTRO_LEGACY_BASELINE_REQUESTED=true \
  -e VENTRO_LEGACY_BASELINE_DATABASE=ventro_incompatible
exited=false
for _ in $(seq 1 60); do
  if [ "$(docker inspect -f '{{.State.Running}}' "$bad")" = false ]; then exited=true; break; fi
  sleep 1
done
[ "$exited" = true ] || fail 'El esquema incompatible no fue rechazado'
[ "$(docker inspect -f '{{.State.ExitCode}}' "$bad")" != 0 ] || fail 'El esquema incompatible arranco'
docker logs "$bad" 2>&1 | rg -q 'Baseline heredado rechazado' || fail 'No se informo el rechazo'
[ "$(sql ventro_incompatible "select to_regclass('public.flyway_schema_history') is null")" = t ] \
  || fail 'Se creo historial en un esquema incompatible'
stop_app "$bad"

echo '== Baseline explícito del heredado compatible y repetición =='
legacy="ventro-slice1-legacy-${run_id}"
start_app "$legacy" ventro_legacy \
  -e VENTRO_LEGACY_BASELINE_REQUESTED=true \
  -e VENTRO_LEGACY_BASELINE_DATABASE=ventro_legacy
wait_login "$legacy" >/dev/null
[ "$(sql ventro_legacy "select string_agg(version || ':' || type, ',' order by installed_rank) from flyway_schema_history where success")" = '1:BASELINE,2:SQL,3:SQL,4:SQL,5:SQL,6:SQL,7:SQL,8:SQL,9:SQL,10:SQL,11:SQL,12:SQL,13:SQL' ] \
  || fail 'No se establecio baseline V1 ni se aplicaron V2–V13'
[ "$(sql ventro_legacy "select count(*) from categoria where nombre='Menu sintetico'")" = 1 ] \
  || fail 'El baseline altero datos'
[ "$(sql ventro_legacy "select estado_inventario_5a || ':' || (unidad_base_familia is null) || ':' || (unidad_base_codigo is null) || ':' || stock_actual::numeric(10,2) from insumo where id=$legacy_insumo_id")" = 'PENDIENTE:true:true:12.25' ] \
  || fail 'V7 infirio unidad o altero el stock heredado'
stop_app "$legacy"
repeat="ventro-slice1-repeat-${run_id}"
start_app "$repeat" ventro_legacy
wait_login "$repeat" >/dev/null
[ "$(sql ventro_legacy 'select count(*) from flyway_schema_history')" = 13 ] || fail 'La repeticion cambio el historial'
stop_app "$repeat"

echo '== Backup validado, destrucción y restore de BD + archivos =='
docker exec -i "$pg" psql -X -v ON_ERROR_STOP=1 -U slice1 -d ventro_legacy -f - \
  < "$repo_dir/src/test/resources/inventory5a-restore-fixture.sql" >/dev/null
docker exec -i "$pg" psql -X -v ON_ERROR_STOP=1 -U slice1 -d ventro_legacy -f - \
  < "$repo_dir/src/test/resources/inventory5b1-storage-fixture.sql" >/dev/null
docker exec -i "$pg" psql -X -v ON_ERROR_STOP=1 -U slice1 -d ventro_legacy -f - \
  < "$repo_dir/src/test/resources/inventory5b4-reversal-restore-fixture.sql" >/dev/null
reversal_snapshot_query="select md5(row_to_json(r)::text || row_to_json(l)::text || row_to_json(m)::text) from inventory_receipt_reversal r join inventory_receipt_reversal_line l on l.reversal_id=r.id join movimiento_inventario m on m.operation_id=l.operation_id where r.request_id='00000000-0000-4000-8000-000000000615'"
reversal_snapshot="$(sql ventro_legacy "$reversal_snapshot_query")"
[ -n "$reversal_snapshot" ] || fail 'Falta fixture de reverso 5B.4a'
receipt_snapshot_query="select md5(row_to_json(r)::text || row_to_json(l)::text || row_to_json(p)::text) from inventory_receipt r join inventory_receipt_line l on l.receipt_id=r.id join inventory_purchase_presentation p on p.id=l.presentation_id where r.request_id='00000000-0000-4000-8000-000000000512'"
receipt_snapshot="$(sql ventro_legacy "$receipt_snapshot_query")"
[ -n "$receipt_snapshot" ] || fail 'Falta fixture de persistencia 5B.1'
# Comparación exacta de estado, causa y recibos (incluye hashes, IDs y fechas).
active_snapshot_query="select md5(row_to_json(i)::text || row_to_json(r)::text || row_to_json(m)::text || row_to_json(a)::text || row_to_json(p)::text) from insumo i join inventario_reconciliacion r on r.id=i.reconciliacion_actual_id join movimiento_inventario m on m.insumo_id=i.id join inventory_activation a on a.insumo_id=i.id cross join production_request p where i.nombre='Activo backup sintetico' and p.request_id='00000000-0000-4000-8000-000000000504'"
active_snapshot="$(sql ventro_legacy "$active_snapshot_query")"
[ -n "$active_snapshot" ] || fail 'Falta fixture ACTIVO_5A'

sql ventro_legacy "insert into clientes(nombre,tipo,puntos,saldo_credito,limite_credito,total_gastado,fecha_registro,activo) values ('Cliente sintetico','NORMAL',0,0,0,42,now(),true)" >/dev/null
sql ventro_legacy "insert into corte_caja(fecha_apertura,monto_inicial,estado,total_efectivo,total_tarjeta,total_ventas,total_retiros,usuario_id) select now(),0,'ABIERTO',0,0,0,0,id from usuario where username='admin'" >/dev/null
sql ventro_legacy "insert into ventas(fecha,total,metodo_pago,monto_efectivo,monto_tarjeta,cambio,usuario_id,cliente_id,corte_caja_id) select now(),42,'EFECTIVO',42,0,0,u.id,c.id,cc.id from usuario u, clientes c, corte_caja cc where u.username='admin' and c.nombre='Cliente sintetico'" >/dev/null
# Fila sintética equivalente a una venta anterior a V6: el dump debe preservar la exención.
sql ventro_legacy "insert into ventas(fecha,total,metodo_pago,monto_efectivo,monto_tarjeta,cambio,usuario_id,legacy_sin_turno) select now()-interval '1 day',7,'EFECTIVO',7,0,0,id,true from usuario where username='admin'" >/dev/null
printf 'archivo sintetico de Ventro\n' > "$stage_dir/uploads/comprobante.txt"
file_hash="$(sha256sum "$stage_dir/uploads/comprobante.txt" | cut -d ' ' -f 1)"
docker exec "$pg" pg_dump -Fc --no-owner --no-privileges -U slice1 -d ventro_legacy \
  > "$stage_dir/database.pending"
docker exec -i "$pg" pg_restore -l < "$stage_dir/database.pending" >/dev/null
mv "$stage_dir/database.pending" "$stage_dir/database.dump"
tar -cf "$stage_dir/uploads.pending" -C "$stage_dir/uploads" .
tar -tf "$stage_dir/uploads.pending" >/dev/null
mv "$stage_dir/uploads.pending" "$stage_dir/uploads.tar"
docker rm -fv "$pg" >/dev/null
find "$stage_dir/uploads" -mindepth 1 -delete
start_pg ventro_legacy
docker exec -i "$pg" pg_restore -U slice1 -d ventro_legacy --no-owner --no-privileges \
  < "$stage_dir/database.dump"
tar -xf "$stage_dir/uploads.tar" -C "$stage_dir/uploads"
[ "$(sha256sum "$stage_dir/uploads/comprobante.txt" | cut -d ' ' -f 1)" = "$file_hash" ] \
  || fail 'El archivo restaurado difiere'
[ "$(sql ventro_legacy "select count(*) from categoria where nombre='Menu sintetico'")" = 1 ] \
  || fail 'Falta el catalogo restaurado'
[ "$(sql ventro_legacy 'select sum(total) from ventas')" = 49.00 ] || fail 'Difiere el total de ventas'
[ "$(sql ventro_legacy 'select count(*) from ventas where corte_caja_id is null and legacy_sin_turno')" = 1 ] \
  || fail 'La venta histórica perdió su estado después del restore'
[ "$(sql ventro_legacy "select estado_inventario_5a || ':' || unidad_medida || ':' || stock_actual::numeric(10,2) from insumo where id=$legacy_insumo_id")" = 'PENDIENTE:caja ambigua:12.25' ] \
  || fail 'El insumo heredado perdio estado, unidad textual o stock'
[ "$(sql ventro_legacy 'select count(*) from flyway_schema_history')" = 13 ] || fail 'Falta historial restaurado'
[ "$(sql ventro_legacy "$active_snapshot_query")" = "$active_snapshot" ] \
  || fail 'Restore alteró saldo, ancla, movimiento causal o recibos 5A'
[ "$(sql ventro_legacy "select estado_inventario_5a || ':' || stock_actual from insumo where nombre='Activo backup sintetico'")" = 'ACTIVO_5A:8.123456' ] \
  || fail 'Restore perdió autoridad o precisión activa'
[ "$(sql ventro_legacy "$receipt_snapshot_query")" = "$receipt_snapshot" ] \
  || fail 'Restore alteró cantidades/costo/snapshot o identidad 5B.1'
if sql ventro_legacy "update inventory_receipt_line set costo_total_real=26 where operation_id='00000000-0000-4000-8000-000000000513'" >"$stage_dir/reject-receipt.txt" 2>&1; then
  fail 'Restore perdió inmutabilidad de recepción'
fi
rg -q 'Línea de recepción confirmada inmutable' "$stage_dir/reject-receipt.txt" || fail 'Rechazo recepción inesperado'
if sql ventro_legacy "update inventory_receipt set sealed=false where request_id='00000000-0000-4000-8000-000000000512'" >"$stage_dir/reject-unseal.txt" 2>&1; then
  fail 'Restore permite reabrir una recepción confirmada'
fi
rg -q 'Recepción confirmada inmutable' "$stage_dir/reject-unseal.txt" || fail 'Rechazo sellado inesperado'

[ "$(sql ventro_legacy "$reversal_snapshot_query")" = "$reversal_snapshot" ] || fail 'Restore alteró reverso o efecto compensatorio'
for statement in "update inventory_receipt_reversal set motivo='Otro'" "delete from inventory_receipt_reversal" "update inventory_receipt_reversal set sealed=false" "delete from inventory_receipt_reversal_line"; do
  if sql ventro_legacy "$statement" >"$stage_dir/reject-reversal.txt" 2>&1; then fail 'Restore perdió inmutabilidad del reverso'; fi
  rg -q 'inmutable' "$stage_dir/reject-reversal.txt" || fail 'Rechazo de reverso inesperado'
done

# Nuevo contexto Spring sobre la BD ya restaurada; reconoce retry histórico sin UI.
docker run --rm --network "$network" -v "$stage_dir:/work" -w /work \
  -e VENTRO_ATTENDANCE_PIN_PEPPER=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY= \
  maven:3.9.6-eclipse-temurin-21 mvn --batch-mode --no-transfer-progress \
  -Dtest=ReceiptReversalRestoreIntegrationTest -Dventro.reversal.restore=true \
  -Dspring.datasource.url=jdbc:postgresql://ventro-slice1-pg:5432/ventro_legacy \
  -Dspring.datasource.username=slice1 -Dspring.datasource.password=slice1_disposable_only \
  -Dventro.restaurant-id=00000000-0000-4000-8000-000000000011 \
  -Dventro.branch-id=00000000-0000-4000-8000-000000000012 test

# Los triggers también deben recuperarse, no solo las filas.
if sql ventro_legacy "delete from movimiento_inventario where operation_id='00000000-0000-4000-8000-000000000503'" >"$stage_dir/reject-causal.txt" 2>&1; then
  fail 'Restore perdió la inmutabilidad causal'
fi
if sql ventro_legacy "update inventario_reconciliacion set evidencia='alterada' where request_id='00000000-0000-4000-8000-000000000501'" >"$stage_dir/reject-anchor.txt" 2>&1; then
  fail 'Restore perdió protección del ancla'
fi
rg -q 'movimiento causal inmutable' "$stage_dir/reject-causal.txt" || fail 'Rechazo causal inesperado'
rg -q 'aprobación de un ancla actual' "$stage_dir/reject-anchor.txt" || fail 'Rechazo ancla inesperado'

restored="ventro-slice1-restored-${run_id}"
start_app "$restored" ventro_legacy
restored_port="$(wait_login "$restored")"
curl --silent --fail --cookie-jar "$stage_dir/cookies.txt" \
  "http://127.0.0.1:${restored_port}/login" -o "$stage_dir/login.html"
csrf_token="$(sed -n 's/.*name="_csrf" value="\([^"]*\)".*/\1/p' "$stage_dir/login.html" | head -n 1)"
[ -n "$csrf_token" ] || fail 'No se encontro CSRF del login restaurado'
curl --silent --show-error --cookie "$stage_dir/cookies.txt" \
  --cookie-jar "$stage_dir/cookies.txt" --dump-header "$stage_dir/login.headers" \
  --output /dev/null --data-urlencode 'username=admin' \
  --data-urlencode 'password=slice1_disposable_only' \
  --data-urlencode "_csrf=$csrf_token" \
  "http://127.0.0.1:${restored_port}/login"
rg -qi '^Location: (https?://[^/]+)?/dashboard' "$stage_dir/login.headers" \
  || fail 'Login restaurado fallo'
curl --silent --fail "http://127.0.0.1:${restored_port}/uploads/comprobante.txt" \
  -o "$stage_dir/http-file.txt" || fail 'Archivo restaurado no disponible por HTTP'
[ "$(sha256sum "$stage_dir/http-file.txt" | cut -d ' ' -f 1)" = "$file_hash" ] \
  || fail 'El archivo HTTP difiere del respaldo'
echo 'OK: V1–V13 desde vacío, baseline compatible, rechazo incompatible, repetición y restore verificables.'
