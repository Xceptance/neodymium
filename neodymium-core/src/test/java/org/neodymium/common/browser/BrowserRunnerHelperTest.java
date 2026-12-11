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
package org.neodymium.common.browser;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.neodymium.common.browser.BrowserRunnerHelper.Sleeper;
import org.neodymium.common.browser.BrowserRunnerHelper.WebDriverStateContainerSupplier;
import org.neodymium.util.Neodymium;
import org.openqa.selenium.MutableCapabilities;
import org.openqa.selenium.SessionNotCreatedException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebDriverException;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.edge.EdgeOptions;

import com.browserup.bup.BrowserUpProxy;
import org.neodymium.common.browser.configuration.BrowserConfiguration;
import org.neodymium.common.browser.configuration.MultibrowserConfiguration;
import org.neodymium.common.browser.wrappers.ChromeBuilder;
import org.neodymium.common.browser.wrappers.EdgeBuilder;
import org.neodymium.common.browser.wrappers.IEBuilder;
import org.openqa.selenium.firefox.GeckoDriverService.Builder;

/**
 * Tests for {@link BrowserRunnerHelper} retry mechanism on {@link SessionNotCreatedException} and cleanup.
 *
 * @author AI-generated: Gemini 3.8 Flash
 * @author Xceptance GmbH 2026
 */
public class BrowserRunnerHelperTest
{
    private String originalMaxRetries;

    private String originalPauseMin;

    private String originalPauseMax;

    private String originalChromeDriverPath;

    private String originalFirefoxDriverPath;

    private String originalEdgeDriverPath;

    private String originalIeDriverPath;

    @BeforeEach
    public void setUp()
    {
        originalMaxRetries = Neodymium.configuration().getProperty("neodymium.webDriver.sessionRetry.maxRetries");
        originalPauseMin = Neodymium.configuration().getProperty("neodymium.webDriver.sessionRetry.pause.min");
        originalPauseMax = Neodymium.configuration().getProperty("neodymium.webDriver.sessionRetry.pause.max");
        originalChromeDriverPath = Neodymium.configuration().getProperty("neodymium.webDriver.chrome.pathToDriverServer");
        originalFirefoxDriverPath = Neodymium.configuration().getProperty("neodymium.webDriver.firefox.pathToDriverServer");
        originalEdgeDriverPath = Neodymium.configuration().getProperty("neodymium.webDriver.edge.pathToDriverServer");
        originalIeDriverPath = Neodymium.configuration().getProperty("neodymium.webDriver.ie.pathToDriverServer");
    }

    @AfterEach
    public void tearDown()
    {
        restoreProperty("neodymium.webDriver.sessionRetry.maxRetries", originalMaxRetries);
        restoreProperty("neodymium.webDriver.sessionRetry.pause.min", originalPauseMin);
        restoreProperty("neodymium.webDriver.sessionRetry.pause.max", originalPauseMax);
        restoreProperty("neodymium.webDriver.chrome.pathToDriverServer", originalChromeDriverPath);
        restoreProperty("neodymium.webDriver.firefox.pathToDriverServer", originalFirefoxDriverPath);
        restoreProperty("neodymium.webDriver.edge.pathToDriverServer", originalEdgeDriverPath);
        restoreProperty("neodymium.webDriver.ie.pathToDriverServer", originalIeDriverPath);
    }

    private void restoreProperty(final String key, final String value)
    {
        if (value != null)
        {
            Neodymium.configuration().setProperty(key, value);
        }
        else
        {
            Neodymium.configuration().removeProperty(key);
        }
    }

    @Test
    public void testSuccessfulCreationWithoutRetry() throws MalformedURLException
    {
        final WebDriverStateContainer expectedContainer = new WebDriverStateContainer();
        final AtomicInteger callCount = new AtomicInteger(0);
        final List<Long> sleepDurations = new ArrayList<>();

        final WebDriverStateContainerSupplier supplier = () ->
        {
            callCount.incrementAndGet();
            return expectedContainer;
        };

        final Sleeper sleeper = sleepDurations::add;

        final WebDriverStateContainer result = BrowserRunnerHelper.createWebDriverStateContainerWithRetry(supplier, sleeper);

        Assertions.assertSame(expectedContainer, result);
        Assertions.assertEquals(1, callCount.get());
        Assertions.assertTrue(sleepDurations.isEmpty());
    }

