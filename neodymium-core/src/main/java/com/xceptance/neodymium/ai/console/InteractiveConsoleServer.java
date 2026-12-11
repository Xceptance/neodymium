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
package com.xceptance.neodymium.ai.console;

import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.neodymium.ai.config.AiConfiguration;
import org.yaml.snakeyaml.Yaml;

import com.codeborne.selenide.SelenideConfig;
import com.codeborne.selenide.SelenideDriver;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.neodymium.util.Neodymium;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.edge.EdgeOptions;

/**
 * Lightweight standalone HTTP server for the Interactive Console.
 * <p>
 * This wrapper is used when tests are executed with {@code neodymium.ai.interactive=true} but without the Neodymium
 * Aura Manager. It starts a minimal {@link HttpServer} and wires in the provided {@link InteractiveConsoleEngine}'s
 * HTTP handlers.
 * </p>
 * <p>
 * When the Aura Manager is active (detected via the {@code aura.manager} JVM property), this class should <em>not</em>
 * be instantiated. Instead, the engine's handlers are registered directly on the Aura Manager's existing server.
 * </p>
 * <h2>Endpoints served</h2>
 * <ul>
 * <li>{@code GET /} — serves the {@code interactive_console.html} UI template</li>
 * <li>{@code GET /api/console/events} — SSE stream (delegated to engine)</li>
 * <li>{@code POST /api/console/action} — action receiver (delegated to engine)</li>
 * </ul>
 *
 * @author AI-generated: Claude Sonnet 4.5
 * @author Xceptance GmbH 2026
 */
public final class InteractiveConsoleServer
{
    private static final Logger LOG = LoggerFactory.getLogger(InteractiveConsoleServer.class);

    /** Classpath location of the HTML template served at {@code GET /}. */
    private static final String HTML_RESOURCE = "com/xceptance/neodymium/ai/console/interactive_console.html";

    /** Default starting port; the server will scan upwards for a free port. */
    private static final int DEFAULT_START_PORT = 18090;

    private final HttpServer server;

    private final InteractiveConsoleEngine engine;

    private final int port;

    private final AtomicReference<SelenideDriver> consoleDriver = new AtomicReference<>();

    private final AtomicBoolean stopped = new AtomicBoolean(false);

    /**
     * Creates and starts the standalone server, binding it to the first free port at or above
     * {@link #DEFAULT_START_PORT} on all network interfaces ({@code 0.0.0.0}).
     *
     * @param engine
     *            the {@link InteractiveConsoleEngine} whose handlers will be registered
     * @throws IOException
     *             if no free port can be found or the server cannot start
     */
    public InteractiveConsoleServer(final InteractiveConsoleEngine engine) throws IOException
    {
        this.engine = engine;
        this.server = createServer(engine);
        this.port = this.server.getAddress().getPort();
    }

    /**
     * Returns the URL at which the Interactive Console can be opened in a browser. The URL uses {@code localhost} for
     * display purposes; the server is actually bound to all interfaces, so it is also reachable via the host's LAN IP.
     *
     * @return the local URL, e.g. {@code http://localhost:18090}
     */
    public String getLocalUrl()
    {
        return "http://localhost:" + this.port;
    }

    public String getLanUrl()
    {
        return "http://" + (engine != null ? engine.getLanIp() : "localhost") + ":" + this.port;
    }

