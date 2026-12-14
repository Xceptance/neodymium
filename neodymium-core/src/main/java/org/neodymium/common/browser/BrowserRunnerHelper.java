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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.openqa.selenium.remote.Browser.CHROME;
import static org.openqa.selenium.remote.Browser.EDGE;
import static org.openqa.selenium.remote.Browser.FIREFOX;
import static org.openqa.selenium.remote.Browser.IE;
import static org.openqa.selenium.remote.Browser.SAFARI;

import static java.util.logging.Logger.getLogger;

import java.io.File;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.openqa.selenium.Dimension;
import org.openqa.selenium.MutableCapabilities;
import org.openqa.selenium.Proxy;
import org.openqa.selenium.SessionNotCreatedException;
import org.openqa.selenium.UnsupportedCommandException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebDriverException;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.chromium.ChromiumOptions;
import org.openqa.selenium.edge.EdgeDriver;
import org.openqa.selenium.edge.EdgeOptions;
import org.openqa.selenium.firefox.FirefoxDriver;
import org.openqa.selenium.firefox.FirefoxOptions;
import org.openqa.selenium.firefox.FirefoxProfile;
import org.openqa.selenium.firefox.GeckoDriverService.Builder;
import org.openqa.selenium.ie.InternetExplorerDriver;
import org.openqa.selenium.ie.InternetExplorerOptions;
import org.openqa.selenium.net.PortProber;
import org.openqa.selenium.os.ExecutableFinder;
import org.openqa.selenium.remote.CapabilityType;
import org.openqa.selenium.remote.HttpCommandExecutor;
import org.openqa.selenium.remote.RemoteWebDriver;
import org.openqa.selenium.remote.http.ClientConfig;
import org.openqa.selenium.safari.SafariDriver;
import org.openqa.selenium.safari.SafariOptions;
import org.openqa.selenium.support.events.EventFiringDecorator;

import com.browserup.bup.BrowserUpProxy;
import com.browserup.bup.BrowserUpProxyServer;
import com.browserup.bup.client.ClientUtil;
import com.browserup.bup.mitm.CertificateAndKeySource;
import com.browserup.bup.mitm.KeyStoreFileCertificateSource;
import com.browserup.bup.mitm.RootCertificateGenerator;
import com.browserup.bup.mitm.manager.ImpersonatingMitmManager;
import com.browserup.bup.proxy.auth.AuthType;
import com.codeborne.selenide.SelenideConfig;
import com.codeborne.selenide.WebDriverRunner;
import com.codeborne.selenide.impl.Plugins;
import com.codeborne.selenide.proxy.SelenideProxyServer;
import com.codeborne.selenide.proxy.SelenideProxyServerFactory;
import org.neodymium.NeodymiumWebDriverListener;
import org.neodymium.common.browser.configuration.BrowserConfiguration;
import org.neodymium.common.browser.configuration.BrowserConfigurationMapper;
import org.neodymium.common.browser.configuration.MultibrowserConfiguration;
import org.neodymium.common.browser.configuration.TestEnvironment;
import org.neodymium.common.browser.wrappers.ChromeBuilder;
import org.neodymium.common.browser.wrappers.EdgeBuilder;
import org.neodymium.common.browser.wrappers.GeckoBuilder;
import org.neodymium.common.browser.wrappers.IEBuilder;
import org.neodymium.common.browser.wrappers.SafariBuilder;
import org.neodymium.util.Neodymium;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Helper class to create webdriver for the test
 * 
 * @author olha
 */
public class BrowserRunnerHelper
{
    private static final Logger LOGGER = LoggerFactory.getLogger(BrowserRunnerHelper.class);

    @FunctionalInterface
    interface WebDriverStateContainerSupplier
    {
        WebDriverStateContainer create() throws MalformedURLException;
    }

    @FunctionalInterface
    interface Sleeper
    {
        void sleep(final long millis) throws InterruptedException;
    }

    private static final String CERT_PASSWORD = "xceptance";

    private static final String CERT_NAME = "MITMProxy";

    private static final String CERT_FORMAT = "PKCS12";

    private static List<String> chromeBrowsers = new LinkedList<String>();

    private static List<String> firefoxBrowsers = new LinkedList<String>();

    private static List<String> internetExplorerBrowsers = new LinkedList<String>();

    private static List<String> edgeBrowsers = new LinkedList<String>();

    private static List<String> safariBrowsers = new LinkedList<String>();

    private final static Object mutex = new Object();

    static
    {
        chromeBrowsers.add(CHROME.browserName());

        firefoxBrowsers.add(FIREFOX.browserName());

        internetExplorerBrowsers.add(IE.browserName());
        edgeBrowsers.add(EDGE.browserName());

        safariBrowsers.add(SAFARI.browserName());
    }

