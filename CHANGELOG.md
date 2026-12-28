# RestTestGen Changelog

### v26.12

#### Highlights
- **Java updated from version 17 to 25**, for improved performance, and Gradle to v9.9.1.
- **Improved support for OpenAPI 3.1** schemas, that was only partial: added lists of types, `const`, and numeric exclusive bounds.
- **Improved support for `allOf`, `oneOf` and `anyOf`**, that was only partial: they now work in bodies, properties, and path, query and header parameters.
- **Added more types of request bodies:** `multipart/form-data`, files, and single strings, numbers and booleans.
- **Improved random strings**, that now comply with `pattern`, `minLength` and `maxLength`, for more valid requests.
- **Added a time budget** to all the strategies, to choose the duration of the test: `timeBudget` in `rtg-config.yml`, or `-t` in the command line.
- **Added a DeepREST image with an LLM included**, on CPU or GPU: an external LLM server is no longer needed. See `DeepREST-LLM.dockerfile`.
- **Fixed the exported REST Assured tests**, that now compile, and send the same requests as RestTestGen.
- **Compressed the output files**: JSON reports and exported tests are now in two archives, instead of a file for each test.
- **Reduced false failures**: error tests no longer report a failure when the API correctly accepts a request that was still valid.
- **Fixed mass assignment testing**, that no longer runs forever after a successful injection.
- **Improved the speed with large APIs**: with many operations, choosing the next one to test and processing large responses are much faster.
- **Reduced the memory used by DeepREST**: parsed responses are no longer kept until the end of the test.
- **Added clear errors for wrong settings**: misspelled options, arguments and strategies are now reported, instead of being silently ignored.

#### Upgrading from v25.12
- Java 25 is required to run RestTestGen without Docker.
- `Operation.getRequestBody()` and `Operation.getOutputParameters()` now return a `Parameter`, that can be a combined schema.
- The LLM is configured with the environment variables `LLM_URL`, `LLM_MODEL` and `LLM_API_KEY`, instead of in the source code.
- `timeBudget` moved from `strategy-config.yml` to `rtg-config.yml`.
- Unknown strategies, and wrong options in `strategy-config.yml`, now stop RestTestGen with an error.
- JSON reports and exported tests are in `json-reports.tar.gz` and `rest-assured.tar.gz`. For separate files, as before, set `compressResults: false` in `rtg-config.yml`.
- Removed `LoadAndApplyRulesStrategy`, that was not usable.

#### OpenAPI parser
- `allOf` schemas are merged, also if nested, keeping all their constraints. For `oneOf` and `anyOf`, each request uses a random schema. Such bodies were ignored, and such properties caused invalid JSON.
- Properties next to `allOf`, `oneOf` or `anyOf` are no longer lost.
- Properties required by an `allOf` are recognized wherever they are defined, also in a nested `allOf`.
- Bodies with other JSON media types (e.g., `application/merge-patch+json`) are sent with their own `Content-Type`. Objects and arrays with any other media type are sent as JSON. Both were ignored.
- Variables in server URLs are replaced by their default value.
- Relative server URLs (e.g., `//localhost:8080/`, `/api/v1`), and specifications without servers, work with the `host` of the API configuration.
- Examples and default values that look like schemas are no longer changed.
- Fixed a crash with extensions (`x-`) in `paths` whose value is not an object.
- Fixed the parsing of properties named `$ref`.

#### Operation dependency graph
- Includes the dependencies of all the schemas of `allOf`, `oneOf` and `anyOf` properties.
- Is the same at each execution. Generic names such as `id` are qualified with the resource in the endpoint.
- Includes dependencies that were missing, for resources such as `/revisions` and `revisionId`.

