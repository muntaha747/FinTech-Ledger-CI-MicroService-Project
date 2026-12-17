# ---------- Stage 1: build the jar ----------
FROM maven:3.9-eclipse-temurin-17 AS build

WORKDIR /build

COPY pom.xml .

RUN mvn -B dependency:go-offline

COPY src ./src

RUN mvn -B package -DskipTests -Ddependency-check.skip=true

# ---------- Stage 2: run it on distroless ----------
FROM gcr.io/distroless/java17-debian12:nonroot

WORKDIR /app

COPY --from=build /build/target/ledger-service-1.0.0.jar app.jar

USER nonroot

EXPOSE 8080

ENTRYPOINT ["/usr/bin/java", "-jar", "/app/app.jar"]
