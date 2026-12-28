# Write your own strategy

RestTestGen is also a framework: a strategy can combine the components already available, and add new ones. This page builds a small strategy, that tests all the operations in random order with nominal tests.

You need Java 25 and the source code of RestTestGen.

## 1. Create the strategy
A strategy is a class that extends `Strategy`, in the package `io.resttestgen.implementation.strategy`. RestTestGen parses the specification, and then calls its `start()` method.

Create `src/main/java/io/resttestgen/implementation/strategy/RandomNominalStrategy.java`:
```java
package io.resttestgen.implementation.strategy;

import io.resttestgen.core.openapi.Operation;
import io.resttestgen.core.testing.Strategy;
import io.resttestgen.core.testing.StrategyConfiguration;
import io.resttestgen.core.testing.TestRunner;
import io.resttestgen.core.testing.TestSequence;
import io.resttestgen.core.testing.operationsorter.OperationsSorter;
import io.resttestgen.implementation.fuzzer.NominalFuzzer;
import io.resttestgen.implementation.operationssorter.RandomOperationsSorter;
import io.resttestgen.implementation.oracle.StatusCodeOracle;
import io.resttestgen.implementation.strategy.configuration.RandomNominalStrategyConfiguration;
import io.resttestgen.implementation.writer.CoverageReportWriter;
import io.resttestgen.implementation.writer.ReportWriter;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;

@SuppressWarnings("unused")
public class RandomNominalStrategy extends Strategy {

    private static final Logger logger = LogManager.getLogger(RandomNominalStrategy.class);

    private final RandomNominalStrategyConfiguration config =
            StrategyConfiguration.loadConfiguration(RandomNominalStrategyConfiguration.class);

    @Override
    public void start() {

        // Choose the order of the operations
        OperationsSorter sorter = new RandomOperationsSorter();

        while (!sorter.isEmpty() && !isTimeOver()) {
            Operation operation = sorter.getFirst();

            for (int i = 0; i < config.getTestsPerOperation() && !isTimeOver(); i++) {

                // Generate a test
                TestSequence testSequence = new NominalFuzzer(operation).generateTestSequences(1).get(0);

                // Execute it
                TestRunner.getInstance().run(testSequence);

                // Evaluate the response
                new StatusCodeOracle().assertTestSequence(testSequence);

                // Write the report
                try {
                    new ReportWriter(testSequence).write();
                } catch (IOException e) {
                    logger.warn("Could not write report to file.", e);
                }
            }

            sorter.removeFirst();
        }

        // Write the coverage of the whole test
        try {
            new CoverageReportWriter(TestRunner.getInstance().getCoverage()).write();
        } catch (IOException e) {
            logger.warn("Could not write coverage report to file.", e);
        }
    }
}
```
Check `isTimeOver()` before each request, so that your strategy supports the time budget (`-t`).

## 2. Add its options
The options are the properties of a class that extends `StrategyConfiguration`, with a getter and a setter for each one. Its name must end with `Configuration`: the rest is the name of the section in `strategy-config.yml`.

Create `src/main/java/io/resttestgen/implementation/strategy/configuration/RandomNominalStrategyConfiguration.java`:
```java
package io.resttestgen.implementation.strategy.configuration;

import io.resttestgen.core.testing.StrategyConfiguration;

public class RandomNominalStrategyConfiguration extends StrategyConfiguration {

    private int testsPerOperation = 10;

    public int getTestsPerOperation() {
        return testsPerOperation;
    }

    public void setTestsPerOperation(int testsPerOperation) {
        this.testsPerOperation = testsPerOperation;
    }
}
```
To change the default value, add the section to `strategy-config.yml`:
```yaml
RandomNominalStrategy:
  testsPerOperation: 5
```

## 3. Run it
Use the name of the class:
```
./gradlew run --args="-a bookstore -s RandomNominalStrategy"
```
See also [how to run RestTestGen without Docker](run-without-docker.md). With Docker, build the image again before running it. The results are in the `results/` directory of the API.

## Available components
To write a new component, extend its base class. Base classes are in `io.resttestgen.core.testing` and its subpackages, implementations in `io.resttestgen.implementation`.

| Component | Base class | Some implementations |
|---|---|---|
| Order of the operations | `OperationsSorter` | `GraphBasedOperationsSorter`, `RandomOperationsSorter` |
| Generation of tests | `Fuzzer` | `NominalFuzzer`, `ExperienceFuzzer`, `ErrorFuzzer` |
| Values of the parameters | `ParameterValueProvider` | `ExamplesParameterValueProvider`, `ResponseDictionaryParameterValueProvider` |
| Mutations | `OperationMutator`, `ParameterMutator` | `RemoveParameterOperationMutator`, `WrongTypeParameterMutator` |
| Evaluation of the responses | `Oracle` | `StatusCodeOracle`, `SchemaValidationOracle` |
| Output files | `Writer` | `ReportWriter`, `RestAssuredWriter` |

`Environment.getInstance()` gives access to the parsed specification, the Operation Dependency Graph, the dictionaries of observed values, and the random generator.

`ErrorFuzzer`, `IntensificationFuzzer` and `MassAssignmentFuzzer` also execute the tests they generate: do not run them again.

For complete examples, see the [strategies included in RestTestGen](../README.md#strategies). To share yours, see the [contribution guidelines](../README.md#contribution-guidelines).
