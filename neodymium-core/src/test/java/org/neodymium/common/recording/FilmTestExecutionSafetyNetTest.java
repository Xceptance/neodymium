/*
 * Neodymium AI — Dual-Licensed: GNU AGPLv3 + Commercial
 *
 * Copyright (c) 2026 Xceptance Software Technologies GmbH
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Alternatively, this program may be used under the terms of a commercial
 * license agreement provided by Xceptance Software Technologies GmbH.
 * For commercial licensing terms, please visit https://www.xceptance.com/
 * or contact support@xceptance.com.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package org.neodymium.common.recording;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.neodymium.common.recording.config.VideoRecordingConfigurations;
import org.neodymium.common.recording.writers.VideoWriter;
import org.neodymium.util.Neodymium;

/**
 * Regression and safety net tests for {@link FilmTestExecution} and {@link TakeScreenshotsThread}
 * verifying thread-context isolation, boolean guards, failure-only attachment gating, and FFmpeg unavailability handling.
 *
 * @author AI-generated: Gemini 3.8 Flash
 * @author Xceptance GmbH 2026
 */
public class FilmTestExecutionSafetyNetTest
{
    @BeforeEach
    public void setUp()
    {
        FilmTestExecution.clearThreadContexts();
        VideoWriter.resetFfmpegAvailabilityCache();
    }

    @AfterEach
    public void tearDown()
    {
        FilmTestExecution.clearThreadContexts();
        VideoWriter.resetFfmpegAvailabilityCache();
    }

    @Test
    public void testVideoConfigurationsDefault()
    {
        final VideoRecordingConfigurations config = (VideoRecordingConfigurations) FilmTestExecution.getContext(VideoRecordingConfigurations.class);
        Assertions.assertTrue(config.appendAllRecordingsToAllureReport(),
            "video.appendAllRecordingsToAllureReport should default to true for backward compatibility");
        Assertions.assertFalse(config.attachOnlyOnFailure(),
            "video.attachOnlyOnFailure should default to false");
        Assertions.assertFalse(config.failOnMissingFfmpeg(),
            "video.failOnMissingFfmpeg should default to false");
    }

    @Test
    public void testStartVideoRecordingDoesNotStartThreadWhenFilmingDisabled()
    {
        final String recordingId = "test-no-filming-" + UUID.randomUUID();
        FilmTestExecution.startVideoRecording(recordingId);

        try
        {
            Assertions.assertFalse(FilmTestExecution.getNamesOfAllCurrentVideoRecordings().contains(recordingId),
                "No video recording thread should be started when enableFilming is false");
        }
        finally
        {
            FilmTestExecution.finishVideoFilming(recordingId, false);
        }
    }

    @Test
    public void testStartVideoRecordingSucceedsWhenFilmingEnabledBeforeDriverInit()
    {
        FilmTestExecution.getContextVideo().setProperty("video.enableFilming", "true");
        Assertions.assertFalse(Neodymium.hasDriver(), "Driver must not be initialized yet (setUpTest state)");

        final String recordingId = "test-filming-before-driver-" + UUID.randomUUID();
        FilmTestExecution.startVideoRecording(recordingId);

        try
        {
            Assertions.assertTrue(FilmTestExecution.getNamesOfAllCurrentVideoRecordings().contains(recordingId),
                "Video recording thread should be registered in FilmTestExecution even before driver starts");
        }
        finally
        {
            FilmTestExecution.finishVideoFilming(recordingId, false);
        }
    }

    @Test
    public void testFinishVideoFilmingGracefullyHandlesUnregisteredRecording()
    {
        Assertions.assertDoesNotThrow(() ->
        {
            FilmTestExecution.finishVideoFilming("non-existent-recording-id-" + UUID.randomUUID(), false);
        });
    }

    @Test
    public void testFinishVideoFilmingGracefullyHandlesNullOrEmpty()
    {
        Assertions.assertDoesNotThrow(() ->
        {
            FilmTestExecution.finishVideoFilming(null, false);
            FilmTestExecution.finishVideoFilming("", false);
            FilmTestExecution.finishVideoFilming("   ", false);
        });
    }

