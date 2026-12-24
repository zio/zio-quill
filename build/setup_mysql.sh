#!/usr/bin/env bash
# usage: setup_mysql.sh <host> <port> <schema>
set -e

command -v mysql > /dev/null || { echo "mysql is not installed" >&2; exit 1; }
host=$1
port=$2
schema=$3
MYSQL_ROOT_PASSWORD=root

function mysql_root() {
    # If --protocol not set, --port is silently ignored so need to have it
    mysql --protocol=tcp --host=$host --password="$MYSQL_ROOT_PASSWORD" --port=$port -u root "$@"
}

echo "Waiting for MySql"
until mysql_root -e "select 1" &> /dev/null; do
    echo "Tapping MySQL Connection, this may show an error"
    mysql_root -e "select 1" || true
    sleep 5;
done
echo "Connected to MySql"

mysql_root -e "DROP DATABASE IF EXISTS codegen_test; DROP DATABASE IF EXISTS quill_test; DROP USER IF EXISTS 'finagle'@'%';"

echo "MySql: Create codegen_test"
mysql_root -e "CREATE DATABASE codegen_test;"
echo "MySql: Create quill_test"
mysql_root -e "CREATE DATABASE quill_test;"
echo "MySql: Write Schema to quill_test"
mysql_root quill_test < $schema
echo "MySql: Create finagle user"
mysql_root -e "CREATE USER 'finagle'@'%' IDENTIFIED BY 'finagle';"
echo "MySql: Grant finagle user"
mysql_root -e "GRANT ALL PRIVILEGES ON * . * TO 'finagle'@'%';"
echo "MySql: Flush the grant"
mysql_root -e "FLUSH PRIVILEGES;"