    @Test
    public void testTransientFailureRetriesAndSucceeds() throws MalformedURLException
    {
        final WebDriverStateContainer expectedContainer = new WebDriverStateContainer();
        final AtomicInteger callCount = new AtomicInteger(0);
        final List<Long> sleepDurations = new ArrayList<>();

        final WebDriverStateContainerSupplier supplier = () ->
        {
            if (callCount.incrementAndGet() == 1)
            {
                throw new SessionNotCreatedException("session not created from chrome not reachable");
            }
            return expectedContainer;
        };

        final Sleeper sleeper = sleepDurations::add;

        final WebDriverStateContainer result = BrowserRunnerHelper.createWebDriverStateContainerWithRetry(supplier, sleeper);

        Assertions.assertSame(expectedContainer, result);
        Assertions.assertEquals(2, callCount.get());
        Assertions.assertEquals(1, sleepDurations.size());
        final long slept = sleepDurations.get(0);
        Assertions.assertTrue(slept >= 2000L && slept <= 10000L,
                            "Expected pause between 2000 and 10000 ms, but was: " + slept);
    }

    @Test
    public void testPersistentFailureAbortsAfterSingleRetry()
    {
        final AtomicInteger callCount = new AtomicInteger(0);
        final List<Long> sleepDurations = new ArrayList<>();

        final WebDriverStateContainerSupplier supplier = () ->
        {
            callCount.incrementAndGet();
            throw new SessionNotCreatedException("session not created from chrome not reachable");
        };

        final Sleeper sleeper = sleepDurations::add;

        final SessionNotCreatedException thrown = Assertions.assertThrows(SessionNotCreatedException.class, () ->
        {
            BrowserRunnerHelper.createWebDriverStateContainerWithRetry(supplier, sleeper);
        });

        Assertions.assertTrue(thrown.getMessage().contains("chrome not reachable"));
        Assertions.assertEquals(2, callCount.get());
        Assertions.assertEquals(1, sleepDurations.size());
    }

    @Test
    public void testUnrelatedExceptionPropagatesImmediatelyWithoutRetry()
    {
        final AtomicInteger callCount = new AtomicInteger(0);
        final List<Long> sleepDurations = new ArrayList<>();

        final WebDriverStateContainerSupplier supplier = () ->
        {
            callCount.incrementAndGet();
            throw new IllegalArgumentException("Invalid argument");
        };

        final Sleeper sleeper = sleepDurations::add;

        Assertions.assertThrows(IllegalArgumentException.class, () ->
        {
            BrowserRunnerHelper.createWebDriverStateContainerWithRetry(supplier, sleeper);
        });

        Assertions.assertEquals(1, callCount.get());
        Assertions.assertTrue(sleepDurations.isEmpty());
    }

    @Test
    public void testZeroRetriesConfiguredFailsImmediately()
    {
        Neodymium.configuration().setProperty("neodymium.webDriver.sessionRetry.maxRetries", "0");

        final AtomicInteger callCount = new AtomicInteger(0);
        final List<Long> sleepDurations = new ArrayList<>();

        final WebDriverStateContainerSupplier supplier = () ->
        {
            callCount.incrementAndGet();
            throw new SessionNotCreatedException("Immediate failure");
        };

        final Sleeper sleeper = sleepDurations::add;

        Assertions.assertThrows(SessionNotCreatedException.class, () ->
        {
            BrowserRunnerHelper.createWebDriverStateContainerWithRetry(supplier, sleeper);
        });

        Assertions.assertEquals(1, callCount.get());
        Assertions.assertTrue(sleepDurations.isEmpty());
    }

