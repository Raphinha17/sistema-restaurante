#!/usr/bin/env bash
# Dos despliegues app + PostgreSQL independientes con usuarios y archivos sintéticos.
set -euo pipefail

repo_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
run_id="$(date +%s)-$$"
stage="$(mktemp -d /tmp/ventro-slice2.XXXXXX)"
network="ventro-slice2-${run_id}"
image="ventro-slice2:${run_id}"
pg_a="ventro-slice2-pga-${run_id}"
pg_b="ventro-slice2-pgb-${run_id}"
app_a="ventro-slice2-appa-${run_id}"
app_b="ventro-slice2-appb-${run_id}"
fail() { echo "ERROR: $*" >&2; exit 1; }
cleanup() {
  docker rm -fv "$app_a" "$app_b" "$pg_a" "$pg_b" "ventro-slice2-missing-${run_id}" "ventro-slice2-mismatch-${run_id}" >/dev/null 2>&1 || true
  docker network rm "$network" >/dev/null 2>&1 || true
  docker image rm "$image" >/dev/null 2>&1 || true
  rm -rf "$stage"
}
trap cleanup EXIT

cp "$repo_dir/pom.xml" "$repo_dir/Dockerfile" "$repo_dir/.dockerignore" "$stage/"
cp -a "$repo_dir/src" "$stage/"
mkdir -p "$stage/uploads-a" "$stage/uploads-b"
printf 'archivo A sintetico\n' > "$stage/uploads-a/aislado.txt"
printf 'archivo B sintetico\n' > "$stage/uploads-b/aislado.txt"
docker network create "$network" >/dev/null
docker build --quiet -t "$image" "$stage" >/dev/null

start_pg() {
  docker run -d --rm --name "$1" --network "$network" --network-alias "$2" \
    --tmpfs /var/lib/postgresql/data:rw,size=256m \
    -e POSTGRES_DB="$3" -e POSTGRES_USER="$4" \
    -e POSTGRES_PASSWORD="$5" postgres:15-alpine >/dev/null
  for _ in $(seq 1 60); do
    if docker exec "$1" pg_isready -U "$4" -d "$3" >/dev/null 2>&1; then return; fi
    sleep 1
  done
  fail "PostgreSQL $1 no arrancó"
}
start_pg "$pg_a" slice2-a-db ventro_a slice2a slice2_a_db_disposable
start_pg "$pg_b" slice2-b-db ventro_b slice2b slice2_b_db_disposable
if docker run --rm --network "$network" -e PGPASSWORD=slice2_a_db_disposable \
    postgres:15-alpine psql -h slice2-b-db -U slice2a -d ventro_b -At -c 'select 1' >/dev/null 2>&1; then
  fail 'Credencial PostgreSQL de A accedió a B'
fi

start_app() {
  local name="$1" db_host="$2" db_name="$3" restaurant="$4" branch="$5" username="$6" password="$7" uploads="$8"
  shift 8
  local db_user=slice2a db_password=slice2_a_db_disposable
  if [ "$db_host" = slice2-b-db ]; then db_user=slice2b; db_password=slice2_b_db_disposable; fi
  docker run -d --name "$name" --network "$network" -p 127.0.0.1::8080 \
    -v "$uploads:/uploads" -e UPLOAD_DIR=/uploads \
    -e DB_URL="jdbc:postgresql://${db_host}:5432/${db_name}" \
    -e DB_USER="$db_user" -e DB_PASSWORD="$db_password" \
    -e VENTRO_RESTAURANT_ID="$restaurant" -e VENTRO_BRANCH_ID="$branch" \
    -e VENTRO_BOOTSTRAP_ADMIN_USERNAME="$username" \
    -e VENTRO_BOOTSTRAP_ADMIN_PASSWORD="$password" \
    -e VENTRO_ATTENDANCE_PIN_PEPPER=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY= \
    "$@" "$image" >/dev/null
}
restaurant_a=00000000-0000-4000-8000-0000000000a1
branch_a=00000000-0000-4000-8000-0000000000a2
restaurant_b=00000000-0000-4000-8000-0000000000b1
branch_b=00000000-0000-4000-8000-0000000000b2
pass_a='slice2_a_disposable_password'
pass_b='slice2_b_disposable_password'
start_app "$app_a" slice2-a-db ventro_a "$restaurant_a" "$branch_a" aadmin "$pass_a" "$stage/uploads-a"
start_app "$app_b" slice2-b-db ventro_b "$restaurant_b" "$branch_b" badmin "$pass_b" "$stage/uploads-b"

