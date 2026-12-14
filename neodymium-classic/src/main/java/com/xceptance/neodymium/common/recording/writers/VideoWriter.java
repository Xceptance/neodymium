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

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.ProcessBuilder.Redirect;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Date;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import javax.imageio.ImageIO;
import javax.imageio.stream.ImageInputStream;

import org.apache.commons.lang3.math.Fraction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.codeborne.selenide.Selenide;
import com.xceptance.neodymium.common.recording.TakeScreenshotsThread;
import com.xceptance.neodymium.common.recording.config.RecordingConfigurations;
import com.xceptance.neodymium.common.recording.config.VideoRecordingConfigurations;
import com.xceptance.neodymium.util.AllureAddons;

/**
 * Writer to create a video using FFmpeg
 * 
 * @author olha
 */
public class VideoWriter implements Writer
{
    private static final Logger LOGGER = LoggerFactory.getLogger(VideoWriter.class);

    private static final long FFMPEG_PROBE_TIMEOUT_SECONDS = 5L;

    /**
     * Caches FFmpeg availability probe results per normalized binary path to avoid spawning a probe process per test.
     */
    private static final Map<String, FfmpegProbeResult> AVAILABILITY_CACHE = new ConcurrentHashMap<>();

    /**
     * Tracks unavailable FFmpeg binary paths that have already logged a graceful degradation warning in this JVM run.
     */
    private static final Set<String> WARNED_UNAVAILABLE_BINARIES = ConcurrentHashMap.newKeySet();

    private record FfmpegProbeResult(boolean available, String detail, Throwable cause)
    {
        private static FfmpegProbeResult availableResult()
        {
            return new FfmpegProbeResult(true, null, null);
        }

        private static FfmpegProbeResult unavailableResult(final String detail, final Throwable cause)
        {
            return new FfmpegProbeResult(false, detail, cause);
        }
    }

    private VideoRecordingConfigurations recordingConfigurations;

    private int screenshots;

    private long testDuration;

    private String videoFileName;

    private ProcessBuilder pb;

    private OutputStream ffmpegInput;

    private Process p;

    /**
     * Normalizes an FFmpeg binary path string for cache keying and execution.
     *
     * @param ffmpegBinaryPath
     *            configured FFmpeg binary path or command name
     * @return trimmed path, or empty string when {@code null}
     */
    private static String normalizeBinaryPath(final String ffmpegBinaryPath)
    {
        return ffmpegBinaryPath == null ? "" : ffmpegBinaryPath.trim();
    }

    /**
     * Resolves cached FFmpeg availability for the given binary path, probing once if not yet cached.
     *
     * @param ffmpegBinaryPath
     *            configured FFmpeg binary path or command name
     * @return probe result describing availability and optional failure details
     */
    private static FfmpegProbeResult resolveAvailability(final String ffmpegBinaryPath)
    {
        final String normalizedPath = normalizeBinaryPath(ffmpegBinaryPath);
        final FfmpegProbeResult cached = AVAILABILITY_CACHE.computeIfAbsent(normalizedPath, VideoWriter::probeFfmpeg);
        if (cached == null)
        {
            return FfmpegProbeResult.unavailableResult("FFmpeg availability probe was interrupted", null);
        }
        return cached;
    }

