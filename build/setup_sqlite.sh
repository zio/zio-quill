#!/usr/bin/env bash
# usage: setup_sqlite.sh <schema>
set -e

command -v sqlite3 > /dev/null || { echo "sqlite3 is not installed" >&2; exit 1; }
schema=$1

for db_file in quill-jdbc/quill_test.db quill-jdbc-test-sqlite/quill_test.db; do
    echo "Creating $db_file with the $schema script"
    rm -f $db_file
    sqlite3 -bail $db_file < $schema
    chmod a+rw $db_file
done

echo "Sqlite ready!"