wait_login() {
  local name="$1" port
  port="$(docker port "$name" 8080/tcp | sed -n 's/.*://p')"
  for _ in $(seq 1 90); do
    if curl --silent --fail --output /dev/null "http://127.0.0.1:${port}/login"; then echo "$port"; return; fi
    if [ "$(docker inspect -f '{{.State.Running}}' "$name")" = false ]; then break; fi
    sleep 1
  done
  docker logs --tail 50 "$name" >&2
  fail "No arrancó $name"
}
port_a="$(wait_login "$app_a")"
port_b="$(wait_login "$app_b")"
sql() {
  local db_user=slice2a
  if [ "$1" = "$pg_b" ]; then db_user=slice2b; fi
  docker exec "$1" psql -X -v ON_ERROR_STOP=1 -U "$db_user" -d "$2" -At -c "$3"
}
[ "$(sql "$pg_a" ventro_a 'select count(*) from deployment_identity')" = 1 ] || fail 'Identidad A ausente'
[ "$(sql "$pg_b" ventro_b 'select count(*) from deployment_identity')" = 1 ] || fail 'Identidad B ausente'
[ "$(sql "$pg_a" ventro_a 'select restaurant_id from deployment_identity')" = "$restaurant_a" ] || fail 'Identidad A incorrecta'
[ "$(sql "$pg_b" ventro_b 'select restaurant_id from deployment_identity')" = "$restaurant_b" ] || fail 'Identidad B incorrecta'
sql "$pg_a" ventro_a "insert into categoria(id,nombre,tipo,activo) values (1001,'Catalogo solo A','MENU',true)" >/dev/null
sql "$pg_b" ventro_b "insert into categoria(id,nombre,tipo,activo) values (2002,'Catalogo solo B','MENU',true)" >/dev/null