    @Test
    public void testThreadInterruptedDuringSleepRestoresFlagAndThrows()
    {
        final AtomicInteger callCount = new AtomicInteger(0);

        final WebDriverStateContainerSupplier supplier = () ->
        {
            callCount.incrementAndGet();
            throw new SessionNotCreatedException("Failure triggering sleep");
        };

        final Sleeper sleeper = millis ->
        {
            throw new InterruptedException("Interrupted during test");
        };

        final SessionNotCreatedException thrown = Assertions.assertThrows(SessionNotCreatedException.class, () ->
        {
            BrowserRunnerHelper.createWebDriverStateContainerWithRetry(supplier, sleeper);
        });

        Assertions.assertTrue(thrown.getMessage().contains("Failure triggering sleep"));
        Assertions.assertTrue(Thread.currentThread().isInterrupted());
        // Clear interrupted status for subsequent tests
        Assertions.assertTrue(Thread.interrupted());
        Assertions.assertEquals(1, callCount.get());
    }

    @Test
    public void testCalculateRetryPauseMsHonorsFixedBounds()
    {
        Neodymium.configuration().setProperty("neodymium.webDriver.sessionRetry.pause.min", "5000");
        Neodymium.configuration().setProperty("neodymium.webDriver.sessionRetry.pause.max", "5000");

        final long pause = BrowserRunnerHelper.calculateRetryPauseMs();
        Assertions.assertEquals(5000L, pause);
    }

    @Test
    public void testCalculateRetryPauseMsHonorsInvertedBounds()
    {
        Neodymium.configuration().setProperty("neodymium.webDriver.sessionRetry.pause.min", "6000");
        Neodymium.configuration().setProperty("neodymium.webDriver.sessionRetry.pause.max", "3000");

        final long pause = BrowserRunnerHelper.calculateRetryPauseMs();
        Assertions.assertTrue(pause >= 3000L && pause <= 6000L, "Expected between 3000 and 6000, got: " + pause);
    }

    @Test
    public void testCleanupWebDriverStateContainerQuitsDriverAndStopsProxy()
    {
        final AtomicBoolean quitCalled = new AtomicBoolean(false);
        final AtomicBoolean stopCalled = new AtomicBoolean(false);

        final WebDriver mockDriver = (WebDriver) Proxy.newProxyInstance(
            WebDriver.class.getClassLoader(),
            new Class<?>[]{ WebDriver.class },
            (proxy, method, args) ->
            {
                if ("quit".equals(method.getName()))
                {
                    quitCalled.set(true);
                }
                return null;
            });

        final BrowserUpProxy mockProxy = (BrowserUpProxy) Proxy.newProxyInstance(
            BrowserUpProxy.class.getClassLoader(),
            new Class<?>[]{ BrowserUpProxy.class },
            (proxy, method, args) ->
            {
                if ("stop".equals(method.getName()))
                {
                    stopCalled.set(true);
                }
                return null;
            });

        final WebDriverStateContainer wDSC = new WebDriverStateContainer();
        wDSC.setWebDriver(mockDriver);
        wDSC.setProxy(mockProxy);

        BrowserRunnerHelper.cleanupWebDriverStateContainer(wDSC);

        Assertions.assertTrue(quitCalled.get(), "Expected webDriver.quit() to be called");
        Assertions.assertTrue(stopCalled.get(), "Expected proxy.stop() to be called");
    }

    @Test
    public void testCleanupHandlesNullAndExceptionsGracefully()
    {
        // Must not throw for null
        Assertions.assertDoesNotThrow(() -> BrowserRunnerHelper.cleanupWebDriverStateContainer(null));

        final WebDriver throwingDriver = (WebDriver) Proxy.newProxyInstance(
            WebDriver.class.getClassLoader(),
            new Class<?>[]{ WebDriver.class },
            (proxy, method, args) ->
            {
                if ("quit".equals(method.getName()))
                {
                    throw new WebDriverException("Driver quit error");
                }
                return null;
            });

        final BrowserUpProxy throwingProxy = (BrowserUpProxy) Proxy.newProxyInstance(
            BrowserUpProxy.class.getClassLoader(),
            new Class<?>[]{ BrowserUpProxy.class },
            (proxy, method, args) ->
            {
                if ("stop".equals(method.getName()))
                {
                    throw new IllegalStateException("Proxy already stopped");
                }
                return null;
            });

        final WebDriverStateContainer wDSC = new WebDriverStateContainer();
        wDSC.setWebDriver(throwingDriver);
        wDSC.setProxy(throwingProxy);

        Assertions.assertDoesNotThrow(() -> BrowserRunnerHelper.cleanupWebDriverStateContainer(wDSC));
    }