    /**
     * Sets the browser window size
     * <p>
     * Reads the default size from browser properties and applies them to the browser window as long as its no
     * device-emulation test. In case of device-emulation the emulated device specifies the size of the browser window.
     *
     * @param config
     *            {@link BrowserConfiguration} that describes the requested browser properties
     * @param driver
     *            {@link WebDriver} instance of the configured {@link BrowserConfiguration}
     */
    public static void setBrowserWindowSize(final BrowserConfiguration config, final WebDriver driver)
    {
        // get the configured window size and set it if defined
        final int windowWidth = Neodymium.configuration().getWindowWidth();
        final int windowHeight = Neodymium.configuration().getWindowHeight();

        final int configuredBrowserWidth = config.getBrowserWidth();
        final int configuredBrowserHeight = config.getBrowserHeight();

        Dimension browserSize = null;
        // first check if the configured browser profile has a defined size, else use the default browser size
        if (configuredBrowserWidth > 0 && configuredBrowserHeight > 0)
        {
            browserSize = new Dimension(configuredBrowserWidth, configuredBrowserHeight);
        }
        else if (windowWidth > 0 && windowHeight > 0)
        {
            browserSize = new Dimension(windowWidth, windowHeight);
        }

        try
        {
            if (browserSize != null)
                driver.manage().window().setSize(browserSize);
        }
        catch (final UnsupportedCommandException e)
        {
            // same as the exception handling below
            if (!e.getMessage().contains("not yet supported"))
                throw e;
        }
        catch (final WebDriverException e)
        {
            // on saucelabs in some cases like iphone emulation you can't resize the browser.
            // they throw an unchecked WebDriverException with the message "Not yet implemented"
            // if we catch an exception we check the message. if another message is set we throw the exception else
            // we suppress it
            if (!e.getMessage().contains("Not yet implemented"))
                throw e;
        }
    }

    /**
     * Instantiate the {@link WebDriver} according to the configuration read from {@link Browser} annotations.
     * 
     * @param config
     *            {@link BrowserConfiguration} that describes the desired browser instance
     * @param testClassInstance
     *            {@link String} name of the test to display on test environment
     * @return {@link WebDriverStateContainer} the instance of the browser described in {@link BrowserConfiguration} and
     *         in {@link NeodymiumConfiguration}
     * @throws MalformedURLException
     *             if <a href="https://github.com/Xceptance/neodymium/wiki/Selenium-grid">Selenium grid</a> is used and
     *             the given grid URL is invalid
     */
    public static WebDriverStateContainer createWebDriverStateContainer(final BrowserConfiguration config, final String testClassInstance)
        throws MalformedURLException
    {
        return createWebDriverStateContainerWithRetry(() -> createWebDriverStateContainerInternal(config, testClassInstance),
                                                      Thread::sleep);
    }

    /**
     * Executes container creation with retry logic on {@link SessionNotCreatedException}.
     *
     * @param supplier
     *            the supplier attempting to construct the container
     * @param sleeper
     *            the sleeper used between retry attempts
     * @return the created {@link WebDriverStateContainer}
     * @throws MalformedURLException
     *             if URL creation fails
     */
    static WebDriverStateContainer createWebDriverStateContainerWithRetry(
        final WebDriverStateContainerSupplier supplier,
        final Sleeper sleeper)
        throws MalformedURLException
    {
        final int maxRetries = Math.max(0, Neodymium.configuration().sessionRetryMaxRetries());
        SessionNotCreatedException lastException = null;

        for (int attempt = 0; attempt <= maxRetries; attempt++)
        {
            try
            {
                return supplier.create();
            }
            catch (final SessionNotCreatedException e)
            {
                lastException = e;
                if (attempt < maxRetries)
                {
                    final long pauseMs = calculateRetryPauseMs();
                    LOGGER.warn("Failed to create WebDriver session (attempt {}/{}): {}. Retrying once after {} ms pause...",
                                attempt + 1, maxRetries + 1, e.getMessage(), pauseMs);
                    try
                    {
                        sleeper.sleep(pauseMs);
                    }
                    catch (final InterruptedException ie)
                    {
                        Thread.currentThread().interrupt();
                        throw e;
                    }
                }
                else
                {
                    LOGGER.error("Failed to create WebDriver session after {} attempts. Aborting.", maxRetries + 1, e);
                }
            }
        }

        throw lastException;
    }

    /**
     * Calculates the retry pause in milliseconds using configured min/max bounds with random jitter.
     *
     * @return pause duration in milliseconds
     */
    static ChromeBuilder createChromeBuilder(final BrowserConfiguration config)
    {
        final ChromeBuilder chromeBuilder = new ChromeBuilder(config.getDriverArguments());
        final String chromeDriverPath = Neodymium.configuration().getChromeDriverPath();
        if (StringUtils.isNotBlank(chromeDriverPath))
        {
            chromeBuilder.usingDriverExecutable(new File(chromeDriverPath));
        }
        return chromeBuilder;
    }