#### Generation of values
- More examples are used: those in the schema of path, query and header parameters, next to the schema of request bodies, and in `allOf`, `oneOf` and `anyOf` properties.
- Examples of arrays can be single values, and examples of numbers can be strings.
- Whole numbers used as strings are no longer written with decimals (e.g., `12345.0`).
- About 2% of the random strings have whitespace only (spaces, tabs or em spaces). They reveal new server errors, also when error tests replace a number with a string.
- Patterns no longer block the generation of strings (Generex replaced with regexp-gen). The most common Unicode classes (e.g., `\p{L}`) are supported.
- Dates mostly comply with the `date` and `date-time` formats if declared, and have more formats otherwise. Parameters named like `startTime` can also get a date and time.
- Times and durations also have the formats of OpenAPI 3.1 (`17:18:03Z`, `PT1M30S`).
- Numbers comply with the bounds of integer formats (e.g., `uint8`), and integers can be equal to the maximum.
- Fixed the values of `double` numbers, now also used for numbers without format.
- Fixed a crash with numbers that have a single allowed value, or bounds outside the range of the narrow random provider.
- Fixed the extraction of values between backticks from descriptions.
- Fixed numbers and booleans without a value, if their description has quoted words.
- Fixed the generation of locations, and SSNs with 8 digits.
- The request dictionary stores all the elements of arrays.
- `DefaultParameterValueProvider` returns single values, also from parameters with the same name.
- All the random choices use the common random generator, also the order of operations, UUIDs and IBANs.
- The random generator and the configuration are updated when the environment changes in the same process.

#### Requests and responses
- Required arrays, objects, and parameters without type are always sent.
- Arrays comply with `minItems`, `maxItems` and `uniqueItems`, also outside bodies.
- `readOnly` properties are no longer sent, except by the mass assignment strategy, that injects them.
- Uploaded files (e.g., `image/jpeg`, `application/zip`) are sample files of the type declared in the specification.
- The body of `DELETE` requests is sent, if declared.
- Fixed special characters (e.g., `&`, `$`, `/`) in path and query parameters.
- Fixed arrays and objects in paths, and the `pipeDelimited` and `spaceDelimited` styles in queries.
- Fixed invalid JSON with arrays of numbers, booleans, nulls or arrays, and with properties without type.
- Requests are repeated after a connection error, if it is safe. Those without a response no longer crash some strategies.
- `Retry-After` is read in all its forms, waiting for 60 seconds at most.
- Every parameter can be found by its REST or JSON path.
- Elements of the same array are no longer confused with each other when removed, or read from a response.
- Fixed a crash with responses whose property names only differ in leading or trailing spaces.
- Authentication commands that fail, or with an invalid output, no longer stop the test. Their arguments can be in quotes.

#### Error and mass assignment testing
- Error tests on enums, bounds and lengths no longer send valid values. Other mutated requests that were still valid are fixed too.
- Mutated elements of arrays are now sent.
- `StatusCodeOracle` no longer passes sequences of more requests if some got a client error.
- With a time budget, `NominalAndErrorStrategy` and `NominalAndErrorWithExperienceStrategy` reserve part of it for error tests, distributed among the operations.
- `NominalAndErrorWithExperienceStrategy` no longer stops after a second without `strategy-config.yml`.
- Mass assignment testing handles null values, missing identifiers, and identifiers too big for an integer, and skips operations without body.

#### Rules and inter-parameter dependencies
- Dependencies declared with `x-dependencies` are always satisfied, also with 64-bit integers.
- Fixed the rules on sets of parameters, and how rules are written to and read from JSON.
- `NlpStrategy` confirms more rules: correct minimums, maximums, required parameters and dependencies on values were discarded.

#### DeepREST
- No longer hangs with large APIs: the Python component stopped after about 102,400 interactions.
- The Docker container ends with an error if the Python component fails, instead of hanging, and returns the exit code of RestTestGen.
- `disableDrl` works, instead of hanging: operations are tested in random order until the request budget is over.
- The sizes of arrays and the sources of values are chosen in proportion to their successful requests, also in the strategies with experience. Before, empty arrays were too frequent, and one source was always chosen.
- Fixed a crash in the intensification with null values for parameters without type.
- Parsed responses are no longer kept in memory until the end of the test.
- The version of PyTorch is fixed (2.16.0). The Docker image only includes the one for CPU, and is about 5 times smaller.
- Fixed DeepREST hanging on macOS, when executed without Docker.

#### Values generated by LLMs
- The LLM dictionary is generated much faster: the parameters of an operation are asked together, with short answers and parallel requests. Its format is the same.
- Imperfect answers (e.g., with Markdown, or incomplete) are used as far as possible, and only valid values are stored. Failed requests no longer stop the test.
- The values of enums are no longer asked to the LLM.
- Empty dictionaries are no longer created.