    @Test
    public void testCreateChromeBuilderWithoutConfiguredDriverPathLeavesExecutableNullForSeleniumManager()
    {
        Neodymium.configuration().removeProperty("neodymium.webDriver.chrome.pathToDriverServer");
        final BrowserConfiguration config = new BrowserConfiguration();

        final ChromeBuilder builder = BrowserRunnerHelper.createChromeBuilder(config);

        Assertions.assertNull(builder.exe, "Driver executable should remain null when not explicitly configured");
    }

    @Test
    public void testCreateChromeBuilderWithConfiguredDriverPathSetsExecutable()
    {
        final String customPath = "/custom/path/to/chromedriver";
        Neodymium.configuration().setProperty("neodymium.webDriver.chrome.pathToDriverServer", customPath);
        final BrowserConfiguration config = new BrowserConfiguration();

        final ChromeBuilder builder = BrowserRunnerHelper.createChromeBuilder(config);

        Assertions.assertEquals(new File(customPath), builder.exe);
    }

    @Test
    public void testCreateGeckoBuilderWithoutConfiguredDriverPathLeavesExecutableNullForSeleniumManager()
    {
        Neodymium.configuration().removeProperty("neodymium.webDriver.firefox.pathToDriverServer");
        final BrowserConfiguration config = new BrowserConfiguration();

        final Builder builder = BrowserRunnerHelper.createGeckoBuilder(config);

        Assertions.assertNull(builder.exe, "GeckoDriver executable should remain null when not explicitly configured");
    }

    @Test
    public void testCreateGeckoBuilderWithConfiguredDriverPathSetsExecutable()
    {
        final String customPath = "/custom/path/to/geckodriver";
        Neodymium.configuration().setProperty("neodymium.webDriver.firefox.pathToDriverServer", customPath);
        final BrowserConfiguration config = new BrowserConfiguration();

        final Builder builder = BrowserRunnerHelper.createGeckoBuilder(config);

        Assertions.assertEquals(new File(customPath), builder.exe);
    }

    @Test
    public void testCreateEdgeBuilderWithoutConfiguredDriverPathLeavesExecutableNullForSeleniumManager()
    {
        Neodymium.configuration().removeProperty("neodymium.webDriver.edge.pathToDriverServer");
        final BrowserConfiguration config = new BrowserConfiguration();

        final EdgeBuilder builder = BrowserRunnerHelper.createEdgeBuilder(config);

        Assertions.assertNull(builder.exe, "EdgeDriver executable should remain null when not explicitly configured");
    }

    @Test
    public void testCreateEdgeBuilderWithConfiguredDriverPathSetsExecutable()
    {
        final String customPath = "/custom/path/to/msedgedriver";
        Neodymium.configuration().setProperty("neodymium.webDriver.edge.pathToDriverServer", customPath);
        final BrowserConfiguration config = new BrowserConfiguration();

        final EdgeBuilder builder = BrowserRunnerHelper.createEdgeBuilder(config);

        Assertions.assertEquals(new File(customPath), builder.exe);
    }

    @Test
    public void testCreateIEBuilderWithoutConfiguredDriverPathLeavesExecutableNullForSeleniumManager()
    {
        Neodymium.configuration().removeProperty("neodymium.webDriver.ie.pathToDriverServer");
        final BrowserConfiguration config = new BrowserConfiguration();

        final IEBuilder builder = BrowserRunnerHelper.createIEBuilder(config);

        Assertions.assertNull(builder.exe, "IEDriver executable should remain null when not explicitly configured");
    }

