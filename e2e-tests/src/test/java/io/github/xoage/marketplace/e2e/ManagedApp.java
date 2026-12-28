package io.github.xoage.marketplace.e2e;

import java.io.IOException;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;
import java.util.regex.Pattern;

/** Один сервис как отдельный процесс java -jar.*/
final class ManagedApp {

    private static final Pattern STARTED = Pattern.compile("Started \\w+ in [0-9.,]+ seconds");

    private final String name;
    private final Path jar;
    private final Path log;
    private final IntFunction<List<String>> args;
    private Process process;
    private int port;
    private long logOffset;

    ManagedApp(String name, Path jar, Path log, IntFunction<List<String>> args) {
        this.name = name;
        this.jar = jar;
        this.log = log;
        this.args = args;
    }

    int port() {
        return port;
    }

    boolean isRunning() {
        return process != null && process.isAlive();
    }

    void start() throws IOException {
        if (!Files.isRegularFile(jar)) {
            throw new IllegalStateException("Нет " + jar + ": сначала соберите сервисы (mvn package)");
        }
        port = freePort();
        Files.createDirectories(log.getParent());
        logOffset = Files.exists(log) ? Files.size(log) : 0;

        List<String> cmd = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Xmx384m", "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8",
                "-jar", jar.toString()));
        cmd.addAll(args.apply(port));
        process = new ProcessBuilder(cmd)
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(log.toFile()))
                .start();
    }

    void awaitStarted(Duration timeout) throws IOException, InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            if (!process.isAlive()) {
                throw new IllegalStateException(name + " завершился с кодом " + process.exitValue()
                        + "\n" + tail());
            }
            if (STARTED.matcher(newLog()).find()) {
                return;
            }
            Thread.sleep(300);
        }
        throw new IllegalStateException(name + " не стартовал за " + timeout + "\n" + tail());
    }

    /** На Windows destroy() завершает процесс принудительно*/
    void stop() {
        if (process == null || !process.isAlive()) {
            return;
        }
        process.destroy();
        try {
            if (!process.waitFor(20, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                process.waitFor(10, TimeUnit.SECONDS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private String newLog() throws IOException {
        byte[] bytes = Files.readAllBytes(log);
        int from = (int) Math.min(logOffset, bytes.length);
        return new String(Arrays.copyOfRange(bytes, from, bytes.length), StandardCharsets.UTF_8);
    }

    private String tail() {
        try {
            String[] lines = newLog().split("\\R");
            int from = Math.max(0, lines.length - 40);
            return "--- последние строки " + log + " ---\n"
                    + String.join("\n", Arrays.copyOfRange(lines, from, lines.length));
        } catch (IOException e) {
            return "лог недоступен: " + e;
        }
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