    static Builder createGeckoBuilder(final BrowserConfiguration config)
    {
        final Builder geckoBuilder = new GeckoBuilder(config.getDriverArguments()).withAllowHosts("localhost");
        final String geckoDriverPath = Neodymium.configuration().getFirefoxDriverPath();
        if (StringUtils.isNotBlank(geckoDriverPath))
        {
            geckoBuilder.usingDriverExecutable(new File(geckoDriverPath));
        }
        return geckoBuilder;
    }

    static IEBuilder createIEBuilder(final BrowserConfiguration config)
    {
        final IEBuilder ieBuilder = new IEBuilder(config.getDriverArguments());
        final String ieDriverPath = Neodymium.configuration().getIeDriverPath();
        if (StringUtils.isNotBlank(ieDriverPath))
        {
            ieBuilder.usingDriverExecutable(new File(ieDriverPath));
        }
        return ieBuilder;
    }

    static EdgeBuilder createEdgeBuilder(final BrowserConfiguration config)
    {
        final EdgeBuilder edgeBuilder = new EdgeBuilder(config.getDriverArguments());
        final String edgeDriverPath = Neodymium.configuration().getEdgeDriverPath();
        if (StringUtils.isNotBlank(edgeDriverPath))
        {
            edgeBuilder.usingDriverExecutable(new File(edgeDriverPath));
        }
        return edgeBuilder;
    }

    static long calculateRetryPauseMs()
    {
        final long configuredMin = Neodymium.configuration().sessionRetryPauseMin();
        final long configuredMax = Neodymium.configuration().sessionRetryPauseMax();
        final long min = Math.max(0L, Math.min(configuredMin, configuredMax));
        final long max = Math.max(0L, Math.max(configuredMin, configuredMax));
        if (min == max)
        {
            return min;
        }
        return ThreadLocalRandom.current().nextLong(min, max + 1L);
    }

    /**
     * Cleans up partially initialized container resources (quitting any active driver and stopping embedded proxy)
     * when session creation fails.
     *
     * @param wDSC
     *            the container to clean up
     */
    static void cleanupWebDriverStateContainer(final WebDriverStateContainer wDSC)
    {
        if (wDSC != null)
        {
            final WebDriver webDriver = wDSC.getWebDriver();
            if (webDriver != null)
            {
                try
                {
                    webDriver.quit();
                }
                catch (final Exception e)
                {
                    LOGGER.debug("Error quitting WebDriver during cleanup", e);
                }
            }

            final BrowserUpProxy proxy = wDSC.getProxy();
            if (proxy != null)
            {
                try
                {
                    proxy.stop();
                }
                catch (final Exception e)
                {
                    LOGGER.debug("Error stopping proxy during cleanup", e);
                }
            }
        }
    }

