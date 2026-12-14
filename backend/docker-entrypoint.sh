#!/bin/sh
# Container start-up for the OpsPilot backend.
#
# Hosting platforms (Render, Railway, Neon, Heroku-style) hand over the database as ONE url:
#   DATABASE_URL=postgresql://user:password@host[:port]/dbname?sslmode=require
# Spring wants a JDBC url plus a separate username and password, so it is split here.
# An explicit DB_URL always wins, so docker compose and the AWS setup keep working unchanged.
set -eu

if [ -z "${DB_URL:-}" ] && [ -n "${DATABASE_URL:-}" ]; then
  rest="${DATABASE_URL#*://}"   # user:password@host:port/db?params
  creds="${rest%@*}"            # up to the LAST "@" (a password may contain one)
  location="${rest##*@}"        # host:port/db?params
  location="${location%%\?*}"   # drop libpq-only params (channel_binding=...) that JDBC does not know
  # Neon's "-pooler" host is PgBouncer in transaction mode, which Flyway's migration lock does not like:
  # use the direct host of the same database instead
  location=$(printf '%s' "$location" | sed 's/-pooler\././')
  export DB_URL="jdbc:postgresql://${location}?sslmode=${DB_SSLMODE:-require}"
  export DB_USERNAME="${DB_USERNAME:-${creds%%:*}}"
  export DB_PASSWORD="${DB_PASSWORD:-${creds#*:}}"
fi

# Render and similar hosts say which port to listen on through PORT
if [ -z "${SERVER_PORT:-}" ] && [ -n "${PORT:-}" ]; then
  export SERVER_PORT="$PORT"
fi

exec java org.springframework.boot.loader.launch.JarLauncher "$@"
