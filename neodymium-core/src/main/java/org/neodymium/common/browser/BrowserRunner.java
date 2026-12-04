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

import com.browserup.bup.BrowserUpProxy;
import com.google.common.collect.ImmutableMap;
import org.neodymium.ai.tool.browser.BasicAuthHelper;
import org.neodymium.common.ScreenshotWriter;
import org.neodymium.common.browser.configuration.BrowserConfiguration;
import org.neodymium.common.browser.configuration.MultibrowserConfiguration;
import org.neodymium.common.recording.FilmTestExecution;
import org.neodymium.util.AllureAddons;
import org.neodymium.util.AllureAddons.EnvironmentInfoMode;
import org.neodymium.util.Neodymium;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.remote.RemoteWebDriver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.MalformedURLException;
import java.util.LinkedList;
import java.util.List;
import java.util.UUID;

public class BrowserRunner
{
    public static Logger LOGGER = LoggerFactory.getLogger(BrowserRunner.class);

    private final boolean shouldLogBrowsers;

    private BrowserMethodData browserMethodData;

    private WebDriverStateContainer wDSCont;

    private MultibrowserConfiguration multibrowserConfiguration = MultibrowserConfiguration.getInstance();

    private String testName;

    private String recordingID;

    /**
     * Create browser runner for test
     *
     * @param browserTag
     *     {@link BrowserMethodData} browser tag
     * @param testName
     *     {@link String} test name
     */
    public BrowserRunner(BrowserMethodData browserTag, String testName)
    {
        this.browserMethodData = browserTag;
        this.testName = testName;
        shouldLogBrowsers = Neodymium.configuration().enableBrowserEnvironmentData();
    }

    public BrowserRunner()
    {
        shouldLogBrowsers = Neodymium.configuration().enableBrowserEnvironmentData();
    }

    public void setUpTest()
    {
        setUpTest(browserMethodData, testName);
        recordingID = UUID.randomUUID().toString();
        if (FilmTestExecution.getContextGif().enableFilming() && FilmTestExecution.getContextGif().filmAutomatically())
        {
            FilmTestExecution.startGifRecording(recordingID);
        }
        if (FilmTestExecution.getContextVideo().enableFilming() && FilmTestExecution.getContextVideo().filmAutomatically())
        {
            FilmTestExecution.startVideoRecording(recordingID);
        }
    }

    public void teardown(boolean testFailed)
    {
        teardown(testFailed, browserMethodData, wDSCont);
    }

    public void teardown(boolean testFailed, BrowserMethodData browserMethodData, WebDriverStateContainer wDSCont)
    {
        try
        {
            if (FilmTestExecution.getContextGif().filmAutomatically())
            {
                FilmTestExecution.finishGifFilming(recordingID, testFailed);
            }
            if (FilmTestExecution.getContextVideo().filmAutomatically())
            {
                FilmTestExecution.finishVideoFilming(recordingID, testFailed);
            }
            if (shouldLogBrowsers && Neodymium.getBrowserProfileName() != null)
            {
                AllureAddons.addEnvironmentInformation(ImmutableMap.<String, String> builder()
                                                                   .put("Used Browserconfigurations",
                                                                        Neodymium.getBrowserProfileName())
                                                                   .build(),
                                                       EnvironmentInfoMode.APPEND_VALUE);
            }
        }
        finally
        {
            try
            {
                teardown(testFailed, false, browserMethodData, wDSCont);
            }
            finally
            {
                try
                {
                    // add the test data as JSON to the allure report
                    Neodymium.getData().addAttachmentJson();
                }
                finally
                {
                    FilmTestExecution.clearThreadContexts();
                }
            }
        }
    }

    /**
     * Sets the test instance up.
     *
     * @param browserTag
     *     name of the browser corresponding to the browser.properties
     * @param testName
     *     name of the test to set up
     */
    public void setUpTest(BrowserMethodData browserTag, String testName)
    {
        validateBrowserTagIsKnown(browserTag.getBrowserTag());
        wDSCont = null;
        this.browserMethodData = browserTag;
        BrowserConfiguration browserConfiguration = multibrowserConfiguration.getBrowserProfiles().get(browserTag.getBrowserTag());
        try
        {
            // try to find appropriate web driver in cache before create a new instance
            if (Neodymium.configuration().reuseWebDriver())
            {
                wDSCont = WebDriverCache.instance.removeWebDriverStateContainerByBrowserTag(browserConfiguration.getConfigTag());
                if (wDSCont != null && wDSCont.getWebDriver() != null)
                {
                    wDSCont.getWebDriver().manage().deleteAllCookies();
                }
            }

            if (wDSCont == null)
            {
                wDSCont = BrowserRunnerHelper.createWebDriverStateContainer(browserConfiguration, testName);
            }
            else
            {
                LOGGER.debug("Browser instance served from cache");
            }
        }
        catch (final MalformedURLException e)
        {
            throw new RuntimeException("An error occurred during URL creation. See nested exception.", e);
        }
        if (wDSCont != null)
        {
            // set browser window size
            BrowserRunnerHelper.setBrowserWindowSize(browserConfiguration, wDSCont.getWebDriver());
            Neodymium.setWebDriverStateContainer(wDSCont);
            Neodymium.setBrowserProfileName(browserConfiguration.getConfigTag());
            Neodymium.setBrowserName(browserConfiguration.getCapabilities().getBrowserName());

            initSelenideConfiguration();
        }
        else
        {
            throw new RuntimeException("Could not create driver for browsertag: " + browserConfiguration.getConfigTag() +
                                           ". Please check your browserconfigurations.");
        }
    }