    private static WebDriverStateContainer createWebDriverStateContainerInternal(final BrowserConfiguration config, final String testClassInstance)
        throws MalformedURLException
    {
        getLogger("org.openqa.selenium").setLevel(Level.parse(Neodymium.configuration().seleniumLogLevel()));

        final MutableCapabilities capabilities = config.getCapabilities();
        final WebDriverStateContainer wDSC = new WebDriverStateContainer();
        wDSC.setBrowserConfiguration(config);
        SelenideProxyServer selenideProxyServer = null;

        try
        {
        if (Neodymium.configuration().useLocalProxy())
        {
            final BrowserUpProxy proxy = setupEmbeddedProxy();

            // set the Proxy for later usage
            wDSC.setProxy(proxy);
            // configure the proxy via capabilities
            capabilities.setCapability(CapabilityType.PROXY, ClientUtil.createSeleniumProxy(proxy));
        }
        else if (Neodymium.configuration().useProxy())
        {
            capabilities.setCapability(CapabilityType.PROXY, createProxyCapabilities());
        }
        else if (Neodymium.configuration().enableSelenideProxy())
        {
            final SelenideProxyServerFactory selenideProxyServerFactory = Plugins.inject(SelenideProxyServerFactory.class);
            selenideProxyServer = selenideProxyServerFactory.create(new SelenideConfig(),
                                                                    (Proxy) capabilities.getCapability(CapabilityType.PROXY));
            final Proxy proxy = selenideProxyServer.getSeleniumProxy();
            capabilities.setCapability(CapabilityType.PROXY, proxy);
        }
        else
        {
            // no proxy should be used, so set the proxy to null
            // makes it possible to run some test with temp proxy and some without during a single test run
            capabilities.setCapability(CapabilityType.PROXY, (Object) null);
        }

        final String testEnvironment = config.getTestEnvironment();
        if (StringUtils.isEmpty(testEnvironment) || "local".equalsIgnoreCase(testEnvironment))
        {
            final String browserName = capabilities.getBrowserName();
            if (chromeBrowsers.contains(browserName))
            {
                final ChromeOptions options = new ChromeOptions();

                // do we have a custom path?
                final String pathToBrowser = Neodymium.configuration().getChromeBrowserPath();
                if (StringUtils.isNotBlank(pathToBrowser))
                {
                    options.setBinary(pathToBrowser);
                }
                applyHeadlessArgument(options, config, capabilities);

                if (config.isSuppressPasswordLeakageWarning())
                {
                    // actually doesn't really seem to help suppressing waring but let's leave for the safety
                    options.addArguments("--disable-features=PasswordLeakDetection", "--disable-save-password-bubble");

                    // only profile.password_manager_leak_detection seems to be sufficient but let's add others too for
                    // safety
                    config.addPreference("profile.password_manager_leak_detection", false);
                    config.addPreference("credentials_enable_service", false);
                    config.addPreference("profile.password_manager_enabled", false);
                }

                // find a free port for each chrome session (important for lighthouse)
                final int remoteDebuggingPort = PortProber.findFreePort();
                Neodymium.setRemoteDebuggingPort(remoteDebuggingPort);
                options.addArguments("--remote-debugging-port=" + remoteDebuggingPort);

                if (config.getArguments() != null && config.getArguments().size() > 0)
                {
                    options.addArguments(config.getArguments());
                }
                applyContainerSafeHeadlessFlags(options, config, capabilities);
                applyDesktopHeadlessHoverSettings(options, config, capabilities);

                if (config.getPreferences() != null && !config.getPreferences().isEmpty())
                {
                    options.setExperimentalOption("prefs", config.getPreferences());
                }

                if ((config.getPreferences() != null && !config.getPreferences().isEmpty()) ||
                    StringUtils.isNotBlank(config.getDownloadDirectory()))
                {
                    final HashMap<String, Object> prefs = new HashMap<>();

                    // if we have configured prefs, we need to add all to the experimental options
                    if (config.getPreferences() != null && !config.getPreferences().isEmpty())
                    {
                        prefs.putAll(config.getPreferences());
                    }
                    // if we have configured a download folder separately, it'll override the general config
                    if (StringUtils.isNotBlank(config.getDownloadDirectory()))
                    {
                        prefs.put("download.default_directory", config.getDownloadDirectory());
                        prefs.put("plugins.always_open_pdf_externally", true);
                    }

                    options.setExperimentalOption("prefs", prefs);
                }

                final ChromeBuilder chromeBuilder = createChromeBuilder(config);

                wDSC.setWebDriver(new ChromeDriver(chromeBuilder.build(), options.merge(capabilities)));
            }
            else if (firefoxBrowsers.contains(browserName))
            {
                final FirefoxOptions options = new FirefoxOptions();

                if (StringUtils.isNotBlank(Neodymium.configuration().getFirefoxBrowserPath()))
                {
                    options.setBinary(new File(Neodymium.configuration().getFirefoxBrowserPath()).toPath());
                }
                else
                {
                    final File snapFirefox = new File("/snap/firefox/current/usr/lib/firefox/firefox");
                    if (snapFirefox.exists())
                    {
                        options.setBinary(snapFirefox.toPath());
                    }
                    else if (new ExecutableFinder().find("firefox") != null)
                    {
                        options.setBinary(new ExecutableFinder().find("firefox"));
                    }
                    else
                    {
                        options.configureFromEnv();
                    }
                }
                if (config.isHeadless())
                {
                    options.addArguments("--headless");
                }
                if (config.getArguments() != null && config.getArguments().size() > 0)
                {
                    options.addArguments(config.getArguments());
                }
                if ((config.getPreferences() != null && !config.getPreferences().isEmpty()) ||
                    StringUtils.isNotBlank(config.getDownloadDirectory()))
                {
                    final FirefoxProfile profile = new FirefoxProfile();

                    // if we have configured prefs, we need to add all to the experimental options
                    if (config.getPreferences() != null && !config.getPreferences().isEmpty())
                    {
                        // differentiate types of preference values to avoid misunderstanding
                        config.getPreferences().forEach((key, val) -> {
                            if (val.equals("true") || val.equals("false"))
                            {
                                profile.setPreference(key, Boolean.parseBoolean(val.toString()));
                            }
                            else if (StringUtils.isNumeric(val.toString()))
                            {
                                profile.setPreference(key, Integer.parseInt(val.toString()));
                            }
                            else
                            {
                                profile.setPreference(key, val.toString());
                            }
                        });
                    }

                    // if we have configured a download folder separately, it'll override the general config
                    if (StringUtils.isNotBlank(config.getDownloadDirectory()))
                    {
                        profile.setPreference("browser.download.dir", config.getDownloadDirectory());
                        profile.setPreference("browser.helperApps.neverAsk.saveToDisk", popularContentTypes());
                        profile.setPreference("pdfjs.disabled", true);
                        profile.setPreference("browser.download.folderList", 2);
                    }
                    options.setProfile(profile);
                }

                final Builder geckoBuilder = createGeckoBuilder(config);

                wDSC.setWebDriver(new FirefoxDriver(geckoBuilder.build(), options.merge(capabilities)));
            }
            else if (internetExplorerBrowsers.contains(browserName))
            {
                final InternetExplorerOptions options = new InternetExplorerOptions();
                if (config.getArguments() != null && config.getArguments().size() > 0)
                {
                    for (final String argument : config.getArguments())
                    {
                        options.addCommandSwitches(argument);
                    }
                }
                final IEBuilder ieBuilder = createIEBuilder(config);

                wDSC.setWebDriver(new InternetExplorerDriver(ieBuilder.build(), options.merge(capabilities)));
            }
            else if (edgeBrowsers.contains(browserName))
            {
                final EdgeOptions options = new EdgeOptions().merge(capabilities);
                applyHeadlessArgument(options, config, capabilities);

                if (config.getArguments() != null && config.getArguments().size() > 0)
                {
                    options.addArguments(config.getArguments());
                }
                applyContainerSafeHeadlessFlags(options, config, capabilities);
                applyDesktopHeadlessHoverSettings(options, config, capabilities);

                final EdgeBuilder edgeBuilder = createEdgeBuilder(config);

                wDSC.setWebDriver(new EdgeDriver(edgeBuilder.build(), options));
            }
            else if (safariBrowsers.contains(browserName))
            {
                // safari driver is not expected to be in PATH, it will be looked in
                // /usr/bin/safaridriver and /Applications/Safari Technology Preview.app/Contents/MacOS/safaridriver
                final SafariOptions options = new SafariOptions();
                wDSC.setWebDriver(new SafariDriver(new SafariBuilder(config.getDriverArguments())
                                                                                                 .build(), options));
            }
            else
            {
                wDSC.setWebDriver(new RemoteWebDriver(capabilities.merge(capabilities)));
            }

        }
        else
        {

            // establish connection to target website
            final TestEnvironment testEnvironmentProperties = MultibrowserConfiguration.getInstance().getTestEnvironment(testEnvironment);
            if (testEnvironmentProperties == null)
            {
                throw new IllegalArgumentException("No properties found for test environment: \"" + testEnvironment + "\"");
            }
            final String testEnvironmentUrl = testEnvironmentProperties.getUrl();
            final ClientConfig configClient = ClientConfig.defaultConfig().baseUrl(new URL(testEnvironmentUrl));
            config.getGridProperties().put("userName", testEnvironmentProperties.getUsername());
            config.getGridProperties().put("accessKey", testEnvironmentProperties.getPassword());
            final String buildId = StringUtils.isBlank(System.getenv("BUILD_NUMBER")) ? "local run" : System.getenv("BUILD_NUMBER");
            config.getGridProperties().put("sessionName", testClassInstance);
            config.getGridProperties().put("buildName", "Test Automation");
            config.getGridProperties().put("buildIdentifier", buildId);
            if (testEnvironmentUrl.contains("browserstack"))
            {
                capabilities.setCapability("bstack:options", config.getGridProperties());
            }
            else if (testEnvironmentUrl.contains("saucelabs"))
            {
                capabilities.setCapability("sauce:options", config.getGridProperties());
            }
            else
            {
                final String optionsTag = testEnvironmentProperties.getOptionsTag();
                if (StringUtils.isBlank(optionsTag))
                {
                    for (final String key : config.getGridProperties().keySet())
                    {
                        capabilities.setCapability(key, config.getGridProperties().get(key));
                    }
                }
                else
                {
                    capabilities.setCapability(optionsTag, config.getGridProperties());
                }
            }
            wDSC.setWebDriver(new RemoteWebDriver(new HttpCommandExecutor(new HashMap<>(), configClient, new NeodymiumProxyHttpClientFactory(testEnvironmentProperties)), capabilities));
        }
            final WebDriver decoratedDriver = new EventFiringDecorator<WebDriver>(new NeodymiumWebDriverListener()).decorate(wDSC.getWebDriver());
            wDSC.setDecoratedWebDriver(decoratedDriver);
            WebDriverRunner.setWebDriver(decoratedDriver, selenideProxyServer);
            return wDSC;
        }
        catch (final Throwable t)
        {
            cleanupWebDriverStateContainer(wDSC);
            throw t;
        }
    }