    @Test
    public void testThreadContextIsolationBetweenThreads() throws InterruptedException
    {
        final String mainThreadValue = "main-thread-val-" + UUID.randomUUID();
        FilmTestExecution.getContextVideo().setProperty("video.tempFolderToStoreRecording", mainThreadValue);

        final String[] workerValue = new String[1];
        final Thread worker = new Thread(() ->
        {
            workerValue[0] = FilmTestExecution.getContextVideo().tempFolderToStoreRecording();
        });

        worker.start();
        worker.join(5000);

        Assertions.assertNotEquals(mainThreadValue, workerValue[0],
            "Worker thread must get its own isolated VideoRecordingConfigurations context");
        Assertions.assertEquals(mainThreadValue, FilmTestExecution.getContextVideo().tempFolderToStoreRecording(),
            "Main thread context property must remain intact");
    }

    @Test
    public void testPassingTestGatingWhenFailureOnlyConfigured() throws IOException
    {
        FilmTestExecution.getContextVideo().setProperty("video.attachOnlyOnFailure", "true");
        final VideoRecordingConfigurations config = (VideoRecordingConfigurations) FilmTestExecution.getContext(VideoRecordingConfigurations.class);
        final File tempDir = new File(config.tempFolderToStoreRecording());
        if (!tempDir.exists())
        {
            tempDir.mkdirs();
        }

        final String recordingName = "dummy-video-" + UUID.randomUUID();
        final File dummyVideo = new File(tempDir, recordingName + "." + config.format());
        Files.writeString(dummyVideo.toPath(), "dummy-video-data");
        Assertions.assertTrue(dummyVideo.exists(), "Dummy video file should exist prior to teardown");

        try
        {
            Assertions.assertTrue(config.attachOnlyOnFailure(), "attachOnlyOnFailure should be true when explicitly configured");
            final boolean testFailed = false;
            final boolean attachOnlyOnFailure = config.attachOnlyOnFailure()
                || !config.appendAllRecordingsToAllureReport();
            final boolean shouldAttach = !attachOnlyOnFailure || testFailed;

            Assertions.assertFalse(shouldAttach, "Should not attach on passing test when failure-only is configured");
        }
        finally
        {
            if (dummyVideo.exists())
            {
                dummyVideo.delete();
            }
        }
    }

    @Test
    public void testFailingTestAttachesWhenFailureOnlyConfigured()
    {
        FilmTestExecution.getContextVideo().setProperty("video.attachOnlyOnFailure", "true");
        final VideoRecordingConfigurations config = (VideoRecordingConfigurations) FilmTestExecution.getContext(VideoRecordingConfigurations.class);

        final boolean testFailed = true;
        final boolean attachOnlyOnFailure = config.attachOnlyOnFailure()
            || !config.appendAllRecordingsToAllureReport();
        final boolean shouldAttach = !attachOnlyOnFailure || testFailed;

        Assertions.assertTrue(shouldAttach, "Should attach on failed test even when failure-only is active");
    }

    @Test
    public void testPassingTestAttachesRecordingWhenAppendAllConfigured() throws IOException
    {
        final VideoRecordingConfigurations config = (VideoRecordingConfigurations) FilmTestExecution.getContext(VideoRecordingConfigurations.class);
        final File tempDir = new File(config.tempFolderToStoreRecording());
        if (!tempDir.exists())
        {
            tempDir.mkdirs();
        }

        final String recordingName = "dummy-retained-video-" + UUID.randomUUID();
        final File dummyVideo = new File(tempDir, recordingName + "." + config.format());
        Files.writeString(dummyVideo.toPath(), "dummy-retained-data");
        Assertions.assertTrue(dummyVideo.exists(), "Dummy video file should exist");

        try
        {
            Assertions.assertTrue(config.appendAllRecordingsToAllureReport(),
                "appendAllRecordingsToAllureReport must be true by default");
            final boolean testFailed = false;
            final boolean attachOnlyOnFailure = config.attachOnlyOnFailure()
                || !config.appendAllRecordingsToAllureReport();
            final boolean shouldAttach = !attachOnlyOnFailure || testFailed;

            Assertions.assertTrue(shouldAttach, "Should attach on passing test when appendAllRecordingsToAllureReport is active");
        }
        finally
        {
            if (dummyVideo.exists())
            {
                dummyVideo.delete();
            }
        }
    }

