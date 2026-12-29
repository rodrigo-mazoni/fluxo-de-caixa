# docker build --build-arg SERVICO=lancamentos-service .
FROM maven:3.9-eclipse-temurin-21 AS build
ARG SERVICO
WORKDIR /src
COPY pom.xml .
COPY lancamentos-service/pom.xml lancamentos-service/
COPY consolidado-service/pom.xml consolidado-service/
COPY ${SERVICO}/src ${SERVICO}/src
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -pl ${SERVICO} -am package -DskipTests

# Alpine: só o necessário para rodar Java. Menos programas na imagem, menos falhas para corrigir.
FROM eclipse-temurin:21-jre-alpine
ARG SERVICO
RUN apk upgrade --no-cache && adduser -S -D -H -u 10001 app
USER 10001
COPY --from=build /src/${SERVICO}/target/${SERVICO}.jar /app/app.jar
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