    private void initSelenideConfiguration()
    {
        // set our default timeout
        Neodymium.timeout(Neodymium.configuration().selenideTimeout());

        Neodymium.enableSelenideScreenshots(!Neodymium.configuration().enableAdvancedScreenShots());

        Neodymium.fastSetValue(Neodymium.configuration().selenideFastSetValue());
        Neodymium.clickViaJs(Neodymium.configuration().selenideClickViaJs());
    }

    public void teardown(boolean testFailed, boolean preventReuse, BrowserMethodData browserMethodData, WebDriverStateContainer webDriverStateContainer)
    {
        takeScreenshotAtTestEnd();

        BrowserConfiguration browserConfiguration = multibrowserConfiguration.getBrowserProfiles().get(Neodymium.getBrowserProfileName());
        // keep browser open
        if (keepOpen(testFailed, browserMethodData, browserConfiguration))
        {
            LOGGER.debug("Keep browser open");
            // nothing to do
        }
        // reuse
        else if (canReuse(preventReuse, webDriverStateContainer))
        {
            LOGGER.debug("Put browser into cache");
            BasicAuthHelper.clearForDriver(webDriverStateContainer.getWebDriver());
            webDriverStateContainer.incrementUsedCount();
            WebDriverCache.instance.putWebDriverStateContainer(browserMethodData.getBrowserTag(), webDriverStateContainer);
        }
        // close the WebDriver
        else if (webDriverStateContainer != null)
        {
            LOGGER.debug("Teardown browser");
            WebDriver webDriver = webDriverStateContainer.getWebDriver();
            BasicAuthHelper.clearForDriver(webDriver);
            if (webDriver != null)
            {
                webDriver.quit();
            }

            BrowserUpProxy proxy = webDriverStateContainer.getProxy() != null ? webDriverStateContainer.getProxy() : null;
            if (proxy != null)
            {
                try
                {
                    proxy.stop();
                }
                catch (IllegalStateException e)
                {
                    // nothing to do here except for catching error of a second stop of the proxy
                }
            }
        }

        Neodymium.setWebDriverStateContainer(null);
        Neodymium.setBrowserProfileName(null);
        Neodymium.setBrowserName(null);
    }

    private boolean keepOpen(boolean testFailed, BrowserMethodData browserMethodData, BrowserConfiguration browserConfiguration)
    {
        return (browserConfiguration != null && !browserConfiguration.isHeadless())
            && (((browserMethodData.isKeepBrowserOpenOnFailure()) && testFailed) ||
            (browserMethodData.isKeepBrowserOpen() && !browserMethodData.isKeepBrowserOpenOnFailure()));
    }

    private boolean canReuse(boolean preventReuse, WebDriverStateContainer webDriverStateContainer)
    {
        if (webDriverStateContainer == null)
        {
            return false;
        }
        if (BasicAuthHelper.hasAuthenticatedDriver(webDriverStateContainer.getWebDriver()))
        {
            LOGGER.debug("Disabling WebDriver reuse for session that performed HTTP Basic Authentication");
            return false;
        }
        boolean maxReuseReached = (Neodymium.configuration().maxWebDriverReuse() > 0)
            && (webDriverStateContainer.getUsedCount() >= Neodymium.configuration().maxWebDriverReuse());
        return Neodymium.configuration().reuseWebDriver() && !preventReuse && !maxReuseReached && isWebDriverStillOpen(webDriverStateContainer.getWebDriver());
    }

    private boolean isWebDriverStillOpen(final WebDriver webDriver)
    {
        if (webDriver == null)
        {
            return false;
        }
        try
        {
            RemoteWebDriver driver = (RemoteWebDriver) webDriver;
            return driver.getSessionId() != null;
        }
        catch (Exception e)
        {
            e.printStackTrace();
            LOGGER.debug("Couldn't detect if the WebDriver is still open!");
            return true;
        }
    }

    public List<String> getBrowserTags()
    {
        // make a copy of all available browser tags
        List<String> tags = new LinkedList<>();
        tags.addAll(multibrowserConfiguration.getBrowserProfiles().keySet());
        return tags;
    }

    public void validateBrowserTagIsKnown(String browserTag)
    {
        if (!getBrowserTags().contains(browserTag))
        {
            throw new IllegalArgumentException("Can not find browser configuration with tag: " + browserTag);
        }
    }

    /**
     * take a screenshot at the end of the test when neodymium.screenshots.enableOnSuccess is true
     */
    private void takeScreenshotAtTestEnd()
    {
        // covering only screenshots on success because
        // screenshots on steps are covered within AllureTestStepListener
        if (Neodymium.configuration().enableOnSuccess())
        {
            try
            {
                ScreenshotWriter.doScreenshot("Advanced Screenshot");
            }
            catch (IOException e)
            {
                throw new RuntimeException("Failed to take screenshot after successful run", e);
            }
        }
    }
}