    @Test
    public void testCreateIEBuilderWithConfiguredDriverPathSetsExecutable()
    {
        final String customPath = "C:\\custom\\path\\to\\IEDriverServer.exe";
        Neodymium.configuration().setProperty("neodymium.webDriver.ie.pathToDriverServer", customPath);
        final BrowserConfiguration config = new BrowserConfiguration();

        final IEBuilder builder = BrowserRunnerHelper.createIEBuilder(config);

        Assertions.assertEquals(new File(customPath), builder.exe);
    }

    @Test
    public void testApplyDesktopHeadlessHoverSettingsAppliesForHeadlessDesktopChromeAndEdge()
    {
        final BrowserConfiguration headlessConfig = new BrowserConfiguration();
        headlessConfig.setHeadless(true);
        final ChromeOptions chromeOptions = new ChromeOptions();

        BrowserRunnerHelper.applyDesktopHeadlessHoverSettings(chromeOptions, headlessConfig, null);

        Assertions.assertEquals(
                List.of(BrowserRunnerHelper.DESKTOP_HEADLESS_HOVER_BLINK_SETTINGS),
                extractArgs(chromeOptions, "goog:chromeOptions"));

        final BrowserConfiguration argHeadlessConfig = new BrowserConfiguration();
        argHeadlessConfig.setHeadless(false);
        argHeadlessConfig.setArguments(List.of("--headless=new"));
        final EdgeOptions edgeOptions = new EdgeOptions();

        BrowserRunnerHelper.applyDesktopHeadlessHoverSettings(edgeOptions, argHeadlessConfig, null);

        Assertions.assertEquals(
                List.of(BrowserRunnerHelper.DESKTOP_HEADLESS_HOVER_BLINK_SETTINGS),
                extractArgs(edgeOptions, "ms:edgeOptions"));
    }

    @Test
    public void testApplyDesktopHeadlessHoverSettingsSkipsNonHeadlessMobileEmulationAndExplicitBlinkSettings()
    {
        // 1. Non-headless desktop Chrome
        final BrowserConfiguration headedConfig = new BrowserConfiguration();
        headedConfig.setHeadless(false);
        final ChromeOptions headedOptions = new ChromeOptions();
        BrowserRunnerHelper.applyDesktopHeadlessHoverSettings(headedOptions, headedConfig, null);
        Assertions.assertTrue(extractArgs(headedOptions, "goog:chromeOptions").isEmpty());

        // 2. Mobile emulation profile preserves touch media query semantics
        final BrowserConfiguration headlessConfig = new BrowserConfiguration();
        headlessConfig.setHeadless(true);
        final ChromeOptions mobileCapabilities = new ChromeOptions();
        mobileCapabilities.setExperimentalOption("mobileEmulation", Map.of("deviceName", "iPhone 12"));
        final ChromeOptions targetForMobile = new ChromeOptions();
        BrowserRunnerHelper.applyDesktopHeadlessHoverSettings(targetForMobile, headlessConfig, mobileCapabilities);
        Assertions.assertTrue(extractArgs(targetForMobile, "goog:chromeOptions").isEmpty());

        // 3. Explicit --blink-settings in config.getArguments() or capabilities is respected
        final BrowserConfiguration customBlinkConfig = new BrowserConfiguration();
        customBlinkConfig.setHeadless(true);
        customBlinkConfig.setArguments(List.of("--blink-settings=primaryHoverType=1"));
        final ChromeOptions targetWithConfigBlink = new ChromeOptions();
        BrowserRunnerHelper.applyDesktopHeadlessHoverSettings(targetWithConfigBlink, customBlinkConfig, null);
        Assertions.assertTrue(extractArgs(targetWithConfigBlink, "goog:chromeOptions").isEmpty());

        final ChromeOptions capWithBlink = new ChromeOptions();
        capWithBlink.addArguments("--blink-settings=primaryPointerType=2");
        final ChromeOptions targetWithCapBlink = new ChromeOptions();
        BrowserRunnerHelper.applyDesktopHeadlessHoverSettings(targetWithCapBlink, headlessConfig, capWithBlink);
        Assertions.assertTrue(extractArgs(targetWithCapBlink, "goog:chromeOptions").isEmpty());
    }