    @Test
    public void testStartVideoRecordingDegradesGracefullyWhenFfmpegMissing(@TempDir final Path tempDir)
    {
        final String missingBinary = tempDir.resolve("missing-ffmpeg").toString();
        final Path videosDir = tempDir.resolve("videos");
        final String recordingId1 = "test-missing-ffmpeg-1-" + UUID.randomUUID();
        final String recordingId2 = "test-missing-ffmpeg-2-" + UUID.randomUUID();

        try (final WarnLogCapture logCapture = new WarnLogCapture(VideoWriter.class.getName()))
        {
            FilmTestExecution.getContextVideo().setProperty("video.enableFilming", "true");
            FilmTestExecution.getContextVideo().setProperty("video.ffmpegBinaryPath", missingBinary);
            FilmTestExecution.getContextVideo().setProperty("video.tempFolderToStoreRecording", videosDir.toString() + File.separator);
            Assertions.assertDoesNotThrow(() -> FilmTestExecution.startVideoRecording(recordingId1));

            FilmTestExecution.clearThreadContexts();
            FilmTestExecution.getContextVideo().setProperty("video.enableFilming", "true");
            FilmTestExecution.getContextVideo().setProperty("video.ffmpegBinaryPath", missingBinary);
            FilmTestExecution.getContextVideo().setProperty("video.tempFolderToStoreRecording", videosDir.toString() + File.separator);
            Assertions.assertDoesNotThrow(() -> FilmTestExecution.startVideoRecording(recordingId2));

            Assertions.assertFalse(FilmTestExecution.getNamesOfAllCurrentVideoRecordings().contains(recordingId1),
                "No video recording thread should be registered when FFmpeg is unavailable");
            Assertions.assertFalse(FilmTestExecution.getNamesOfAllCurrentVideoRecordings().contains(recordingId2),
                "Second recording call should also skip thread registration when FFmpeg is unavailable");
            Assertions.assertFalse(FilmTestExecution.isVideoRecording(),
                "isVideoRecording() must remain false when FFmpeg is unavailable");
            Assertions.assertFalse(Files.exists(videosDir),
                "Temp recording directory should not be created when FFmpeg is unavailable");

            Assertions.assertDoesNotThrow(() -> FilmTestExecution.finishVideoFilming(recordingId1, false));
            Assertions.assertDoesNotThrow(() -> FilmTestExecution.finishVideoFilming(recordingId2, true));

            Assertions.assertEquals(1, logCapture.getMessages().size(),
                "Exactly one warning should be logged across multiple graceful-degradation runs");
        }
    }

    @Test
    public void testStartVideoRecordingFailsInStrictModeWhenFfmpegMissing(@TempDir final Path tempDir)
    {
        final String missingBinary = tempDir.resolve("missing-ffmpeg").toString();
        final String recordingId = "test-strict-missing-ffmpeg-" + UUID.randomUUID();

        FilmTestExecution.getContextVideo().setProperty("video.enableFilming", "true");
        FilmTestExecution.getContextVideo().setProperty("video.ffmpegBinaryPath", missingBinary);
        FilmTestExecution.getContextVideo().setProperty("video.failOnMissingFfmpeg", "true");
        FilmTestExecution.getContextVideo().setProperty("video.tempFolderToStoreRecording", tempDir.resolve("videos").toString() + File.separator);

        final RuntimeException exception = Assertions.assertThrows(RuntimeException.class,
            () -> FilmTestExecution.startVideoRecording(recordingId));
        Assertions.assertTrue(exception.getCause() instanceof FileNotFoundException,
            "Strict mode failure should wrap FileNotFoundException as cause");
        Assertions.assertFalse(FilmTestExecution.getNamesOfAllCurrentVideoRecordings().contains(recordingId),
            "Failed strict-mode start must not leave an entry in VIDEO_THREADS");
    }

