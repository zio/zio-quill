#!/usr/bin/env bash
# usage: setup_postgres.sh <host> <port> <schema> <doobie schema>
set -e

command -v psql > /dev/null || { echo "psql is not installed" >&2; exit 1; }
host=$1
port=$2
schema=$3
doobie_schema=$4

echo "Waiting for Postgres"
until psql --host $host --port $port --username postgres -c "select 1" &> /dev/null; do
    echo "## Tapping Postgres Connection> psql --host $host --port $port --username postgres -c 'select 1'"
    psql --host $host --port $port --username postgres -c "select 1" || true
    sleep 5;
done
echo "Connected to Postgres"

for database in codegen_test quill_test doobie_test; do
    psql --host $host --port $port -U postgres -v ON_ERROR_STOP=1 -c "DROP DATABASE IF EXISTS $database"
done

echo "Postgres: Create codegen_test"
psql --host $host --port $port -U postgres -v ON_ERROR_STOP=1 -c "CREATE DATABASE codegen_test"
echo "Postgres: Create quill_test"
psql --host $host --port $port -U postgres -v ON_ERROR_STOP=1 -c "CREATE DATABASE quill_test"
echo "Postgres: Write Schema to quill_test"
psql --host $host --port $port -U postgres -v ON_ERROR_STOP=1 -d quill_test -a -q -f $schema
echo "Postgres: Create doobie_test"
psql --host $host --port $port -U postgres -v ON_ERROR_STOP=1 -c "CREATE DATABASE doobie_test"
echo "Postgres: Write Schema to doobie_test"
psql --host $host --port $port -U postgres -v ON_ERROR_STOP=1 -d doobie_test -a -q -f $doobie_schema