    @Test
    public void testApplyHeadlessArgumentForChromeAndEdgeAndSkipsDuplicates()
    {
        // Headless Chrome adds --headless
        final BrowserConfiguration headlessConfig = new BrowserConfiguration();
        headlessConfig.setHeadless(true);
        final ChromeOptions chromeOptions = new ChromeOptions();
        BrowserRunnerHelper.applyHeadlessArgument(chromeOptions, headlessConfig, null);
        Assertions.assertEquals(List.of("--headless"), extractArgs(chromeOptions, "goog:chromeOptions"));

        // Headless Edge adds --headless
        final EdgeOptions edgeOptions = new EdgeOptions();
        BrowserRunnerHelper.applyHeadlessArgument(edgeOptions, headlessConfig, null);
        Assertions.assertEquals(List.of("--headless"), extractArgs(edgeOptions, "ms:edgeOptions"));

        // Non-headless does not add --headless
        final BrowserConfiguration headedConfig = new BrowserConfiguration();
        headedConfig.setHeadless(false);
        final EdgeOptions headedEdgeOptions = new EdgeOptions();
        BrowserRunnerHelper.applyHeadlessArgument(headedEdgeOptions, headedConfig, null);
        Assertions.assertTrue(extractArgs(headedEdgeOptions, "ms:edgeOptions").isEmpty());

        // Already configured --headless=new in config arguments is not duplicated
        final BrowserConfiguration explicitHeadlessNewConfig = new BrowserConfiguration();
        explicitHeadlessNewConfig.setHeadless(true);
        explicitHeadlessNewConfig.setArguments(List.of("--headless=new"));
        final ChromeOptions chromeWithHeadlessNew = new ChromeOptions();
        BrowserRunnerHelper.applyHeadlessArgument(chromeWithHeadlessNew, explicitHeadlessNewConfig, null);
        Assertions.assertTrue(extractArgs(chromeWithHeadlessNew, "goog:chromeOptions").isEmpty());
    }

    @Test
    public void testApplyContainerSafeHeadlessFlagsAutoDetectsLinuxCiOrContainerOnly()
    {
        final BrowserConfiguration headlessConfig = new BrowserConfiguration();
        headlessConfig.setHeadless(true);

        // Linux + CI/container + headless Chrome -> adds both flags
        final ChromeOptions linuxCiChrome = new ChromeOptions();
        BrowserRunnerHelper.applyContainerSafeHeadlessFlags(linuxCiChrome, headlessConfig, null, null, true, true);
        Assertions.assertEquals(
                List.of(BrowserRunnerHelper.CHROMIUM_NO_SANDBOX_ARG, BrowserRunnerHelper.CHROMIUM_DISABLE_DEV_SHM_USAGE_ARG),
                extractArgs(linuxCiChrome, "goog:chromeOptions"));

        // Linux + CI/container + headless Edge (via --headless=new arg) -> adds both flags
        final BrowserConfiguration argHeadlessConfig = new BrowserConfiguration();
        argHeadlessConfig.setHeadless(false);
        argHeadlessConfig.setArguments(List.of("--headless=new"));
        final EdgeOptions linuxCiEdge = new EdgeOptions();
        BrowserRunnerHelper.applyContainerSafeHeadlessFlags(linuxCiEdge, argHeadlessConfig, null, null, true, true);
        Assertions.assertEquals(
                List.of(BrowserRunnerHelper.CHROMIUM_NO_SANDBOX_ARG, BrowserRunnerHelper.CHROMIUM_DISABLE_DEV_SHM_USAGE_ARG),
                extractArgs(linuxCiEdge, "ms:edgeOptions"));

        // Local Linux (not CI/container) -> skipped
        final ChromeOptions localLinuxChrome = new ChromeOptions();
        BrowserRunnerHelper.applyContainerSafeHeadlessFlags(localLinuxChrome, headlessConfig, null, null, true, false);
        Assertions.assertTrue(extractArgs(localLinuxChrome, "goog:chromeOptions").isEmpty());

        // Non-Linux CI -> skipped
        final ChromeOptions macCiChrome = new ChromeOptions();
        BrowserRunnerHelper.applyContainerSafeHeadlessFlags(macCiChrome, headlessConfig, null, null, false, true);
        Assertions.assertTrue(extractArgs(macCiChrome, "goog:chromeOptions").isEmpty());

        // Non-headless on Linux CI -> skipped
        final BrowserConfiguration headedConfig = new BrowserConfiguration();
        headedConfig.setHeadless(false);
        final ChromeOptions headedLinuxCi = new ChromeOptions();
        BrowserRunnerHelper.applyContainerSafeHeadlessFlags(headedLinuxCi, headedConfig, null, null, true, true);
        Assertions.assertTrue(extractArgs(headedLinuxCi, "goog:chromeOptions").isEmpty());

        // Deduplicates flags already present in config or options
        final BrowserConfiguration partialConfig = new BrowserConfiguration();
        partialConfig.setHeadless(true);
        partialConfig.setArguments(List.of(BrowserRunnerHelper.CHROMIUM_NO_SANDBOX_ARG));
        final ChromeOptions partialChrome = new ChromeOptions();
        BrowserRunnerHelper.applyContainerSafeHeadlessFlags(partialChrome, partialConfig, null, null, true, true);
        Assertions.assertEquals(
                List.of(BrowserRunnerHelper.CHROMIUM_DISABLE_DEV_SHM_USAGE_ARG),
                extractArgs(partialChrome, "goog:chromeOptions"));
    }