    public void openBrowser()
    {
        if (this.stopped.get())
        {
            return;
        }

        final String url = getLocalUrl();
        LOG.info("========================================================================");
        LOG.info("  Interactive Console: {}", url);
        LOG.info("  (Also accessible on your local network via your machine's IP)");
        LOG.info("========================================================================");

        if (openBrowserViaSelenide(url) || this.stopped.get())
        {
            return;
        }
        // Fallback if selnide failed.

        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE))
        {
            try
            {
                Desktop.getDesktop().browse(new URI(url));
                return;
            }
            catch (final Exception e)
            {
                LOG.warn("Could not open browser via Desktop.browse: {}. Trying OS fallback.", e.getMessage());
            }
        }

        try
        {
            final String os = System.getProperty("os.name", "").toLowerCase();
            if (os.contains("win"))
            {
                Runtime.getRuntime().exec(new String[] { "cmd.exe", "/c", "start", url });
            }
            else if (os.contains("mac"))
            {
                Runtime.getRuntime().exec(new String[] { "open", url });
            }
            else
            {
                Runtime.getRuntime().exec(new String[] { "xdg-open", url });
            }
        }
        catch (final Exception e)
        {
            LOG.warn("Could not open browser automatically. Please open manually: {}", url);
        }
    }

    /**
     * Launches the standalone interactive console browser via Selenide, ensuring any partially started driver is
     * closed if navigation fails or if {@link #stop()} was invoked concurrently.
     *
     * @param url
     *            the interactive console URL to open
     * @return {@code true} if the console browser opened and remained active; {@code false} otherwise
     */
    boolean openBrowserViaSelenide(final String url)
    {
        if (this.stopped.get())
        {
            return false;
        }

        SelenideDriver candidateDriver = null;
        try
        {
            final SelenideConfig config = createConsoleConfig(Neodymium.getBrowserName(), url);
            candidateDriver = new SelenideDriver(config);
            candidateDriver.open(url);
            final SelenideDriver previous = this.consoleDriver.getAndSet(candidateDriver);
            if (previous != null && previous != candidateDriver)
            {
                closeDriverSafely(previous);
            }
            if (this.stopped.get())
            {
                closeDriverSafely(this.consoleDriver.getAndSet(null));
                return false;
            }
            return true;
        }
        catch (final Exception e)
        {
            closeDriverSafely(candidateDriver);
            LOG.warn("Could not open browser via Selenide: {}. Falling back to Desktop.", e.getMessage());
            return false;
        }
    }

    /**
     * Normalizes a Neodymium browser name to a Selenide-compatible browser identifier for the standalone console.
     *
     * @param rawBrowserName
     *            the configured Neodymium browser name (may be {@code null} or blank)
     * @return the normalized Selenide browser identifier (defaults to {@code "chrome"})
     */
    static String normalizeConsoleBrowserName(final String rawBrowserName)
    {
        if (rawBrowserName == null || rawBrowserName.trim().isEmpty())
        {
            return "chrome";
        }
        final String trimmed = rawBrowserName.trim();
        final String lower = trimmed.toLowerCase(Locale.ROOT);
        if ("microsoftedge".equals(lower) || "msedge".equals(lower))
        {
            return "edge";
        }
        return trimmed;
    }

    /**
     * Builds the Selenide configuration used to launch the standalone interactive console browser window,
     * isolated from global {@code selenide.holdBrowserOpen}, {@code selenide.remote}, and
     * {@code selenide.proxyEnabled} settings.
     *
     * @param rawBrowserName
     *            the configured Neodymium browser name (may be {@code null} or blank)
     * @param url
     *            the interactive console URL to open
     * @return the configured {@link SelenideConfig}
     */
    static SelenideConfig createConsoleConfig(final String rawBrowserName, final String url)
    {
        final SelenideConfig config = new SelenideConfig();
        final String browser = normalizeConsoleBrowserName(rawBrowserName);
        config.browser(browser);
        config.headless(false); // force non-headless
        config.holdBrowserOpen(false);
        config.remote(null);
        config.proxyEnabled(false);

        final String lower = browser.toLowerCase(Locale.ROOT);
        if (lower.contains("chrome"))
        {
            final ChromeOptions options = new ChromeOptions();
            options.addArguments("--app=" + url);
            config.browserCapabilities(options);
        }
        else if ("edge".equals(lower))
        {
            final EdgeOptions options = new EdgeOptions();
            options.addArguments("--app=" + url);
            config.browserCapabilities(options);
        }
        return config;
    }

    /**
     * Stops the HTTP server gracefully and closes the interactive console browser if running.
     */
    public void stop()
    {
        final boolean firstStop = this.stopped.compareAndSet(false, true);
        closeDriverSafely(this.consoleDriver.getAndSet(null));
        if (firstStop)
        {
            this.server.stop(0);
            LOG.info("[InteractiveConsoleServer] Stopped.");
        }
    }

    private static void closeDriverSafely(final SelenideDriver driver)
    {
        if (driver == null)
        {
            return;
        }
        try
        {
            final WebDriver activeWebDriver = driver.hasWebDriverStarted() ? driver.getWebDriver() : null;
            driver.close();
            if (driver.hasWebDriverStarted())
            {
                driver.getWebDriver().quit();
            }
            else if (activeWebDriver != null && driver.config().holdBrowserOpen())
            {
                activeWebDriver.quit();
            }
        }
        catch (final Exception e)
        {
            LOG.warn("[InteractiveConsoleServer] Could not close console browser driver: {}", e.getMessage());
        }
    }

    /**
     * Retrieves the socket address this server is bound to.
     *
     * @return the bound socket address
     */
    public InetSocketAddress getAddress()
    {
        return this.server.getAddress();
    }

    /**
     * Retrieves the local port this server is listening on.
     *
     * @return the port number
     */
    public int getPort()
    {
        return this.port;
    }

    // -------------------------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------------------------

    /**
     * Allocates an {@link HttpServer} on the first available port starting at {@link #DEFAULT_START_PORT} and registers
     * all required context handlers.
     *
     * @param engine
     *            the engine to wire in
     * @return a started server
     * @throws IOException
     *             if all 100 candidate ports are occupied
     */
    private HttpServer createServer(final InteractiveConsoleEngine engine) throws IOException
    {
        HttpServer httpServer = null;
        int port = DEFAULT_START_PORT;
        final String bindHost = AiConfiguration.getInstance().getProperty("neodymium.ai.console.bindAddress", "127.0.0.1");
        while (port < DEFAULT_START_PORT + 100)
        {
            try
            {
                httpServer = HttpServer.create(new InetSocketAddress(bindHost, port), 0);
                break;
            }
            catch (final IOException e)
            {
                port++;
            }
        }

        if (httpServer == null)
        {
            throw new IOException("Could not find a free port for the Interactive Console starting at " + DEFAULT_START_PORT);
        }

        // Wire engine handlers
        httpServer.createContext("/api/console/events", engine.createSseHandler());
        httpServer.createContext("/api/console/action", engine.createActionHandler());
        httpServer.createContext("/api/console/screenshot", new ScreenshotFileHandler());
        httpServer.createContext("/api/stop", new StopHandler(this::stop));

        // Serve the HTML template and static assets at the root
        httpServer.createContext("/", new StaticResourceHandler());

        httpServer.setExecutor(Executors.newCachedThreadPool(runnable -> {
            final Thread t = new Thread(runnable, "InteractiveConsole-HTTP");
            t.setDaemon(true);
            return t;
        }));
        httpServer.start();

        LOG.info("[InteractiveConsoleServer] Started on port {}", port);
        return httpServer;
    }

    // -------------------------------------------------------------------------
    // Inner handlers
    // -------------------------------------------------------------------------

    static void applyCorsHeaders(final HttpExchange exchange, final String allowedMethods)
    {
        final String origin = exchange.getRequestHeaders().getFirst("Origin");
        if (origin != null && isLocalhostOrigin(origin))
        {
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", origin);
            exchange.getResponseHeaders().set("Vary", "Origin");
        }
        exchange.getResponseHeaders().set("Access-Control-Allow-Methods", allowedMethods);
        exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type");
    }

    static boolean isLocalhostOrigin(final String origin)
    {
        if (origin == null)
        {
            return false;
        }
        if ("null".equalsIgnoreCase(origin))
        {
            return true;
        }
        return origin.startsWith("http://localhost:")
            || origin.startsWith("https://localhost:")
            || origin.startsWith("http://127.0.0.1:")
            || origin.startsWith("https://127.0.0.1:")
            || "http://localhost".equalsIgnoreCase(origin)
            || "http://127.0.0.1".equalsIgnoreCase(origin);
    }

    /**
     * Stop handler that terminates the local execution process.
     */
    private static final class StopHandler implements HttpHandler
    {
        private final Runnable stopAction;

        StopHandler(final Runnable stopAction)
        {
            this.stopAction = stopAction;
        }

        @Override
        public void handle(final HttpExchange exchange) throws IOException
        {
            applyCorsHeaders(exchange, "POST, OPTIONS");

            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod()))
            {
                exchange.sendResponseHeaders(204, -1);
                return;
            }

            if ("POST".equalsIgnoreCase(exchange.getRequestMethod()))
            {
                LOG.info("[InteractiveConsoleServer] User requested to stop active execution via /api/stop");
                final byte[] response = "{\"success\":true}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
                exchange.sendResponseHeaders(200, response.length);
                try (final OutputStream os = exchange.getResponseBody())
                {
                    os.write(response);
                }

                new Thread(() -> {
                    try
                    {
                        Thread.sleep(500);
                    }
                    catch (final InterruptedException e)
                    {
                        Thread.currentThread().interrupt();
                    }
                    if (this.stopAction != null)
                    {
                        try
                        {
                            this.stopAction.run();
                        }
                        catch (final Exception e)
                        {
                            LOG.warn("[InteractiveConsoleServer] Failed to stop server cleanly on /api/stop: {}", e.getMessage());
                        }
                    }
                    System.exit(0);
                }).start();
            }
            else
            {
                exchange.sendResponseHeaders(405, -1);
            }
        }
    }

    /**
     * Serves the static resources from the classpath.
     */
    private static final class StaticResourceHandler implements com.sun.net.httpserver.HttpHandler
    {
        @Override
        public void handle(final HttpExchange exchange) throws IOException
        {
            final String path = exchange.getRequestURI().getPath();

            String resourcePath;
            String contentType;

            if ("/".equals(path) || "/index.html".equals(path))
            {
                resourcePath = HTML_RESOURCE;
                contentType = "text/html; charset=UTF-8";
            }
            else if ("/interactive_console.css".equals(path))
            {
                resourcePath = "com/xceptance/neodymium/ai/console/interactive_console.css";
                contentType = "text/css; charset=UTF-8";
            }
            else if ("/interactive_console.js".equals(path))
            {
                resourcePath = "com/xceptance/neodymium/ai/console/interactive_console.js";
                contentType = "application/javascript; charset=UTF-8";
            }
            else if ("/material-symbols.css".equals(path))
            {
                resourcePath = "com/xceptance/neodymium/ai/console/material-symbols.css";
                contentType = "text/css; charset=UTF-8";
            }
            else if ("/material-symbols-outlined.woff2".equals(path))
            {
                resourcePath = "com/xceptance/neodymium/ai/console/material-symbols-outlined.woff2";
                contentType = "font/woff2";
            }
            else
            {
                final byte[] msg = "Not Found".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(404, msg.length);
                try (final OutputStream out = exchange.getResponseBody())
                {
                    out.write(msg);
                }

                return;
            }

            try (final InputStream is = InteractiveConsoleServer.class.getClassLoader()
                                                                      .getResourceAsStream(resourcePath))
            {
                if (is == null)
                {
                    final byte[] msg = ("Resource not found on classpath: " + resourcePath)
                                                                                           .getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(500, msg.length);
                    try (final OutputStream out = exchange.getResponseBody())
                    {
                        out.write(msg);
                    }
                    return;
                }

                final byte[] bytes = is.readAllBytes();
                exchange.getResponseHeaders().set("Content-Type", contentType);
                exchange.sendResponseHeaders(200, bytes.length);

                try (final OutputStream out = exchange.getResponseBody())
                {
                    out.write(bytes);
                }

            }
        }
    }

    // -------------------------------------------------------------------------
    // Static JSON file handler
    // -------------------------------------------------------------------------

    static class ScreenshotFileHandler implements com.sun.net.httpserver.HttpHandler
    {
        @Override
        public void handle(final HttpExchange exchange) throws IOException
        {
            applyCorsHeaders(exchange, "GET, OPTIONS");
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod()))
            {
                exchange.sendResponseHeaders(204, -1);
                return;
            }

            final String query = exchange.getRequestURI().getQuery();
            if (query != null)
            {
                String fileName = null;
                for (final String param : query.split("&"))
                {
                    final String[] pair = param.split("=");
                    if (pair.length > 1 && "file".equals(pair[0]))
                    {
                        fileName = pair[1];
                        break;
                    }
                }

                if (fileName != null)
                {
                    if (fileName.contains("/") || fileName.contains("\\") || fileName.contains(".."))
                    {
                        exchange.sendResponseHeaders(403, -1);
                        return;
                    }
                    final String screenshotsDir = AiConfiguration.getInstance().getProperty("neodymium.ai.console.screenshotsDir", "target/aura-sandbox/ai-console-screenshots");
                    final Path file = Paths.get(screenshotsDir, fileName);
                    if (Files.exists(file))
                    {
                        exchange.getResponseHeaders().set("Content-Type", "image/png");
                        final byte[] bytes = Files.readAllBytes(file);
                        exchange.sendResponseHeaders(200, bytes.length);
                        try (final OutputStream os = exchange.getResponseBody())
                        {
                            os.write(bytes);
                        }
                        return;
                    }
                }
            }
            exchange.sendResponseHeaders(404, -1);
        }
    }

    /**
     * Serves a single static JSON file from disk at {@code GET /run_data.json}. This allows the browser to fetch the
     * run data even when no live engine is attached.
     */
    private static final class StaticJsonHandler implements com.sun.net.httpserver.HttpHandler
    {
        private final Path jsonPath;

        StaticJsonHandler(final Path jsonPath)
        {
            this.jsonPath = jsonPath;
        }

        @Override
        public void handle(final HttpExchange exchange) throws IOException
        {
            applyCorsHeaders(exchange, "GET, OPTIONS");
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
            final byte[] bytes = Files.readAllBytes(this.jsonPath);
            exchange.sendResponseHeaders(200, bytes.length);
            try (final OutputStream out = exchange.getResponseBody())
            {
                out.write(bytes);
            }
        }
    }

    /**
     * Serves the default {@code run_example.json} from the classpath at {@code GET /run_data.json} when no external
     * file path is provided in standalone mode.
     */
    private static final class ClasspathJsonHandler implements com.sun.net.httpserver.HttpHandler
    {
        private static final String JSON_RESOURCE = "com/xceptance/neodymium/ai/console/run_example.json";

        @Override
        public void handle(final HttpExchange exchange) throws IOException
        {
            applyCorsHeaders(exchange, "GET, OPTIONS");
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
            try (final InputStream is = InteractiveConsoleServer.class.getClassLoader()
                                                                      .getResourceAsStream(JSON_RESOURCE))
            {
                if (is == null)
                {
                    final byte[] msg = ("Resource not found on classpath: " + JSON_RESOURCE)
                                                                                            .getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(500, msg.length);
                    try (final OutputStream out = exchange.getResponseBody())
                    {
                        out.write(msg);
                    }
                    return;
                }

                final byte[] bytes = is.readAllBytes();
                exchange.sendResponseHeaders(200, bytes.length);
                try (final OutputStream out = exchange.getResponseBody())
                {
                    out.write(bytes);
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Standalone entry point
    // -------------------------------------------------------------------------

    /**
     * Starts the Interactive Console in read-only static mode, serving a given run JSON file. Useful for reviewing a
     * completed or in-progress test result without running a full test.
     * <p>
     * Usage:
     * </p>
     * 
     * <pre>
     *   java -cp ... InteractiveConsoleServer [path/to/run.json] [path/to/test.yaml]
     * </pre>
     * <p>
     * If no argument is given, it looks for {@code run_example.json} on the classpath.
     * </p>
     *
     * @param args
     *            optional: path to the run JSON file and optionally test YAML file
     */
    public static void main(final String[] args)
    {
        try
        {
            // Load execution database JSON
            String jsonContent = null;
            String runId = "static-view";

            if (args.length > 0)
            {
                final Path jsonPath = Paths.get(args[0]).toAbsolutePath();
                if (!Files.exists(jsonPath))
                {
                    System.err.println("JSON file not found: " + jsonPath);
                    System.exit(1);
                }
                jsonContent = new String(Files.readAllBytes(jsonPath), StandardCharsets.UTF_8);
            }
            else
            {
                try (final InputStream is = InteractiveConsoleServer.class.getClassLoader()
                                                                          .getResourceAsStream(ClasspathJsonHandler.JSON_RESOURCE))
                {
                    if (is != null)
                    {
                        jsonContent = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                    }
                }
            }

            // Extract correct runId from JSON if available to avoid UI warning
            if (jsonContent != null)
            {
                try
                {
                    final JsonObject parsed = JsonParser.parseString(jsonContent).getAsJsonObject();
                    if (parsed.has("runId"))
                    {
                        runId = parsed.get("runId").getAsString();
                    }
                }
                catch (final Exception e)
                {
                    LOG.warn("Failed to parse runId from JSON database: {}", e.getMessage());
                }
            }

            final InteractiveConsoleEngine engine = new InteractiveConsoleEngine(runId);
            final InteractiveConsoleServer srv = new InteractiveConsoleServer(engine);

            // Register handlers
            if (args.length > 0)
            {
                final Path jsonPath = Paths.get(args[0]).toAbsolutePath();
                srv.server.createContext("/run_data.json", new StaticJsonHandler(jsonPath));
                LOG.info("[InteractiveConsoleServer] Serving run data from: {}", jsonPath);
            }
            else
            {
                srv.server.createContext("/run_data.json", new ClasspathJsonHandler());
                LOG.info("[InteractiveConsoleServer] Serving default run data from classpath resource: {}",
                         ClasspathJsonHandler.JSON_RESOURCE);
            }

            // Load test YAML definition
            String yamlContent = null;
            if (args.length > 1)
            {
                final Path yamlPath = Paths.get(args[1]).toAbsolutePath();
                if (Files.exists(yamlPath))
                {
                    yamlContent = new String(Files.readAllBytes(yamlPath), StandardCharsets.UTF_8);
                }
            }
            else
            {
                final String yamlResource = "com/xceptance/neodymium/ai/console/run_example.yaml";
                try (final InputStream is = InteractiveConsoleServer.class.getClassLoader()
                                                                          .getResourceAsStream(yamlResource))
                {
                    if (is != null)
                    {
                        yamlContent = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                    }
                }
            }

            // Start simulation loop combining YAML definition & JSON metrics
            if (jsonContent != null && yamlContent != null)
            {
                final String simJson = jsonContent;
                final String simYaml = yamlContent;
                final Thread simThread = new Thread(() -> runSimulation(engine, simYaml, simJson), "Console-Simulation");
                simThread.setDaemon(true);
                simThread.start();
            }
            else if (jsonContent != null)
            {
                // Fallback to json-only simulation if YAML is missing
                final String simJson = jsonContent;
                final Thread simThread = new Thread(() -> runSimulation(engine, simJson), "Console-Simulation");
                simThread.setDaemon(true);
                simThread.start();
            }

            srv.openBrowser();
            LOG.info("[InteractiveConsoleServer] Open your browser at: {}", srv.getLocalUrl());
            LOG.info("[InteractiveConsoleServer] Press Ctrl+C to stop.");

            // Keep running until killed
            Thread.currentThread().join();
        }
        catch (final Exception e)
        {
            LOG.error("[InteractiveConsoleServer] Fatal error: {}", e.getMessage(), e);
            System.exit(1);
        }
    }

    /**
     * Simulation using JSON only (fallback).
     */
    private static void runSimulation(final InteractiveConsoleEngine engine, final String jsonContent)
    {
        try
        {
            final JsonObject template = JsonParser.parseString(jsonContent).getAsJsonObject();
            runSimulationInternal(engine, template, template);
        }
        catch (final Exception e)
        {
            LOG.error("[Simulation] Error in json simulation: {}", e.getMessage(), e);
        }
    }

    /**
     * Simulation combining YAML structure and JSON mock execution results.
     */
    public static void runSimulation(final InteractiveConsoleEngine engine, final File yamlFile,
                              final String jsonContent)
    {
        try
        {
            final String yamlContent = Files.readString(yamlFile.toPath());
            final Yaml yaml = new Yaml();
            final Object yamlData = yaml.load(yamlContent);
            final String yamlJson = new Gson().toJson(yamlData);

            final JsonObject yamlObj = JsonParser.parseString(yamlJson).getAsJsonObject();
            final JsonObject jsonDatabase = (jsonContent != null && !jsonContent.trim().isEmpty())
                                                                                                    ? JsonParser.parseString(jsonContent)
                                                                                                                .getAsJsonObject()
                                                                                                    : new JsonObject();

            // Build the dynamic active state from YAML
            final JsonObject activeState = new JsonObject();
            activeState.addProperty("playbookFile", yamlFile.getAbsolutePath());
            if (jsonDatabase.has("runId"))
            {
                activeState.addProperty("runId", jsonDatabase.get("runId").getAsString());
            }
            else
            {
                activeState.addProperty("runId", engine.getRunId());
            }

            parseYamlToSteps(yamlObj, activeState);

            runSimulationInternal(engine, activeState, jsonDatabase);
        }
        catch (final Exception e)
        {
            LOG.error("[Simulation] Error starting yaml+json simulation: {}", e.getMessage(), e);
        }
    }

    /**
     * Simulation combining YAML structure and JSON mock execution results.
     */
    public static void runSimulation(final InteractiveConsoleEngine engine, final String yamlContent,
                              final String jsonContent)
    {
        try
        {
            final Yaml yaml = new Yaml();
            final Object yamlData = yaml.load(yamlContent);
            final String yamlJson = new Gson().toJson(yamlData);

            final JsonObject yamlObj = JsonParser.parseString(yamlJson).getAsJsonObject();
            final JsonObject jsonDatabase = (jsonContent != null && !jsonContent.trim().isEmpty())
                                                                                                    ? JsonParser.parseString(jsonContent)
                                                                                                                .getAsJsonObject()
                                                                                                    : new JsonObject();

            // Build the dynamic active state from YAML
            final JsonObject activeState = new JsonObject();
            if (jsonDatabase.has("runId"))
            {
                activeState.addProperty("runId", jsonDatabase.get("runId").getAsString());
            }
            else
            {
                activeState.addProperty("runId", engine.getRunId());
            }

            parseYamlToSteps(yamlObj, activeState);

            if (jsonDatabase.has("dataBindings") && jsonDatabase.get("dataBindings").isJsonObject())
            {
                final JsonObject activeBindings = activeState.has("dataBindings") ? activeState.getAsJsonObject("dataBindings") : new JsonObject();
                final JsonObject jsonBindings = jsonDatabase.getAsJsonObject("dataBindings");
                for (final Map.Entry<String, JsonElement> entry : jsonBindings.entrySet())
                {
                    if (!activeBindings.has(entry.getKey()))
                    {
                        activeBindings.add(entry.getKey(), entry.getValue());
                    }
                }
                activeState.add("dataBindings", activeBindings);
            }

            runSimulationInternal(engine, activeState, jsonDatabase);
        }
        catch (final Exception e)
        {
            LOG.error("[Simulation] Error starting yaml+json simulation: {}", e.getMessage(), e);
        }
    }

    private static void parseYamlToSteps(final JsonObject yamlObj, final JsonObject activeState)
    {
        final JsonObject blocks = new JsonObject();
        final JsonArray beforeArray = new JsonArray();
        final JsonArray stepsArray = new JsonArray();
        final JsonArray afterArray = new JsonArray();

        blocks.add("before", beforeArray);
        blocks.add("steps", stepsArray);
        blocks.add("after", afterArray);

        activeState.add("blocks", blocks);

        // Parse dataset metadata from first data entry
        JsonObject dataEntry = null;
        if (yamlObj.has("data"))
        {
            final JsonArray dataArray = yamlObj.getAsJsonArray("data");
            if (dataArray.size() > 0)
            {
                dataEntry = dataArray.get(0).getAsJsonObject();
                if (dataEntry.has("testId"))
                {
                    activeState.add("testId", dataEntry.get("testId"));
                }

                final JsonObject bindings = new JsonObject();
                for (final Map.Entry<String, JsonElement> entry : dataEntry.entrySet())
                {
                    bindings.add(entry.getKey(), entry.getValue());
                }
                activeState.add("dataBindings", bindings);
                activeState.add("localDataBindings", bindings.deepCopy());
            }
        }

        // Add JUnit5 tags
        final JsonArray junitTags = new JsonArray();
        junitTags.add("@AiValidated");
        junitTags.add("@Regression");
        junitTags.add("@CheckoutTest");
        activeState.add("junitTags", junitTags);

        // Populate source info for the "Test Info" panel
        activeState.addProperty("testFile", "com.xceptance.neodymium.tests.CheckoutFlowTest");
        if (!activeState.has("playbookFile"))
        {
            activeState.addProperty("playbookFile", "src/test/resources/checkout/checkout-flow.yaml");
        }
        activeState.addProperty("playbookRecordingFile", "src/test/resources/checkout/checkout-flow.json");

        // Parse lifecycle blocks passing dataEntry down to resolve placeholders
        final JsonElement beforeObj = yamlObj.has("before") ? yamlObj.get("before") : (dataEntry != null ? dataEntry.get("before") : null);
        final JsonElement stepsObj = yamlObj.has("steps") ? yamlObj.get("steps") : (dataEntry != null ? dataEntry.get("steps") : null);
        final JsonElement afterObj = yamlObj.has("after") ? yamlObj.get("after") : (dataEntry != null ? dataEntry.get("after") : null);

        parseYamlBlock(beforeObj, beforeArray, "before", 0, dataEntry, new ArrayList<>());
        parseYamlBlock(stepsObj, stepsArray, "steps", 0, dataEntry, new ArrayList<>());
        parseYamlBlock(afterObj, afterArray, "after", 0, dataEntry, new ArrayList<>());
    }

    private static String resolvePlaceholders(final String instruction, final JsonObject dataEntry)
    {
        if (instruction == null || dataEntry == null)
        {
            return instruction;
        }

        String resolved = instruction;
        for (final Map.Entry<String, JsonElement> entry : dataEntry.entrySet())
        {
            final String placeholder = "${" + entry.getKey() + "}";
            if (resolved.contains(placeholder) && entry.getValue().isJsonPrimitive())
            {
                resolved = resolved.replace(placeholder, entry.getValue().getAsString());
            }
        }
        return resolved;
    }

    private static void parseYamlBlock(
                                       final JsonElement blockObj,
                                       final JsonArray targetArray,
                                       final String blockName,
                                       final int initialIncludeLevel,
                                       final JsonObject dataEntry,
                                       final List<String> includeChain)
    {
        if (blockObj == null)
        {
            return;
        }

        if (blockObj.isJsonArray())
        {
            for (final JsonElement item : blockObj.getAsJsonArray())
            {
                processStepItem(item, targetArray, blockName, initialIncludeLevel, dataEntry, includeChain);
            }
        }
        else if (blockObj.isJsonPrimitive() && blockObj.getAsJsonPrimitive().isString())
        {
            final String stepsStr = blockObj.getAsString();
            final String[] lines = stepsStr.split("\\r?\\n");
            for (final String line : lines)
            {
                final String trimmed = line.trim();
                if (trimmed.isEmpty())
                {
                    continue;
                }

                final JsonObject item = new JsonObject();
                item.addProperty("instruction", trimmed);
                processStepItem(item, targetArray, blockName, initialIncludeLevel, dataEntry, includeChain);
            }
        }
    }

    private static void processStepItem(
                                        final JsonElement item,
                                        final JsonArray targetArray,
                                        final String blockName,
                                        final int includeLevel,
                                        final JsonObject dataEntry,
                                        final List<String> includeChain)
    {
        if (item.isJsonObject())
        {
            final JsonObject obj = item.getAsJsonObject();
            if (obj.has("_include"))
            {
                final String includeFile = obj.get("_include").getAsString();
                final List<String> nextChain = new ArrayList<>(includeChain);
                nextChain.add(includeFile);
                resolveInclude(includeFile, targetArray, blockName, includeLevel + 1, dataEntry, nextChain);
            }
            else if (obj.has("instruction"))
            {
                final String raw = obj.get("instruction").getAsString().trim();
                if (raw.startsWith("_include:"))
                {
                    final String includeFile = raw.substring(9).trim();
                    final List<String> nextChain = new ArrayList<>(includeChain);
                    nextChain.add(includeFile);
                    resolveInclude(includeFile, targetArray, blockName, includeLevel + 1, dataEntry, nextChain);
                }
                else
                {
                    obj.addProperty("instruction", raw);
                    obj.addProperty("includeLevel", includeLevel);
                    if (!obj.has("source"))
                    {
                        obj.addProperty("source", "playbook");
                    }
                    final JsonArray chainArr = new JsonArray();
                    for (final String s : includeChain)
                    {
                        chainArr.add(s);
                    }
                    obj.add("includeChain", chainArr);
                    targetArray.add(obj);
                }
            }
        }
        else if (item.isJsonPrimitive() && item.getAsJsonPrimitive().isString())
        {
            final String str = item.getAsString().trim();
            if (str.startsWith("_include:"))
            {
                final String includeFile = str.substring(9).trim();
                final List<String> nextChain = new ArrayList<>(includeChain);
                nextChain.add(includeFile);
                resolveInclude(includeFile, targetArray, blockName, includeLevel + 1, dataEntry, nextChain);
            }
            else
            {
                final JsonObject step = new JsonObject();
                step.addProperty("instruction", str);
                step.addProperty("source", "playbook");
                step.addProperty("includeLevel", includeLevel);
                final JsonArray chainArr = new JsonArray();
                for (final String s : includeChain)
                {
                    chainArr.add(s);
                }
                step.add("includeChain", chainArr);
                targetArray.add(step);
            }
        }
    }

    private static void resolveInclude(
                                       final String includeFile,
                                       final JsonArray targetArray,
                                       final String blockName,
                                       final int includeLevel,
                                       final JsonObject dataEntry,
                                       final List<String> includeChain)
    {
        final String resourcePath = "com/xceptance/neodymium/ai/console/" + includeFile;
        try (final InputStream is = InteractiveConsoleServer.class.getClassLoader().getResourceAsStream(resourcePath))
        {
            if (is != null)
            {
                final String content = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                final Yaml yaml = new Yaml();
                final Object loaded = yaml.load(content);
                final String jsonStr = new Gson().toJson(loaded);
                final JsonObject parsed = JsonParser.parseString(jsonStr).getAsJsonObject();

                if (parsed.has("steps"))
                {
                    parseYamlBlock(parsed.get("steps"), targetArray, blockName, includeLevel, dataEntry, includeChain);
                }
                else
                {
                    parseYamlBlock(parsed, targetArray, blockName, includeLevel, dataEntry, includeChain);
                }
            }
            else
            {
                LOG.error("Include file not found on classpath: {}", resourcePath);
            }
        }
        catch (final Exception e)
        {
            LOG.error("Failed to parse include file: {}", includeFile, e);
        }
    }

    private static void runSimulationInternal(
                                              final InteractiveConsoleEngine engine,
                                              final JsonObject stateToDrive,
                                              final JsonObject database)
    {
        try
        {
            final Gson gson = new Gson();
            final JsonObject activeState = stateToDrive.deepCopy();
            final List<JsonObject> allSteps = new ArrayList<>();

            // Rebuild/clean blocks structures
            ensureBlocksExist(activeState);
            final JsonObject blocks = activeState.getAsJsonObject("blocks");

            prepareStepsBlock(blocks.getAsJsonArray("before"), allSteps);
            prepareStepsBlock(blocks.getAsJsonArray("steps"), allSteps);
            prepareStepsBlock(blocks.getAsJsonArray("after"), allSteps);

            // Assign sequential indices to the activeState blocks
            int seqIdx = 0;
            for (final JsonObject step : allSteps)
            {
                step.addProperty("index", seqIdx++);
            }

            int stepIndex = 0;
            while (stepIndex >= 0 && stepIndex < allSteps.size())
            {
                final JsonObject step = allSteps.get(stepIndex);
                final int originalIndex = step.get("index").getAsInt();

                // Mark current step as running (thinking state)
                step.addProperty("status", "running");
                step.remove("actions");
                step.remove("reasoning");
                activeState.addProperty("reasoning", "AI is thinking...");
                activeState.addProperty("reasoningFailed", false);

                // Reset subsequent steps to pending
                for (int i = stepIndex + 1; i < allSteps.size(); i++)
                {
                    allSteps.get(i).addProperty("status", "pending");
                    allSteps.get(i).remove("errorMessage");
                    allSteps.get(i).remove("actions");
                    allSteps.get(i).remove("screenshot");
                    allSteps.get(i).remove("durationMs");
                    allSteps.get(i).remove("reasoning");
                }

                engine.pushState(gson.toJson(activeState));

                // Retrieve template step to check for playbook source / fail status
                final JsonObject templateStep = findTemplateStep(database, originalIndex);
                boolean isPlaybook = false;
                boolean isFailed = false;
                if (templateStep != null)
                {
                    if (templateStep.has("source") && "playbook".equals(templateStep.get("source").getAsString()))
                    {
                        isPlaybook = true;
                    }
                    if (templateStep.has("status") && "failed".equals(templateStep.get("status").getAsString()))
                    {
                        isFailed = true;
                    }
                }
                else
                {
                    isPlaybook = true;
                }

                // Retrieve mock details from execution database (done thinking state)
                if (templateStep != null)
                {
                    if (templateStep.has("actions"))
                    {
                        step.add("actions", templateStep.get("actions"));
                    }
                    if (templateStep.has("reasoning"))
                    {
                        step.add("reasoning", templateStep.get("reasoning"));
                        activeState.add("reasoning", templateStep.get("reasoning"));
                    }
                    else
                    {
                        activeState.addProperty("reasoning", "AI planned action(s). Please review and approve.");
                    }
                    if (templateStep.has("thinkingTimeMs"))
                    {
                        step.add("thinkingTimeMs", templateStep.get("thinkingTimeMs"));
                    }
                    else
                    {
                        step.addProperty("thinkingTimeMs", (!isPlaybook || isFailed) ? 1500 : 0);
                    }
                    if (templateStep.has("inputTokens"))
                    {
                        step.add("inputTokens", templateStep.get("inputTokens"));
                    }
                    if (templateStep.has("outputTokens"))
                    {
                        step.add("outputTokens", templateStep.get("outputTokens"));
                    }
                    if (templateStep.has("simplifiedDom"))
                    {
                        step.add("simplifiedDom", templateStep.get("simplifiedDom"));
                    }
                    if (templateStep.has("screenshot"))
                    {
                        step.add("screenshot", templateStep.get("screenshot"));
                    }
                }
                else
                {
                    activeState.addProperty("reasoning", "No actions planned for this step.");
                }

                engine.pushState(gson.toJson(activeState));

                // Wait for user interaction
                final JsonObject response = engine.waitForAction();
                final String action = response.has("action") ? response.get("action").getAsString() : "RUN";

                if ("RUN".equals(action))
                {
                    if (templateStep != null)
                    {
                        step.addProperty("status",
                                         templateStep.has("status") ? templateStep.get("status").getAsString() : "passed");
                        if (templateStep.has("actions"))
                        {
                            step.add("actions", templateStep.get("actions"));
                        }
                        if (templateStep.has("screenshot"))
                        {
                            step.add("screenshot", templateStep.get("screenshot"));
                        }
                        if (templateStep.has("errorMessage"))
                        {
                            step.add("errorMessage", templateStep.get("errorMessage"));
                        }
                        if (templateStep.has("durationMs"))
                        {
                            step.add("durationMs", templateStep.get("durationMs"));
                        }
                        if (templateStep.has("reasoning"))
                        {
                            step.add("reasoning", templateStep.get("reasoning"));
                        }
                        if (templateStep.has("thinkingTimeMs"))
                        {
                            step.add("thinkingTimeMs", templateStep.get("thinkingTimeMs"));
                        }
                        if (templateStep.has("inputTokens"))
                        {
                            step.add("inputTokens", templateStep.get("inputTokens"));
                        }
                        if (templateStep.has("outputTokens"))
                        {
                            step.add("outputTokens", templateStep.get("outputTokens"));
                        }
                        if (templateStep.has("simplifiedDom"))
                        {
                            step.add("simplifiedDom", templateStep.get("simplifiedDom"));
                        }

                        // Simulate variable storage for 'store' actions
                        if (templateStep.has("actions"))
                        {
                            final JsonArray actions = templateStep.getAsJsonArray("actions");
                            for (final JsonElement a : actions)
                            {
                                if (a.isJsonObject())
                                {
                                    final JsonObject ao = a.getAsJsonObject();
                                    if ("store".equals(ao.get("type").getAsString()) && ao.has("variable")
                                        && ao.has("value"))
                                    {
                                        if (!activeState.has("storedVariables"))
                                        {
                                            activeState.add("storedVariables", new JsonObject());
                                        }
                                        final JsonObject stored = activeState.getAsJsonObject("storedVariables");
                                        stored.add(ao.get("variable").getAsString(), ao.get("value"));
                                    }
                                }
                            }
                        }
                    }
                    else
                    {
                        step.addProperty("status", "passed");
                    }

                    final String status = step.get("status").getAsString();
                    if ("failed".equals(status))
                    {
                        activeState.addProperty("autoRun", false);
                        activeState.addProperty("reasoning",
                                                database.has("reasoning") ? database.get("reasoning").getAsString()
                                                                          : "Execution stopped: step failed.");
                        activeState.addProperty("reasoningFailed", true);
                        engine.pushState(gson.toJson(activeState));

                        LOG.info("[Simulation] Step failed. Awaiting user action to recover.");
                        final JsonObject failResponse = engine.waitForAction();
                        final String failAction = failResponse.has("action") ? failResponse.get("action").getAsString()
                                                                             : "SAVE_EXIT";

                        if ("REWIND".equals(failAction))
                        {
                            int targetIdx = stepIndex;
                            if (failResponse.has("targetIndex"))
                            {
                                targetIdx = failResponse.get("targetIndex").getAsInt();
                            }
                            else if (stepIndex > 0)
                            {
                                targetIdx = stepIndex - 1;
                            }

                            if (targetIdx >= 0 && targetIdx < allSteps.size())
                            {
                                stepIndex = targetIdx;
                                for (int i = targetIdx; i < allSteps.size(); i++)
                                {
                                    allSteps.get(i).addProperty("status", "pending");
                                    allSteps.get(i).remove("errorMessage");
                                    allSteps.get(i).remove("actions");
                                    allSteps.get(i).remove("screenshot");
                                    allSteps.get(i).remove("durationMs");
                                    allSteps.get(i).remove("reasoning");
                                }
                            }
                        }
                        else if ("SKIP".equals(failAction))
                        {
                            step.addProperty("status", "skipped");
                            if (templateStep != null && templateStep.has("reasoning"))
                            {
                                step.add("reasoning", templateStep.get("reasoning"));
                            }
                            stepIndex++;
                        }
                        else if ("RUN".equals(failAction))
                        {
                            step.addProperty("status", "pending");
                            step.remove("errorMessage");
                            step.remove("actions");
                            step.remove("reasoning");
                        }
                        else if ("SAVE_EXIT".equals(failAction))
                        {
                            LOG.info("[Simulation] Exiting simulation after failed step.");
                            break;
                        }
                        continue;
                    }

                    stepIndex++;
                }
                else if ("SKIP".equals(action))
                {
                    activeState.addProperty("interactivePromptChanged", true);
                    step.addProperty("status", "skipped");
                    if (templateStep != null && templateStep.has("reasoning"))
                    {
                        step.add("reasoning", templateStep.get("reasoning"));
                    }
                    stepIndex++;
                }
                else if ("REWIND".equals(action))
                {
                    int targetIdx = stepIndex;
                    if (response.has("targetIndex"))
                    {
                        targetIdx = response.get("targetIndex").getAsInt();
                    }
                    else if (stepIndex > 0)
                    {
                        targetIdx = stepIndex - 1;
                    }

                    if (targetIdx >= 0 && targetIdx < allSteps.size())
                    {
                        stepIndex = targetIdx;
                        for (int i = targetIdx; i < allSteps.size(); i++)
                        {
                            allSteps.get(i).addProperty("status", "pending");
                            allSteps.get(i).remove("errorMessage");
                            allSteps.get(i).remove("actions");
                            allSteps.get(i).remove("screenshot");
                            allSteps.get(i).remove("durationMs");
                            allSteps.get(i).remove("reasoning");
                        }
                    }
                }
                else if ("EDIT".equals(action))
                {
                    activeState.addProperty("interactivePromptChanged", true);
                    final int targetIdx = response.has("index") && !response.get("index").isJsonNull()
                        ? response.get("index").getAsInt()
                        : -1;
                    final String instruction = response.get("instruction").getAsString();
                    final boolean isCurrent = !response.has("isCurrentStep") || response.get("isCurrentStep").getAsBoolean();

                    if (response.has("bindings") && response.get("bindings").isJsonObject())
                    {
                        final JsonObject newBindings = response.getAsJsonObject("bindings");
                        JsonObject bindingsObj = activeState.getAsJsonObject("dataBindings");
                        if (bindingsObj == null)
                        {
                            bindingsObj = new JsonObject();
                            activeState.add("dataBindings", bindingsObj);
                        }
                        for (final Map.Entry<String, JsonElement> e : newBindings.entrySet())
                        {
                            bindingsObj.add(e.getKey(), e.getValue());
                        }
                    }

                    final String targetBlock = response.has("block") && !response.get("block").isJsonNull()
                        ? response.get("block").getAsString()
                        : null;
                    final JsonObject blocksObj = activeState.getAsJsonObject("blocks");
                    JsonObject matchedStep = null;

                    if (blocksObj != null)
                    {
                        final String[] searchBlocks = (targetBlock != null && blocksObj.has(targetBlock))
                            ? new String[]
                            {
                              targetBlock
                            }
                            : new String[]
                            {
                              "before", "steps", "after"
                            };

                        final int flatTargetIdx = response.has("flatIndex") && !response.get("flatIndex").isJsonNull()
                            ? response.get("flatIndex").getAsInt()
                            : (response.has("rawIndex") && !response.get("rawIndex").isJsonNull()
                                ? response.get("rawIndex").getAsInt()
                                : -1);

                        final int blockTargetIdx = response.has("blockIndex") && !response.get("blockIndex").isJsonNull()
                            ? response.get("blockIndex").getAsInt()
                            : -1;

                        for (final String bKey : searchBlocks)
                        {
                            final JsonArray array = blocksObj.getAsJsonArray(bKey);
                            if (array != null)
                            {
                                if (flatTargetIdx >= 0)
                                {
                                    for (final JsonElement el : array)
                                    {
                                        final JsonObject stepObj = el.getAsJsonObject();
                                        if (stepObj.has("index") && stepObj.get("index").getAsInt() == flatTargetIdx)
                                        {
                                            matchedStep = stepObj;
                                            break;
                                        }
                                    }
                                }

                                if (matchedStep == null && blockTargetIdx >= 0 && blockTargetIdx < array.size() && targetBlock != null)
                                {
                                    matchedStep = array.get(blockTargetIdx).getAsJsonObject();
                                }

                                if (matchedStep == null && targetIdx >= 0)
                                {
                                    for (final JsonElement el : array)
                                    {
                                        final JsonObject stepObj = el.getAsJsonObject();
                                        if (stepObj.has("index") && stepObj.get("index").getAsInt() == targetIdx)
                                        {
                                            matchedStep = stepObj;
                                            break;
                                        }
                                    }
                                    if (matchedStep == null && targetBlock != null && targetIdx < array.size())
                                    {
                                        matchedStep = array.get(targetIdx).getAsJsonObject();
                                    }
                                }

                                if (matchedStep != null)
                                {
                                    matchedStep.addProperty("instruction", instruction);
                                    if (isCurrent)
                                    {
                                        matchedStep.addProperty("status", "running");
                                        matchedStep.remove("errorMessage");
                                        matchedStep.remove("actions");
                                        matchedStep.remove("reasoning");
                                    }
                                    break;
                                }
                            }
                        }
                    }

                    if (matchedStep != null)
                    {
                        for (final JsonObject s : allSteps)
                        {
                            if (s == matchedStep || (matchedStep.has("index") && s.has("index") && s.get("index").getAsInt() == matchedStep.get("index").getAsInt()))
                            {
                                s.addProperty("instruction", instruction);
                                if (isCurrent)
                                {
                                    s.addProperty("status", "running");
                                    s.remove("errorMessage");
                                    s.remove("actions");
                                    s.remove("reasoning");
                                }
                                break;
                            }
                        }
                    }
                    else
                    {
                        for (final JsonObject s : allSteps)
                        {
                            if (s.has("index") && s.get("index").getAsInt() == targetIdx)
                            {
                                s.addProperty("instruction", instruction);
                                if (isCurrent)
                                {
                                    s.addProperty("status", "running");
                                    s.remove("errorMessage");
                                    s.remove("actions");
                                    s.remove("reasoning");
                                }
                                break;
                            }
                        }
                    }

                    if (!isCurrent)
                    {
                        final String pauseId = "pause-" + UUID.randomUUID().toString();
                        activeState.addProperty("pauseId", pauseId);
                        engine.registerPauseId(pauseId);
                        engine.pushState(gson.toJson(activeState));
                        continue;
                    }
                    else
                    {
                        continue;
                    }
                }
                else if ("ADD".equals(action))
                {
                    stepIndex = applyAddStep(activeState, allSteps, response, stepIndex);
                }
                else if ("REORDER".equals(action))
                {
                    stepIndex = applyReorder(activeState, allSteps, response, stepIndex);
                }
                else if ("SAVE_EXIT".equals(action))
                {
                    LOG.info("[Simulation] Received stop signal. Saving YAML and exiting simulation.");
                    saveSimulationYaml(activeState, response);
                    break;
                }
            }

            // Final state push & final pause for overlay
            boolean anyStepFailed = false;
            if (allSteps != null)
            {
                for (final JsonObject s : allSteps)
                {
                    if (s.has("status") && s.get("status").isJsonPrimitive())
                    {
                        final String stepSt = s.get("status").getAsString();
                        if ("failed".equalsIgnoreCase(stepSt) || "error".equalsIgnoreCase(stepSt) || "failure".equalsIgnoreCase(stepSt))
                        {
                            anyStepFailed = true;
                            break;
                        }
                    }
                }
            }

            if (anyStepFailed)
            {
                activeState.addProperty("status", "failed");
            }
            else if (!activeState.has("status") || !"failed".equals(activeState.get("status").getAsString()))
            {
                activeState.addProperty("status", "passed");
            }
            final String finalPauseId = "pause-final-" + UUID.randomUUID().toString();
            activeState.addProperty("pauseId", finalPauseId);
            engine.pushState(gson.toJson(activeState));
            final JsonObject finalResponse = engine.waitForAction(finalPauseId);
            if (finalResponse != null)
            {
                saveSimulationYaml(activeState, finalResponse);
            }
        }
        catch (final Exception e)
        {
            LOG.error("[Simulation] Error in simulation loop: {}", e.getMessage(), e);
        }
    }

    /**
     * Applies a step addition operation to the simulation state and all-steps list.
     *
     * @param activeState
     *     the active simulation state
     * @param allSteps
     *     the flattened step list to synchronize
     * @param response
     *     the JSON action payload from the client
     * @param currentStepIndex
     *     the index of the current step prior to adding
     * @return the updated active step index matching the running step, or the preserved index
     */
    static int applyAddStep(final JsonObject activeState, final List<JsonObject> allSteps, final JsonObject response,
                            final int currentStepIndex)
    {
        activeState.addProperty("interactivePromptChanged", true);
        final String blockName = response.has("block") ? response.get("block").getAsString() : "steps";
        final String instruction = response.get("instruction").getAsString();

        final JsonObject blocksObj = activeState.getAsJsonObject("blocks");
        if (blocksObj != null && blocksObj.has(blockName))
        {
            final JsonArray array = blocksObj.getAsJsonArray(blockName);
            final JsonObject newStep = new JsonObject();
            newStep.addProperty("instruction", instruction);
            newStep.addProperty("status", "pending");
            newStep.addProperty("source", "llm");
            newStep.addProperty("includeLevel", 0);
            newStep.add("actions", new JsonArray());

            int targetIdx = -1;
            if (response.has("index") && !response.get("index").isJsonNull())
            {
                try
                {
                    targetIdx = response.get("index").getAsInt();
                }
                catch (final Exception ignored)
                {
                }
            }

            if (targetIdx >= 0 && targetIdx <= array.size())
            {
                final JsonArray newArray = new JsonArray();
                for (int i = 0; i < array.size(); i++)
                {
                    if (i == targetIdx)
                    {
                        newArray.add(newStep);
                    }
                    newArray.add(array.get(i));
                }
                if (targetIdx == array.size())
                {
                    newArray.add(newStep);
                }
                blocksObj.add(blockName, newArray);
            }
            else
            {
                array.add(newStep);
            }
        }

        allSteps.clear();
        final JsonObject blocksObjRef = activeState.getAsJsonObject("blocks");
        if (blocksObjRef != null)
        {
            for (final String bKey : new String[]
            {
              "before", "steps", "after"
            })
            {
                final JsonArray arr = blocksObjRef.getAsJsonArray(bKey);
                if (arr != null)
                {
                    for (final JsonElement el : arr)
                    {
                        allSteps.add(el.getAsJsonObject());
                    }
                }
            }
        }

        int idx = 0;
        for (final JsonObject s : allSteps)
        {
            s.addProperty("index", idx++);
        }

        int newStepIndex = currentStepIndex;
        for (int i = 0; i < allSteps.size(); i++)
        {
            if ("running".equals(allSteps.get(i).get("status").getAsString()))
            {
                newStepIndex = i;
                break;
            }
        }
        return newStepIndex;
    }

    /**
     * Applies a step reorder operation to the simulation state and all-steps list.
     *
     * @param activeState
     *     the active simulation state
     * @param allSteps
     *     the flattened step list to synchronize
     * @param response
     *     the JSON action payload from the client
     * @param currentStepIndex
     *     the index of the current step prior to reordering
     * @return the updated active step index matching the running step, or the preserved index
     */
    static int applyReorder(final JsonObject activeState, final List<JsonObject> allSteps, final JsonObject response,
                            final int currentStepIndex)
    {
        activeState.addProperty("interactivePromptChanged", true);
        final String fromBlock = response.has("fromBlock") ? response.get("fromBlock").getAsString()
                                                           : response.get("block").getAsString();
        final int fromIndex = response.get("fromIndex").getAsInt();
        final String toBlock = response.has("toBlock") ? response.get("toBlock").getAsString() : fromBlock;
        final int toIndex = response.get("toIndex").getAsInt();

        final JsonObject blocksObj = activeState.getAsJsonObject("blocks");
        if (blocksObj != null && blocksObj.has(fromBlock) && blocksObj.has(toBlock))
        {
            final JsonArray fromArray = blocksObj.getAsJsonArray(fromBlock);
            final JsonArray toArray = blocksObj.getAsJsonArray(toBlock);

            if (fromIndex >= 0 && fromIndex < fromArray.size())
            {
                final JsonElement element = fromArray.remove(fromIndex);

                // Ensure target index is within bounds of the destination array
                int adjustedToIndex = toIndex;
                if (adjustedToIndex < 0)
                {
                    adjustedToIndex = 0;
                }
                if (adjustedToIndex > toArray.size())
                {
                    adjustedToIndex = toArray.size();
                }

                final JsonArray newToArray = new JsonArray();
                for (int i = 0; i < toArray.size(); i++)
                {
                    if (i == adjustedToIndex)
                    {
                        newToArray.add(element);
                    }
                    newToArray.add(toArray.get(i));
                }
                if (adjustedToIndex >= toArray.size())
                {
                    newToArray.add(element);
                }
                blocksObj.add(toBlock, newToArray);
            }
        }

        allSteps.clear();
        final JsonObject blocksObjRef = activeState.getAsJsonObject("blocks");
        if (blocksObjRef != null)
        {
            for (final String bKey : new String[]
            {
              "before", "steps", "after"
            })
            {
                final JsonArray arr = blocksObjRef.getAsJsonArray(bKey);
                if (arr != null)
                {
                    for (final JsonElement el : arr)
                    {
                        allSteps.add(el.getAsJsonObject());
                    }
                }
            }
        }

        int idx = 0;
        for (final JsonObject s : allSteps)
        {
            s.addProperty("index", idx++);
        }

        int newStepIndex = currentStepIndex;
        for (int i = 0; i < allSteps.size(); i++)
        {
            if ("running".equals(allSteps.get(i).get("status").getAsString()))
            {
                newStepIndex = i;
                break;
            }
        }
        return newStepIndex;
    }

    private static void ensureBlocksExist(final JsonObject state)
    {
        if (!state.has("blocks"))
        {
            state.add("blocks", new JsonObject());
        }
        final JsonObject blocks = state.getAsJsonObject("blocks");
        if (!blocks.has("before"))
        {
            blocks.add("before", new JsonArray());
        }
        if (!blocks.has("steps"))
        {
            blocks.add("steps", new JsonArray());
        }
        if (!blocks.has("after"))
        {
            blocks.add("after", new JsonArray());
        }
    }

    private static void prepareStepsBlock(final JsonArray block, final List<JsonObject> allSteps)
    {
        if (block != null)
        {
            for (final JsonElement el : block)
            {
                final JsonObject step = el.getAsJsonObject();
                step.addProperty("status", "pending");
                step.remove("actions");
                step.remove("screenshot");
                step.remove("errorMessage");
                step.remove("durationMs");
                step.remove("reasoning");
                allSteps.add(step);
            }
        }
    }

    private static JsonObject findTemplateStep(final JsonObject template, final int index)
    {
        final JsonObject blocks = template.getAsJsonObject("blocks");
        if (blocks != null)
        {
            JsonObject step = findStepInArray(blocks.getAsJsonArray("before"), index);
            if (step != null)
                return step;
            step = findStepInArray(blocks.getAsJsonArray("steps"), index);
            if (step != null)
                return step;
            step = findStepInArray(blocks.getAsJsonArray("after"), index);
            if (step != null)
                return step;
        }
        return null;
    }

    private static JsonObject findStepInArray(final JsonArray array, final int index)
    {
        if (array != null)
        {
            for (final JsonElement el : array)
            {
                final JsonObject step = el.getAsJsonObject();
                if (step.has("index") && step.get("index").getAsInt() == index)
                {
                    return step;
                }
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static void saveSimulationYaml(final JsonObject activeState, final JsonObject response)
    {
        try
        {
            String filePath = null;
            if (activeState.has("playbookFile") && !activeState.get("playbookFile").getAsString().isEmpty())
            {
                filePath = activeState.get("playbookFile").getAsString();
            }
            else if (activeState.has("yamlSource") && !activeState.get("yamlSource").getAsString().isEmpty())
            {
                filePath = activeState.get("yamlSource").getAsString();
            }
            else
            {
                try
                {
                    final String neodymiumFile = com.xceptance.neodymium.util.Neodymium.getTestdataSourceFile();
                    if (neodymiumFile != null && !neodymiumFile.isEmpty() && new File(neodymiumFile).exists())
                    {
                        filePath = neodymiumFile;
                    }
                }
                catch (final Throwable ignored)
                {
                }
            }

            if (filePath == null)
            {
                return;
            }

            final File targetFile = new File(filePath);
            if (!targetFile.exists())
            {
                return;
            }

            final org.yaml.snakeyaml.DumperOptions options = new org.yaml.snakeyaml.DumperOptions();
            options.setDefaultFlowStyle(org.yaml.snakeyaml.DumperOptions.FlowStyle.BLOCK);
            options.setPrettyFlow(true);
            final org.yaml.snakeyaml.Yaml yaml = new org.yaml.snakeyaml.Yaml(options);

            Map<String, Object> map = yaml.load(Files.readString(targetFile.toPath()));
            if (map == null)
            {
                map = new LinkedHashMap<>();
            }

            String saveScope = "global";
            if (response != null && response.has("saveScope"))
            {
                saveScope = response.get("saveScope").getAsString();
            }
            else if (activeState.has("yamlScope"))
            {
                saveScope = activeState.get("yamlScope").getAsString();
            }

            final boolean isLocal = "local".equalsIgnoreCase(saveScope);

            final JsonObject blocksObj = activeState.getAsJsonObject("blocks");
            final Map<String, String> blockTexts = new LinkedHashMap<>();

            if (blocksObj != null)
            {
                for (final String bKey : new String[] { "before", "steps", "after" })
                {
                    if (blocksObj.has(bKey))
                    {
                        final JsonArray arr = blocksObj.getAsJsonArray(bKey);
                        final List<String> lines = new ArrayList<>();
                        for (final JsonElement el : arr)
                        {
                            if (el.isJsonObject())
                            {
                                final JsonObject s = el.getAsJsonObject();
                                String instr = s.has("instruction") ? s.get("instruction").getAsString() : "";
                                if (s.has("status") && "skipped".equals(s.get("status").getAsString()))
                                {
                                    if (!instr.startsWith("// [SKIPPED]"))
                                    {
                                        instr = "// [SKIPPED] " + instr;
                                    }
                                }
                                lines.add(instr);
                            }
                        }
                        if (!lines.isEmpty())
                        {
                            blockTexts.put(bKey, String.join("\n", lines));
                        }
                    }
                }
            }

            final List<Map<String, Object>> dataList = (List<Map<String, Object>>) map.get("data");
            final Map<String, Object> firstDataset = (dataList != null && !dataList.isEmpty()) ? dataList.get(0) : null;

            // Update bindings into first dataset
            if (firstDataset != null && activeState.has("dataBindings"))
            {
                final JsonObject bindings = activeState.getAsJsonObject("dataBindings");
                for (final Map.Entry<String, JsonElement> e : bindings.entrySet())
                {
                    firstDataset.put(e.getKey(), e.getValue().getAsString());
                }
            }

            if (isLocal)
            {
                // Remove blocks from global level
                map.remove("before");
                map.remove("steps");
                map.remove("after");

                if (firstDataset != null)
                {
                    for (final String bKey : new String[] { "before", "steps", "after" })
                    {
                        if (blockTexts.containsKey(bKey))
                        {
                            firstDataset.put(bKey, blockTexts.get(bKey));
                        }
                        else
                        {
                            firstDataset.remove(bKey);
                        }
                    }
                }
            }
            else
            {
                // Global level
                for (final String bKey : new String[] { "before", "steps", "after" })
                {
                    if (blockTexts.containsKey(bKey))
                    {
                        map.put(bKey, blockTexts.get(bKey));
                    }
                    else
                    {
                        map.remove(bKey);
                    }
                }

                // Remove block keys from dataset level
                if (dataList != null)
                {
                    for (final Map<String, Object> dataset : dataList)
                    {
                        dataset.remove("before");
                        dataset.remove("steps");
                        dataset.remove("after");
                    }
                }
            }

            final String dumped = yaml.dump(map);
            Files.writeString(targetFile.toPath(), dumped);
            LOG.info("[Simulation] Saved modified YAML to {}:\n{}", targetFile.getAbsolutePath(), dumped);
        }
        catch (final Exception e)
        {
            LOG.error("[Simulation] Error saving simulation YAML: {}", e.getMessage(), e);
        }
    }
}
