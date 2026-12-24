#!/usr/bin/env bash
# usage: setup_sqlite.sh <db file> <schema>
set -e

command -v sqlite3 > /dev/null || { echo "sqlite3 is not installed" >&2; exit 1; }
db_file=$1
schema=$2

echo "Creating $db_file with the $schema script"
mkdir -p "$(dirname "$db_file")"
rm -f "$db_file"
sqlite3 -bail "$db_file" < "$schema"

echo "Sqlite ready!"