#### Exported tests, performance and configuration
- The exported REST Assured tests support `application/x-www-form-urlencoded` and `multipart/form-data` bodies, files included. The export is no longer slow in long tests.
- With APIs with many operations, large responses are processed much faster (each could take more than 10 seconds), and operations are sorted about 10 times faster.
- Several APIs, or the same API several times, can be tested in the same execution (Java API).
- The Docker containers accept the options of the command line (e.g., `docker run ... rtg -a vampi -s NlpStrategy`), that were ignored.
- The address of the Rule Extractor, used by `NlpStrategy`, can be set with `ruleExtractorUrl` in `strategy-config.yml`, or with the environment variable `RULE_EXTRACTOR_URL`.
- `NlpStrategy` ends with an error if the Rule Extractor is not reachable, instead of ending as if it was successful.
- Unknown options, arguments and sections of the configuration files are reported. The errors on missing values and APIs that are not found are clearer.
- `logVerbosity` and `qualifiableNames` in `rtg-config.yml` are no longer ignored.
- The section of DeepREST in `strategy-config.yml` can also be named `DeepRestStrategy`.

### v25.12
- Included DeepREST Python implementation in the source code.
- New Dockerfiles available for RestTestGen and DeepREST, with build and runtime stages.
- Reimplemented LLM parameter value provider to better handle the LLM dictionary and contact LLM at runtime.
- DeepRestStrategy is highly configurable and saves reports to file, including the HTML report, JSON reports, coverage reports, and saves REST-assured test cases.
- Fixed a crash caused by the HTML report writer when an HTTP interaction did not get a response, e.g., because of a timeout.
- Fixed a crash caused by the HTML report writer when executed in JAR.
- Fixed an IllegalArgumentException caused by the random number generator with some particular version of Java. 

### v25.11
- Added new HTML report with GUI. The report will be written in the testing session folder under `html-report/report.html`.
- Added support for newer Java versions (17+) by removing a conflict with the `Random` class.
- Added computation of successful operation coverage.
- Fixed a bug in request and response dictionary value providers that prevented the reading of multiple values from the dictionary.
- Fixed a bug in `NumberParameter` that prevented string values that represented numbers (e.g., the string "10.1") to be considered as valid values for the parameter (of course, after casting).
- Fixed a bug in `StringParameter` when the JSON value contained double quotes. These double quotes were not encoded properly, causing structural problems in the rendered request.
- Fixed a bug in `NarrowRandomParameterValueProvider` that caused the minimum value for integers to be used as maximum value.

### v25.06
- OpenAPI parser was fully rewritten for improved stability and performance.
- Issues with the parsed OpenAPI specification are now saved to a file in the result folder.
- Optimized deep cloning of objects, leading to general performance improvements (for example, RestTestGen is now up to 50% faster in generating HTTP requests).
- Improved computation of normalized parameter names.
- Support for host overriding. Users can now specify a host or IP where the API under test is reachable overriding the one in the OpenAPI specification.
- Added strategy configuration via file.
- Fixed a crash caused by OkHttp when provided with unsupported characters (such as à, è, ì, etc.) in header parameters.
- Fixed a crash in the OpenAPI parser occurring when an OpenAPI specification had children for a path item that were not HTTP methods (such as "summary" instead of "get," "post," etc.).
- Fixed a crash in the OpenAPI parser that in some instances did not recognize cyclic references in the specification being parsed, causing a quick fill of the heap.
- Fixed a bug that caused some test cases and test reports to be overwritten.
- Upgraded Gradle to v8.14 (both Gradle Wrapper and Docker).

### v24.03
- Upgraded Gradle to v8.3 (both Gradle Wrapper and Docker).
- Support for patterns (regular expressions) to generate compliant values.
- New implementation of mutators (parameter and operation mutators).
- Response processors are now called interaction processors as they can also process request data.
- Improved log messages.

