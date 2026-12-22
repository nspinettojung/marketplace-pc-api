# syntax=docker/dockerfile:1
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /workspace
COPY pom.xml .
# copy module poms first for dependency caching
COPY api-gateway/pom.xml api-gateway/pom.xml
COPY backoffice-service/pom.xml backoffice-service/pom.xml
COPY builder-service/pom.xml builder-service/pom.xml
COPY cart-service/pom.xml cart-service/pom.xml
COPY catalog-service/pom.xml catalog-service/pom.xml
COPY compatibility-service/pom.xml compatibility-service/pom.xml
COPY identity-service/pom.xml identity-service/pom.xml
COPY inventory-service/pom.xml inventory-service/pom.xml
COPY invoicing-service/pom.xml invoicing-service/pom.xml
COPY order-service/pom.xml order-service/pom.xml
COPY payment-service/pom.xml payment-service/pom.xml
COPY review-service/pom.xml review-service/pom.xml
COPY security-common/pom.xml security-common/pom.xml
COPY seller-service/pom.xml seller-service/pom.xml
COPY shipping-service/pom.xml shipping-service/pom.xml
RUN mvn -B -q -e -DskipTests dependency:go-offline || true
COPY . .
ARG SERVICE
RUN mvn -B -q -DskipTests -pl ${SERVICE} -am package

FROM eclipse-temurin:25-jre
ARG SERVICE
WORKDIR /app
COPY --from=build /workspace/${SERVICE}/target/${SERVICE}-0.0.1-SNAPSHOT.jar app.jar
# El proceso corre con un usuario sin privilegios y sin shell de login.
RUN groupadd --system app \
    && useradd --system --gid app --home-dir /app --shell /usr/sbin/nologin app \
    && chown -R app:app /app
USER app
ENV HOME=/app
ENV JAVA_OPTS=""
ENTRYPOINT ["sh","-c","java $JAVA_OPTS -jar /app/app.jar"]
