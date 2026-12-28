# DeepREST with an LLM server (llama.cpp) and a small model (Qwen3.5 2B) in the same container.
# To use an NVIDIA GPU, build with: --build-arg LLAMA=server-cuda
ARG LLAMA=server

# Stage 1: Build Java with Gradle
FROM gradle:9.9.1-jdk25 AS java-builder

WORKDIR /app

COPY build.gradle* ./
COPY src/ ./src/

RUN gradle clean build -x test

# Stage 2: Runtime (llama.cpp + Stable Baselines 3 Python + RestTestGen Java)
FROM ghcr.io/ggml-org/llama.cpp:${LLAMA}-b13719 AS runtime

WORKDIR /app

# LLM (Apache 2.0 license)
ADD --checksum=sha256:aaf42c8b7c3cab2bf3d69c355048d4a0ee9973d48f16c731c0520ee914699223 \
    https://huggingface.co/unsloth/Qwen3.5-2B-GGUF/resolve/f6d5376be1edb4d416d56da11e5397a961aca8ae/Qwen3.5-2B-Q4_K_M.gguf \
    /models/model.gguf

# Java 25 runtime (Eclipse Temurin JRE, same build as the main Dockerfile)
ENV JAVA_HOME=/opt/java/openjdk
COPY --from=eclipse-temurin:25-jre-jammy /opt/java/openjdk ${JAVA_HOME}

# Same Python version as DeepREST.dockerfile. The agent is small: PyTorch only uses the CPU
COPY --from=ghcr.io/astral-sh/uv:0.14.0 /uv /usr/local/bin/uv
ENV UV_PYTHON_INSTALL_DIR=/opt/python
ENV PATH="/opt/venv/bin:${JAVA_HOME}/bin:${PATH}"
COPY ./src/main/python/deeprest/requirements.txt ./
RUN uv venv --python 3.12 /opt/venv && \
    uv pip install --python /opt/venv --no-cache --torch-backend cpu -r requirements.txt

# Copy Python source from host
COPY ./src/main/python/deeprest /app

# Copy built JAR from build stage
COPY --from=java-builder /app/build/libs/*-all.jar ./rtg.jar

RUN chmod +x entrypoint.sh entrypoint-llm.sh

RUN mkfifo /app/j2p /app/p2j

# That of the base image only checks the LLM server
HEALTHCHECK NONE

ENTRYPOINT ["./entrypoint-llm.sh"]
