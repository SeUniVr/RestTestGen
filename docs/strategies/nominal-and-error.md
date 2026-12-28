# Nominal and error testing

`NominalAndErrorStrategy` is the default strategy. It first looks for successful requests to all the operations of the API (nominal tests), and then changes them to be invalid, to check that the API rejects them (error tests).

Use it to test the functionality and the robustness of an API, without other tools or services.

## How it works
1. The Operation Dependency Graph (ODG) finds which operations return the values needed by the other ones.
2. Operations are tested by number of attempts, HTTP method and dependencies satisfied. The order is updated during the test.
3. Values come from the specification (enums, examples, default values), from the previous requests and responses, or are random. Each attempt of an operation has 20 tests. Operations without a successful request are tested again, up to 10 attempts.
4. Each successful request is mutated 10 times: a required parameter is removed, or a parameter gets a value of the wrong type or that violates a constraint.

| Response | Nominal tests | Error tests |
|---|---|---|
| 2XX | Pass | Fail: the invalid request was accepted |
| 4XX | Unknown | Pass |
| 5XX | Fail | Fail |

## Run
With Docker, after building the image as explained in the [README](../../README.md#getting-started):
```
docker run --rm --network host -v ./apis/:/app/apis/ rtg -a bookstore -s NominalAndErrorStrategy
```
With Gradle:
```
./gradlew run --args="-a bookstore -s NominalAndErrorStrategy"
```
Add `-t 3600` to stop after one hour. Without a time budget, the test ends when all the operations have been tested.

## Options
In the `NominalAndErrorStrategy` section of `strategy-config.yml`:
- `numberOfSequences`: number of nominal tests for each attempt of an operation (default: `20`).
- `maxErrorTimePercentage`: maximum percentage of the time budget reserved to error tests (default: `40`). It has no effect without a time budget. With a short budget, the last operations may not be tested.

## Results
HTML report, JSON reports, REST Assured tests, and coverage reports. See [Test results](../../README.md#test-results).

## Variants
| Strategy | Differences |
|---|---|
| `NominalAndErrorWithExperienceStrategy` | Learns from successful requests which parameters to send, and how to choose their values. No HTML report. It uses the options of `NominalAndErrorStrategy`, except `numberOfSequences` |
| `NominalStrategy` | Nominal tests only, 50 for each attempt. Learns how to choose the values. JSON reports and REST Assured tests only |
| `ExperienceNominalTestingStrategy` | As `NominalStrategy`, but also learns which parameters to send |
| `NominalAndIntensificationStrategy` | One nominal test for each attempt. Successful requests are then mutated in more ways, as in [DeepREST](deeprest.md) |

## Publications
STVR 2022 and ICSME 2022: see [CITE.md](../../CITE.md).
