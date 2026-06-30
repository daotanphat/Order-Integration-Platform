# syntax=docker/dockerfile:1

FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /workspace

COPY pom.xml .
COPY oms-shared-kernel/pom.xml oms-shared-kernel/pom.xml
COPY oms-platform/pom.xml oms-platform/pom.xml
COPY oms-catalog/pom.xml oms-catalog/pom.xml
COPY oms-order/pom.xml oms-order/pom.xml
COPY oms-inventory/pom.xml oms-inventory/pom.xml
COPY oms-fulfillment/pom.xml oms-fulfillment/pom.xml
COPY oms-integration-marketplace/pom.xml oms-integration-marketplace/pom.xml
COPY oms-integration-downstream/pom.xml oms-integration-downstream/pom.xml
COPY oms-analytics/pom.xml oms-analytics/pom.xml
COPY oms-application/pom.xml oms-application/pom.xml

RUN apk add --no-cache maven
RUN mvn -B -pl oms-application -am dependency:go-offline -DskipTests

COPY . .
RUN mvn -B -pl oms-application -am package -DskipTests

FROM eclipse-temurin:21-jre-alpine AS runtime
WORKDIR /app

RUN addgroup -S oms && adduser -S oms -G oms
USER oms

COPY --from=build /workspace/oms-application/target/oms-application-*.jar app.jar

ENV JAVA_OPTS="-XX:MaxRAMPercentage=75.0 -XX:+UseContainerSupport"
EXPOSE 8080

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