    /**
     * Executes a bounded, output-discarding {@code -version} probe for the normalized FFmpeg binary path.
     *
     * @param normalizedPath
     *            trimmed FFmpeg binary path or command name
     * @return probe result, or {@code null} if the current thread was interrupted during probing
     */
    private static FfmpegProbeResult probeFfmpeg(final String normalizedPath)
    {
        if (normalizedPath.isEmpty())
        {
            return FfmpegProbeResult.unavailableResult("configured FFmpeg binary path is blank", null);
        }

        final ProcessBuilder probeBuilder = new ProcessBuilder(normalizedPath, "-version");
        probeBuilder.redirectOutput(Redirect.DISCARD);
        probeBuilder.redirectError(Redirect.DISCARD);

        Process probeProcess = null;
        try
        {
            probeProcess = probeBuilder.start();
            final boolean finished = probeProcess.waitFor(FFMPEG_PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished)
            {
                probeProcess.destroyForcibly();
                try
                {
                    probeProcess.waitFor(1, TimeUnit.SECONDS);
                }
                catch (final InterruptedException ignored)
                {
                    Thread.currentThread().interrupt();
                }
                return FfmpegProbeResult.unavailableResult("FFmpeg probe timed out after " + FFMPEG_PROBE_TIMEOUT_SECONDS + "s", null);
            }

            final int exitCode = probeProcess.exitValue();
            if (exitCode == 0)
            {
                return FfmpegProbeResult.availableResult();
            }
            return FfmpegProbeResult.unavailableResult("FFmpeg binary exited with code " + exitCode, null);
        }
        catch (final InterruptedException e)
        {
            Thread.currentThread().interrupt();
            if (probeProcess != null)
            {
                probeProcess.destroyForcibly();
            }
            // Return null so ConcurrentHashMap.computeIfAbsent does not cache an interrupted probe
            return null;
        }
        catch (final Exception e)
        {
            final String detail = (e.getMessage() != null && !e.getMessage().isBlank()) ? e.getMessage() : e.getClass().getSimpleName();
            return FfmpegProbeResult.unavailableResult(detail, e);
        }
    }

    /**
     * Checks whether the specified FFmpeg binary path is executable and responds cleanly to {@code -version}.
     *
     * @param ffmpegBinaryPath
     *            configured FFmpeg binary path or command name
     * @return {@code true} if FFmpeg is available, {@code false} otherwise
     */
    public static boolean isFfmpegAvailable(final String ffmpegBinaryPath)
    {
        return resolveAvailability(ffmpegBinaryPath).available();
    }

    /**
     * Checks whether the FFmpeg binary referenced by the given video recording configuration is available.
     *
     * @param config
     *            {@link VideoRecordingConfigurations} instance
     * @return {@code true} if {@code config} is non-null and its FFmpeg binary is available, {@code false} otherwise
     */
    public static boolean isFfmpegAvailable(final VideoRecordingConfigurations config)
    {
        if (config == null)
        {
            return false;
        }
        return isFfmpegAvailable(config.ffmpegBinaryPath());
    }

    /**
     * Builds the canonical actionable warning message for an unavailable FFmpeg binary.
     *
     * @param config
     *            {@link VideoRecordingConfigurations} instance
     * @return actionable warning message, or {@code null} when FFmpeg is available
     */
    public static String buildMissingFfmpegWarningMessage(final VideoRecordingConfigurations config)
    {
        final String configuredPath = config != null ? config.ffmpegBinaryPath() : null;
        final String normalizedPath = normalizeBinaryPath(configuredPath);
        final FfmpegProbeResult result = resolveAvailability(normalizedPath);
        if (result.available())
        {
            return null;
        }
        final String displayPath = normalizedPath.isEmpty() ? "<blank>" : normalizedPath;
        final String reason = result.detail() != null ? result.detail() : "binary not found";
        return "MP4 video recording disabled for this test run: FFmpeg binary '" + displayPath
               + "' is unavailable (" + reason + "). Install FFmpeg and add it to PATH, "
               + "configure 'video.ffmpegBinaryPath', or set 'video.failOnMissingFfmpeg=true' "
               + "to fail instead of degrading gracefully.";
    }

    /**
     * Logs a single actionable warning per unavailable FFmpeg binary path indicating that video recording is disabled.
     *
     * @param config
     *            {@link VideoRecordingConfigurations} instance
     */
    public static void logMissingFfmpegWarningOnce(final VideoRecordingConfigurations config)
    {
        final String configuredPath = config != null ? config.ffmpegBinaryPath() : null;
        final String normalizedPath = normalizeBinaryPath(configuredPath);
        final FfmpegProbeResult result = resolveAvailability(normalizedPath);
        if (!result.available() && WARNED_UNAVAILABLE_BINARIES.add(normalizedPath))
        {
            final String message = buildMissingFfmpegWarningMessage(config);
            if (message != null)
            {
                LOGGER.warn("{}", message);
            }
        }
    }

