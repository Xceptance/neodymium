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
package org.neodymium.common.browser.configuration;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.openqa.selenium.MutableCapabilities;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.edge.EdgeOptions;
import org.openqa.selenium.firefox.FirefoxOptions;
import org.openqa.selenium.ie.InternetExplorerOptions;
import org.openqa.selenium.remote.CapabilityType;
import org.openqa.selenium.remote.DesiredCapabilities;
import org.openqa.selenium.safari.SafariOptions;

import org.neodymium.util.Neodymium;

/**
 * Class to map browser configurations
 */
public class BrowserConfigurationMapper
{
    private static final Logger LOGGER = LoggerFactory.getLogger(BrowserConfigurationMapper.class);

    private static final String BROWSER = "browser";

    private static final String BROWSER_VERSION = "version";

    private static final String PLATFORM = "platform";

    private static final String DEVICE_NAME = "deviceName";

    private static final String DEVICE_ORIENTATION = "deviceOrientation";

    private static final String SCREEN_RESOLUTION = "screenResolution";

    private static final String MAXIMUM_DURATION = "maxDuration";

    private static final String IDLE_TIMEOUT = "idleTimeout";

    private static final String SELENIUM_VERSION = "seleniumVersion";

    private static final String BROWSER_RESOLUTION = "browserResolution";

    private static final String CHROME_EMULATION_PROFILE = "chromeEmulationProfile";

    private static final String TEST_ENVIRONMENT = "testEnvironment";

    private static final String PAGE_LOAD_STRATEGY = "pageLoadStrategy";

    private static final String ACCEPT_INSECURE_CERTS = "acceptInsecureCertificates";

    private static final String HEADLESS = "headless";

    private static final String CONTAINER_SAFE_HEADLESS = "containerSafeHeadless";

    private static final String ARGUMENTS = "arguments";

    private static final String CAPABILITY = "capability";

    private static final String DRIVER_ARGS = "driverArgs";

    private static final String PREFERENCES = "preferences";

    private static final String DOWNLOAD_DIRECTORY = "downloadDirectory";

    private static final String SUPPRESS_PASSWORD_LEAKAGE_WARNING = "suppressPasswordLeakageWarning";

    private static final String WEB_SOCKET_URL = "webSocketUrl";

    // Appium specific properties
    private static final String APPIUM_VERSION = "appiumVersion";

    private static final String BROWSER_NAME = "browserName";

    private static final String PLATFORM_VERSION = "platformVersion";

    private static final String APP = "app";

    private static final String AUTOMATION_NAME = "automationName";

    private static final String ORIENTATION = "orientation";

    /**
     * Map passed data to {@link BrowserConfiguration} object
     * 
     * @param browserProfileConfiguration
     *            per-profile configuration map
     * @param globalHeadless
     *            global headless fallback value
     * @param globalAcceptInsecureCertificates
     *            global acceptInsecureCertificates fallback value
     * @param globalPageLoadStrategy
     *            global pageLoadStrategy fallback value
     * @param globalBrowserResolution
     *            global browserResolution fallback value
     * @return created {@link BrowserConfiguration} object
     */
    public BrowserConfiguration map(final Map<String, String> browserProfileConfiguration, final String globalHeadless,
                                    final String globalAcceptInsecureCertificates,
                                    final String globalPageLoadStrategy, final String globalBrowserResolution)
    {
        return map(browserProfileConfiguration, globalHeadless, globalAcceptInsecureCertificates,
                   globalPageLoadStrategy, globalBrowserResolution, null, null);
    }

