# Stage 1: Build Java with Gradle
FROM gradle:9.9.1-jdk25 AS builder

WORKDIR /app

COPY build.gradle* ./
COPY src/ ./src/

RUN gradle clean build -x test

# Stage 2: Runtime (Eclipse Temurin 25 JRE)
FROM eclipse-temurin:25-jre-jammy AS runtime

WORKDIR /app

# Copy built JAR from build stage
COPY --from=builder /app/build/libs/*-all.jar ./rtg.jar

# The arguments of the container are those of RestTestGen (the last element is the name of the shell)
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar rtg.jar \"$@\"", "rtg"]
