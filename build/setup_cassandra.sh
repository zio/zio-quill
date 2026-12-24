#!/usr/bin/env bash
# Runs inside the Cassandra container.
# usage: setup_cassandra.sh <schema>
set -e

echo "Waiting for Cassandra"
until cqlsh 127.0.0.1 -e "describe cluster" &> /dev/null; do
    sleep 5;
done
echo "Connected to Cassandra"

cqlsh 127.0.0.1 -e "DROP KEYSPACE IF EXISTS quill_test; DROP KEYSPACE IF EXISTS quill_test_2"
cqlsh 127.0.0.1 -f $1
