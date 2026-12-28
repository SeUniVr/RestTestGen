package io.resttestgen.core.testing;

import io.resttestgen.boot.Configuration;
import io.resttestgen.core.Environment;
import io.resttestgen.core.helper.ResultArchive;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * This abstract class is used to write a test interaction or a test sequence to file. Different implementations provide
 * different formats (e.g., reports in JSON, JUnit test cases, Postman).
 */
public abstract class Writer {

    protected final Configuration configuration = Environment.getInstance().getConfiguration();
    protected final TestSequence testSequence;

    public Writer(TestSequence testSequence) {
        this.testSequence = testSequence;
    }

    public abstract String getOutputFormatName();

    /**
     * Writes a test sequence to file.
     */
    public abstract void write() throws IOException;

    // FIXME: make path compatible with Windows
    public String getOutputPath() {
        return configuration.getOutputPath() + configuration.getTestingSessionName() + "/" + getOutputFormatName() +
                "/" + toKebabCase(testSequence.getGenerator()) + "/";
    }

    /**
     * Writes a file in the output directory, or in the archive of this output format if the results are compressed.
     */
    protected void writeFile(String fileName, String content) throws IOException {
        if (configuration.isCompressResults()) {
            Path archive = Path.of(configuration.getOutputPath(), configuration.getTestingSessionName(), getOutputFormatName());
            ResultArchive.add(archive, getOutputFormatName() + "/" + toKebabCase(testSequence.getGenerator()) + "/" + fileName, content);
        } else {
            Files.createDirectories(Path.of(getOutputPath()));
            Files.writeString(Path.of(getOutputPath(), fileName), content);
        }
    }

    /**
     * Returns a suggested file name for the sequence to be written, based on the sequence name.
     * @param extension the extension for the file.
     * @return the suggested file name, including the extension (if provided)
     */
    public String getSuggestedFileName(String extension) {

        String finalExtension = "";

        // Compute actual extension based on the user input
        if (extension != null && !extension.isEmpty()) {
            if (extension.startsWith(".")) {
                finalExtension = extension;
            } else {
                finalExtension = "." + extension;
            }
        }

        return testSequence.getName().replaceAll("[^a-zA-Z0-9\\.\\-]", "_") + "-" + testSequence.getId() + finalExtension;
    }

    public static String toKebabCase(String input) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (Character.isUpperCase(c)) {
                if (i > 0) {
                    result.append('-');
                }
                result.append(Character.toLowerCase(c));
            } else {
                result.append(c);
            }
        }
        return result.toString();
    }

}
