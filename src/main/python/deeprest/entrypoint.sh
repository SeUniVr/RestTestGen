#!/bin/bash
set -e

# The arguments of the container are those of RestTestGen, but the strategy is always DeepREST
for argument in "$@"; do
    if [ "$argument" = "-s" ] || [ "$argument" = "-S" ]; then
        echo "ERROR: this image only runs DeepREST. To use another strategy, build the image of RestTestGen (Dockerfile)." >&2
        exit 1
    fi
done

# Stop the component that is still running
cleanup() {
    kill -KILL "$PYTHON_PID" "$JAVA_PID" 2>/dev/null || true
}

trap cleanup EXIT

# Let RestTestGen complete the archives of the results
stop() {
    kill -TERM "$JAVA_PID" 2>/dev/null && wait "$JAVA_PID" || true
    exit 0
}

trap stop SIGINT SIGTERM

echo "Starting DeepREST Python component..."
python3 deeprest.py &
PYTHON_PID=$!

sleep 2

echo "Starting RestTestGen with DeepREST strategy..."
java $JAVA_OPTS -jar rtg.jar -s DeepRestStrategy "$@" &
JAVA_PID=$!

# Wait for the first component that ends, since neither can continue without the other
EXIT_CODE=0
wait -n -p ENDED_PID "$PYTHON_PID" "$JAVA_PID" || EXIT_CODE=$?

# The Python component learns until RestTestGen ends, so it should never end first
if [ "$ENDED_PID" != "$JAVA_PID" ]; then
    echo "ERROR: the DeepREST Python component ended unexpectedly (exit code $EXIT_CODE)." >&2
    EXIT_CODE=1
fi

exit "$EXIT_CODE"