    private static BrowserUpProxy setupEmbeddedProxy()
    {
        // instantiate the proxy
        final BrowserUpProxy proxy = new BrowserUpProxyServer();

        if (Neodymium.configuration().useLocalProxyWithSelfSignedCertificate())
        {
            final CertificateAndKeySource rootCertificateSource = createLocalProxyRootCertSource();
            final ImpersonatingMitmManager mitmManager = ImpersonatingMitmManager.builder().rootCertificateSource(rootCertificateSource)
                                                                                 .build();
            proxy.setMitmManager(mitmManager);
        }
        else
        {
            // disable proxy certificate verification
            proxy.setTrustAllServers(true);
        }

        // start the proxy
        proxy.start();

        // default basic authentication via the proxy
        final String host = Neodymium.configuration().host();
        final String bUsername = Neodymium.configuration().basicAuthUsername();
        final String bPassword = Neodymium.configuration().basicAuthPassword();
        if (StringUtils.isNoneBlank(host, bUsername, bPassword))
        {
            proxy.autoAuthorization(host, bUsername, bPassword, AuthType.BASIC);
        }

        return proxy;
    }

    private static CertificateAndKeySource createLocalProxyRootCertSource()
    {
        if (Neodymium.configuration().localProxyGenerateSelfSignedCertificate())
        {
            synchronized (mutex)
            {
                final File certFile = new File("./config/embeddedLocalProxySelfSignedRootCertificate.p12");
                certFile.deleteOnExit();
                if (certFile.canRead())
                {
                    return new KeyStoreFileCertificateSource(CERT_FORMAT, certFile, CERT_NAME, CERT_PASSWORD);
                }
                else
                {
                    // create a dynamic CA root certificate generator using default settings (2048-bit RSA keys)
                    final RootCertificateGenerator rootCertificateGenerator = RootCertificateGenerator.builder().build();
                    // save the dynamically-generated CA root certificate for installation in a browser
                    rootCertificateGenerator.saveRootCertificateAndKey(CERT_FORMAT, certFile, CERT_NAME, CERT_PASSWORD);
                    return rootCertificateGenerator;
                }
            }
        }
        else
        {
            // configure the MITM using the provided certificate
            final String type = Neodymium.configuration().localProxyCertificateArchiveType();
            final String file = Neodymium.configuration().localProxyCertificateArchiveFile();
            final String cName = Neodymium.configuration().localProxyCertificateName();
            final String cPassword = Neodymium.configuration().localProxyCertificatePassword();
            if (StringUtils.isAnyBlank(type, file, cName, cPassword))
            {
                throw new RuntimeException("The local proxy certificate isn't fully configured. Please check: certificate archive type, certificate archive file, certificate name and certificate password.");
            }
            return new KeyStoreFileCertificateSource(type, new File(file), cName, cPassword);
        }
    }

