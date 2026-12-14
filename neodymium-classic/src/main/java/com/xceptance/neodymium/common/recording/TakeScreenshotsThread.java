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
package com.xceptance.neodymium.common.recording;

import java.awt.image.BufferedImage;
import com.xceptance.neodymium.common.recording.config.RecordingConfigurations;
import com.xceptance.neodymium.common.recording.config.VideoRecordingConfigurations;
import com.xceptance.neodymium.common.recording.writers.VideoWriter;
import com.xceptance.neodymium.common.recording.writers.Writer;
import com.xceptance.neodymium.util.AllureAddons;
import io.qameta.allure.Allure;
import javax.imageio.ImageIO;

import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.OutputType;
import org.openqa.selenium.TakesScreenshot;
import org.openqa.selenium.WebDriver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

import static org.openqa.selenium.support.ui.ExpectedConditions.alertIsPresent;

/**
 * Background thread to take screenshots and write them to the files using {@link Writer}.
 * <p>
 * This class constructs the required writer on its own, it's only needed to pass the {@link Writer} class it should
 * use. It also requires configuration object of type {@link RecordingConfigurations} and the name of the result file
 * (will also be created by the class itself)
 *
 * @author olha
 */
public class TakeScreenshotsThread extends Thread
{
    private static final Logger LOGGER = LoggerFactory.getLogger(TakeScreenshotsThread.class);

    private volatile WebDriver driver;

    private String fileName;

    private boolean run = true;

    private boolean testFailed = true;

    private RecordingConfigurations recordingConfigurations;

    private Writer writer;

    public TakeScreenshotsThread(final WebDriver driver, final Class<? extends Writer> writerClass,
        final RecordingConfigurations recordingConfigurations, final String testName)
        throws IOException, NoSuchMethodException, SecurityException, InstantiationException, IllegalAccessException, IllegalArgumentException,
        InvocationTargetException
    {
        this.recordingConfigurations = recordingConfigurations;
        this.driver = driver;

        final VideoRecordingConfigurations videoConfig = (writerClass != null
            && VideoWriter.class.isAssignableFrom(writerClass)
            && recordingConfigurations instanceof VideoRecordingConfigurations)
                ? (VideoRecordingConfigurations) recordingConfigurations
                : null;
        if (videoConfig != null && !VideoWriter.isFfmpegAvailable(videoConfig))
        {
            if (videoConfig.failOnMissingFfmpeg())
            {
                throw VideoWriter.createMissingFfmpegException(videoConfig);
            }
            VideoWriter.logMissingFfmpegWarningOnce(videoConfig);
            return;
        }

        fileName = recordingConfigurations.tempFolderToStoreRecording()
                   + testName.replaceAll("\\s", "-").replaceAll(":", "-").replaceAll("/", "_") + "." + recordingConfigurations.format();
        try
        {
            this.writer = Writer.instantiate(writerClass, recordingConfigurations, fileName);
        }
        catch (final FileNotFoundException e)
        {
            if (videoConfig != null && !videoConfig.failOnMissingFfmpeg())
            {
                VideoWriter.logMissingFfmpegWarningOnce(videoConfig);
                this.writer = null;
                return;
            }
            throw e;
        }
        final File directory = new File(recordingConfigurations.tempFolderToStoreRecording());
        if (!directory.exists())
        {
            directory.mkdirs();
        }
    }

    /**
     * Checks whether this recording thread has an initialized {@link Writer}.
     *
     * @return {@code true} if a writer was created, {@code false} if recording was gracefully disabled
     */
    public boolean hasWriter()
    {
        return this.writer != null;
    }

    /**
     * Gets the {@link WebDriver} instance currently being filmed.
     *
     * @return the driver instance
     */
    public WebDriver getDriver()
    {
        return driver;
    }

