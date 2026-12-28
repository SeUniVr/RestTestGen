# Stage 1: Build Java with Gradle
FROM gradle:9.9.1-jdk25 AS java-builder

WORKDIR /app

COPY build.gradle* ./
COPY src/ ./src/

RUN gradle clean build -x test

# Stage 2: Runtime (Stable Baslines 3 Python + RestTestGen Java)
FROM python:3.12-slim-bookworm AS runtime

WORKDIR /app

# Copy built JAR from build stage
COPY --from=java-builder /app/build/libs/*-all.jar ./rtg.jar

# Copy Python source from host
COPY ./src/main/python/deeprest /app

# Java 25 runtime (Eclipse Temurin JRE, same build as the main Dockerfile)
ENV JAVA_HOME=/opt/java/openjdk
ENV PATH="${JAVA_HOME}/bin:${PATH}"
COPY --from=eclipse-temurin:25-jre-jammy /opt/java/openjdk ${JAVA_HOME}

# PyTorch for CPU only: the agent is too small to benefit from a GPU, whose libraries take several GB
RUN pip install --no-cache-dir --extra-index-url https://download.pytorch.org/whl/cpu -r requirements.txt

RUN chmod +x entrypoint.sh

RUN mkfifo /app/j2p /app/p2j

ENTRYPOINT ["./entrypoint.sh"]