### v23.09
- Fixed export of OpenAPI specifications, which caused some specifications to be invalid.
- Added support for export of combined schemas (e.g., `allOf`, `oneOf`, etc.) in exported specifications.
- Parameter value providers can be configured with a so-called "source class," allowing to specify the source of parameter values (this feature is working but not 100% precise in the current version):
  - `SELF`: values are sourced from the particular instance of the parameter.
  - `SAME_NAME`: values are sourced from all the parameters with the same name in the API. For instance, example values are sourced from all the parameters with the same name, potentially increasing the number of valid values for the parameter.
  - `SAME_NORMALIZED_NAME`: values are sourced from all the parameters with the same normalized name (according to RestTestGen's normalization algorithm) in the API.
- New method to set values to parameter with providers that stores the provider with which the value was gathered.
- Added a new narrow random parameter value provider which chooses random values from narrower boundaries. E.g., not MIN_INT~MAX_INT, but 0~120.
- Parameter value providers are now instantiated through a cached factory which caches previous instances for optimization purposes.
- Fixed `TestRunner` that did not execute test interactions if 429 was not among the invalid status codes.
- All responses containing JSON bodies are processed independently of the declared response content-type. Previously, only responses with `application/json` as content type were processed, causing the loss of processing of potentially useful if the API responded with an inappropriate content-type (widespread behavior, also in mainstream API).
- Improved log messages.

### v23.07
- New way to configure and launch the tool, including individual configuration for each API.
    - YAML OpenAPI specifications are now natively supported (automatic conversion to JSON on the first launch).
    - Added support for a reset script, allowing to reset the state of the API under test.
- Improved authentication support: multiple users; token is now refreshed when expired.
- Added Dockerfile to quickly build and run RestTestGen in a Docker container.
- Renamed classes and variables to match the new implementation.
- Improved messages in logs.
- Updated Gradle to version 7.6.2.

### v23.05
- Included new strategy (`NlpStrategy`) to enhance specifications with NLP techniques (constraints and example values are automatically extracted from text descriptions and added to the specification). To use this strategy, make sure you have the Rule Extractor service running at `http://localhost:4000`. You can download the Rule Extractor from [https://github.com/codingsoo/nlp2rest/](https://github.com/codingsoo/nlp2rest/). Deployment with Docker container is suggested.
- Major refactoring of `Operation` and `Parameter` classes (including subclasses). Introduced safe setters for hierarchical parameters, renamed several classes.
- Specification export now supports multiple examples and inter-parameter dependencies.

### v23.04
- Added support to REST paths to quickly query parameters in REST requests and responses.
- Added method `size()` to `ParameterArray` to get the size of the array.

### v23.02
- Values in "requires" inter-parameter dependencies are used as example values for parameters.
- Added several utility methods to ParameterElements and subclasses.
- `CRUDSemantics` is now `OperationSemantics`, supporting multiple semantics other than CRUD (e.g., login, logout).
- Added method to `ExtendedRandom` to generate short lengths for strings and arrays.
- Fixed a bug in the application of some inter-parameter dependencies.
- Fixed a bug that caused mandatory array parameters to be removed in some cases.
- Fixed exceptions caused by response processors trying to process non-executed test interactions.
- Fixed exception caused by `nextLength(minLength, maxLength)` method of `ExtendedRandom`, when `minLength` and `maxLength` had the same value.
- Fixed bug in status code coverage computation.

### v23.01
- Added mass assignment vulnerability detection security testing strategy (beta). (Add `"strategyName": "MassAssignmentSecurityTestingStrategy"` to the configuration file to use this strategy).

### v22.12
- Self-signed certificates are trusted by the internal HTTPS client.
- Added feature to export the parsed, and possibly modified, internal representation of the OpenAPI specification.
- Fixed parsing of `exclusiveMinimum` and `exclusiveMaximum` properties of OpenAPI parameters.
- Fixed `ClassCastException` in method `replace()` of `ParameterElement`.

### v22.11
- Added support for `*/*` request and response bodies, that are rendered and parsed as JSON.
- General improvements to parameter management: e.g., support for location string (lat/long), better management of arrays, better casting of numeric strings to number parameters, etc.
- Simpler implementation of error fuzzer (older implementation still available in other class).
- Fixed a problem with the encoding of values of path parameters.

### v22.10
- Added support for basic inter-parameter dependencies (as defined by Martin-Lopez et al.) such as requires, or, onlyOne, allOrNone, zeroOrOne.
- Added support for `application/x-www-form-urlencoded` request bodies.
- Fixed mutation operators of the error fuzzer
- Fixed computation of coverage
- Fixed REST-assured writer