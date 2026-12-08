#!/usr/bin/env bash
# Runs inside the SQL Server container.
# usage: setup_sqlserver.sh <schema>
set -e

function sqlcmd() {
    /opt/mssql-tools/bin/sqlcmd -b -S 127.0.0.1 -U SA -P "QuillRocks!" "$@"
}

echo "Waiting for SqlServer"
until sqlcmd -Q "select 1" &> /dev/null; do
    sleep 5;
done
echo "Connected to SqlServer"

for database in codegen_test alpha bravo quill_test; do
    sqlcmd -Q "DROP DATABASE IF EXISTS $database"
done

sqlcmd -Q "CREATE DATABASE codegen_test"
sqlcmd -Q "CREATE DATABASE alpha"
sqlcmd -Q "CREATE DATABASE bravo"
sqlcmd -Q "CREATE DATABASE quill_test"
sqlcmd -d quill_test -i $1
