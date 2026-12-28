#!/bin/bash
set -e

# Starts the LLM server of the image, unless another one is given, and then DeepREST
if [ -z "$LLM_URL" ]; then
    LLM_PORT="${LLM_PORT:-18080}"

    # Four requests in parallel, without reasoning. By default, the server would cache the prompts in up to 8 GB of memory
    echo "Starting LLM server..."
    /app/llama-server --model /models/model.gguf --host 127.0.0.1 --port "$LLM_PORT" --threads "${LLM_THREADS:-4}" \
        --ctx-size 16384 --parallel 4 --reasoning-budget 0 --cache-ram 0 --no-ui > /tmp/llm-server.log 2>&1 &
    LLM_PID=$!

    for (( i = 0; i < 300; i++ )); do
        sleep 1
        if ! kill -0 "$LLM_PID" 2>/dev/null; then
            break
        fi
        if curl -sf "http://127.0.0.1:$LLM_PORT/health" > /dev/null; then
            LLM_READY=true
            break
        fi
    done

    if [ "$LLM_READY" != true ]; then
        tail -n 20 /tmp/llm-server.log >&2
        echo "ERROR: the LLM server did not start. If port $LLM_PORT is in use, choose another one with LLM_PORT." >&2
        exit 1
    fi
    export LLM_URL="http://127.0.0.1:$LLM_PORT/v1"
fi

exec ./entrypoint.sh "$@"
