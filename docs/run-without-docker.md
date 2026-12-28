# Run RestTestGen without Docker

We recommend [Docker](../README.md#run) to just use RestTestGen. Run it with Gradle or IntelliJ IDEA to change its code, to [write your own strategy](custom-strategy.md), or if your authentication scripts need programs that are not in the Docker image (e.g., Python).

First [prepare your API and the configuration](../README.md#getting-started), as with Docker. For DeepREST, we recommend [its Docker images](strategies/deeprest.md#run), that also include the Python component.

## Gradle
Requirements: Java 25. For further information, see the [REQUIREMENTS.md](../REQUIREMENTS.md) file. Gradle is downloaded by its wrapper.

1. Make sure the Gradle Wrapper file is executable. You can make it executable with `chmod +x gradlew`
2. Build the project, and run its tests: `./gradlew build`
3. Run the application: `./gradlew run`

The options of the command line are set with `--args`:
```
./gradlew run --args="-a bookstore -s NominalAndErrorStrategy -t 3600"
```
On Windows, use `gradlew.bat` in place of `./gradlew`.

## IntelliJ IDEA
Requirements: Java 25 and IntelliJ IDEA. For further information, see the [REQUIREMENTS.md](../REQUIREMENTS.md) file.

1. Open IntelliJ IDEA and import the RestTestGen Gradle project.
2. Locate the `io.resttestgen.boot.cli.App` class.
3. Look for the `main` method in the `App` class.
4. Click the play icon next to the main method to run RestTestGen (the play icon will appear only after IntelliJ successfully indexed the project files).

To set the options of the command line, write them in the program arguments of the run configuration (e.g., `-a bookstore -t 3600`).
