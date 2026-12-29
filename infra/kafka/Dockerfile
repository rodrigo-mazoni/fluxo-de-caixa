# O Kafka oficial, sem as falhas já corrigidas em Java, Alpine, snappy e lz4 desde que a imagem dele saiu.
# Dispensável quando a busca de falhas do CI passar com a imagem oficial.
FROM apache/kafka:4.4.0 AS oficial
USER root
# Os .jsa só aceleram a partida e valem apenas para a versão exata do Java que os gerou.
RUN rm /opt/kafka/*.jsa /opt/kafka/libs/snappy-java-*.jar /opt/kafka/libs/lz4-java-*.jar \
 && sed -i 's/ -XX:SharedArchiveFile=[^"]*//' /etc/kafka/docker/launch

FROM eclipse-temurin:25-jre-alpine
RUN apk upgrade --no-cache && apk add --no-cache bash gcompat procps-ng \
 && adduser -D -H -u 1000 appuser \
 && mkdir -p /var/lib/kafka/data /etc/kafka/secrets /mnt/shared/config /usr/logs \
 && chown -R appuser /var/lib/kafka /etc/kafka /mnt/shared/config /usr/logs
COPY --from=oficial --chown=appuser:appuser /opt/kafka /opt/kafka
COPY --from=oficial --chown=appuser:appuser /etc/kafka/docker /etc/kafka/docker
ADD --chown=appuser:appuser --chmod=644 \
    --checksum=sha256:35228628442e4b9797681c7cbd3b26594f6da3379159dbd0cb07094ed3aece0d \
    https://repo.maven.apache.org/maven2/org/xerial/snappy/snappy-java/1.1.10.9/snappy-java-1.1.10.9.jar /opt/kafka/libs/
ADD --chown=appuser:appuser --chmod=644 \
    --checksum=sha256:58c8e0b813960d2a248e050c353baea73139b48a2ffc55382d42c69707e17325 \
    https://repo.maven.apache.org/maven2/at/yawk/lz4/lz4-java/1.11.4/lz4-java-1.11.4.jar /opt/kafka/libs/
USER appuser
CMD ["/etc/kafka/docker/run"]