    public static Proxy createProxyCapabilities()
    {
        final String proxyHost = Neodymium.configuration().getProxyHost() + ":" + Neodymium.configuration().getProxyPort();

        final Proxy webdriverProxy = new Proxy();
        webdriverProxy.setHttpProxy(proxyHost);
        webdriverProxy.setSslProxy(proxyHost);
        if (!StringUtils.isAllEmpty(Neodymium.configuration().getProxySocketUsername(),
                                    Neodymium.configuration().getProxySocketPassword())
            ||
            Neodymium.configuration().getProxySocketVersion() != null)
        {
            webdriverProxy.setSocksProxy(proxyHost);
            if (StringUtils.isNoneEmpty(Neodymium.configuration().getProxySocketUsername(),
                                        Neodymium.configuration().getProxySocketPassword()))
            {
                webdriverProxy.setSocksUsername(Neodymium.configuration().getProxySocketUsername());
                webdriverProxy.setSocksPassword(Neodymium.configuration().getProxySocketPassword());
            }
            if (Neodymium.configuration().getProxySocketVersion() != null)
            {
                webdriverProxy.setSocksVersion(4);
            }
        }

        webdriverProxy.setNoProxy(Neodymium.configuration().getProxyBypass());
        return webdriverProxy;
    }

    /**
     * Gets popular content types from the jdk content-types.properties file. In case the file is not found returns:
     * </br>
     * <em>text/plain;text/csv;application/zip;application/pdf;
     * application/octet-stream;application/msword;application/vnd.ms-excel;text/css;text/html</em>
     * 
     * @return popular content types
     */
    private static String popularContentTypes()
    {
        try
        {
            final List<String> popularContentTypes = IOUtils.readLines(BrowserConfigurationMapper.class.getResourceAsStream("/content-types.properties"),
                                                                       UTF_8);
            popularContentTypes.add("application/x-download");
            return String.join(";", popularContentTypes);
        }
        catch (final Exception e)
        {
            return "text/plain;text/csv;application/zip;application/pdf;application/octet-stream;" +
                   "application/msword;application/vnd.ms-excel;text/css;text/html";
        }
    }

    /**
     * Blink settings enabling desktop hover and fine-pointer CSS media queries
     * ({@code (hover: hover)}, {@code (pointer: fine)}) in headless desktop Chromium
     * sessions where Linux defaults otherwise report {@code hover: none}.
     */
    public static final String DESKTOP_HEADLESS_HOVER_BLINK_SETTINGS =
            "--blink-settings=primaryHoverType=2,availableHoverTypes=2,primaryPointerType=4,availablePointerTypes=4";