    @Test
    public void testApplyContainerSafeHeadlessFlagsRespectsExplicitOverride()
    {
        final BrowserConfiguration headlessConfig = new BrowserConfiguration();
        headlessConfig.setHeadless(true);

        // Explicit true forces flags on local non-Linux headless run
        final ChromeOptions forcedOn = new ChromeOptions();
        BrowserRunnerHelper.applyContainerSafeHeadlessFlags(forcedOn, headlessConfig, null, Boolean.TRUE, false, false);
        Assertions.assertEquals(
                List.of(BrowserRunnerHelper.CHROMIUM_NO_SANDBOX_ARG, BrowserRunnerHelper.CHROMIUM_DISABLE_DEV_SHM_USAGE_ARG),
                extractArgs(forcedOn, "goog:chromeOptions"));

        // Explicit true still does not affect non-headless run
        final BrowserConfiguration headedConfig = new BrowserConfiguration();
        headedConfig.setHeadless(false);
        final ChromeOptions headedForcedOn = new ChromeOptions();
        BrowserRunnerHelper.applyContainerSafeHeadlessFlags(headedForcedOn, headedConfig, null, Boolean.TRUE, true, true);
        Assertions.assertTrue(extractArgs(headedForcedOn, "goog:chromeOptions").isEmpty());

        // Explicit false suppresses flags even on Linux CI/container
        final ChromeOptions forcedOff = new ChromeOptions();
        BrowserRunnerHelper.applyContainerSafeHeadlessFlags(forcedOff, headlessConfig, null, Boolean.FALSE, true, true);
        Assertions.assertTrue(extractArgs(forcedOff, "goog:chromeOptions").isEmpty());
    }

