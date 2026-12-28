#!/bin/sh
# Starts a throwaway PostgreSQL next to the application (see Dockerfile.demo).
set -eu
export PATH="/usr/libexec/postgresql17:$PATH"
data=/tmp/pgdata
rm -rf "$data"
initdb -D "$data" -U app --auth=trust >/dev/null
pg_ctl -D "$data" -w -l /tmp/postgres.log \
    -o "-c listen_addresses=127.0.0.1 -c unix_socket_directories=/tmp -c shared_buffers=16MB -c max_connections=20" \
    start >/dev/null
createdb -h 127.0.0.1 -U app servicedesk
export DB_URL=jdbc:postgresql://127.0.0.1:5432/servicedesk DB_USER=app DB_PASSWORD=unused APP_DEMO=true
exec java -jar /app.jar
