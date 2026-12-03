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
package org.neodymium.ai.server.actionfixtures;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collections;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.javalin.http.ContentType;
import io.javalin.http.Context;
import io.javalin.http.HttpStatus;

/**
 * Controller delivering isolated action test fixture pages dynamically from templates.
 *
 * @author AI-generated: Gemini 3.8 Flash
 * @author Xceptance GmbH 2026
 */
public final class ActionFixturesController
{
    private static final Logger LOG = LoggerFactory.getLogger(ActionFixturesController.class);

    private static final Set<String> RESERVED_PREFIXES = Set.of(
        "api",
        "AuraGlanceTest"
    );

    /**
     * Handles dynamic delivery of individual action test fixture pages (e.g. /{suite}/{page.html}).
     *
     * @param ctx the Javalin context
     */
    public void handleActionPage(final Context ctx)
    {
        final String suite;
        final String page;
        final String cleanPath = ctx.path().startsWith("/") ? ctx.path().substring(1) : ctx.path();
        final int slashIdx = cleanPath.indexOf('/');
        if (slashIdx != -1)
        {
            suite = cleanPath.substring(0, slashIdx);
            page = cleanPath.substring(slashIdx + 1);
        }
        else
        {
            suite = cleanPath;
            page = "";
        }

        // 1. Bypass reserved sub-systems and storefronts
        if (RESERVED_PREFIXES.contains(suite) || suite.startsWith("verla-"))
        {
            ctx.status(HttpStatus.NOT_FOUND).result("404 Not Found");
            return;
        }

        // 2. Only serve HTML templates through this handler; bypass non-HTML assets
        if (!page.endsWith(".html"))
        {
            ctx.skipRemainingHandlers();
            return;
        }

        // 3. Security: Prevent directory traversal
        final String fullPath = ctx.path();
        if (fullPath.contains(".."))
        {
            LOG.warn("Directory traversal attempt blocked: {}", fullPath);
            ctx.status(HttpStatus.FORBIDDEN).result("Forbidden");
            return;
        }

        // 4. Validate existence of template on classpath
        final String templatePath = suite + "/" + page;
        final String resourcePath = "ai-test-pages/" + templatePath;

        try (final InputStream is = ActionFixturesController.class.getClassLoader().getResourceAsStream(resourcePath))
        {
            if (is == null)
            {
                LOG.debug("Action fixture template not found: {}", resourcePath);
                ctx.status(HttpStatus.NOT_FOUND).result("404 Not Found");
                return;
            }

            ctx.contentType(ContentType.HTML);
            ctx.header("Cache-Control", "no-cache, no-store, must-revalidate");
            ctx.render(templatePath, Collections.emptyMap());
        }
        catch (final Exception e)
        {
            LOG.error("Failed to render action fixture template '{}'", templatePath, e);
            ctx.status(HttpStatus.INTERNAL_SERVER_ERROR).result("Internal Server Error");
        }
    }

    /**
     * Handles dynamic delivery of the action test index portal (/action-test-pages.html).
     *
     * @param ctx the Javalin context
     */
    public void handleActionIndex(final Context ctx)
    {
        final String fullPath = ctx.path();
        if (fullPath.contains(".."))
        {
            LOG.warn("Directory traversal attempt blocked: {}", fullPath);
            ctx.status(HttpStatus.FORBIDDEN).result("Forbidden");
            return;
        }

        final String templatePath = "action-test-pages.html";
        final String resourcePath = "ai-test-pages/" + templatePath;

        try (final InputStream is = ActionFixturesController.class.getClassLoader().getResourceAsStream(resourcePath))
        {
            if (is == null)
            {
                LOG.debug("Action index template not found: {}", resourcePath);
                ctx.status(HttpStatus.NOT_FOUND).result("404 Not Found");
                return;
            }

            ctx.contentType(ContentType.HTML);
            ctx.header("Cache-Control", "no-cache, no-store, must-revalidate");
            ctx.render(templatePath, Collections.emptyMap());
        }
        catch (final Exception e)
        {
            LOG.error("Failed to render action index template '{}'", templatePath, e);
            ctx.status(HttpStatus.INTERNAL_SERVER_ERROR).result("Internal Server Error");
        }
    }

    public static final String BASIC_AUTH_EXPECTED_USER = "neodymium";

    public static final String BASIC_AUTH_EXPECTED_PASSWORD = "s3cr3tPass!";

    /**
     * Handles HTTP Basic Auth protected fixture endpoint ({@code /basic-auth/protected}).
     * Returns {@code 401 Unauthorized} with a {@code WWW-Authenticate} challenge when credentials are
     * missing or invalid, and {@code 200 OK} HTML when valid credentials are supplied.
     *
     * @param ctx the Javalin context
     */
    public void handleBasicAuthProtected(final Context ctx)
    {
        ctx.header("Cache-Control", "no-cache, no-store, must-revalidate");
        final String user = validateBasicAuthHeader(ctx);
        if (user != null)
        {
            ctx.status(HttpStatus.OK)
                    .contentType(ContentType.HTML)
                    .result("<!DOCTYPE html><html><head><title>Basic Auth Protected</title></head>"
                            + "<body><h1>Basic Auth Success</h1>"
                            + "<p id=\"auth-user\">Authenticated as: " + user + "</p>"
                            + "</body></html>");
            return;
        }
        sendBasicAuthUnauthorized(ctx);
    }