    /**
     * Chromium CLI flag disabling the OS sandbox in container/CI environments where user namespaces are restricted.
     */
    public static final String CHROMIUM_NO_SANDBOX_ARG = "--no-sandbox";

    /**
     * Chromium CLI flag avoiding {@code /dev/shm} exhaustion in containers with small default shared memory.
     */
    public static final String CHROMIUM_DISABLE_DEV_SHM_USAGE_ARG = "--disable-dev-shm-usage";

    private static final Path DOCKER_ENV_MARKER = Path.of("/.dockerenv");

    private static final Path CONTAINER_ENV_MARKER = Path.of("/run/.containerenv");

    /**
     * Applies {@code --headless} to Chromium options when {@code config.isHeadless()} is enabled
     * and no {@code --headless*} flag is already configured.
     *
     * @param options
     *            target Chrome or Edge options instance
     * @param config
     *            resolved Neodymium browser configuration (may be {@code null})
     * @param capabilities
     *            merged capabilities to inspect alongside {@code options} (may be {@code null})
     */
    public static void applyHeadlessArgument(
            final ChromiumOptions<?> options,
            final BrowserConfiguration config,
            final MutableCapabilities capabilities)
    {
        if (options == null || config == null || !config.isHeadless())
        {
            return;
        }
        final List<String> allArgs = collectChromiumArgs(config, options, capabilities);
        if (!hasArgPrefix(allArgs, "--headless"))
        {
            options.addArguments("--headless");
        }
    }

    /**
     * Applies container-safe headless Chromium flags ({@link #CHROMIUM_NO_SANDBOX_ARG} and
     * {@link #CHROMIUM_DISABLE_DEV_SHM_USAGE_ARG}) when running headless Chromium in a Linux CI/container
     * environment or when explicitly enabled via {@code browserprofile.global.containerSafeHeadless}.
     *
     * @param options
     *            target Chrome or Edge options instance
     * @param config
     *            resolved Neodymium browser configuration (may be {@code null})
     * @param capabilities
     *            merged capabilities to inspect alongside {@code options} (may be {@code null})
     */
    public static void applyContainerSafeHeadlessFlags(
            final ChromiumOptions<?> options,
            final BrowserConfiguration config,
            final MutableCapabilities capabilities)
    {
        applyContainerSafeHeadlessFlags(options, config, capabilities,
                                        resolveContainerSafeHeadlessOverride(config),
                                        isLinuxOs(),
                                        isCiOrContainerEnvironment(System.getenv(), DOCKER_ENV_MARKER, CONTAINER_ENV_MARKER));
    }

    static void applyContainerSafeHeadlessFlags(
            final ChromiumOptions<?> options,
            final BrowserConfiguration config,
            final MutableCapabilities capabilities,
            final Boolean explicitOverride,
            final boolean isLinux,
            final boolean isCiOrContainer)
    {
        if (options == null)
        {
            return;
        }

        final List<String> allArgs = collectChromiumArgs(config, options, capabilities);
        final boolean isHeadless = (config != null && config.isHeadless()) || hasArgPrefix(allArgs, "--headless");
        if (!isHeadless)
        {
            return;
        }

        final boolean shouldApply = explicitOverride != null
                ? explicitOverride.booleanValue()
                : (isLinux && isCiOrContainer);
        if (!shouldApply)
        {
            return;
        }

        final List<String> addedFlags = new ArrayList<>(2);
        if (!hasExactArg(allArgs, CHROMIUM_NO_SANDBOX_ARG))
        {
            options.addArguments(CHROMIUM_NO_SANDBOX_ARG);
            addedFlags.add(CHROMIUM_NO_SANDBOX_ARG);
        }
        if (!hasExactArg(allArgs, CHROMIUM_DISABLE_DEV_SHM_USAGE_ARG))
        {
            options.addArguments(CHROMIUM_DISABLE_DEV_SHM_USAGE_ARG);
            addedFlags.add(CHROMIUM_DISABLE_DEV_SHM_USAGE_ARG);
        }

        if (!addedFlags.isEmpty())
        {
            LOGGER.debug("Applied container-safe headless Chromium flags: {}", addedFlags);
        }
    }

    private static Boolean resolveContainerSafeHeadlessOverride(final BrowserConfiguration config)
    {
        return resolveContainerSafeHeadlessOverride(config, System.getProperties());
    }

    static Boolean resolveContainerSafeHeadlessOverride(final BrowserConfiguration config, final Properties systemProperties)
    {
        if (config != null && config.isContainerSafeHeadlessConfigured())
        {
            return config.getContainerSafeHeadless();
        }
        final String sysProp = systemProperties != null
                ? systemProperties.getProperty(MultibrowserConfiguration.BROWSER_GLOBAL_CONTAINER_SAFE_HEADLESS)
                : null;
        return BrowserConfigurationMapper.parseContainerSafeHeadless(sysProp);
    }