    @Test
    public void testTakeScreenshotsThreadDegradesGracefullyWhenFfmpegMissing(@TempDir final Path tempDir) throws Exception
    {
        final Path videosDir = tempDir.resolve("videos");
        final VideoRecordingConfigurations config = FilmTestExecution.getContextVideo();
        config.setProperty("video.enableFilming", "true");
        config.setProperty("video.ffmpegBinaryPath", tempDir.resolve("missing-ffmpeg").toString());
        config.setProperty("video.tempFolderToStoreRecording", videosDir.toString() + File.separator);

        final TakeScreenshotsThread thread = new TakeScreenshotsThread(null, VideoWriter.class, config, "direct-missing-test");
        Assertions.assertFalse(thread.hasWriter(),
            "TakeScreenshotsThread should leave writer null when FFmpeg is unavailable");
        Assertions.assertFalse(Files.exists(videosDir),
            "TakeScreenshotsThread should not create temp directory when FFmpeg is unavailable");

        thread.start();
        thread.join(5000);
        Assertions.assertFalse(thread.isAlive(),
            "TakeScreenshotsThread should terminate cleanly when writer is disabled");
    }

    @Test
    public void testTakeScreenshotsThreadThrowsInStrictModeWhenFfmpegMissing(@TempDir final Path tempDir)
    {
        final VideoRecordingConfigurations config = FilmTestExecution.getContextVideo();
        config.setProperty("video.enableFilming", "true");
        config.setProperty("video.ffmpegBinaryPath", tempDir.resolve("missing-ffmpeg").toString());
        config.setProperty("video.failOnMissingFfmpeg", "true");
        config.setProperty("video.tempFolderToStoreRecording", tempDir.resolve("videos").toString() + File.separator);

        Assertions.assertThrows(FileNotFoundException.class,
            () -> new TakeScreenshotsThread(null, VideoWriter.class, config, "direct-strict-test"));
    }

    @Test
    public void testTakeScreenshotsThreadHandlesRuntimeWriterStartFailureGracefully(@TempDir final Path tempDir) throws Exception
    {
        final Path script = createPassThroughScript(tempDir, "disappearing-ffmpeg-graceful");
        final VideoRecordingConfigurations config = FilmTestExecution.getContextVideo();
        config.setProperty("video.enableFilming", "true");
        config.setProperty("video.ffmpegBinaryPath", script.toString());
        config.setProperty("video.tempFolderToStoreRecording", tempDir.resolve("videos").toString() + File.separator);
        config.setProperty("video.ffmpegLogFile", tempDir.resolve("ffmpeg.log").toString());

        final TakeScreenshotsThread thread = new TakeScreenshotsThread(null, VideoWriter.class, config, "runtime-start-failure-graceful");
        Assertions.assertTrue(thread.hasWriter(), "Writer should be initialized while probe binary exists");

        // Simulate binary disappearing between probe/construction and writer.start()
        Files.delete(script);

        final AtomicReference<Throwable> uncaught = new AtomicReference<>();
        thread.setUncaughtExceptionHandler((t, ex) -> uncaught.set(ex));

        try (final WarnLogCapture logCapture = new WarnLogCapture(TakeScreenshotsThread.class.getName()))
        {
            thread.start();
            thread.join(5000);

            Assertions.assertFalse(thread.isAlive(), "TakeScreenshotsThread should exit cleanly on runtime start failure");
            Assertions.assertNull(uncaught.get(),
                "Runtime writer.start() failure should degrade gracefully without uncaught thread exception");
            final List<String> warnings = logCapture.getMessages();
            Assertions.assertEquals(1, warnings.size(), "Expected single warning from TakeScreenshotsThread on runtime start failure");
            Assertions.assertTrue(warnings.get(0).contains("Failed to start FFmpeg video recording"),
                "Warning should report FFmpeg start failure, got: " + warnings.get(0));
        }
    }

