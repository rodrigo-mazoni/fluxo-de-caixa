#!/usr/bin/env bash
# Sonda do contêiner: a imagem do Java não garante curl, então usa só o bash.
set -e
exec 3<>"/dev/tcp/127.0.0.1/$1"
printf 'GET /actuator/health/readiness HTTP/1.0\r\nHost: localhost\r\n\r\n' >&3
grep -q '"status":"UP"' <&3
