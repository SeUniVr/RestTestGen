package io.resttestgen.core.helper;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The archives can be extracted with the tar command of the system, and nothing is lost if RestTestGen is stopped or killed.
 */
public class TestResultArchive {

    private static final String CONTENT = "{\"value\": \"è€😀\"}\n".repeat(50);

    @TempDir
    private Path directory;

    @AfterEach
    public void tearDown() {
        ResultArchive.closeAll();
    }

    @Test
    public void testArchive() throws Exception {
        List<String> names = List.of("a/empty.json", "a/block.json", "b/unicode-è.json", "b/" + "n".repeat(98), "b/" + "n".repeat(99),
                "b/" + "long".repeat(50) + ".json", "a/other.json");
        List<String> contents = List.of("", "x".repeat(512), CONTENT, "1", "2", "3", "x".repeat(100_000));
        for (int i = 0; i < names.size(); i++) {
            ResultArchive.add(directory.resolve("new/reports"), names.get(i), contents.get(i));
        }
        ResultArchive.closeAll();
        Path extracted = extract(directory.resolve("new/reports.tar.gz"));
        for (int i = 0; i < names.size(); i++) {
            assertEquals(contents.get(i), Files.readString(extracted.resolve(names.get(i))), names.get(i));
        }
        assertEquals(names.size(), countFiles(extracted));
    }

    /**
     * With a fixed name of the testing session, the results of the previous executions are kept.
     */
    @Test
    public void testExistingArchive() throws Exception {
        for (String name : List.of("first", "second", "third")) {
            ResultArchive.add(directory.resolve("reports"), name, name);
            ResultArchive.closeAll();
        }
        assertEquals("first", Files.readString(extract(directory.resolve("reports.tar.gz")).resolve("first")));
        assertEquals("third", Files.readString(extract(directory.resolve("reports-3.tar.gz")).resolve("third")));
    }

    /**
     * The archive is complete if the process is stopped (e.g., with Ctrl+C, or docker stop).
     */
    @Test
    public void testStop() throws Exception {
        Process process = writeInAnotherProcess(100);
        process.destroy();
        assertTrue(process.waitFor(20, TimeUnit.SECONDS));
        checkFiles(extract(directory.resolve("reports.tar.gz")), 100);
    }

    /**
     * Only the files of the last second can be lost if the process is killed.
     */
    @Test
    public void testKill() throws Exception {
        Process process = writeInAnotherProcess(100);
        Thread.sleep(2500);
        process.destroyForcibly();
        assertTrue(process.waitFor(20, TimeUnit.SECONDS));

        // Read here, because the tar command of macOS discards the last blocks of incomplete archives
        byte[] saved = readIncomplete(directory.resolve("reports.tar.gz"));
        int position = 0;
        for (int i = 0; i < 100; i++) {
            byte[] content = (i + CONTENT).getBytes(StandardCharsets.UTF_8);
            assertEquals("reports/" + i + ".json", new String(saved, position, 100, StandardCharsets.UTF_8).trim());
            assertEquals(content.length, Integer.parseInt(new String(saved, position + 124, 11, StandardCharsets.US_ASCII), 8));
            assertArrayEquals(content, Arrays.copyOfRange(saved, position + 512, position + 512 + content.length));
            position += 512 + (content.length + 511) / 512 * 512;
        }
    }

    /**
     * Waits until all the files are written, but the process does not close the archive.
     */
    private Process writeInAnotherProcess(int files) throws IOException {
        Process process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-cp",
                System.getProperty("java.class.path"), WriterProcess.class.getName(), directory.resolve("reports").toString(),
                String.valueOf(files)).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        assertEquals("written", process.inputReader().readLine());
        return process;
    }

    static class WriterProcess {
        public static void main(String[] args) throws Exception {
            for (int i = 0; i < Integer.parseInt(args[1]); i++) {
                ResultArchive.add(Path.of(args[0]), "reports/" + i + ".json", i + CONTENT);
            }
            System.out.println("written");
            Thread.sleep(60_000);
        }
    }

    private static void checkFiles(Path extracted, int files) throws IOException {
        for (int i = 0; i < files; i++) {
            assertEquals(i + CONTENT, Files.readString(extracted.resolve("reports/" + i + ".json")));
        }
    }

    private static byte[] readIncomplete(Path archive) throws IOException {
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        try (InputStream input = new GZIPInputStream(Files.newInputStream(archive))) {
            for (int b = input.read(); b >= 0; b = input.read()) {
                content.write(b);
            }
            fail("The archive is complete.");
        } catch (EOFException ignored) {}
        return content.toByteArray();
    }

    private Path extract(Path archive) throws Exception {
        Path extracted = Files.createTempDirectory(directory, "extracted");
        Process tar = new ProcessBuilder("tar", "xzf", archive.toString(), "-C", extracted.toString()).redirectErrorStream(true).start();
        String output = new String(tar.getInputStream().readAllBytes());
        assertEquals(0, tar.waitFor(), output);
        return extracted;
    }

    private static long countFiles(Path directory) throws IOException {
        try (Stream<Path> files = Files.walk(directory)) {
            return files.filter(Files::isRegularFile).count();
        }
    }
}