    @Test
    public void testTakeScreenshotsThreadRethrowsRuntimeWriterStartFailureInStrictMode(@TempDir final Path tempDir) throws Exception
    {
        final Path script = createPassThroughScript(tempDir, "disappearing-ffmpeg-strict");
        final VideoRecordingConfigurations config = FilmTestExecution.getContextVideo();
        config.setProperty("video.enableFilming", "true");
        config.setProperty("video.ffmpegBinaryPath", script.toString());
        config.setProperty("video.failOnMissingFfmpeg", "true");
        config.setProperty("video.tempFolderToStoreRecording", tempDir.resolve("videos").toString() + File.separator);
        config.setProperty("video.ffmpegLogFile", tempDir.resolve("ffmpeg.log").toString());

        final TakeScreenshotsThread thread = new TakeScreenshotsThread(null, VideoWriter.class, config, "runtime-start-failure-strict");
        Assertions.assertTrue(thread.hasWriter(), "Writer should be initialized while probe binary exists");

        Files.delete(script);

        final AtomicReference<Throwable> uncaught = new AtomicReference<>();
        thread.setUncaughtExceptionHandler((t, ex) -> uncaught.set(ex));

        thread.start();
        thread.join(5000);

        Assertions.assertFalse(thread.isAlive(), "TakeScreenshotsThread should terminate after strict-mode runtime start failure");
        Assertions.assertTrue(uncaught.get() instanceof RuntimeException,
            "Strict mode should wrap IOException from writer.start() in RuntimeException, got: " + uncaught.get());
        Assertions.assertTrue(uncaught.get().getCause() instanceof IOException,
            "Strict mode RuntimeException should preserve IOException cause, got: " + uncaught.get().getCause());
    }

    @Test
    public void testDefaultFfmpegOnEmptyPathDegradesGracefullyAndHonorsStrictMode(@TempDir final Path tempDir) throws Exception
    {
        final Path emptyPathDir = Files.createDirectory(tempDir.resolve("empty-path"));
        final Path gracefulVideosDir = tempDir.resolve("graceful-videos");
        final Path strictVideosDir = tempDir.resolve("strict-videos");

        final String gracefulOutput = runEmptyPathChildProbe(tempDir, emptyPathDir, gracefulVideosDir, false);
        Assertions.assertTrue(gracefulOutput.contains("GRACEFUL_OK"),
            "Child JVM probe should complete gracefully on empty PATH:\n" + gracefulOutput);
        Assertions.assertFalse(Files.exists(gracefulVideosDir),
            "Graceful mode should not create temp video directory when default ffmpeg is absent on PATH");

        final String needle = "FFmpeg binary 'ffmpeg' is unavailable";
        int occurrences = 0;
        int searchFrom = 0;
        while ((searchFrom = gracefulOutput.indexOf(needle, searchFrom)) != -1)
        {
            occurrences++;
            searchFrom += needle.length();
        }
        Assertions.assertEquals(1, occurrences,
            "Expected exactly one warning for default 'ffmpeg' across repeated runs in child JVM:\n" + gracefulOutput);

        final String strictOutput = runEmptyPathChildProbe(tempDir, emptyPathDir, strictVideosDir, true, "strict");
        Assertions.assertTrue(strictOutput.contains("STRICT_FNFE_OK"),
            "Child JVM probe should throw RuntimeException(FileNotFoundException) in strict mode on empty PATH:\n" + strictOutput);
    }

    private static Path createPassThroughScript(final Path tempDir, final String baseName) throws IOException
    {
        final boolean isWindows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        final Path script = tempDir.resolve(baseName + (isWindows ? ".cmd" : ".sh"));
        Files.writeString(script, isWindows ? "@echo off\r\nexit /b 0\r\n" : "#!/bin/sh\nexit 0\n");
        if (!isWindows)
        {
            Assertions.assertTrue(script.toFile().setExecutable(true), "Temporary test script must be executable");
        }
        return script;
    }

    private static String runEmptyPathChildProbe(final Path tempDir, final Path emptyPathDir, final Path videosDir,
        final boolean failOnMissingFfmpeg, final String... args) throws IOException, InterruptedException
    {
        final boolean isWindows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        final String javaBinary = Path.of(System.getProperty("java.home"), "bin", isWindows ? "java.exe" : "java").toString();
        final List<String> command = new ArrayList<>();
        command.add(javaBinary);
        command.add("-cp");
        command.add(System.getProperty("java.class.path"));
        command.add("-Dvideo.enableFilming=true");
        command.add("-Dvideo.failOnMissingFfmpeg=" + failOnMissingFfmpeg);
        command.add("-Dvideo.tempFolderToStoreRecording=" + videosDir.toString() + File.separator);
        command.add(EmptyPathFfmpegChildProbe.class.getName());
        for (final String arg : args)
        {
            command.add(arg);
        }

        final Path outputFile = tempDir.resolve("child-probe-" + (failOnMissingFfmpeg ? "strict" : "graceful") + ".log");
        final ProcessBuilder pb = new ProcessBuilder(command);
        final Map<String, String> env = pb.environment();
        env.keySet().removeIf("PATH"::equalsIgnoreCase);
        env.put("PATH", emptyPathDir.toString());
        pb.redirectErrorStream(true);
        pb.redirectOutput(outputFile.toFile());

        final Process process = pb.start();
        final boolean finished = process.waitFor(30, TimeUnit.SECONDS);
        if (!finished)
        {
            process.destroyForcibly();
            process.waitFor(5, TimeUnit.SECONDS);
            Assertions.fail("Child JVM probe timed out after 30s");
        }

        final String output = Files.readString(outputFile);
        Assertions.assertEquals(0, process.exitValue(), "Child JVM probe failed with output:\n" + output);
        return output;
    }