    /**
     * Builds a {@link FileNotFoundException} describing the missing or failing FFmpeg binary, preserving the original cause when present.
     *
     * @param config
     *            {@link VideoRecordingConfigurations} instance
     * @return constructed {@link FileNotFoundException}
     */
    public static FileNotFoundException createMissingFfmpegException(final VideoRecordingConfigurations config)
    {
        final String configuredPath = config != null ? config.ffmpegBinaryPath() : null;
        final String normalizedPath = normalizeBinaryPath(configuredPath);
        final FfmpegProbeResult result = resolveAvailability(normalizedPath);
        final String displayPath = normalizedPath.isEmpty() ? "<blank>" : normalizedPath;
        final String detailSuffix = result.detail() != null ? " (" + result.detail() + ")" : "";
        final FileNotFoundException exception = new FileNotFoundException("FFmpeg binary not found or unavailable at " + displayPath + detailSuffix
                                                                          + ", please install FFmpeg and add it to the PATH or enter the correct FFmpeg binary location.");
        if (result.cause() != null)
        {
            exception.initCause(result.cause());
        }
        return exception;
    }

    /**
     * Clears cached FFmpeg probe results and warning-deduplication state. Intended for test isolation.
     */
    public static void resetFfmpegAvailabilityCache()
    {
        AVAILABILITY_CACHE.clear();
        WARNED_UNAVAILABLE_BINARIES.clear();
    }

    /**
     * Returns the underlying {@link ProcessBuilder} configured for FFmpeg execution.
     *
     * @return the configured ProcessBuilder
     */
    ProcessBuilder getProcessBuilder()
    {
        return pb;
    }

    /**
     * Required to instantiate the object in the {@link Writer#instantiate(Class, RecordingConfigurations, String)}
     * method.
     * <p>
     * Prepares the FFmpeg command with {@link ProcessBuilder}.
     * 
     * @param recordingConfigurations
     *            {@link VideoRecordingConfigurations} for the writer
     * @param videoFileName
     *            {@link String} video file name ( including the path)
     * @throws FileNotFoundException
     */
    protected VideoWriter(final RecordingConfigurations recordingConfigurations, final String videoFileName) throws FileNotFoundException
    {
        this.recordingConfigurations = (VideoRecordingConfigurations) recordingConfigurations;
        if (!isFfmpegAvailable(this.recordingConfigurations))
        {
            throw createMissingFfmpegException(this.recordingConfigurations);
        }
        final String ffmpegBinary = normalizeBinaryPath(this.recordingConfigurations.ffmpegBinaryPath());

        final double framerate = 1 / ((double) recordingConfigurations.oneImagePerMilliseconds() / 1000);

        this.videoFileName = videoFileName;
        pb = new ProcessBuilder(ffmpegBinary, "-y", "-f", "image2pipe", "-r", Fraction.getFraction(framerate)
                                                                                      .toString(), "-i", "pipe:0", "-c:v", "libx264", "-strict", "-2", "-preset", "slow", "-pix_fmt", "yuv420p", "-vf", "scale=trunc(iw/2)*2:trunc(ih/2)*2", "-movflags", "+faststart", "-f", "mp4", videoFileName);
        pb.redirectErrorStream(true);
        pb.redirectOutput(Redirect.appendTo(new File((this.recordingConfigurations).ffmpegLogFile())));
    }

    /**
     * Starts FFmpeg video generation.
     * 
     * @throws IOException
     *             to stop screenshots loop on {@link TakeScreenshotsThread} in case of start failure
     */
    @Override
    public void start() throws IOException
    {
        p = pb.start();
        ffmpegInput = p.getOutputStream();
    }

    /**
     * Writes {@link File} into the FFmpeg {@link Process}
     */
    @Override
    public void write(File image, long duration)
    {
        byte[] imageBytes;
        imageBytes = new byte[(int) image.length()];
        try (FileInputStream fileInputStream = new FileInputStream(image))
        {
            fileInputStream.read(imageBytes);

            ImageInputStream iis = ImageIO.createImageInputStream(new ByteArrayInputStream(imageBytes));
            BufferedImage img = ImageIO.read(iis);
            ImageIO.write(img, "PNG", ffmpegInput);
            screenshots++;
            testDuration += duration;
        }
        catch (IOException e)
        {
            throw new RuntimeException(e);
        }
    }