    /**
     * Handles a multi-subresource HTTP Basic Auth protected HTML fixture ({@code /basic-auth/protected-with-assets})
     * that loads protected CSS, JS, and JSON assets on the same origin.
     *
     * @param ctx the Javalin context
     */
    public void handleBasicAuthProtectedWithAssets(final Context ctx)
    {
        ctx.header("Cache-Control", "no-cache, no-store, must-revalidate");
        final String user = validateBasicAuthHeader(ctx);
        if (user != null)
        {
            ctx.status(HttpStatus.OK)
                    .contentType(ContentType.HTML)
                    .result("<!DOCTYPE html><html><head><title>Basic Auth Protected Assets</title>"
                            + "<link rel=\"icon\" href=\"data:,\">"
                            + "<link rel=\"stylesheet\" href=\"/basic-auth/assets/style.css\">"
                            + "</head><body>"
                            + "<h1>Basic Auth Success</h1>"
                            + "<p id=\"auth-user\">Authenticated as: " + user + "</p>"
                            + "<p id=\"asset-status\">LOADING</p>"
                            + "<script src=\"/basic-auth/assets/app.js\"></script>"
                            + "</body></html>");
            return;
        }
        sendBasicAuthUnauthorized(ctx);
    }

    /**
     * Serves protected CSS, JS, and JSON subresources under {@code /basic-auth/assets/*}.
     *
     * @param ctx the Javalin context
     */
    public void handleBasicAuthProtectedAsset(final Context ctx)
    {
        ctx.header("Cache-Control", "no-cache, no-store, must-revalidate");
        if (validateBasicAuthHeader(ctx) == null)
        {
            sendBasicAuthUnauthorized(ctx);
            return;
        }
        final String path = ctx.path();
        if (path.endsWith(".css"))
        {
            ctx.status(HttpStatus.OK)
                    .contentType("text/css; charset=utf-8")
                    .result("#asset-status { color: rgb(0, 128, 0); }\n");
            return;
        }
        if (path.endsWith(".js"))
        {
            ctx.status(HttpStatus.OK)
                    .contentType("application/javascript; charset=utf-8")
                    .result("(function() { fetch('/basic-auth/assets/data.json', { credentials: 'same-origin' })"
                            + ".then(function(r) { if (!r.ok) { throw new Error('HTTP ' + r.status); } return r.json(); })"
                            + ".then(function(d) { document.getElementById('asset-status').textContent = d.status; })"
                            + ".catch(function(e) { document.getElementById('asset-status').textContent = 'ASSET_ERROR:' + e.message; }); })();\n");
            return;
        }
        ctx.status(HttpStatus.OK)
                .contentType(ContentType.JSON)
                .result("{\"status\":\"ASSETS_LOADED\"}");
    }

    private String validateBasicAuthHeader(final Context ctx)
    {
        final String authHeader = ctx.header("Authorization");
        if (authHeader != null && authHeader.startsWith("Basic "))
        {
            try
            {
                final String decoded = new String(
                        Base64.getDecoder().decode(authHeader.substring("Basic ".length()).trim()),
                        StandardCharsets.UTF_8);
                final int colon = decoded.indexOf(':');
                if (colon > 0)
                {
                    final String user = decoded.substring(0, colon);
                    final String pass = decoded.substring(colon + 1);
                    if (BASIC_AUTH_EXPECTED_USER.equals(user) && BASIC_AUTH_EXPECTED_PASSWORD.equals(pass))
                    {
                        return user;
                    }
                }
            }
            catch (final IllegalArgumentException ignored)
            {
                // Malformed Base64 header -> fall through to 401
            }
        }
        return null;
    }

    private void sendBasicAuthUnauthorized(final Context ctx)
    {
        ctx.status(HttpStatus.UNAUTHORIZED)
                .header("WWW-Authenticate", "Basic realm=\"NeodymiumTest\"")
                .contentType(ContentType.HTML)
                .result("<!DOCTYPE html><html><head><title>Unauthorized</title></head>"
                        + "<body><h1>401 Unauthorized</h1>"
                        + "<p id=\"auth-status\">Authentication required</p>"
                        + "</body></html>");
    }

    /**
     * Handles unauthenticated fixture pages ({@code /basic-auth/public} and {@code /basic-auth/forgot-password})
     * that report whether an unexpected {@code Authorization} header was sent.
     *
     * @param ctx the Javalin context
     */
    public void handleBasicAuthPublic(final Context ctx)
    {
        final String authHeader = ctx.header("Authorization");
        final String status = (authHeader == null || authHeader.isBlank())
                ? "NO_AUTH_HEADER"
                : "UNEXPECTED_AUTH_HEADER";
        ctx.status(HttpStatus.OK)
                .header("Cache-Control", "no-cache, no-store, must-revalidate")
                .contentType(ContentType.HTML)
                .result("<!DOCTYPE html><html><head><title>Public Page</title></head>"
                        + "<body><h1 id=\"page-title\">Public Page</h1>"
                        + "<p id=\"auth-header-status\">" + status + "</p>"
                        + "</body></html>");
    }
}
