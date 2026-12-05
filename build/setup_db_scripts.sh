#!/usr/bin/env bash

export SQLITE_SCRIPT=quill-jdbc/src/test/resources/sql/sqlite-schema.sql
export MYSQL_SCRIPT=quill-sql-test/src/test/sql/mysql-schema.sql
export POSTGRES_SCRIPT=quill-sql-test/src/test/sql/postgres-schema.sql
export POSTGRES_DOOBIE_SCRIPT=quill-sql-test/src/test/sql/postgres-doobie-schema.sql
export SQL_SERVER_SCRIPT=quill-sql-test/src/test/sql/sqlserver-schema.sql
export ORACLE_SCRIPT=quill-sql-test/src/test/sql/oracle-schema.sql
export CASSANDRA_SCRIPT=quill-cassandra/src/test/cql/cassandra-schema.cql


function get_host() {
    if [ -z "$1" ]; then
        echo "127.0.0.1"
    else
        echo "$1"
    fi
}
# usage: setup_x <script>

function setup_sqlite() {
    # DB File in quill-jdbc
    echo "Creating sqlite DB File"
    DB_FILE=quill-jdbc/quill_test.db
    echo "Removing Previous sqlite DB File (if any)"
    rm -f $DB_FILE
    echo "Creating sqlite DB File"
    echo "(with the $SQLITE_SCRIPT script)"
    sqlite3 $DB_FILE < $SQLITE_SCRIPT
    echo "Setting permissions on sqlite DB File"
    chmod a+rw $DB_FILE

    # DB File in quill-jdbc-test-sqlite
    DB_FILE=quill-jdbc-test-sqlite/quill_test.db
    rm -f $DB_FILE
    sqlite3 $DB_FILE < $SQLITE_SCRIPT
    chmod a+rw $DB_FILE

    echo "Sqlite ready!"
}

function setup_mysql() {
    port=$2
    password=''
    if [ -z "$port" ]; then
        echo "MySQL Port not defined. Setting to default: 3306  "
        port="3306"
    else
        echo "MySQL Port specified as $port"
    fi

    connection=$1
    MYSQL_ROOT_PASSWORD=root

    echo "Waiting for MySql"
    # If --protocol not set, --port is silently ignored so need to have it
    until mysql --protocol=tcp --host=$connection --password="$MYSQL_ROOT_PASSWORD" --port=$port -u root -e "select 1" &> /dev/null; do
        echo "Tapping MySQL Connection, this may show an error> mysql --protocol=tcp --host=$connection --password='$MYSQL_ROOT_PASSWORD' --port=$port -u root -e 'select 1'"
        mysql --protocol=tcp --host=$connection --password="$MYSQL_ROOT_PASSWORD" --port=$port -u root -e "select 1" || true
        sleep 5;
    done
    echo "Connected to MySql"

    echo "**Verifying MySQL Connection> mysql --protocol=tcp --host=$connection --password='...' --port=$port -u root -e 'select 1'"
    mysql --protocol=tcp --host=$connection --password="$MYSQL_ROOT_PASSWORD" --port=$port -u root -e "select 1"

    echo "MySql: Create codegen_test"
    mysql --protocol=tcp --host=$connection --password="$MYSQL_ROOT_PASSWORD" --port=$port -u root -e "CREATE DATABASE codegen_test;"
    echo "MySql: Create quill_test"
    mysql --protocol=tcp --host=$connection --password="$MYSQL_ROOT_PASSWORD" --port=$port -u root -e "CREATE DATABASE quill_test;"
    echo "MySql: Write Schema to quill_test"
    mysql --protocol=tcp --host=$connection --password="$MYSQL_ROOT_PASSWORD" --port=$port -u root quill_test < $MYSQL_SCRIPT
    echo "MySql: Create finagle user"
    mysql --protocol=tcp --host=$connection --password="$MYSQL_ROOT_PASSWORD" --port=$port -u root -e "CREATE USER 'finagle'@'%' IDENTIFIED BY 'finagle';"
    echo "MySql: Grant finagle user"
    mysql --protocol=tcp --host=$connection --password="$MYSQL_ROOT_PASSWORD" --port=$port -u root -e "GRANT ALL PRIVILEGES ON * . * TO 'finagle'@'%';"
    echo "MySql: Flush the grant"
    mysql --protocol=tcp --host=$connection --password="$MYSQL_ROOT_PASSWORD" --port=$port -u root -e "FLUSH PRIVILEGES;"
}