    /**
     * Runs screenshot loop in background and writes the screenshots into files
     */
    @Override
    public synchronized void run()
    {
        // if writer construction was successful we can start the screenshot loop
        // in case there was an error while writer creation, the background thread should die as there is nothing to do
        // in the run method
        if (writer != null)
        {
            File lastFrameTempFile = null; // store the last good frame
            try
            {
                // Create a temp file to hold the last frame
                lastFrameTempFile = File.createTempFile("last_frame_", ".png");
            }
            catch (IOException e)
            {
                LOGGER.error("Could not create temp file for last screenshot, alert handling for test recording will be disabled.", e);
            }

            try
            {
                // Create a temp file to hold the last frame
                lastFrameTempFile = File.createTempFile("last_frame_", ".png");
            }
            catch (IOException e)
            {
                LOGGER.error("Could not create temp file for last screenshot, alert handling for test recording will be disabled.", e);
            }

            try
            {
                // try to start writer
                // in case writer start fails, the run method will exit
                try
                {
                    writer.start();
                }
                catch (final IOException startException)
                {
                    if (writer instanceof VideoWriter
                        && recordingConfigurations instanceof VideoRecordingConfigurations videoConfig
                        && !videoConfig.failOnMissingFfmpeg())
                    {
                        LOGGER.warn("Failed to start FFmpeg video recording ({}). Disabling video recording for this test.", startException.getMessage());
                        return;
                    }
                    throw startException;
                }

                long turns = 0;
                long millis = 0;
                long duration = 0;

                // start screenshot loop
                while (run)
                {
                    long start = System.currentTimeMillis();

                    try
                    {
                        long delay = Math.max(recordingConfigurations.oneImagePerMilliseconds(), duration);

                        // taking a screenshot while an alert is open will throw an exception and closes the alert, so
                        // it is checked here
                        if (alertIsPresent().apply(driver) != null)
                        {
                            // write the last successful frame again, if it exists
                            if (lastFrameTempFile != null && lastFrameTempFile.exists() && lastFrameTempFile.length() > 0)
                            {
                                writer.write(lastFrameTempFile, delay);
                            }
                        }
                        else
                        {
                            File file = ((TakesScreenshot) driver).getScreenshotAs(OutputType.FILE);
                            int cropWidth = ((Long) ((JavascriptExecutor) driver).executeScript("return window.innerWidth;")).intValue();
                            int cropHeight = ((Long) ((JavascriptExecutor) driver).executeScript("return window.innerHeight;")).intValue();
                            BufferedImage fullImage = ImageIO.read(file);
                            if (cropWidth > 0 && cropHeight > 0)
                            {
                                BufferedImage croppedImage = fullImage.getSubimage(0, 0, cropWidth, cropHeight);
                                ImageIO.write(croppedImage, "png", file);
                            }
                            writer.compressImageIfNeeded(file, recordingConfigurations.imageScaleFactor(), recordingConfigurations.imageQuality());
                            writer.write(file, delay);

                            // move this new frame to our temp file for the next iteration
                            if (lastFrameTempFile != null)
                            {
                                Files.move(file.toPath(), lastFrameTempFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                            }
                        }
                    }
                    catch (Throwable e)
                    {
                        // catching the exception prevents the video from failing
                        LOGGER.error("Screenshot could not be taken", e);
                    }

                    duration = System.currentTimeMillis() - start;
                    millis += duration;
                    turns++;

                    try
                    {
                        Thread.sleep(Math.max(recordingConfigurations.oneImagePerMilliseconds() - duration, 0));
                    }
                    catch (InterruptedException e)
                    {
                        LOGGER.error("thread didn't want to sleep", e);
                    }

                }

                boolean isGif = recordingConfigurations.format().equals("gif");
                if (recordingConfigurations.logInformationAboutRecording())
                {
                    AllureAddons.addToReport("average " + (isGif ? "gif" : "video") + " sequence recording creation duration = " + millis + " / " + turns + "="
                                             + millis / turns, "");
                }
                writer.stop();
                try
                {
                    final File tempRecording = new File(fileName);
                    final boolean attachOnlyOnFailure = recordingConfigurations.attachOnlyOnFailure()
                        || !recordingConfigurations.appendAllRecordingsToAllureReport();
                    final boolean shouldAttach = !attachOnlyOnFailure || testFailed;
                    if (shouldAttach)
                    {
                        final String type = isGif ? "image/gif" : "video/mp4";
                        if (tempRecording.exists())
                        {
                            Allure.addAttachment(fileName, type, new FileInputStream(fileName), recordingConfigurations.format());
                        }

                        if (recordingConfigurations.deleteRecordingsAfterAddingToAllureReport() && tempRecording.exists())
                        {
                            tempRecording.delete();
                        }
                    }

                    // delete the file when configured and only if it wasn't deleted already
                    if (recordingConfigurations.deleteTempRecordings() && tempRecording.exists())
                    {
                        tempRecording.delete();
                    }
                }
                catch (IOException e)
                {
                    throw new RuntimeException(e);
                }
            }
            catch (IOException e1)
            {
                throw new RuntimeException(e1);
            }
            finally
            {
                // Clean up the temp file
                if (lastFrameTempFile != null)
                {
                    lastFrameTempFile.delete();
                }
            }
        }
    }

    /**
     * Stops screenshot loop. Please, don't forget to call {@link Thread#join()} method after this to kill the thread
     *
     * @param testFailed
     *            {@link Boolean} if the filmed test failed (needed to decide whether the record should be attached to
     *            the allure report)
     */
    public void stopRun(boolean testFailed)
    {
        this.testFailed = testFailed;
        run = false;
    }
}
