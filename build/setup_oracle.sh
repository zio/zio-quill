#!/usr/bin/env bash
# usage: setup_oracle.sh <host> <port> <sqlline classpath> <schema>
set -e

url="jdbc:oracle:thin:@$1:$2:xe"
classpath=$3
schema=$4

function sqlline() {
    java -cp "$classpath" 'sqlline.SqlLine' -u "$url" -n quill_test -p 'QuillRocks!' --showWarnings=false "$@"
}

# Poll with a real query: the listener accepts connections (ORA-12528)
# before the database instance is open.
for attempt in $(seq 60); do
    sqlline -e 'SELECT 1 FROM dual;' > /dev/null 2>&1 && break
    if [ "$attempt" -eq 60 ]; then
        echo "Oracle did not accept connections"
        exit 1
    fi
    echo "Waiting for Oracle"
    sleep 5
done

echo "Dropping existing tables"
sqlline -e "BEGIN FOR t IN (SELECT table_name FROM user_tables) LOOP EXECUTE IMMEDIATE 'DROP TABLE \"' || t.table_name || '\" CASCADE CONSTRAINTS PURGE'; END LOOP; END;"

echo "Running Oracle Setup Script"
sqlline -f "$schema"

echo "Extending Oracle Expirations"
sqlline -e "alter profile DEFAULT limit PASSWORD_REUSE_TIME unlimited; alter profile DEFAULT limit PASSWORD_LIFE_TIME  unlimited; alter profile DEFAULT limit PASSWORD_GRACE_TIME unlimited;"

echo "Connected to Oracle"
sleep 2
