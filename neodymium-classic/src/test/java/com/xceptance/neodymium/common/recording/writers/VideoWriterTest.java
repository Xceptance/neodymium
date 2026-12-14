/*
 * MIT License
 *
 * Copyright (c) 2026 Xceptance
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */
package com.xceptance.neodymium.common.recording.writers;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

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
import com.xceptance.neodymium.common.recording.FilmTestExecution;
import com.xceptance.neodymium.common.recording.config.VideoRecordingConfigurations;
import com.xceptance.neodymium.util.TestImageGenerator;

/**
 * Unit tests for {@link VideoWriter} verifying FFmpeg encoding flags, framerate adjustment logic,
 * cached availability probing, and warning deduplication in neodymium-classic.
 *
 * @author AI-generated: Gemini 3.8 Flash
 * @author Xceptance GmbH 2026
 */
public class VideoWriterTest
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
    public void testFfmpegCommandIncludesFaststartFlag() throws Exception
    {
        final VideoRecordingConfigurations config = (VideoRecordingConfigurations) FilmTestExecution.getContext(VideoRecordingConfigurations.class);
        final VideoWriter videoWriter = new VideoWriter(config, "target/test-faststart-check-classic.mp4");

        final List<String> command = videoWriter.getProcessBuilder().command();
        Assertions.assertTrue(command.contains("-movflags"), "ProcessBuilder command should contain -movflags");
        final int index = command.indexOf("-movflags");
        Assertions.assertTrue(command.size() > index + 1 && "+faststart".equals(command.get(index + 1)),
            "Parameter following -movflags should be +faststart");
    }

    @Test
    public void testFramerateAdjustmentIncludesFaststartFlag() throws Exception
    {
        final VideoRecordingConfigurations config = (VideoRecordingConfigurations) FilmTestExecution.getContext(VideoRecordingConfigurations.class);
        final File testVideoFile = new File("target/test-adjustment-check-classic-" + System.currentTimeMillis() + ".mp4");
        final VideoWriter videoWriter = new VideoWriter(config, testVideoFile.getAbsolutePath());

        try
        {
            videoWriter.start();
            videoWriter.write(TestImageGenerator.generateImage(), 100);
            videoWriter.write(TestImageGenerator.generateImage(), 100);
            videoWriter.stop();

            final List<String> command = videoWriter.getProcessBuilder().command();
            Assertions.assertTrue(command.contains("-movflags"), "Adjusted ProcessBuilder command should contain -movflags");
            final int index = command.indexOf("-movflags");
            Assertions.assertTrue(command.size() > index + 1 && "+faststart".equals(command.get(index + 1)),
                "Parameter following -movflags should be +faststart");
        }
        finally
        {
            if (testVideoFile.exists())
            {
                testVideoFile.delete();
            }
        }
    }

    @Test
    public void testStopWithZeroScreenshotsDeletesEmptyVideoFile() throws Exception
    {
        final VideoRecordingConfigurations config = (VideoRecordingConfigurations) FilmTestExecution.getContext(VideoRecordingConfigurations.class);
        final File testVideoFile = new File("target/test-zero-screenshots-classic-" + System.currentTimeMillis() + ".mp4");
        final VideoWriter videoWriter = new VideoWriter(config, testVideoFile.getAbsolutePath());

        try
        {
            videoWriter.start();
            videoWriter.stop();

            Assertions.assertFalse(testVideoFile.exists(), "Empty video file should be discarded and deleted on zero screenshots");
        }
        finally
        {
            if (testVideoFile.exists())
            {
                testVideoFile.delete();
            }
        }
    }

    @Test
    public void testIsFfmpegAvailableReturnsFalseForMissingBlankAndDirectoryPaths(@TempDir final Path tempDir)
    {
        Assertions.assertFalse(VideoWriter.isFfmpegAvailable(tempDir.resolve("missing-ffmpeg").toString()),
            "Non-existent FFmpeg path must be reported unavailable");
        Assertions.assertFalse(VideoWriter.isFfmpegAvailable((String) null),
            "Null FFmpeg path must be reported unavailable");
        Assertions.assertFalse(VideoWriter.isFfmpegAvailable(""),
            "Empty FFmpeg path must be reported unavailable");
        Assertions.assertFalse(VideoWriter.isFfmpegAvailable("   "),
            "Blank FFmpeg path must be reported unavailable");
        Assertions.assertFalse(VideoWriter.isFfmpegAvailable((VideoRecordingConfigurations) null),
            "Null configuration must be reported unavailable");
        Assertions.assertFalse(VideoWriter.isFfmpegAvailable(tempDir.toString()),
            "Directory path must not be treated as an executable FFmpeg binary");
        Assertions.assertFalse(VideoWriter.isFfmpegAvailable("nonexistent-ffmpeg-command-" + UUID.randomUUID()),
            "Bare missing command name resolved via PATH must be reported unavailable");
    }

    @Test
    public void testIsFfmpegAvailableReturnsFalseWhenBinaryExitsNonZero(@TempDir final Path tempDir) throws IOException
    {
        final boolean isWindows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        final Path script = tempDir.resolve(isWindows ? "fake-ffmpeg.cmd" : "fake-ffmpeg.sh");
        Files.writeString(script, isWindows ? "@echo off\r\nexit /b 1\r\n" : "#!/bin/sh\nexit 1\n");
        if (!isWindows)
        {
            Assertions.assertTrue(script.toFile().setExecutable(true), "Fake FFmpeg test script must be executable");
        }

        Assertions.assertFalse(VideoWriter.isFfmpegAvailable(script.toString()),
            "FFmpeg binary returning non-zero exit code must be reported unavailable");

        final VideoRecordingConfigurations config = FilmTestExecution.getContextVideo();
        config.setProperty("video.ffmpegBinaryPath", script.toString());
        final FileNotFoundException exception = VideoWriter.createMissingFfmpegException(config);
        Assertions.assertTrue(exception.getMessage().contains("exited with code 1"),
            "Missing FFmpeg exception should report non-zero probe exit code, got: " + exception.getMessage());
    }

    @Test
    public void testMissingFfmpegLogsSingleActionableWarningAcrossRepeatedAndConcurrentCalls(@TempDir final Path tempDir) throws InterruptedException
    {
        final String missingBinary = tempDir.resolve("missing-ffmpeg-" + UUID.randomUUID()).toString();
        final VideoRecordingConfigurations config = FilmTestExecution.getContextVideo();
        config.setProperty("video.ffmpegBinaryPath", missingBinary);

        final int workerCount = 8;
        final ExecutorService executor = Executors.newFixedThreadPool(workerCount);
        final CountDownLatch startGate = new CountDownLatch(1);
        final CountDownLatch doneGate = new CountDownLatch(workerCount);

        try (final WarnLogCapture logCapture = new WarnLogCapture(VideoWriter.class.getName()))
        {
            VideoWriter.logMissingFfmpegWarningOnce(config);
            VideoWriter.logMissingFfmpegWarningOnce(config);

            for (int i = 0; i < workerCount; i++)
            {
                executor.submit(() ->
                {
                    try
                    {
                        startGate.await(5, TimeUnit.SECONDS);
                        VideoWriter.logMissingFfmpegWarningOnce(config);
                    }
                    catch (final InterruptedException e)
                    {
                        Thread.currentThread().interrupt();
                    }
                    finally
                    {
                        doneGate.countDown();
                    }
                });
            }

            startGate.countDown();
            Assertions.assertTrue(doneGate.await(10, TimeUnit.SECONDS), "Concurrent warning callers did not finish in time");

            final List<String> warnings = logCapture.getMessages();
            Assertions.assertEquals(1, warnings.size(), "Expected exactly one warning log across repeated and concurrent calls");
            final String warningMessage = warnings.get(0);
            Assertions.assertTrue(warningMessage.contains(missingBinary),
                "Warning should identify missing binary path: " + warningMessage);
            Assertions.assertTrue(warningMessage.contains("video.ffmpegBinaryPath"),
                "Warning should mention video.ffmpegBinaryPath: " + warningMessage);
            Assertions.assertTrue(warningMessage.contains("video.failOnMissingFfmpeg=true"),
                "Warning should mention strict-fail property video.failOnMissingFfmpeg=true: " + warningMessage);
        }
        finally
        {
            executor.shutdownNow();
        }
    }

    @Test
    public void testVideoWriterConstructorThrowsFileNotFoundExceptionWhenFfmpegMissing(@TempDir final Path tempDir)
    {
        final String missingBinary = tempDir.resolve("nonexistent-ffmpeg").toString();
        final VideoRecordingConfigurations config = FilmTestExecution.getContextVideo();
        config.setProperty("video.ffmpegBinaryPath", missingBinary);

        final FileNotFoundException exception = Assertions.assertThrows(FileNotFoundException.class,
            () -> new VideoWriter(config, tempDir.resolve("out.mp4").toString()));
        Assertions.assertTrue(exception.getMessage().contains(missingBinary),
            "Exception message should include the missing FFmpeg binary path");
        Assertions.assertNotNull(exception.getCause(),
            "FileNotFoundException should preserve the underlying process launch cause");
    }

    @Test
    public void testStopBeforeStartDoesNotThrowNullPointerException(@TempDir final Path tempDir) throws Exception
    {
        final VideoRecordingConfigurations config = FilmTestExecution.getContextVideo();
        config.setProperty("video.ffmpegLogFile", tempDir.resolve("ffmpeg.log").toString());

        final VideoWriter videoWriter = new VideoWriter(config, tempDir.resolve("unused.mp4").toString());
        Assertions.assertDoesNotThrow(videoWriter::stop,
            "Calling stop() before start() must not throw NullPointerException");
    }

    @Test
    public void testBuildMissingFfmpegWarningMessageReturnsNullWhenAvailableAndActionableTextWhenMissing(@TempDir final Path tempDir)
    {
        final VideoRecordingConfigurations config = FilmTestExecution.getContextVideo();
        Assertions.assertNull(VideoWriter.buildMissingFfmpegWarningMessage(config),
            "buildMissingFfmpegWarningMessage should return null when FFmpeg is available");

        final String missingBinary = tempDir.resolve("missing-ffmpeg").toString();
        config.setProperty("video.ffmpegBinaryPath", missingBinary);
        final String warning = VideoWriter.buildMissingFfmpegWarningMessage(config);
        Assertions.assertNotNull(warning, "Expected warning text when FFmpeg binary is missing");
        Assertions.assertTrue(warning.contains("MP4 video recording disabled"),
            "Warning should explain MP4 recording was disabled: " + warning);
        Assertions.assertTrue(warning.contains(missingBinary),
            "Warning should include missing binary path: " + warning);
        Assertions.assertTrue(warning.contains("video.ffmpegBinaryPath"),
            "Warning should mention video.ffmpegBinaryPath: " + warning);
        Assertions.assertTrue(warning.contains("video.failOnMissingFfmpeg=true"),
            "Warning should mention strict-fail property: " + warning);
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