function setup_postgres() {
    port=$2
    host=$1
    if [ -z "$port" ]; then
        echo "Postgres Port not defined. Setting to default: 5432"
        port="5432"
    else
        echo "Postgres Port specified as $port"
    fi
    echo "Waiting for Postgres"
    until psql --host $host --port $port --username postgres -c "select 1" &> /dev/null; do
        echo "## Tapping Postgres Connection> psql --host $host --port $port --username postgres -c 'select 1'"
        psql --host $host --port $port --username postgres -c "select 1" || true
        sleep 5;
    done
    echo "Connected to Postgres"

    echo "Postgres: Create codegen_test"
    psql --host $host --port $port -U postgres -c "CREATE DATABASE codegen_test"
    echo "Postgres: Create quill_test"
    psql --host $host --port $port -U postgres -c "CREATE DATABASE quill_test"
    echo "Postgres: Write Schema to quill_test"
    psql --host $host --port $port -U postgres -d quill_test -a -q -f $POSTGRES_SCRIPT
    echo "Postgres: Create doobie_test"
    psql --host $host --port $port -U postgres -c "CREATE DATABASE doobie_test"
    echo "Postgres: Write Schema to doobie_test"
    psql --host $host --port $port -U postgres -d doobie_test -a -q -f $POSTGRES_DOOBIE_SCRIPT
}

 function setup_cassandra() {
     host=$(get_host $1)
     echo "Waiting for Cassandra"
     until cqlsh $1 -e "describe cluster" &> /dev/null; do
         sleep 5;
     done
     echo "Connected to Cassandra"

     cqlsh $1 -f $2
 }

function setup_sqlserver() {
    host=$(get_host $1)
    echo "Waiting for SqlServer"
    until /opt/mssql-tools/bin/sqlcmd -S $1 -U SA -P "QuillRocks!" -Q "select 1" &> /dev/null; do
        sleep 5;
    done
    echo "Connected to SqlServer"

    /opt/mssql-tools/bin/sqlcmd -S $1 -U SA -P "QuillRocks!" -Q "CREATE DATABASE codegen_test"
    /opt/mssql-tools/bin/sqlcmd -S $1 -U SA -P "QuillRocks!" -Q "CREATE DATABASE alpha"
    /opt/mssql-tools/bin/sqlcmd -S $1 -U SA -P "QuillRocks!" -Q "CREATE DATABASE bravo"
    /opt/mssql-tools/bin/sqlcmd -S $1 -U SA -P "QuillRocks!" -Q "CREATE DATABASE quill_test"
    /opt/mssql-tools/bin/sqlcmd -S $1 -U SA -P "QuillRocks!" -d quill_test -i $2
}

# Poll with a real query: the listener accepts connections (ORA-12528)
# before the database instance is open.

function setup_oracle() {
    local classpath="$3/sqlline.jar:$3/ojdbc.jar"
    local url="jdbc:oracle:thin:@$1:$2:xe"

    for attempt in $(seq 60); do
        java -cp "$classpath" 'sqlline.SqlLine' \
          -u "$url" \
          -n quill_test -p 'QuillRocks!' \
          -e 'SELECT 1 FROM dual;' \
          --showWarnings=false > /dev/null 2>&1 && break
        if [ "$attempt" -eq 60 ]; then
            echo "Oracle did not accept connections"
            return 1
        fi
        echo "Waiting for Oracle"
        sleep 5
    done

    echo "Running Oracle Setup Script"
    java -cp "$classpath" 'sqlline.SqlLine' \
      -u "$url" \
      -n quill_test -p 'QuillRocks!' \
      -f "$ORACLE_SCRIPT" \
      --showWarnings=false

    echo "Extending Oracle Expirations"
    java -cp "$classpath" 'sqlline.SqlLine' \
      -u "$url" \
      -n quill_test -p 'QuillRocks!' \
      -e "alter profile DEFAULT limit PASSWORD_REUSE_TIME unlimited; alter profile DEFAULT limit PASSWORD_LIFE_TIME  unlimited; alter profile DEFAULT limit PASSWORD_GRACE_TIME unlimited;" \
      --showWarnings=false

    echo "Connected to Oracle"
    sleep 2
}

function download_sqlline() {
  mkdir -p $1
  [ -f $1/sqlline.jar ] || curl -fsSL --retry 5 'https://repo1.maven.org/maven2/sqlline/sqlline/1.12.0/sqlline-1.12.0-jar-with-dependencies.jar' -o $1/sqlline.jar
  [ -f $1/ojdbc.jar ] || curl -fsSL --retry 5 'https://repo1.maven.org/maven2/com/oracle/ojdbc/ojdbc8/19.3.0.0/ojdbc8-19.3.0.0.jar' -o $1/ojdbc.jar
}

function send_script() {
  echo "Send Script Args: 1: $1 - 2 $2 - 3: $3"
  docker cp $2 "$(docker compose ps -q $1)":/$3
}

export -f setup_sqlite
export -f setup_mysql
export -f setup_postgres
export -f setup_cassandra
export -f setup_sqlserver
export -f setup_oracle
export -f send_script