"""Create and restore a PostgreSQL archive to a NEW database. No overwrite or drop."""
import argparse
import hashlib
import os
from pathlib import Path
import re
import secrets
import subprocess
import sys

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("action", choices=["backup", "restore", "drill"])
parser.add_argument("archive", type=Path)
parser.add_argument("--project", default="nodi")
parser.add_argument("--production", action="store_true")
parser.add_argument("--native", action="store_true", help="Use PGHOST, PGPORT, PGUSER and PGDATABASE")
args = parser.parse_args()
source = os.environ["PGDATABASE"] if args.native else "nodi"
user = os.environ["PGUSER"] if args.native else "nodi"
prefix = ["docker", "compose", "-p", args.project]
if args.production:
    prefix.extend(["-f", "compose.yaml", "-f", "compose.production.yaml"])
prefix = [] if args.native else prefix + ["exec", "-T", "db"]
archive = args.archive
sidecar = archive.with_suffix(archive.suffix + ".sha256")


def run(tool, *options, **kwargs):
    return subprocess.run([*prefix, tool, "-U", user, *options], check=True, **kwargs)


def digest():
    sha = hashlib.sha256()
    with archive.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            sha.update(chunk)
    return sha.hexdigest()


def fingerprint(database):
    # Test datasets only. Compare all durable application tables, in stable order.
    def sql(query):
        return run("psql", "-XAtq", "-v", "ON_ERROR_STOP=1", "-d", database, "-c",
                   "SET TIME ZONE 'UTC'; " + query, stdout=subprocess.PIPE).stdout
    names = sql("SELECT tablename FROM pg_tables WHERE schemaname='public' "
                "AND tablename NOT IN ('spatial_ref_sys','live_outbox','push_jobs') ORDER BY 1").decode().splitlines()
    if not {"users", "payments", "trips", "flyway_schema_history"}.issubset(names):
        sys.exit("Esquema incompleto.")
    result = {}
    for name in names:
        if not re.fullmatch("[a-z_]+", name):
            sys.exit("Nome de tabela inesperado.")
        result[name] = hashlib.sha256(sql(f'SELECT md5(to_jsonb(t)::text) FROM "{name}" t ORDER BY 1')).digest()
    return result


if args.action in ("backup", "drill"):
    archive.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
    if sidecar.exists():
        sys.exit("Escolhe um nome novo.")
    with os.fdopen(os.open(archive, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600), "wb") as stream:
        run("pg_dump", "-Fc", "--no-owner", "--no-acl", "-d", source, stdout=stream)
    with sidecar.open("x") as out:
        out.write(digest() + "\n")
    print("Arquivo criado e SHA-256 registado.")
if args.action in ("restore", "drill"):
    if not secrets.compare_digest(sidecar.read_text().strip(), digest()):
        sys.exit("Resumo SHA-256 divergente. Restauro cancelado.")
    target = "nodi_restore_" + secrets.token_hex(6)
    run("createdb", "-T", "template0", target)
    print("Base isolada:", target, flush=True)
    with archive.open("rb") as stream:
        run("pg_restore", "--exit-on-error", "--single-transaction", "--no-owner", "--no-acl",
            "-d", target, stdin=stream)
    if args.action == "drill":
        before = fingerprint(source)
        if before != fingerprint(target):
            sys.exit("Dados divergentes. Repete o ensaio sem escritas concorrentes.")
        print(len(before), "tabelas verificadas. Dados equivalentes.")
    else:
        run("psql", "-X", "-v", "ON_ERROR_STOP=1", "-d", target, "-c",
            "SELECT count(*) AS viagens FROM trips; SELECT count(*) AS pagamentos FROM payments;")
    print("Restauro terminado sem substituir a origem.")