    /**
     * Map passed data to {@link BrowserConfiguration} object, including additive global browser CLI arguments
     * and container-safe headless override.
     *
     * @param browserProfileConfiguration
     *            per-profile configuration map
     * @param globalHeadless
     *            global headless fallback value
     * @param globalAcceptInsecureCertificates
     *            global acceptInsecureCertificates fallback value
     * @param globalPageLoadStrategy
     *            global pageLoadStrategy fallback value
     * @param globalBrowserResolution
     *            global browserResolution fallback value
     * @param globalArguments
     *            global semicolon-delimited browser CLI arguments appended to profile arguments
     * @param globalContainerSafeHeadless
     *            global container-safe headless override ({@code "true"}, {@code "false"}, or {@code null} for auto-detection)
     * @return created {@link BrowserConfiguration} object
     */
    public BrowserConfiguration map(final Map<String, String> browserProfileConfiguration, final String globalHeadless,
                                    final String globalAcceptInsecureCertificates,
                                    final String globalPageLoadStrategy, final String globalBrowserResolution,
                                    final String globalArguments, final String globalContainerSafeHeadless)
    {
        final BrowserConfiguration browserConfiguration = new BrowserConfiguration();

        MutableCapabilities capabilities;

        String emulatedBrowser = browserProfileConfiguration.get(BROWSER);
        if (emulatedBrowser != null)
            emulatedBrowser = emulatedBrowser.toLowerCase();

        if ("firefox".equals(emulatedBrowser))
        {
            capabilities = new FirefoxOptions();
            // This is needed with selenium upgrade to version 4.29, because ChromeDevTools
            // support is removed for Firefox (fix test DriverArgumentsTest)
            // references:
            // https://www.selenium.dev/blog/2025/remove-cdp-firefox/
            // https://www.selenium.dev/documentation/webdriver/bidi/
            final String webSocketUrl = browserProfileConfiguration.get(WEB_SOCKET_URL);
            if (!StringUtils.isEmpty(webSocketUrl))
            {
                capabilities.setCapability("webSocketUrl", Boolean.valueOf(webSocketUrl));
            }
            else
            {
                capabilities.setCapability("webSocketUrl", true);
            }
        }
        else if ("chrome".equals(emulatedBrowser))
        {
            capabilities = new ChromeOptions();
        }
        else if ("internetexplorer".equals(emulatedBrowser))
        {
            capabilities = new InternetExplorerOptions();
        }
        else if ("safari".equals(emulatedBrowser))
        {
            capabilities = new SafariOptions();
        }
        else if ("edge".equals(emulatedBrowser))
        {
            capabilities = new EdgeOptions();
        }
        else
        {
            capabilities = new DesiredCapabilities();
        }

        /*
         * SauceLabs/TestingBot/BrowserStack configuration
         */
        final HashMap<String, Object> testEnvironmentProperties = new HashMap<>();

        final String emulatedPlatform = browserProfileConfiguration.get(PLATFORM);
        if (!StringUtils.isEmpty(emulatedPlatform))
        {
            testEnvironmentProperties.put("os", emulatedPlatform);
        }

        final String emulatedPlatformName = browserProfileConfiguration.get(PLATFORM_VERSION);

        if (!StringUtils.isEmpty(emulatedPlatformName))
        {
            testEnvironmentProperties.put("osVersion", emulatedPlatformName);
        }

        final String emulatedVersion = browserProfileConfiguration.get(BROWSER_VERSION);
        if (!StringUtils.isEmpty(emulatedVersion))
        {
            testEnvironmentProperties.put(CapabilityType.BROWSER_VERSION, emulatedVersion);
        }

        final String emulatedDeviceName = browserProfileConfiguration.get(DEVICE_NAME);
        if (!StringUtils.isEmpty(emulatedDeviceName))
        {
            // SauceLabs, TestingBot
            testEnvironmentProperties.put("deviceName", emulatedDeviceName);
        }

        final String emulatedDeviceScreenResolution = browserProfileConfiguration.get(SCREEN_RESOLUTION);
        if (!StringUtils.isEmpty(emulatedDeviceScreenResolution))
        {
            // SauceLabs
            testEnvironmentProperties.put("screenResolution", emulatedDeviceScreenResolution);
            // TestingBot
            testEnvironmentProperties.put("screen-resolution", emulatedDeviceScreenResolution);
            // BrowserStack
            testEnvironmentProperties.put("resolution", emulatedDeviceScreenResolution);
        }

        final String emulatedMaximumTestDuration = browserProfileConfiguration.get(MAXIMUM_DURATION);
        if (!StringUtils.isEmpty(emulatedMaximumTestDuration))
        {
            int maxDura = 0;
            try
            {
                maxDura = Integer.parseInt(emulatedMaximumTestDuration);
            }
            catch (final Exception e)
            {
                throw new RuntimeException(MAXIMUM_DURATION + " configured within the browser profiles couldn't be parsed into an int value. Given value: \""
                                           + emulatedMaximumTestDuration + "\"", e);
            }
            // SauceLabs
            testEnvironmentProperties.put("maxDuration", maxDura);
            // TestingBot
            testEnvironmentProperties.put("maxduration", maxDura);
            // BrowserStack does not support to set this capability (fix value of 2 hours)
        }

        final String emulatedIdleTimeout = browserProfileConfiguration.get(IDLE_TIMEOUT);
        if (!StringUtils.isEmpty(emulatedIdleTimeout))
        {
            int idleTim = 0;
            try
            {
                idleTim = Integer.parseInt(emulatedIdleTimeout);
            }
            catch (final Exception e)
            {
                throw new RuntimeException(IDLE_TIMEOUT + " configured within the browser profiles couldn't be parsed into an int value. Given value: \""
                                           + emulatedIdleTimeout + "\"", e);
            }
            // SauceLabs, BrowserStack
            testEnvironmentProperties.put("idleTimeout", idleTim);
            // TestingBot
            testEnvironmentProperties.put("idletimeout", idleTim);
        }

        final String emulatedSeleniumVersion = browserProfileConfiguration.get(SELENIUM_VERSION);
        if (!StringUtils.isEmpty(emulatedSeleniumVersion))
        {
            // SauceLabs, BrowserStack
            testEnvironmentProperties.put("seleniumVersion", emulatedSeleniumVersion);
            testEnvironmentProperties.put("selenium-version", emulatedSeleniumVersion);
        }

        // appium
        final String appiumVersion = browserProfileConfiguration.get(APPIUM_VERSION);
        if (!StringUtils.isEmpty(appiumVersion))
            testEnvironmentProperties.put(APPIUM_VERSION, appiumVersion);

        final String browserName = browserProfileConfiguration.get(BROWSER_NAME);
        if (!StringUtils.isEmpty(browserName))
            capabilities.setCapability(BROWSER_NAME, browserName);

        final String app = browserProfileConfiguration.get(APP);
        if (!StringUtils.isEmpty(app))
            testEnvironmentProperties.put(APP, app);

        final String automationName = browserProfileConfiguration.get(AUTOMATION_NAME);
        if (!StringUtils.isEmpty(automationName))
            testEnvironmentProperties.put("projectName", automationName);

        final String emulatedDeviceOrientation = browserProfileConfiguration.get(DEVICE_ORIENTATION);
        if (!StringUtils.isEmpty(emulatedDeviceOrientation))
        {
            testEnvironmentProperties.put(DEVICE_ORIENTATION, emulatedDeviceOrientation);
            testEnvironmentProperties.put(ORIENTATION, emulatedDeviceOrientation);
        }
        /*
         * Chrome device emulation
         */
        final String chromeEmulationProfile = browserProfileConfiguration.get(CHROME_EMULATION_PROFILE);
        if (!StringUtils.isEmpty(chromeEmulationProfile))
        {
            final Map<String, String> mobileEmulation = new HashMap<String, String>();
            mobileEmulation.put("deviceName", chromeEmulationProfile);

            ((ChromeOptions) capabilities).setExperimentalOption("mobileEmulation", mobileEmulation);
        }

        /*
         * Explicit test environment check
         */
        final String testEnvironment = browserProfileConfiguration.get(TEST_ENVIRONMENT);
        if (!StringUtils.isEmpty(testEnvironment))
            browserConfiguration.setTestEnvironment(testEnvironment.trim());

        /*
         * Browser resolution
         */
        final String browserResolution = browserProfileConfiguration.get(BROWSER_RESOLUTION);
        if (!StringUtils.isEmpty(browserResolution))
        {
            setBrowserResolution(browserConfiguration, browserResolution);
        }
        else if (!StringUtils.isEmpty(globalBrowserResolution))
        {
            setBrowserResolution(browserConfiguration, globalBrowserResolution);
        }

        // page load strategy
        final String pageLoadStrategy = browserProfileConfiguration.get(PAGE_LOAD_STRATEGY);
        if (!StringUtils.isEmpty(pageLoadStrategy))
            capabilities.setCapability(CapabilityType.PAGE_LOAD_STRATEGY, pageLoadStrategy);
        else if (!StringUtils.isEmpty(globalPageLoadStrategy))
        {
            capabilities.setCapability(CapabilityType.PAGE_LOAD_STRATEGY, globalPageLoadStrategy);
        }

        // accept insecure certificates
        final String acceptInsecureCerts = browserProfileConfiguration.get(ACCEPT_INSECURE_CERTS);
        if (!StringUtils.isEmpty(acceptInsecureCerts))
        {
            capabilities.setCapability(CapabilityType.ACCEPT_INSECURE_CERTS, Boolean.parseBoolean(acceptInsecureCerts));
        }
        else if (!StringUtils.isEmpty(globalAcceptInsecureCertificates))
        {
            capabilities.setCapability(CapabilityType.ACCEPT_INSECURE_CERTS, Boolean.parseBoolean(globalAcceptInsecureCertificates));
        }

        // headless
        final String headless = browserProfileConfiguration.get(HEADLESS);
        if (!StringUtils.isEmpty(headless))
        {
            browserConfiguration.setHeadless(Boolean.valueOf(headless));
        }
        else if (!StringUtils.isEmpty(globalHeadless))
        {
            browserConfiguration.setHeadless(Boolean.valueOf(globalHeadless));
        }

        // container-safe headless override (true / false / auto -> null for auto-detect)
        final String containerSafeHeadless = browserProfileConfiguration.get(CONTAINER_SAFE_HEADLESS);
        if (StringUtils.isNotBlank(containerSafeHeadless))
        {
            browserConfiguration.setContainerSafeHeadless(parseContainerSafeHeadless(containerSafeHeadless));
        }
        else if (StringUtils.isNotBlank(globalContainerSafeHeadless))
        {
            browserConfiguration.setContainerSafeHeadless(parseContainerSafeHeadless(globalContainerSafeHeadless));
        }

        // additional browser arguments (profile arguments + additive global arguments, deduplicated in order)
        final List<String> mergedArguments = mergeArguments(browserProfileConfiguration.get(ARGUMENTS), globalArguments);
        if (!mergedArguments.isEmpty())
        {
            browserConfiguration.setArguments(mergedArguments);
        }

        // additional browser arguments
        final String driverArgs = browserProfileConfiguration.get(DRIVER_ARGS);
        if (!StringUtils.isEmpty(driverArgs))
        {
            final ArrayList<String> argsList = new ArrayList<>(List.of(driverArgs.split(";")));
            argsList.removeIf(arg -> arg == null || arg.trim().equals(""));
            argsList.replaceAll(String::trim);
            browserConfiguration.setDriverArguments(argsList);
        }
        // additional browser preferences
        final String preferences = browserProfileConfiguration.get(PREFERENCES);
        if (!StringUtils.isEmpty(preferences))
        {
            for (final String pref : preferences.split(";"))
            {
                final String[] keyVal = pref.split("=");
                if (pref.length() > 1)
                {
                    final String key = keyVal[0].trim();
                    final String val = keyVal[1].trim();

                    // differentiate types of preference values to avoid misunderstanding
                    if (val.equals("true") | val.equals("false"))
                    {
                        browserConfiguration.addPreference(key, Boolean.parseBoolean(val));
                    }
                    else if (StringUtils.isNumeric(val))
                    {
                        browserConfiguration.addPreference(key, Integer.parseInt(val));
                    }
                    else
                    {
                        browserConfiguration.addPreference(key, val);
                    }
                }
            }
        }

        final String downloadDirectory = browserProfileConfiguration.get(DOWNLOAD_DIRECTORY);
        if (!StringUtils.isEmpty(downloadDirectory))
        {
            final String downloadFolder = new File(downloadDirectory).getAbsolutePath();
            browserConfiguration.setDownloadDirectory(downloadFolder);
            Neodymium.downloadFolder(downloadFolder);
        }

        final String suppressPasswordLeakageWarning = browserProfileConfiguration.get(SUPPRESS_PASSWORD_LEAKAGE_WARNING);
        if (!StringUtils.isEmpty(suppressPasswordLeakageWarning))
        {
            browserConfiguration.setSuppressPasswordLeakageWarning(Boolean.valueOf(suppressPasswordLeakageWarning));
        }
        else
        {
            browserConfiguration.setSuppressPasswordLeakageWarning(true);
        }

        List<Entry<String, String>> customCapabilities = browserProfileConfiguration.entrySet().stream()
                                                                                    .filter(e -> e.getKey().startsWith(CAPABILITY))
                                                                                    .collect(java.util.stream.Collectors.toList());
        for (Entry<String, String> capabilityEntry : customCapabilities)
        {
            if (StringUtils.isNotBlank(capabilityEntry.getKey()) && StringUtils.isNoneBlank(capabilityEntry.getValue()))
            {
                MutableCapabilities newCapability = new MutableCapabilities();
                String capabilityValue = capabilityEntry.getValue();
                newCapability.setCapability(capabilityEntry.getKey().replace(CAPABILITY + ".", ""),
                                            capabilityValue.equalsIgnoreCase("true") || capabilityValue.equalsIgnoreCase("false") ? Boolean.valueOf(capabilityValue)
                                                                                                                                  : capabilityValue);
                capabilities = capabilities.merge(newCapability);
            }
        }
        browserConfiguration.setGridProperties(testEnvironmentProperties);
        browserConfiguration.setCapabilities(capabilities);
        browserConfiguration.setConfigTag(browserProfileConfiguration.get("browserTag"));
        browserConfiguration.setName(browserProfileConfiguration.get("name"));

        return browserConfiguration;
    }

