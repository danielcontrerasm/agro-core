#!/usr/bin/env python3
"""Measure read latency, payload and SQL statements of local AgroVision endpoints.

Reads AGRO_EMAIL and AGRO_PASSWORD (a QA account). Optional: AGRO_URL (default
http://127.0.0.1:8080), and AGRO_PG_CONTAINER, AGRO_DB, AGRO_DB_USER to count SQL.
"""
import argparse
import gzip
import http.cookiejar
import json
import math
import os
import statistics
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

BASE = os.environ.get("AGRO_URL", "http://127.0.0.1:8080").rstrip("/")
CONTAINER = os.environ.get("AGRO_PG_CONTAINER")


def sql(query):
    command = ["docker", "exec", CONTAINER, "psql", "-U", os.environ.get("AGRO_DB_USER", "agro"),
               "-d", os.environ.get("AGRO_DB", "agro"), "-v", "ON_ERROR_STOP=1", "-Atc", query]
    result = subprocess.run(command, capture_output=True, text=True)
    if result.returncode:
        sys.exit(f"No se pudieron contar las sentencias SQL: {result.stderr.strip()}")
    return result.stdout.strip()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("paths", nargs="+", help="rutas bajo /api/v1, por ejemplo '/tasks?farmId=1'")
    parser.add_argument("-n", type=int, default=30, help="solicitudes medidas por ruta")
    parser.add_argument("--warmup", type=int, default=15)
    options = parser.parse_args()
    if options.n < 1:
        parser.error("-n debe ser mayor que cero")
    if urllib.parse.urlsplit(BASE).hostname not in ("localhost", "127.0.0.1", "::1"):
        sys.exit("Este script solo mide un servidor local.")

    opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))

    def call(path, body=None, headers=None):
        request = urllib.request.Request(f"{BASE}/api/v1{path}", data=body,
                                         headers={"Accept-Encoding": "gzip", **(headers or {})})
        start = time.perf_counter()
        try:
            with opener.open(request, timeout=30) as response:
                wire = response.read()
                elapsed = (time.perf_counter() - start) * 1000
                raw = gzip.decompress(wire) if response.headers.get("Content-Encoding") == "gzip" else wire
                return elapsed, raw, len(wire)
        except urllib.error.HTTPError as error:
            sys.exit(f"{path.split('?')[0]} respondió {error.code}")
        except urllib.error.URLError as error:
            sys.exit(f"No hay respuesta de {BASE}: {error.reason}")

    csrf = json.loads(call("/auth/csrf")[1])
    login = json.dumps({"email": os.environ["AGRO_EMAIL"], "password": os.environ["AGRO_PASSWORD"]}).encode()
    call("/auth/login", login, {"Content-Type": "application/json", csrf["headerName"]: csrf["token"]})

    print(f"{'ruta':50}{'p50 ms':>9}{'p95 ms':>9}{'KB':>9}{'KB red':>9}{'SQL':>7}")
    for path in options.paths:
        for _ in range(options.warmup):
            call(path)
        if CONTAINER:
            sql("select pg_stat_statements_reset()")
        samples = [call(path) for _ in range(options.n)]
        count = "-"
        if CONTAINER:
            calls = sql("select coalesce(sum(calls), 0) from pg_stat_statements s join pg_database d on d.oid = s.dbid "
                        "where d.datname = current_database() and query !~ 'pg_stat_statements' "
                        "and query ~* '^\\s*(select|with|insert|update|delete)'")
            count = f"{float(calls) / options.n:.1f}"
        times = sorted(sample[0] for sample in samples)
        p95 = times[math.ceil(0.95 * len(times)) - 1]
        _, raw, wire = samples[-1]
        print(f"{path[:49]:50}{statistics.median(times):9.1f}{p95:9.1f}{len(raw) / 1024:9.1f}{wire / 1024:9.1f}{count:>7}",
              flush=True)


if __name__ == "__main__":
    main()
