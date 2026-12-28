# Mass assignment security testing

`MassAssignmentSecurityTestingStrategy` looks for mass assignment vulnerabilities: APIs that let clients change properties that should be read-only (e.g., `isAdmin`), just by adding them to a request.

> This strategy creates, changes and deletes resources. Only use it with APIs that you are allowed to test, preferably on a test instance.

## How it works
1. Operations are grouped by resource, and their role (create, read, update, delete) is inferred from the specification.
2. For each group, the read-only properties are those returned by read operations, but not accepted by create and update operations. Properties declared as `readOnly` are included, identifiers are not.
3. Each read-only property is added to a request that creates or updates the resource, that is then read.
4. The test is repeated with another value. If both the injected values are read back, the API is vulnerable.

| Result | Meaning |
|---|---|
| Fail | Vulnerable: both the values were stored |
| Unknown | Only one of the two values was stored. To be checked manually |
| Pass | The injected values were not stored |

## Run
With Docker, after building the image as explained in the [README](../../README.md#getting-started):
```
docker run --rm --network host -v ./apis/:/app/apis/ rtg -a vampi -s MassAssignmentSecurityTestingStrategy
```
With Gradle:
```
./gradlew run --args="-a vampi -s MassAssignmentSecurityTestingStrategy"
```
[VAmPI](https://github.com/erev0s/VAmPI) is a vulnerable API, useful to try this strategy.

## Options
None.

## Results
JSON reports. The result of each test is in its report.

## Limits
- Only resources that can be created and read with the API are tested.
- Properties that are not in the specification are not found.

## Publications
ICSE 2023: see [CITE.md](../../CITE.md).