    private void setBrowserResolution(final BrowserConfiguration browserConfiguration, final String browserResolution)
    {
        // split the combined resolution string on every 'x', 'X' or ',' and remove all whitespace
        // e.g: 1920x1080 or 1920, 1080

        final String[] browserWidthHeight = browserResolution.replaceAll("[\\s]", "").split("[xX,]");
        if (!StringUtils.isEmpty(browserWidthHeight[0]))
        {
            browserConfiguration.setBrowserWidth(Integer.parseInt(browserWidthHeight[0]));
        }
        if (!StringUtils.isEmpty(browserWidthHeight[0]))
        {
            browserConfiguration.setBrowserHeight(Integer.parseInt(browserWidthHeight[1]));
        }
    }

    /**
     * Parses a tri-state {@code containerSafeHeadless} configuration value:
     * {@code "true"} &rarr; {@link Boolean#TRUE}, {@code "false"} &rarr; {@link Boolean#FALSE},
     * {@code "auto"} or blank &rarr; {@code null} (auto-detect). Unrecognized values log a warning
     * and fall back to {@code null} (auto-detect) instead of silently disabling container safety.
     *
     * @param rawValue
     *            raw property value (may be {@code null})
     * @return {@link Boolean#TRUE}, {@link Boolean#FALSE}, or {@code null} for auto-detection
     */
    public static Boolean parseContainerSafeHeadless(final String rawValue)
    {
        if (StringUtils.isBlank(rawValue))
        {
            return null;
        }
        final String normalized = rawValue.trim().toLowerCase(Locale.ROOT);
        if ("true".equals(normalized))
        {
            return Boolean.TRUE;
        }
        if ("false".equals(normalized))
        {
            return Boolean.FALSE;
        }
        if ("auto".equals(normalized))
        {
            return null;
        }
        LOGGER.warn("Unrecognized containerSafeHeadless value '{}'; expected 'true', 'false', or 'auto'. Falling back to auto-detection.",
                    rawValue.trim());
        return null;
    }

