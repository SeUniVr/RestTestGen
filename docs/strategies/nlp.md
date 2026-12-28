# NLP-based enhancement of OpenAPI specifications

`NlpStrategy` improves the OpenAPI specification of an API: it extracts rules (e.g., constraints, example values, dependencies among parameters) from the descriptions in natural language, and keeps those confirmed by the API.

Use it before other strategies or tools, when the descriptions are more detailed than the schemas.

## How it works
1. The Rule Extractor, an external service, extracts the rules from the descriptions of operations, parameters and request bodies.
2. Coarse validation: combinations of the rules of an operation are applied, until one leads to a successful request.
3. Fine validation: the rules of that combination are checked one by one, and those that are not confirmed are discarded.
4. The validated rules are added to the specification.

## Run
First deploy the Rule Extractor, from the [NLP2REST repository](https://github.com/codingsoo/nlp2rest/). RestTestGen ends with an error if it is not reachable.

With Docker, after building the image as explained in the [README](../../README.md#getting-started):
```
docker run --rm --network host -v ./apis/:/app/apis/ rtg -a bookstore -s NlpStrategy
```
With Gradle:
```
./gradlew run --args="-a bookstore -s NlpStrategy"
```

## Options
In the `NlpStrategy` section of `strategy-config.yml`:
- `ruleExtractorUrl`: address of the Rule Extractor (default: `http://localhost:4000`). The environment variable `RULE_EXTRACTOR_URL` prevails (e.g., `-e RULE_EXTRACTOR_URL=http://localhost:5000` with Docker).

## Results
- `enhanced_spec.json`: the enhanced specification. To use it, copy it to the `specifications/` directory of the API, and set `specificationFileName` in `api-config.yml`.
- `Validation/`: a CSV file for each operation, with its rules and the validations they passed.
- JSON reports.

## Limits
- The validation takes about 3 minutes at most for each operation, plus the time to complete the current combination. With a time budget (`-t`), the rules that are not validated in time are not added.
- Rules are only validated for operations with a successful request.

## Publications
ISSTA 2023: see [CITE.md](../../CITE.md).
