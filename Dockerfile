# syntax=docker/dockerfile:1.7

# ---------------------------------------------------------------------------------------------
# Build: compila o reator Maven (core, integration, mocks e bff) com o Maven Wrapper. Os testes
# rodam no ./mvnw verify (CI/local), não aqui: a imagem não depende de Docker-in-Docker.
# ---------------------------------------------------------------------------------------------
FROM eclipse-temurin:25-jdk AS build
WORKDIR /workspace

COPY mvnw ./
COPY .mvn .mvn
COPY pom.xml ./
COPY checkout-core/pom.xml checkout-core/
COPY checkout-integration/pom.xml checkout-integration/
COPY external-mocks/pom.xml external-mocks/
COPY checkout-bff/pom.xml checkout-bff/
COPY checkout-core/src checkout-core/src
COPY checkout-integration/src checkout-integration/src
COPY external-mocks/src external-mocks/src
COPY checkout-bff/src checkout-bff/src

# Cache do ~/.m2 entre builds (BuildKit): rebuilds só baixam o que mudou.
RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw -B -q -pl checkout-bff -am package -DskipTests -Djacoco.skip=true \
 && java -Djarmode=tools -jar checkout-bff/target/checkout-bff-*.jar \
        extract --layers --launcher --destination /workspace/extracted

# ---------------------------------------------------------------------------------------------
# Runtime: só o JRE e o jar em camadas (dependências mudam pouco; o código da aplicação, muito).
# ---------------------------------------------------------------------------------------------
FROM eclipse-temurin:25-jre
WORKDIR /app

RUN groupadd --system --gid 10001 spring \
 && useradd --system --uid 10001 --gid spring --no-create-home --shell /usr/sbin/nologin spring

COPY --from=build --chown=spring:spring /workspace/extracted/dependencies/ ./
COPY --from=build --chown=spring:spring /workspace/extracted/spring-boot-loader/ ./
COPY --from=build --chown=spring:spring /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build --chown=spring:spring /workspace/extracted/application/ ./

USER spring:spring
EXPOSE 8080

ENV SPRING_PROFILES_ACTIVE=docker \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"

ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