    /**
     * Parses semicolon-delimited per-profile and global browser arguments, trimming whitespace,
     * skipping blank tokens, and appending global arguments after profile arguments.
     * Per-profile tokens are preserved in full (including repeated non-flag value tokens such as
     * {@code -width; 800; -height; 800}); appended global flag tokens (starting with {@code -})
     * are deduplicated against already-present arguments.
     *
     * @param profileArguments
     *            per-profile semicolon-delimited arguments (may be {@code null})
     * @param globalArguments
     *            global semicolon-delimited arguments (may be {@code null})
     * @return merged ordered list of non-blank arguments
     */
    private List<String> mergeArguments(final String profileArguments, final String globalArguments)
    {
        final List<String> merged = new ArrayList<>();
        appendParsedArguments(profileArguments, merged, false);
        appendParsedArguments(globalArguments, merged, true);
        return merged;
    }

    private void appendParsedArguments(final String rawArguments, final List<String> target, final boolean deduplicateFlags)
    {
        if (StringUtils.isBlank(rawArguments))
        {
            return;
        }
        final List<String> tokens = new ArrayList<>();
        for (final String arg : rawArguments.split(";"))
        {
            final String trimmed = arg.trim();
            if (!trimmed.isEmpty())
            {
                tokens.add(trimmed);
            }
        }
        for (int i = 0; i < tokens.size(); i++)
        {
            final String token = tokens.get(i);
            final boolean isFlagWithSeparateValue = token.startsWith("-")
                    && !token.contains("=")
                    && (i + 1 < tokens.size())
                    && !tokens.get(i + 1).startsWith("-");
            if (deduplicateFlags && token.startsWith("-") && !isFlagWithSeparateValue && target.contains(token))
            {
                continue;
            }
            target.add(token);
        }
    }
}