    /**
     * Flushes and closes the input stream of the FFmpeg {@link Process} to make it start processing the video. Waits
     * until the video processing is done and logs to the allure report the time required for the processing
     */
    @Override
    public void stop()
    {
        try
        {
            if (ffmpegInput != null)
            {
                ffmpegInput.flush();
                ffmpegInput.close();
            }
        }
        catch (final IOException e)
        {
            LOGGER.warn("Exception closing FFmpeg output stream: {}", e.getMessage());
        }

        if (p == null)
        {
            return;
        }

        final long videoProcessingStart = new Date().getTime();
        while (p.isAlive())
        {
            if (new Date().getTime() - videoProcessingStart > 200000)
            {
                LOGGER.error("FFmpeg recording process timed out after 200s; terminating process.");
                p.destroyForcibly();
                try
                {
                    p.waitFor(5, TimeUnit.SECONDS);
                }
                catch (final InterruptedException e)
                {
                    Thread.currentThread().interrupt();
                }
                final File partialFile = new File(videoFileName);
                if (partialFile.exists())
                {
                    partialFile.delete();
                }
                return;
            }
            Selenide.sleep(200);
        }

        final File srcFile = new File(videoFileName);
        if (!srcFile.exists() || screenshots == 0 || testDuration <= 0)
        {
            LOGGER.warn("Video file '{}' does not exist or contains no captured frames; discarding empty video.", videoFileName);
            if (srcFile.exists())
            {
                srcFile.delete();
            }
            return;
        }

        final File tempFolder = new File(recordingConfigurations.tempFolderToStoreRecording());
        if (!tempFolder.exists())
        {
            tempFolder.mkdirs();
        }

        final File tempFile = new File(tempFolder, "temp-" + UUID.randomUUID() + ".mp4");
        try
        {
            Files.move(srcFile.toPath(), tempFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        catch (final Exception e)
        {
            LOGGER.error("Failed to relocate video file for framerate adjustment", e);
            return;
        }

        boolean adjustmentSucceeded = false;
        try
        {
            double actualFramerate = screenshots / ((double) testDuration / 1000.0);
            if (Double.isNaN(actualFramerate) || Double.isInfinite(actualFramerate) || actualFramerate <= 0.0)
            {
                actualFramerate = 1.0;
            }

            pb = new ProcessBuilder(
                normalizeBinaryPath(recordingConfigurations.ffmpegBinaryPath()),
                "-y",
                "-r", String.valueOf(actualFramerate),
                "-i", tempFile.getPath(),
                "-c:v", "libx264",
                "-pix_fmt", "yuv420p",
                "-movflags", "+faststart",
                videoFileName
            );

            pb.redirectErrorStream(true);
            pb.redirectOutput(Redirect.appendTo(new File((this.recordingConfigurations).ffmpegLogFile())));

            p = pb.start();

            final long adjustmentStart = new Date().getTime();
            while (p.isAlive())
            {
                if (new Date().getTime() - adjustmentStart > 200000)
                {
                    LOGGER.error("FFmpeg framerate adjustment process timed out; terminating process.");
                    p.destroyForcibly();
                    try
                    {
                        p.waitFor(5, TimeUnit.SECONDS);
                    }
                    catch (final InterruptedException e)
                    {
                        Thread.currentThread().interrupt();
                    }
                    break;
                }
                Selenide.sleep(200);
            }

            final int exitCode = p.isAlive() ? -1 : p.exitValue();
            adjustmentSucceeded = (exitCode == 0) && new File(videoFileName).exists() && new File(videoFileName).length() > 0;
        }
        catch (final Exception e)
        {
            LOGGER.error("Framerate adjustment encountered an exception", e);
            adjustmentSucceeded = false;
        }
        finally
        {
            if (!adjustmentSucceeded && tempFile.exists())
            {
                LOGGER.warn("Framerate adjustment failed; restoring original video file: {}", videoFileName);
                try
                {
                    Files.move(tempFile.toPath(), new File(videoFileName).toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
                catch (final Exception restoreEx)
                {
                    LOGGER.error("Failed to restore original video from temp file: {}", tempFile, restoreEx);
                    tempFile.delete();
                }
            }
            else
            {
                tempFile.delete();
            }
        }

        if (recordingConfigurations.logInformationAboutRecording())
        {
            AllureAddons.addToReport("video processing took " + (new Date().getTime() - videoProcessingStart + " ms"), "");
        }
    }
}
