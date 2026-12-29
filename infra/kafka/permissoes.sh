#!/usr/bin/env bash
# Roda dentro do contêiner do Kafka, em segundo plano, a cada partida: dá a cada serviço só o acesso de que
# ele precisa. O que não está aqui é negado. O contêiner só fica "healthy" depois disto.
set -euo pipefail
TOPICO=lancamentos.registrados.v1
ADMIN=/tmp/admin.properties
rm -f /tmp/permissoes-prontas
umask 077
cat > "$ADMIN" <<FIM
security.protocol=SASL_PLAINTEXT
sasl.mechanism=PLAIN
sasl.jaas.config=org.apache.kafka.common.security.plain.PlainLoginModule required username="admin" password="$SENHA_ADMIN";
FIM

permitir() {
  /opt/kafka/bin/kafka-acls.sh --bootstrap-server localhost:9092 --command-config "$ADMIN" --add "$@" > /dev/null
}

until permitir --allow-principal User:lancamentos --producer --topic "$TOPICO" 2> /dev/null; do sleep 1; done
permitir --allow-principal User:consolidado --consumer --topic "$TOPICO" --group consolidado-service
permitir --allow-principal User:consolidado --operation Create --topic "$TOPICO"
permitir --allow-principal User:consolidado --producer --topic "$TOPICO.dlq"
touch /tmp/permissoes-prontas