login() {
  local port="$1" username="$2" password="$3" cookies="$4" label="$5" csrf
  curl --silent --fail --cookie-jar "$cookies" "http://127.0.0.1:${port}/login" -o "$stage/${label}.html"
  csrf="$(sed -n 's/.*name="_csrf" value="\([^"]*\)".*/\1/p' "$stage/${label}.html" | head -n 1)"
  [ -n "$csrf" ] || fail 'Login sin CSRF'
  curl --silent --show-error --cookie "$cookies" --cookie-jar "$cookies" \
    --dump-header "$stage/${label}.headers" --output /dev/null \
    --data-urlencode "username=$username" --data-urlencode "password=$password" \
    --data-urlencode "_csrf=$csrf" "http://127.0.0.1:${port}/login"
}
login "$port_a" aadmin "$pass_a" "$stage/a.cookies" a
login "$port_b" badmin "$pass_b" "$stage/b.cookies" b
rg -qi '^Location: (https?://[^/]+)?/dashboard' "$stage/a.headers" || fail 'Login A'
rg -qi '^Location: (https?://[^/]+)?/dashboard' "$stage/b.headers" || fail 'Login B'
login "$port_b" aadmin "$pass_a" "$stage/foreign.cookies" foreign
rg -qi '^Location: (https?://[^/]+)?/login\?error=true' "$stage/foreign.headers" || fail 'Credenciales A aceptadas en B'

url_b="http://127.0.0.1:${port_b}"
curl --silent --fail --cookie "$stage/b.cookies" "$url_b/categorias/menu" -o "$stage/b.category"
rg -q 'Catalogo solo B' "$stage/b.category" || fail 'B no ve sus datos'
! rg -q 'Catalogo solo A' "$stage/b.category" || fail 'B ve datos de A'
session_b="$(awk '$6 == "JSESSIONID" { value=$7 } END { print value }' "$stage/b.cookies")"
[ -n "$session_b" ] || fail 'Falta sesión B'
status="$(curl --silent --cookie "JSESSIONID=$session_b" --write-out '%{http_code}' \
  -H 'Host: a.controlado.invalid' -H 'X-Tenant-ID: public' \
  -H 'X-Forwarded-Host: a.controlado.invalid' -H 'Forwarded: host=a.controlado.invalid' \
  "$url_b/categorias/menu?tenant=$restaurant_a&restaurant_id=$restaurant_a" -o "$stage/b.manipulated")"
[ "$status" = 200 ] || fail "Host/header alteró respuesta B (HTTP $status)"
rg -q 'Catalogo solo B' "$stage/b.manipulated" || fail 'Host/header cambió datos B'
! rg -q 'Catalogo solo A' "$stage/b.manipulated" || fail 'Host/header expuso A'
foreign_status="$(curl --silent --cookie "$stage/b.cookies" --write-out '%{http_code}' \
  --dump-header "$stage/foreign-id.headers" "$url_b/categorias/menu/editar/1001" -o "$stage/foreign-id")"
[ "$foreign_status" = 302 ] || fail 'ID de A fue resuelto en B'
rg -qi '^Location: (https?://[^/]+)?/categorias/menu' "$stage/foreign-id.headers" \
  || fail 'ID de A no fue tratado como inexistente'
[ "$(sql "$pg_b" ventro_b 'select count(*) from categoria where id=1001')" = 0 ] || fail 'ID de A existe en B'
session_a="$(awk '$6 == "JSESSIONID" { value=$7 } END { print value }' "$stage/a.cookies")"
[ -n "$session_a" ] || fail 'Falta sesión A'
cross_status="$(curl --silent --cookie "JSESSIONID=$session_a" --write-out '%{http_code}' \
  --dump-header "$stage/cross-session.headers" "$url_b/categorias/menu" -o /dev/null)"
[ "$cross_status" = 302 ] || fail 'Sesión A accedió a B'
rg -qi '^Location: (https?://[^/]+)?/login' "$stage/cross-session.headers" || fail 'Sesión A no fue rechazada en B'

curl --silent --fail "http://127.0.0.1:${port_a}/uploads/aislado.txt" -o "$stage/file-a"
curl --silent --fail -H 'Host: a.controlado.invalid' -H 'X-Tenant-ID: public' \
  "$url_b/uploads/aislado.txt?tenant=$restaurant_a" -o "$stage/file-b"
cmp "$stage/uploads-a/aislado.txt" "$stage/file-a" || fail 'Archivo A incorrecto'
cmp "$stage/uploads-b/aislado.txt" "$stage/file-b" || fail 'Archivo B cambiado por header'

# Una BD nueva sin contraseña de alta debe fallar; una BD ya ligada no admite otra identidad.
docker exec "$pg_b" createdb -U slice2b ventro_missing
missing="ventro-slice2-missing-${run_id}"
start_app "$missing" slice2-b-db ventro_missing "$restaurant_b" "$branch_b" missing 'temporary_disposable_password' "$stage/uploads-b" \
  -e VENTRO_BOOTSTRAP_ADMIN_PASSWORD=
for _ in $(seq 1 90); do
  [ "$(docker inspect -f '{{.State.Running}}' "$missing")" = false ] && break
  sleep 1
done
[ "$(docker inspect -f '{{.State.ExitCode}}' "$missing")" != 0 ] || fail 'Arranque sin secreto permitió acceso'
docker logs "$missing" 2>&1 | rg -q 'BD sin usuarios: configurar' || fail 'Falta error explícito de secreto'
! docker logs "$missing" 2>&1 | rg -q 'Tomcat started on port' || fail 'Servicio aceptó peticiones sin secreto'
mismatch="ventro-slice2-mismatch-${run_id}"
start_app "$mismatch" slice2-b-db ventro_b "$restaurant_a" "$branch_a" badmin "$pass_b" "$stage/uploads-b"
for _ in $(seq 1 90); do
  [ "$(docker inspect -f '{{.State.Running}}' "$mismatch")" = false ] && break
  sleep 1
done
[ "$(docker inspect -f '{{.State.ExitCode}}' "$mismatch")" != 0 ] || fail 'BD B aceptó identidad A'
docker logs "$mismatch" 2>&1 | rg -q 'identidad configurada no coincide' || fail 'Falta error de identidad'
! docker logs "$mismatch" 2>&1 | rg -q 'Tomcat started on port' || fail 'Servicio aceptó peticiones con identidad ajena'

echo 'OK: dos despliegues independientes, credenciales, IDs, headers/Host, uploads y fallos cerrados.'