    /**
     * Child JVM entry point executed with an empty {@code PATH} and default {@code video.ffmpegBinaryPath}
     * to verify real PATH-lookup behavior for {@code ffmpeg}.
     */
    public static final class EmptyPathFfmpegChildProbe
    {
        public static void main(final String[] args)
        {
            final boolean strict = args.length > 0 && "strict".equals(args[0]);
            final String configuredPath = FilmTestExecution.getContextVideo().ffmpegBinaryPath();
            if (!"ffmpeg".equals(configuredPath))
            {
                System.err.println("Expected default ffmpeg binary path 'ffmpeg', got: " + configuredPath);
                System.exit(2);
            }
            if (VideoWriter.isFfmpegAvailable("ffmpeg"))
            {
                System.err.println("Expected default 'ffmpeg' to be unavailable under empty PATH");
                System.exit(3);
            }

            if (strict)
            {
                try
                {
                    FilmTestExecution.startVideoRecording("empty-path-strict-recording");
                    System.err.println("Expected strict mode startVideoRecording to throw RuntimeException");
                    System.exit(4);
                }
                catch (final RuntimeException expected)
                {
                    if (!(expected.getCause() instanceof FileNotFoundException))
                    {
                        System.err.println("Expected FileNotFoundException cause, got: " + expected.getCause());
                        System.exit(5);
                    }
                    System.out.println("STRICT_FNFE_OK");
                }
                return;
            }

            FilmTestExecution.startVideoRecording("empty-path-recording-1");
            FilmTestExecution.clearThreadContexts();
            FilmTestExecution.startVideoRecording("empty-path-recording-2");
            if (!FilmTestExecution.getNamesOfAllCurrentVideoRecordings().isEmpty() || FilmTestExecution.isVideoRecording())
            {
                System.err.println("Expected no active recording threads under graceful degradation");
                System.exit(6);
            }
            FilmTestExecution.finishVideoFilming("empty-path-recording-1", false);
            FilmTestExecution.finishVideoFilming("empty-path-recording-2", true);
            System.out.println("GRACEFUL_OK");
        }
    }

    private static final class WarnLogCapture extends AbstractAppender implements AutoCloseable
    {
        private final List<String> messages = Collections.synchronizedList(new ArrayList<>());

        private final String targetLoggerName;

        private final LoggerContext loggerContext;

        private WarnLogCapture(final String targetLoggerName)
        {
            super("WarnLogCapture-" + UUID.randomUUID(), null, null, false, null);
            this.targetLoggerName = targetLoggerName;
            this.loggerContext = (LoggerContext) LogManager.getContext(false);
            start();
            final Configuration config = this.loggerContext.getConfiguration();
            config.getRootLogger().addAppender(this, Level.WARN, null);
            this.loggerContext.updateLoggers();
        }

        @Override
        public void append(final LogEvent event)
        {
            if (this.targetLoggerName.equals(event.getLoggerName()) && Level.WARN.equals(event.getLevel()))
            {
                this.messages.add(event.getMessage() != null ? event.getMessage().getFormattedMessage() : "");
            }
        }

        private List<String> getMessages()
        {
            synchronized (this.messages)
            {
                return new ArrayList<>(this.messages);
            }
        }

        @Override
        public void close()
        {
            final Configuration config = this.loggerContext.getConfiguration();
            config.getRootLogger().removeAppender(getName());
            this.loggerContext.updateLoggers();
            stop();
        }
    }
}
