# docker build --build-arg SERVICO=lancamentos-service .
FROM maven:3.10.2-eclipse-temurin-27 AS build
ARG SERVICO
WORKDIR /src
COPY pom.xml .
COPY lancamentos-service/pom.xml lancamentos-service/
COPY consolidado-service/pom.xml consolidado-service/
COPY ${SERVICO}/src ${SERVICO}/src
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -pl ${SERVICO} -am package -DskipTests

FROM eclipse-temurin:21-jre
ARG SERVICO
RUN useradd --system --uid 10001 app
COPY scripts/saude.sh /saude.sh
USER 10001
COPY --from=build /src/${SERVICO}/target/${SERVICO}.jar /app/app.jar
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
