#!/usr/bin/env bash
# Red de seguridad del estado heredado. No usa Compose, .env ni volúmenes persistentes.
set -euo pipefail

repo_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
run_id="$(date +%s)-$$"
stage_dir="$(mktemp -d /tmp/ventro-slice0.XXXXXX)"
network="ventro-slice0-${run_id}"
pg="ventro-slice0-db-${run_id}"
app="ventro-slice0-app-${run_id}"
image="ventro-slice0:${run_id}"

cleanup() {
  docker rm -f "$app" "$pg" >/dev/null 2>&1 || true
  docker network rm "$network" >/dev/null 2>&1 || true
  docker image rm "$image" >/dev/null 2>&1 || true
  # Maven escribe como root dentro del contenedor; borrar allí sus archivos temporales.
  docker run --rm -v "$stage_dir:/cleanup" --entrypoint sh \
    maven:3.9.6-eclipse-temurin-21 -c 'rm -rf /cleanup/.m2 /cleanup/target' >/dev/null 2>&1 || true
  rm -rf "$stage_dir" 2>/dev/null || true
}
trap cleanup EXIT

# Lista positiva: ni .env, ni secretos/volúmenes existentes entran al build o a Maven.
cp "$repo_dir/pom.xml" "$repo_dir/Dockerfile" "$repo_dir/.dockerignore" "$stage_dir/"
cp -a "$repo_dir/src" "$stage_dir/"
mkdir "$stage_dir/.m2"
# El contexto de la imagen solo necesita pom/src; excluir cache y resultados Maven.
printf '\n.m2/\ntarget/\n' >> "$stage_dir/.dockerignore"

docker network create "$network" >/dev/null
docker run -d --rm --name "$pg" --network "$network" \
  --network-alias ventro-slice0-pg \
  --tmpfs /var/lib/postgresql/data:rw,size=256m \
  -e POSTGRES_DB=ventro_slice0 -e POSTGRES_USER=slice0 \
  -e POSTGRES_PASSWORD=slice0_disposable_only \
  postgres:15-alpine >/dev/null

ready=false
for _ in $(seq 1 60); do
  if docker exec "$pg" pg_isready -U slice0 -d ventro_slice0 >/dev/null 2>&1; then
    ready=true
    break
  fi
  sleep 1
done
if [ "$ready" != true ]; then
  docker logs "$pg"
  exit 1
fi

maven() {
  docker run --rm --network "$network" \
    -v "$stage_dir:/work" -w /work \
    -v "$stage_dir/.m2:/root/.m2" \
    -e VENTRO_BOOTSTRAP_ADMIN_USERNAME=admin \
    -e VENTRO_BOOTSTRAP_ADMIN_PASSWORD=slice0_disposable_only \
    -e VENTRO_ATTENDANCE_PIN_PEPPER=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY= \
    maven:3.9.6-eclipse-temurin-21 mvn --batch-mode --no-transfer-progress "$@"
}

echo '== Build limpio y suite completa (Java 21 / PostgreSQL 15) =='
maven clean verify
echo '== Segunda ejecución sobre la misma BD descartable =='
maven test

echo '== Arranque del artefacto real con esquema validado =='
docker build -q -t "$image" "$stage_dir" >/dev/null
docker run -d --rm --name "$app" --network "$network" \
  -p 127.0.0.1::8080 \
  -e DB_URL=jdbc:postgresql://ventro-slice0-pg:5432/ventro_slice0 \
  -e DB_USER=slice0 -e DB_PASSWORD=slice0_disposable_only \
  -e VENTRO_BOOTSTRAP_ADMIN_USERNAME=admin \
  -e VENTRO_BOOTSTRAP_ADMIN_PASSWORD=slice0_disposable_only \
  -e VENTRO_ATTENDANCE_PIN_PEPPER=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY= \
  -e VENTRO_RESTAURANT_ID=00000000-0000-4000-8000-000000000001 \
  -e VENTRO_BRANCH_ID=00000000-0000-4000-8000-000000000002 \
  -e JPA_DDL_AUTO=validate \
  -e SPRING_JPA_PROPERTIES_HIBERNATE_HBM2DDL_AUTO=validate \
  -e UPLOAD_DIR=/tmp/ventro-slice0-uploads \
  "$image" >/dev/null
port="$(docker port "$app" 8080/tcp | sed -n 's/.*://p')"
started=false
for _ in $(seq 1 90); do
  if curl --silent --fail --output /dev/null "http://127.0.0.1:${port}/login"; then
    started=true
    break
  fi
  sleep 1
done
if [ "$started" != true ]; then
  docker logs "$app"
  exit 1
fi
echo "OK: /login HTTP 200; esquema validado. Contenedores descartables se eliminan al salir."