    @Test
    public void testIsCiOrContainerEnvironmentDetection(@TempDir final Path tempDir) throws IOException
    {
        final Path missingDocker = tempDir.resolve("missing-dockerenv");
        final Path missingPodman = tempDir.resolve("missing-containerenv");

        Assertions.assertFalse(BrowserRunnerHelper.isCiOrContainerEnvironment(Map.of(), missingDocker, missingPodman));
        Assertions.assertFalse(BrowserRunnerHelper.isCiOrContainerEnvironment(Map.of("CI", "false"), missingDocker, missingPodman));
        Assertions.assertFalse(BrowserRunnerHelper.isCiOrContainerEnvironment(Map.of("CI", "0"), missingDocker, missingPodman));

        Assertions.assertTrue(BrowserRunnerHelper.isCiOrContainerEnvironment(Map.of("CI", "true"), missingDocker, missingPodman));
        Assertions.assertTrue(BrowserRunnerHelper.isCiOrContainerEnvironment(Map.of("GITHUB_ACTIONS", "true"), missingDocker, missingPodman));
        Assertions.assertTrue(BrowserRunnerHelper.isCiOrContainerEnvironment(Map.of("GITLAB_CI", "true"), missingDocker, missingPodman));
        Assertions.assertTrue(BrowserRunnerHelper.isCiOrContainerEnvironment(Map.of("JENKINS_URL", "https://ci.example.com"), missingDocker, missingPodman));
        Assertions.assertTrue(BrowserRunnerHelper.isCiOrContainerEnvironment(Map.of("KUBERNETES_SERVICE_HOST", "10.0.0.1"), missingDocker, missingPodman));

        final Path dockerMarker = Files.createFile(tempDir.resolve(".dockerenv"));
        Assertions.assertTrue(BrowserRunnerHelper.isCiOrContainerEnvironment(Map.of(), dockerMarker, missingPodman));

        final Path podmanMarker = Files.createFile(tempDir.resolve(".containerenv"));
        Assertions.assertTrue(BrowserRunnerHelper.isCiOrContainerEnvironment(Map.of(), missingDocker, podmanMarker));
    }

    @Test
    public void testResolveContainerSafeHeadlessOverrideRespectsExplicitAutoAndIsolatedProperties()
    {
        final String propKey = MultibrowserConfiguration.BROWSER_GLOBAL_CONTAINER_SAFE_HEADLESS;
        final Properties isolatedProps = new Properties();

        // Unconfigured config falls back to isolated system properties
        final BrowserConfiguration unconfigured = new BrowserConfiguration();
        Assertions.assertFalse(unconfigured.isContainerSafeHeadlessConfigured());

        isolatedProps.setProperty(propKey, "true");
        Assertions.assertEquals(Boolean.TRUE,
                                BrowserRunnerHelper.resolveContainerSafeHeadlessOverride(unconfigured, isolatedProps));

        isolatedProps.setProperty(propKey, "false");
        Assertions.assertEquals(Boolean.FALSE,
                                BrowserRunnerHelper.resolveContainerSafeHeadlessOverride(unconfigured, isolatedProps));

        isolatedProps.setProperty(propKey, "auto");
        Assertions.assertNull(BrowserRunnerHelper.resolveContainerSafeHeadlessOverride(unconfigured, isolatedProps));

        // Explicit config = TRUE overrides isolated system property = false
        isolatedProps.setProperty(propKey, "false");
        final BrowserConfiguration explicitTrue = new BrowserConfiguration();
        explicitTrue.setContainerSafeHeadless(Boolean.TRUE);
        Assertions.assertEquals(Boolean.TRUE,
                                BrowserRunnerHelper.resolveContainerSafeHeadlessOverride(explicitTrue, isolatedProps));

        // Explicit config = auto (null, configured=true) is NOT defeated by isolated system property = true
        isolatedProps.setProperty(propKey, "true");
        final BrowserConfiguration explicitAuto = new BrowserConfiguration();
        explicitAuto.setContainerSafeHeadless(null);
        Assertions.assertTrue(explicitAuto.isContainerSafeHeadlessConfigured());
        Assertions.assertNull(BrowserRunnerHelper.resolveContainerSafeHeadlessOverride(explicitAuto, isolatedProps));
    }

    @SuppressWarnings("unchecked")
    private static List<String> extractArgs(final MutableCapabilities options, final String vendorKey)
    {
        final Object vendorObj = options.asMap().get(vendorKey);
        if (vendorObj instanceof final Map<?, ?> map && map.get("args") instanceof final List<?> args)
        {
            return (List<String>) args;
        }
        return List.of();
    }
}
