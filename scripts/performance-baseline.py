"""Medición HTTP/SQL local y descartable. Requiere requests y pg_stat_statements."""

import concurrent.futures
import math
import os
import re
import statistics
import subprocess
import time
import uuid

import requests

BASE = "http://127.0.0.1:18080"
PSQL = ["psql", "-h", "127.0.0.1", "-p", "15433", "-U", "baseline", "-d", "restaurante_baseline", "-At", "-v", "ON_ERROR_STOP=1"]
PASSWORD = os.environ["BASELINE_ADMIN_PASSWORD"]
EXPECTED_CATALOG_SIZE = int(os.environ.get("EXPECTED_CATALOG_SIZE", "30"))
assert os.environ["PGPASSWORD"]  # credencial exclusiva de esta base local
assert EXPECTED_CATALOG_SIZE in (30, 60)


def sql(query):
    return subprocess.check_output(PSQL + ["-c", query], text=True).strip()


def csrf(session, path):
    response = session.get(BASE + path, timeout=30)
    assert response.status_code == 200, (path, response.status_code)
    return re.search(r'name="_csrf" value="([^"]+)', response.text).group(1)


def login():
    session = requests.Session()
    token = csrf(session, "/login")
    response = session.post(BASE + "/login", data={"username": "admin", "password": PASSWORD, "_csrf": token},
                            allow_redirects=False, timeout=30)
    assert response.status_code == 302 and "/dashboard" in response.headers.get("Location", "")
    return session


def request(session, method, path, data=None):
    start = time.perf_counter()
    response = session.request(method, BASE + path, data=data, allow_redirects=False, timeout=60)
    elapsed_ms = (time.perf_counter() - start) * 1000
    expected = (200,) if method == "GET" else (302,)
    assert response.status_code in expected, (path, response.status_code)
    return elapsed_ms, response


def percentile(samples):
    ordered = sorted(samples)
    p95 = ordered[math.ceil(len(ordered) * 0.95) - 1]
    return f"n={len(ordered)} p50={statistics.median(ordered):.2f}ms p95={p95:.2f}ms"


def reset_sql():
    sql("select pg_stat_statements_reset()")


def count_sql():
    # Excluye los comandos del medidor; informa total y solo SELECT/INSERT/UPDATE/DELETE.
    return sql("""select coalesce(sum(calls),0),
      coalesce(sum(calls) filter (where query ~* '^[[:space:]]*(select|insert|update|delete)'),0)
      from pg_stat_statements
      where dbid=(select oid from pg_database where datname=current_database())
        and userid=(select oid from pg_roles where rolname='baseline')
        and query not ilike '%pg_stat_statements%'""")


session = login()
token = csrf(session, "/pos")  # Spring rota el CSRF al autenticar.
assert sql("select count(*) from producto") == str(EXPECTED_CATALOG_SIZE), "Cargar fixture del tamaño esperado"
assert sql("select count(*) from insumo") == str(EXPECTED_CATALOG_SIZE), "Cargar fixture del tamaño esperado"
assert sql("select count(*) from ventas") == "0", "Usar una BD descartable nueva"

samples = []
for _ in range(20):
    fresh = requests.Session()
    fresh_token = csrf(fresh, "/login")
    elapsed, response = request(fresh, "POST", "/login", {"username": "admin", "password": PASSWORD, "_csrf": fresh_token})
    assert "/dashboard" in response.headers.get("Location", "")
    samples.append(elapsed)
fresh = requests.Session()
fresh_token = csrf(fresh, "/login")
reset_sql()
request(fresh, "POST", "/login", {"username": "admin", "password": PASSWORD, "_csrf": fresh_token})
print("login POST", percentile(samples), "SQL total/datos", count_sql(), flush=True)

sale = {"productoId": "1", "cantidadVendida": "1", "notas": "baseline", "metodoPago": "EFECTIVO",
        "montoEfectivo": "25", "montoTarjeta": "0", "_csrf": token}
samples = []
for _ in range(20):
    sale["idempotencyKey"] = str(uuid.uuid4())
    elapsed, response = request(session, "POST", "/pos/venta-multiple", sale)
    assert response.headers.get("Location", "").endswith("/pos")
    samples.append(elapsed)
reset_sql()
sale["idempotencyKey"] = str(uuid.uuid4())
request(session, "POST", "/pos/venta-multiple", sale)
print("venta POST", percentile(samples), "SQL total/datos", count_sql(), flush=True)
assert sql("select count(*) from ventas") == "21"

paths = {"dashboard": "/dashboard", "catalogo": "/productos", "POS": "/pos",
         "KDS": "/kds", "KDS API": "/kds/api/datos", "inventario": "/insumos",
         "predictivo": "/ia/compras", "predictivo API": "/ia/compras/api"}
for label, path in paths.items():
    for _ in range(3):
        request(session, "GET", path)
    samples = []
    for _ in range(20):
        elapsed, response = request(session, "GET", path)
        samples.append(elapsed)
    reset_sql()
    request(session, "GET", path)
    print(label, percentile(samples), "bytes", len(response.content), "SQL total/datos", count_sql(), flush=True)

def kds_twice(own_session):
    return [request(own_session, "GET", "/kds/api/datos")[0] for _ in range(2)]


clients = [login() for _ in range(5)]
with concurrent.futures.ThreadPoolExecutor(max_workers=5) as pool:
    samples = [elapsed for result in pool.map(kds_twice, clients) for elapsed in result]
print("KDS API 5 clientes/10 lecturas", percentile(samples), flush=True)