    private static boolean isLinuxOs()
    {
        final String osName = System.getProperty("os.name", "");
        return osName.toLowerCase(Locale.ROOT).contains("linux");
    }

    static boolean isCiOrContainerEnvironment(
            final Map<String, String> env,
            final Path dockerEnvMarker,
            final Path containerEnvMarker)
    {
        if (env != null)
        {
            if (isTruthyEnv(env.get("CI"))
                    || isTruthyEnv(env.get("GITHUB_ACTIONS"))
                    || isTruthyEnv(env.get("GITLAB_CI"))
                    || StringUtils.isNotBlank(env.get("JENKINS_URL"))
                    || StringUtils.isNotBlank(env.get("KUBERNETES_SERVICE_HOST")))
            {
                return true;
            }
        }
        return (dockerEnvMarker != null && Files.exists(dockerEnvMarker))
                || (containerEnvMarker != null && Files.exists(containerEnvMarker));
    }

    private static boolean isTruthyEnv(final String value)
    {
        if (StringUtils.isBlank(value))
        {
            return false;
        }
        final String normalized = value.trim().toLowerCase(Locale.ROOT);
        return !"false".equals(normalized) && !"0".equals(normalized);
    }

    /**
     * Applies {@link #DESKTOP_HEADLESS_HOVER_BLINK_SETTINGS} to headless desktop Chromium
     * options when mobile emulation is inactive and no explicit {@code --blink-settings}
     * flag is already configured.
     *
     * @param options      target Chrome or Edge options instance
     * @param config       resolved Neodymium browser configuration (may be {@code null})
     * @param capabilities merged capabilities to inspect alongside {@code options} (may be {@code null})
     */
    public static void applyDesktopHeadlessHoverSettings(
            final ChromiumOptions<?> options,
            final BrowserConfiguration config,
            final MutableCapabilities capabilities)
    {
        if (options == null)
        {
            return;
        }

        final List<String> allArgs = collectChromiumArgs(config, options, capabilities);
        final boolean isHeadless = (config != null && config.isHeadless()) || hasArgPrefix(allArgs, "--headless");
        if (!isHeadless)
        {
            return;
        }

        if (hasMobileEmulation(options) || hasMobileEmulation(capabilities))
        {
            return;
        }

        if (hasArgPrefix(allArgs, "--blink-settings"))
        {
            return;
        }

        options.addArguments(DESKTOP_HEADLESS_HOVER_BLINK_SETTINGS);
    }

    private static List<String> collectChromiumArgs(
            final BrowserConfiguration config,
            final MutableCapabilities options,
            final MutableCapabilities capabilities)
    {
        final List<String> args = new ArrayList<>();
        if (config != null && config.getArguments() != null)
        {
            args.addAll(config.getArguments());
        }
        args.addAll(extractChromiumArgs(options));
        args.addAll(extractChromiumArgs(capabilities));
        return args;
    }

    private static List<String> extractChromiumArgs(final MutableCapabilities capabilities)
    {
        if (capabilities == null)
        {
            return List.of();
        }
        final List<String> extracted = new ArrayList<>();
        final Map<String, Object> capMap = capabilities.asMap();
        for (final String optionKey : List.of("goog:chromeOptions", "ms:edgeOptions"))
        {
            final Object vendorObj = capMap.get(optionKey);
            if (vendorObj instanceof final Map<?, ?> vendorMap)
            {
                final Object rawArgs = vendorMap.get("args");
                if (rawArgs instanceof final List<?> argList)
                {
                    for (final Object arg : argList)
                    {
                        if (arg instanceof final String s)
                        {
                            extracted.add(s);
                        }
                    }
                }
            }
        }
        return extracted;
    }

    private static boolean hasMobileEmulation(final MutableCapabilities capabilities)
    {
        if (capabilities == null)
        {
            return false;
        }
        final Map<String, Object> capMap = capabilities.asMap();
        for (final String optionKey : List.of("goog:chromeOptions", "ms:edgeOptions"))
        {
            final Object vendorObj = capMap.get(optionKey);
            if (vendorObj instanceof final Map<?, ?> vendorMap && vendorMap.get("mobileEmulation") != null)
            {
                return true;
            }
        }
        return false;
    }

    private static boolean hasArgPrefix(final List<String> args, final String prefix)
    {
        final String lowerPrefix = prefix.toLowerCase(Locale.ROOT);
        for (final String arg : args)
        {
            if (arg != null && arg.trim().toLowerCase(Locale.ROOT).startsWith(lowerPrefix))
            {
                return true;
            }
        }
        return false;
    }

    private static boolean hasExactArg(final List<String> args, final String expected)
    {
        final String lowerExpected = expected.toLowerCase(Locale.ROOT);
        for (final String arg : args)
        {
            if (arg != null && arg.trim().toLowerCase(Locale.ROOT).equals(lowerExpected))
            {
                return true;
            }
        }
        return false;
    }
}
