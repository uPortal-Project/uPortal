#!/usr/bin/env bash
# Sets up the database that RootContextImportExportTest uses on a CI
# server, kept apart from the JPA/DAO tests' database. db-integration.yml's db and db-full jobs
# both call it, so the setup is in one place.
#
#   import-test-db.sh create <vendor> <service-container-id>
#   import-test-db.sh remove
#
# <vendor> is the matrix vendor (postgres-18, mariadb-12.3, ...). <service-container-id> is
# ${{ job.services.db.id }}. PostgreSQL and SQL Server get a second database on the service
# container; Oracle gets a second user. MariaDB and MySQL need lower_case_table_names=1, which only
# takes on a server's first start and can't be set on a service container, so a second
# server is started from the same image on port 3307 with that option; "remove" stops it after the
# test. A failed step fails here, not silently, because of set -e, sqlcmd's -b and sqlplus's WHENEVER SQLERROR.
set -euo pipefail

command=${1:-}
database=uportal_import
second_server=uportal-import-db

case "$command" in
    create)
        vendor=$2
        container=$3
        case "$vendor" in
            postgres-*)
                docker exec "$container" psql -U uportal -d postgres \
                    -c "CREATE DATABASE ${database} OWNER uportal"
                ;;
            sqlserver-*)
                docker exec "$container" /opt/mssql-tools18/bin/sqlcmd -b -C -S localhost \
                    -U sa -P uPortal-Harness-1 \
                    -Q "IF DB_ID('${database}') IS NULL CREATE DATABASE ${database};
                        ALTER DATABASE ${database} SET READ_COMMITTED_SNAPSHOT ON"
                ;;
            oracle-*)
                # One statement per line, and stop on the first error (ORA messages are not a
                # process failure on their own).
                docker exec -i "$container" \
                    sqlplus -s -L system/uportal-sys@localhost/FREEPDB1 <<'SQL'
WHENEVER SQLERROR EXIT FAILURE
CREATE USER uportal_import IDENTIFIED BY uportal QUOTA UNLIMITED ON users;
GRANT CONNECT, RESOURCE, CREATE TABLE, CREATE SEQUENCE TO uportal_import;
EXIT
SQL
                ;;
            mariadb-*|mysql-*)
                image=$(docker inspect -f '{{.Config.Image}}' "$container")
                docker run -d --name "${second_server}" -p 3307:3306 \
                    -e MARIADB_ROOT_PASSWORD=uportal-root -e MARIADB_DATABASE="${database}" \
                    -e MARIADB_USER=uportal -e MARIADB_PASSWORD=uportal \
                    -e MYSQL_ROOT_PASSWORD=uportal-root -e MYSQL_DATABASE="${database}" \
                    -e MYSQL_USER=uportal -e MYSQL_PASSWORD=uportal \
                    "$image" --lower-case-table-names=1 > /dev/null
                case "$vendor" in
                    mariadb-*) ping="mariadb-admin ping -h 127.0.0.1 -u uportal -puportal" ;;
                    *) ping="mysqladmin ping -h 127.0.0.1 -u uportal -puportal" ;;
                esac
                for _ in $(seq 1 60); do
                    if docker exec "${second_server}" sh -c "${ping}" > /dev/null 2>&1; then
                        exit 0
                    fi
                    sleep 2
                done
                echo "the second ${vendor} server did not become healthy" >&2
                exit 1
                ;;
            *)
                echo "import-test-db.sh: unknown vendor ${vendor}" >&2
                exit 1
                ;;
        esac
        ;;
    remove)
        # Only MariaDB and MySQL start one; harmless when there is none.
        docker rm -f "${second_server}" > /dev/null 2>&1 || true
        ;;
    *)
        echo "usage: import-test-db.sh create <vendor> <service-container-id> | remove" >&2
        exit 1
        ;;
esac
