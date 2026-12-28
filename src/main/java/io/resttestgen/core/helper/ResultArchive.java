package io.resttestgen.core.helper;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

/**
 * Compressed archives (.tar.gz) for the results made of many small files. The files are added one after the other, and
 * saved every second: if RestTestGen is killed, those already saved can still be extracted.
 */
public class ResultArchive {

    private static final Logger logger = LogManager.getLogger(ResultArchive.class);
    private static final String EXTENSION = ".tar.gz";
    private static final long SAVE_INTERVAL_MILLIS = 1000;

    // The open archives, by path without extension
    private static final Map<Path, ResultArchive> archives = new HashMap<>();
    private static Thread savingThread;
    private static boolean isShuttingDown = false;

    private final GZIPOutputStream compressedOutput;
    private final TarArchiveOutputStream output;
    private boolean isSaved = true;

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            synchronized (ResultArchive.class) {
                isShuttingDown = true;
                closeAll();
            }
        }));
    }

    private ResultArchive(Path path) throws IOException {
        Files.createDirectories(path.getParent());
        compressedOutput = new GZIPOutputStream(new BufferedOutputStream(
                Files.newOutputStream(path, StandardOpenOption.CREATE_NEW)), 8192, true);
        output = new TarArchiveOutputStream(compressedOutput, StandardCharsets.UTF_8.name());

        // Names of any length and with any character, in the format supported by all the systems
        output.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX);
        output.setAddPaxHeadersForNonAsciiNames(true);
    }

    /**
     * Adds a file to an archive, that is created if needed. Archives of previous executions are not overwritten.
     * @param archivePath the path of the archive, without extension.
     * @param name the path of the file in the archive.
     */
    public static synchronized void add(Path archivePath, String name, String content) throws IOException {

        if (isShuttingDown) {
            return;
        }

        // Get the archive, or create it if it is the first file
        ResultArchive archive = archives.get(archivePath);
        if (archive == null) {
            archive = new ResultArchive(getAvailablePath(archivePath));
            archives.put(archivePath, archive);
            startSaving();
        }

        try {
            archive.write(name, content.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {

            // A file written in part would damage the next ones: they go in another archive
            archives.remove(archivePath);
            archive.closeQuietly();
            throw e;
        }
    }

    /**
     * Completes all the open archives.
     */
    public static synchronized void closeAll() {
        for (Map.Entry<Path, ResultArchive> entry : archives.entrySet()) {
            try {
                entry.getValue().output.close();
            } catch (IOException e) {
                logger.warn("Could not complete the archive {}{}.", entry.getKey(), EXTENSION, e);
            }
        }
        archives.clear();
    }

    private static Path getAvailablePath(Path path) {
        Path available = path.resolveSibling(path.getFileName() + EXTENSION);
        for (int i = 2; Files.exists(available); i++) {
            available = path.resolveSibling(path.getFileName() + "-" + i + EXTENSION);
        }
        return available;
    }

    /**
     * Saves the archives also when no files are added for a while (e.g., because the API is slow).
     */
    private static void startSaving() {

        if (savingThread != null) {
            return;
        }

        // Create a thread that periodically saves the archives
        savingThread = new Thread(() -> {
            try {
                while (true) {
                    Thread.sleep(SAVE_INTERVAL_MILLIS);
                    saveAll();
                }
            } catch (InterruptedException ignored) {}
        }, "result-archives");

        // The thread must not keep the program running
        savingThread.setDaemon(true);
        savingThread.start();
    }

    private static synchronized void saveAll() {

        for (ResultArchive archive : archives.values()) {
            if (!archive.isSaved) {
                try {

                    // The flush of the tar stream does not reach the file
                    archive.compressedOutput.flush();
                    archive.isSaved = true;
                } catch (IOException e) {
                    logger.warn("Could not save the archives of the results.", e);
                }
            }
        }
    }

    private void write(String name, byte[] content) throws IOException {
        TarArchiveEntry entry = new TarArchiveEntry(name);
        entry.setSize(content.length);
        output.putArchiveEntry(entry);
        output.write(content);
        output.closeArchiveEntry();
        isSaved = false;
    }

    private void closeQuietly() {
        try {
            output.close();
        } catch (IOException ignored) {}
    }
}
