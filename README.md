<img alt="RestTestGen's Logo" src="https://static.corradinidavi.de/img/rtg/rtg-logo-light.svg" style="width: 500px;"/>

# RestTestGen: a tool and framework for automated black-box testing of RESTful APIs.

> **Citing our work:** bibtex entries for our papers are available in the [CITE.md](CITE.md) file.

> **Documentation:** learn how to use the built-in [testing strategies](#strategies), or how to [write your own strategy](docs/custom-strategy.md) with the RestTestGen framework.

RestTestGen is a tool for automated black-box testing of RESTful web APIs, with several testing strategies to find bugs and vulnerabilities. It interacts with the API solely through HTTP, without requiring access to the source code: the only requirement is an OpenAPI specification of the API being tested.

RestTestGen is also a framework, with components and features that help researchers, practitioners, and developers to implement their own testing strategies.

## <a id="quick-start"></a> Quick start
Try RestTestGen on BookStore, a small sample API. You only need Docker.
1. Start the API, and wait until http://localhost:8080/books answers: `docker run -d --rm --name bookstore -p 8080:8080 davidecorradini94/bookstore`
2. In the directory of RestTestGen, build its image: `docker build -t rtg .`
3. Test the API: `docker run --rm --network host -v ./apis/:/app/apis/ rtg -a bookstore`
4. Open the report, `html-report/report.html`, in the new directory in `apis/bookstore/results/`.
5. Stop the API: `docker stop bookstore`

> With Docker Desktop (v4.34 or later), first [enable host networking](https://docs.docker.com/engine/network/drivers/host/#docker-desktop) in Settings > Resources > Network.

To test your API, see [Getting started](#getting-started).

## <a id="strategies"></a> Included testing strategies
Each strategy has its own page, with how it works, how to run it, its options, and its results.
- [Nominal and error testing](docs/strategies/nominal-and-error.md): performs nominal and error testing of the selected API. This is the default strategy.
- [Mass assignment security testing](docs/strategies/mass-assignment.md): tests the selected API for mass assignment vulnerabilities.
- [NLP-based enhancement of OpenAPI specifications](docs/strategies/nlp.md): enhances the OpenAPI specification of the selected API by extracting constraints and example values from textual descriptions in natural language.
- [DeepREST](docs/strategies/deeprest.md): deep reinforcement learning-based strategy. Comes with dedicated Dockerfiles, also with a large language model (LLM) included.

## Framework features
- Custom parser for OpenAPI (v3.0 and v3.1) specifications (JSON and YAML).
- Operation Dependency Graph (ODG) to model data dependencies among operations.
- Dictionaries to store values observed at testing time for future use.
- Smart parameter management using hierarchical data structures.
- Several ways to generate or retrieve valid parameter values.
- Mutation operators (type, missing required, constraint violation).
- Response processors to elaborate responses.
- Operation sorters to provide customized operations testing orders (random, ODG-based).
- Oracles to evaluate test executions (status code oracles, security oracles).
- Writers to output test cases and test results to file (reports, JUnit + REST-assured).
- Coverage measurements (path, operations, status codes, parameters, parameter values).

## <a id="getting-started"></a> Getting started

### 1️⃣ Prepare your API
As a testing tool and framework, RestTestGen requires interacting with a deployed instance of a REST API through HTTP. Make sure your API is reachable from the machine on which RestTestGen will be executed.

#### Configure the API in RestTestGen
RestTestGen requires some knowledge about the API under test. This includes details such as the location of its OpenAPI specification, and the authentication process, among others. All of this information must be provided within the designated *API directory*.

To create an API directory for your specific API, navigate to the `apis/` directory and create a subdirectory with a name of your choice, typically the API name. For instance, if you're working with the BookStore API, the API directory would be located at `apis/bookstore/`. Take a look at the BookStore API directory we provide out-of-the-box as an example of how to structure an API directory correctly.

The API directory can contain an API configuration file (`api-config.yml`) in which you can specify:
- `name`: the API name, solely for display purposes (takes the API directory name by default, e.g., `bookstore`).
- `specificationFileName`: the name of the specification file located in the `specifications/` subdirectory. (Default: `openapi.json`).
- `host`: the address or name of the host at which the API is reachable. Overrides the server address specified in the OpenAPI specification of the API.
- `authenticationCommands`: a map `<label, command>` listing authentication commands that when called will return authentication information to RestTestGen. See [Authentication](#auth) section for further details. (None by default).

You only need to specify the settings that you wish to override from their default values.

> The options `resetCommand` and `resetBeforeTesting` are not supported yet: they have no effect. Reset the state of the API before launching RestTestGen, if needed.

Example of API configuration:
```
name: Spotify
specificationFileName: spotify.json
host: "http://localhost:8080/"
authenticationCommands:
  default: "echo {\"name\": \"apikey\", \"value\": \"YOUR_API_KEY\", \"in\": \"query\", \"duration\": 6000}"
  admin: "python /path/to/script"
```

The API directory must contain a `specifications/` subdirectory in which is contained the OpenAPI specification of the API under test named as `openapi.json`, or with the custom name provided in the API configuration.

It is recommended to place authentication scripts in the `scripts/` subdirectory.

Upon executing RestTestGen, a `results/` subdirectory will be automatically generated. This subdirectory will store the test results and output data of each testing session.

### 2️⃣ Configuration
You can define preferences for RestTestGen itself, unrelated to the API under test, by specifying them in the `rtg-config.yml` file located in the root directory. This configuration file is especially valuable for specifying the API to be tested and selecting the desired testing strategy.

The available preferences are:
- `apiUnderTest`: the name of the API directory, in `apis/`, of the API to test (default: `bookstore`).
- `logVerbosity`: the verbosity of the log in the standard output. Can be `DEBUG`, `INFO`, `WARN`, or `ERROR` (default: `INFO`).
- `testingSessionName`: the name of the testing session printed in the report files (default: `testing-session-CURRENT_TIME`).
- `resultsLocation`: `local` or `global`, specifies whether the test results are going to be written in the API directory or in the root directory (default: `local`).
- `compressResults`: whether to write JSON reports and REST Assured tests in compressed archives, instead of a file for each test (default: `true`).
- `strategyClassName`: the name of the testing strategy class to be run (default: `NominalAndErrorStrategy`).
- `timeBudget`: the maximum duration of the test in seconds, or `0` for no limit (default: `0`). It starts with the strategy, after the parsing of the specification. The current request is completed and the final reports are written, so the test can last a little longer.
- `qualifiableNames`: list of parameter names to be qualified, in addition to `id` and `name`. E.g., `id` -> `bookId`, `name` -> `userName`.
- `odgFileName`: output file name for the operation dependency graph (default: `odg.dot`).

You only need to specify the settings that you wish to override from their default values.

Example of basic RestTestGen configuration to run the mass assignment security testing strategy on the VAmPI API:
```
apiUnderTest: vampi
strategyClassName: MassAssignmentSecurityTestingStrategy
```

The options `apiUnderTest`, `strategyClassName`, `logVerbosity` and `timeBudget` can also be set in the command line, with `-a`, `-s`, `-l` and `-t`, that prevail on the file.

The options of the strategies are in the `strategy-config.yml` file, also located in the root directory, with a section for each strategy:
```
NominalAndErrorStrategy:
  numberOfSequences: 20
  maxErrorTimePercentage: 40
DeepRestStrategy:
  disableDrl: false
```

The available options are in the pages of the [strategies](#strategies).

### 3️⃣ <a id="run"></a>Building and running RestTestGen/DeepREST
We recommend to build and run RestTestGen and DeepREST with Docker. To use Gradle or IntelliJ IDEA instead, see [how to run RestTestGen without Docker](docs/run-without-docker.md).

#### Docker (RestTestGen)
Requirements: Docker. For further information, see the [REQUIREMENTS.md](REQUIREMENTS.md) file.

To build and run RestTestGen with Docker, follow these steps:
1. Build the image with: `docker build -t rtg .`
2. Run the container from the image with: `docker run --rm --network host -v ./apis/:/app/apis/ -v ./rtg-config.yml:/app/rtg-config.yml -v ./strategy-config.yml:/app/strategy-config.yml rtg`

The options of the command line can be added at the end, after the name of the image. For example, to run the mass assignment security testing strategy on the VAmPI API:
```
docker run --rm --network host -v ./apis/:/app/apis/ rtg -a vampi -s MassAssignmentSecurityTestingStrategy
```

> The Docker container only includes the Java 25 runtime, without Python. If your authentication scripts rely on Python, we recommend running RestTestGen directly on your machine [using Gradle](docs/run-without-docker.md#gradle).

#### Docker (DeepREST)
Requirements: Docker. For further information, see the [REQUIREMENTS.md](REQUIREMENTS.md) file.

To build and run DeepREST with Docker, follow these steps:
1. Build the image with: `docker build -f DeepREST.dockerfile -t deeprest .`
2. Run the container from the image with: `docker run --rm --network host -v ./apis/:/app/apis/ -v ./rtg-config.yml:/app/rtg-config.yml -v ./strategy-config.yml:/app/strategy-config.yml deeprest`

The options `-a`, `-l` and `-t` can be added at the end (e.g., `-a bookstore -t 3600`).

To also use values generated by an LLM, included in the image, build `DeepREST-LLM.dockerfile` instead. See the page of [DeepREST](docs/strategies/deeprest.md#with-an-llm).

### 4️⃣ <a id="auth"></a>Authentication
> (skip this step if your REST API does not require authentication)

RestTestGen offers support for authenticated REST APIs. To collect authentication information, RestTestGen executes authentication commands (if provided in the API configuration) and expects the standard output of these commands to be in the form of JSON objects. These objects represent authentication parameters and include four attributes: `name`, `value`, `in` (header, query, etc.), and `duration` (which determines when the authentication commands should be re-executed to obtain a new token after expiration).

An example of an authentication command could be `python3 /path/to/auth.py`, which executes the Python script located in the `auth.py` file. This user-provided script is responsible for performing the authentication process, such as obtaining the auth token, by interacting with the API via HTTP. Arguments with spaces can be written in single or double quotes. The script then prints the authentication information in the supported format by RestTestGen to the standard output, for example:
```
{
  "name": "Authorization",
  "value": "Bearer [TOKEN]",
  "in": "header",
  "duration": 600
}
```

For APIs that authenticate with cookies, use the `Cookie` header, with one or more cookies in the value: `"name": "Cookie"`, `"value": "session=abc; theme=dark"`, `"in": "header"`. The value `cookie` for `in` is not supported.

The API configuration file allows you to define multiple authentication commands for various purposes, users, and roles. Each authentication command is labelled. RestTestGen currently supports only one command at a time, and it will use either the command labeled as `default` or, if no command is labeled as `default`, the first command in the list.

## Test results
Test results are located in the `results/` subdirectory of the API directory. This directory contains a list of the executed testing sessions for the API. The specific data included may vary depending on the chosen testing strategy. Typically, you will find the following:
- the Operation Dependency Graph (ODG) in dot format, stored in the `odg.dot` file.
- the HTML report, `html-report/report.html`, to browse the executed requests and the coverage.
- test reports located in the `json-reports.tar.gz` archive. These reports are JSON files that provide information about the executed HTTP test sequences and their corresponding results (pass/fail).
- coverage reports located in the `coverage-reports/` folder.
- JUnit + REST-assured test cases, in the `rest-assured.tar.gz` archive, that allow for replaying the generated test cases.
- strategy-specific data, such as the enhanced specification generated by the NLP-based strategy.

The archives can be extracted with `tar xzf json-reports.tar.gz`. If RestTestGen is killed during the test, the files written until the last second can still be extracted, even if `tar` reports an error at the end (on macOS, the last ones may be skipped). With `compressResults: false` in `rtg-config.yml`, the files are written in the `json-reports/` and `rest-assured/` folders, without archives.

## Changelog
What's new in v26.12:
- **Java updated to version 25**, for improved performance.
- **Improved support for OpenAPI 3.1**, combined schemas (`allOf`, `oneOf`, `anyOf`), and types of request bodies, that was only partial.
- **Added a time budget** to all the strategies, to choose the duration of the test.
- **Added a DeepREST image with an LLM included**: an external LLM server is no longer needed.
- **Reduced false failures**: error tests no longer report a failure when the API correctly accepts a request that was still valid.
- **Fixed the exported REST Assured tests**, that now compile, and send the same requests as RestTestGen.
- **Compressed the output files**: JSON reports and exported tests are now in two archives, instead of thousands of separate files.
- **Improved the speed with large APIs**: with many operations, choosing the next one to test and processing large responses are much faster.
- **Added clear errors for wrong settings**: misspelled options, arguments and strategies are now reported, instead of being silently ignored.

For the complete list of changes, the notes on upgrading from v25.12, and past versions, please see the [CHANGELOG.md](CHANGELOG.md) file.

## Contribution guidelines
We welcome contributions from researchers, practitioners, and developers.

If you wish to extend RestTestGen framework and its core components, please contribute to the `io.resttestgen.core` package. For those developing a novel testing strategy, we encourage contributions to the `io.resttestgen.implementation` package.

To submit your contribution, please create a pull request. Thank you for your support!

## Contributors
- [Davide Corradini - @davidecorradini](https://github.com/davidecorradini)
- [Amedeo Zampieri - @amedeoz](https://github.com/amedeoz)
- [Zeno Montolli - @ZenoMontolli](https://github.com/ZenoMontolli)
- [Matteo Cavaliere - @Kaskeeeee](https://github.com/Kaskeeeee)
- [Nicolò Piccoli - @nickkpiccoli](https://github.com/nickkpiccoli)
- [Davide Tarpini - @Sparkhand](https://github.com/Sparkhand)
- [Thomas Peng - @p89108989](https://github.com/p89108989)

## License
RestTestGen is distributed under the [Apache License 2.0](LICENSE).
