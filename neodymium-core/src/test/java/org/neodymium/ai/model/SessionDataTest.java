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
package org.neodymium.ai.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.executor.selenide.plugins.StoreAction;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.tool.SimpleToolContext;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolRegistry;
import org.neodymium.ai.tool.ToolResult;
import org.neodymium.ai.tool.browser.BrowserToolProvider;
import org.neodymium.util.Neodymium;

/**
 * TDD test suite validating the {@link SessionData} layered data hierarchy,
 * lookup precedence, snapshot rollback, and sensitive parameter masking.
 *
 * @author AI-generated: Gemini 3.5 Flash
 * @author Xceptance GmbH 2026
 */
public final class SessionDataTest
{
    /**
     * Constructs a default test instance.
     */
    public SessionDataTest()
    {
    }

    /**
     * Verifies that modifying the original map passed to the constructor does not
     * affect the SessionData's static data (defensive copy check).
     */
    @Test
    public void testStaticDataImmutability()
    {
        final Map<String, SessionData.DataEntry> staticMap = new HashMap<>();
        staticMap.put("host", new SessionData.DataEntry("localhost", false));

        final SessionData session = new SessionData(staticMap);

        // Modify the original map
        staticMap.put("host", new SessionData.DataEntry("remote", false));
        staticMap.put("port", new SessionData.DataEntry(8080, false));

        // Session data must remain unaffected
        assertEquals("localhost", session.get("host"));
        assertNull(session.get("port"));
    }

    /**
     * Verifies that dynamic variables take precedence over static variables during lookups.
     */
    @Test
    public void testLookupPrecedence()
    {
        final Map<String, SessionData.DataEntry> staticMap = new HashMap<>();
        staticMap.put("username", new SessionData.DataEntry("alice", false));
        staticMap.put("role", new SessionData.DataEntry("admin", false));

        final SessionData session = new SessionData(staticMap);

        // Put overriding dynamic variable
        session.putDynamic("username", "bob", false);

        // Precedence check: username should be bob (dynamic), role should remain admin (static fallback)
        assertEquals("bob", session.get("username"));
        assertEquals("admin", session.get("role"));
    }

    /**
     * Verifies that snapshots of dynamic states are captured and correctly rolled back.
     */
    @Test
    public void testSnapshotAndRollback()
    {
        final SessionData session = new SessionData(new HashMap<>());

        session.putDynamic("var1", "value1", false);
        
        // 1. Capture snapshot at step 1
        session.captureSnapshot(1);

        // 2. Modify state during step 1 execution
        session.putDynamic("var1", "value1-modified", false);
        session.putDynamic("var2", "value2", false);

        assertEquals("value1-modified", session.get("var1"));
        assertEquals("value2", session.get("var2"));

        // 3. Rollback to step 1
        session.rollbackToStep(1);

        // var1 should revert to value1, and var2 (added after snapshot) should be discarded
        assertEquals("value1", session.get("var1"));
        assertNull(session.get("var2"));
    }

    /**
     * Verifies that sensitive variables are correctly masked with the placeholder in the guarded map.
     */
    @Test
    public void testGuardedDataMapMasking()
    {
        final Map<String, SessionData.DataEntry> staticMap = new HashMap<>();
        staticMap.put("publicVar", new SessionData.DataEntry("public", false));
        staticMap.put("password", new SessionData.DataEntry("secretPassword", true));

        final SessionData session = new SessionData(staticMap);
        session.putDynamic("token", "secretToken", true);
        session.putDynamic("dynamicPublic", "publicDynamicVal", false);

        final Map<String, Object> guardedMap = session.getGuardedDataMap();

        // Non-sensitive variables must preserve their raw values
        assertEquals("public", guardedMap.get("publicVar"));
        assertEquals("publicDynamicVal", guardedMap.get("dynamicPublic"));

        // Sensitive variables must be replaced with the standard masking placeholder
        assertEquals("[SENSITIVE_VALUE]", guardedMap.get("password"));
        assertEquals("[SENSITIVE_VALUE]", guardedMap.get("token"));
    }

    /**
     * Verifies that resolveVariables falls back to Neodymium.getData() when not in SessionData.
     */
    @Test
    public void testResolveVariablesFallbackToNeodymiumData()
    {
        com.xceptance.neodymium.util.Neodymium.getData().put("globalUrl", "http://localhost:8080");
        final SessionData session = new SessionData();

        final String resolved = session.resolveVariables("Open ${globalUrl}/home");
        assertEquals("Open http://localhost:8080/home", resolved);
    }

    /**
     * Verifies that resolveVariables fails hard with IllegalArgumentException when a placeholder cannot be resolved.
     */
    @Test
    public void testResolveVariablesFailsHardOnUnresolvablePlaceholder()
    {
        final SessionData session = new SessionData();
        final IllegalArgumentException ex = org.junit.jupiter.api.Assertions.assertThrows(
            IllegalArgumentException.class,
            () -> session.resolveVariables("Open ${unresolvableVariable}/home")
        );

        org.junit.jupiter.api.Assertions.assertTrue(
            ex.getMessage().contains("Unresolvable variable placeholder '${unresolvableVariable}'"),
            "Exception message should mention the missing variable name"
        );
    }

    /**
     * Verifies that dot-notation path navigation resolves nested Map values in static and dynamic layers.
     */
    @Test
    public void testNestedMapDotNotationResolution()
    {
        final Map<String, Object> innerMap = new HashMap<>();
        innerMap.put("Part1", "hello");
        innerMap.put("Part2", "world");

        final Map<String, Object> addressMap = new HashMap<>();
        addressMap.put("city", "Jena");
        addressMap.put("zip", "07745");

        final Map<String, Object> userMap = new HashMap<>();
        userMap.put("name", "John");
        userMap.put("address", addressMap);

        final Map<String, SessionData.DataEntry> staticMap = new HashMap<>();
        staticMap.put("phrase", new SessionData.DataEntry(innerMap, false));
        staticMap.put("user", new SessionData.DataEntry(userMap, false));

        final SessionData session = new SessionData(staticMap);

        assertEquals("hello", session.get("phrase.Part1"));
        assertEquals("world", session.get("phrase.Part2"));
        assertEquals("John", session.get("user.name"));
        assertEquals("Jena", session.get("user.address.city"));
        assertEquals("07745", session.get("user.address.zip"));

        // Resolution in string template placeholders
        final String resolved = session.resolveVariables("Greeting: ${phrase.Part1} ${phrase.Part2} from ${user.address.city}!");
        assertEquals("Greeting: hello world from Jena!", resolved);

        // Overriding nested value dynamically
        final Map<String, Object> dynamicUser = new HashMap<>();
        dynamicUser.put("name", "Alice");
        session.putDynamic("user", dynamicUser, false);

        assertEquals("Alice", session.get("user.name"));
    }

    /**
     * Verifies that getAllVariables flattens nested maps into dot-separated keys.
     */
    @Test
    public void testNestedMapGetAllVariables()
    {
        final Map<String, Object> innerMap = new HashMap<>();
        innerMap.put("host", "example.com");
        innerMap.put("port", "8080");

        final Map<String, SessionData.DataEntry> staticMap = new HashMap<>();
        staticMap.put("server", new SessionData.DataEntry(innerMap, false));

        final SessionData session = new SessionData(staticMap);
        final Map<String, String> allVars = session.getAllVariables();

        assertEquals("example.com", allVars.get("server.host"));
        assertEquals("8080", allVars.get("server.port"));
    }

    /**
     * Verifies that get and resolveVariables fall back to case-insensitive match
     * when an exact key match is not found.
     */
    @Test
    public void testCaseInsensitiveFallback()
    {
        final Map<String, SessionData.DataEntry> staticMap = new HashMap<>();
        staticMap.put("apiKey", new SessionData.DataEntry("secret-123", true));
        final SessionData session = new SessionData(staticMap);

        session.putDynamic("lineItemCount", 5, false);

        // Dynamic lookup with differing casing
        assertEquals(5, session.get("lineitemCount"));
        assertEquals(5, session.get("LINEITEMCOUNT"));
        assertEquals("Count is 5", session.resolveVariables("Count is ${lineitemCount}"));

        // Static lookup with differing casing
        assertEquals("secret-123", session.get("APIKEY"));
        assertEquals("Key: secret-123", session.resolveVariables("Key: ${apikey}"));
    }

    /**
     * Verifies that resolveVariables throws UnresolvableVariableException with typed accessors.
     */
    @Test
    public void testResolveVariablesThrowsUnresolvableVariableException()
    {
        final SessionData session = new SessionData();
        final String template = "Open ${missingVar}/home";
        final UnresolvableVariableException ex = assertThrows(
            UnresolvableVariableException.class,
            () -> session.resolveVariables(template)
        );

        assertEquals("missingVar", ex.getVariableName());
        assertEquals(template, ex.getTemplate());
        assertTrue(ex.getMessage().contains("Unresolvable variable placeholder '${missingVar}'"));
    }

    /**
     * Verifies that resolveAvailableVariables partially resolves known variables and leaves unknown ones intact.
     */
    @Test
    public void testResolveAvailableVariablesPartialResolution()
    {
        final SessionData session = new SessionData();
        session.set("testId", "normal");
        session.set("user", "alice");

        final String template = "Verify test '${testId}' for user '${user}' has count > ${lineItemCount}.";
        final String result = session.resolveAvailableVariables(template);

        assertEquals("Verify test 'normal' for user 'alice' has count > ${lineItemCount}.", result);
    }

    /**
     * Verifies that resolveAvailableVariables supports nested resolution of available variables.
     */
    @Test
    public void testResolveAvailableVariablesNestedResolution()
    {
        final SessionData session = new SessionData();
        session.set("baseUrl", "http://${host}:${port}");
        session.set("host", "localhost");
        session.set("port", "8080");

        final String template = "Navigate to ${baseUrl}/checkout?token=${futureToken}";
        final String result = session.resolveAvailableVariables(template);

        assertEquals("Navigate to http://localhost:8080/checkout?token=${futureToken}", result);
    }

    /**
     * Verifies that getStaticDataVariables reflects dynamic overrides and runtime test data.
     */
    @Test
    public void testGetStaticDataVariablesReflectsDynamicOverrides()
    {
        final Map<String, SessionData.DataEntry> staticMap = new HashMap<>();
        staticMap.put("searchTerm", new SessionData.DataEntry("initialBoots", false));
        staticMap.put("category", new SessionData.DataEntry("shoes", false));

        final SessionData session = new SessionData(staticMap);
        assertEquals("initialBoots", session.getStaticDataVariables().get("searchTerm"));

        // Dynamically override searchTerm
        session.set("searchTerm", "updatedSneakers");
        assertEquals("updatedSneakers", session.getStaticDataVariables().get("searchTerm"));
        assertEquals("shoes", session.getStaticDataVariables().get("category"));
    }

    /**
     * Verifies that get(key) automatically resolves variable placeholders leniently,
     * get(key, true) resolves strictly, and getRaw(key) preserves the raw template.
     */
    @Test
    public void testGetResolvesPlaceholdersAndPreservesRaw()
    {
        final Map<String, SessionData.DataEntry> staticMap = new HashMap<>();
        staticMap.put("email", new SessionData.DataEntry("user${random}@example.org", false));
        staticMap.put("siteUrl", new SessionData.DataEntry("https://${host}:${port}/app", false));
        staticMap.put("unresolved", new SessionData.DataEntry("prefix_${missing}_suffix", false));

        final SessionData session = new SessionData(staticMap);
        session.set("random", "12345");
        session.set("host", "example.org");
        session.set("port", 8443);

        // Standard get() resolves available variables
        assertEquals("user12345@example.org", session.get("email"));
        assertEquals("https://example.org:8443/app", session.get("siteUrl"));

        // Raw get preserves un-substituted template
        assertEquals("user${random}@example.org", session.getRaw("email"));
        assertEquals("https://${host}:${port}/app", session.getRaw("siteUrl"));

        // Unresolved variable in lenient mode leaves placeholder intact
        assertEquals("prefix_${missing}_suffix", session.get("unresolved"));

        // Strict mode throws UnresolvableVariableException when missing placeholder exists
        assertThrows(UnresolvableVariableException.class, () -> session.get("unresolved", true));

        // Strict mode succeeds when all placeholders resolve
        assertEquals("user12345@example.org", session.get("email", true));
    }

    /**
     * Verifies circular reference protection and maximum depth guarding in get() and resolveVariables().
     */
    @Test
    public void testGetResolvesNestedAndGuardsCircularPlaceholders()
    {
        final SessionData session = new SessionData();
        session.set("varA", "${varB}");
        session.set("varB", "${varA}");

        // Lenient mode terminates safely at depth 10 without StackOverflowError
        final Object result = session.get("varA");
        assertTrue(result.toString().contains("${varA}") || result.toString().contains("${varB}"));

        // Strict mode throws IllegalStateException on circular reference depth limit exceeded
        assertThrows(IllegalStateException.class, () -> session.get("varA", true));
    }

    /**
     * Verifies that null keys are handled safely without NullPointerException.
     */
    @Test
    public void testGetNullKeyHandling()
    {
        final SessionData session = new SessionData();
        assertNull(session.get(null));
        assertNull(session.getRaw(null));
        assertNull(session.getEntry(null));
    }

    /**
     * Verifies that non-string objects (Integers, Booleans, Maps) are preserved without string conversion.
     */
    @Test
    public void testGetNonStringObjectPreservation()
    {
        final SessionData session = new SessionData();
        session.set("intVal", 42);
        session.set("boolVal", true);

        final Map<String, Object> mapVal = new HashMap<>();
        mapVal.put("leaf", "val");
        session.set("mapVal", mapVal);

        assertEquals(42, session.get("intVal"));
        assertEquals(true, session.get("boolVal"));
        assertEquals(mapVal, session.get("mapVal"));
    }

    /**
     * Verifies that resolveNonSensitiveVariables expands non-sensitive placeholders
     * while keeping sensitive placeholders intact across mixed templates.
     */
    @Test
    public void testResolveNonSensitiveVariablesRetainsSensitivePlaceholdersAndExpandsNonSensitive()
    {
        final SessionData session = new SessionData();
        session.putDynamic("user.name", "alice", false);
        session.putDynamic("user.password", "secretPassword123", true);

        final String resolved = session.resolveNonSensitiveVariables("${user.name}:${user.password}");
        assertEquals("alice:${user.password}", resolved);
        assertEquals("alice:secretPassword123", session.resolveVariables("${user.name}:${user.password}"));
        assertThrows(UnresolvableVariableException.class, () -> session.resolveNonSensitiveVariables("${user.password}:${missingVar}"));
        assertEquals("alice:${user.password}:${missingVar}", session.resolveAvailableNonSensitiveVariables("${user.name}:${user.password}:${missingVar}"));
    }

    /**
     * Verifies that transitive references from non-sensitive variables to sensitive variables
     * keep the sensitive placeholder unexpanded and terminate cleanly.
     */
    @Test
    public void testResolveNonSensitiveVariablesRetainsTransitiveSensitiveReferences()
    {
        final SessionData session = new SessionData();
        session.putDynamic("api.token", "tok-999", true);
        session.putDynamic("authHeader", "Bearer ${api.token}", false);

        final String resolved = session.resolveNonSensitiveVariables("${authHeader}");
        assertEquals("Bearer ${api.token}", resolved);
    }

    /**
     * Verifies that nested sensitive Map entries are retained as placeholders by
     * resolveNonSensitiveVariables and flattened by getRawSensitiveData.
     */
    @Test
    public void testResolveNonSensitiveVariablesRetainsNestedSensitiveMapPlaceholderAndFlattensSensitiveData()
    {
        final Map<String, Object> credsMap = new HashMap<>();
        credsMap.put("password", "secret123");
        final Map<String, SessionData.DataEntry> staticMap = new HashMap<>();
        staticMap.put("creds", new SessionData.DataEntry(credsMap, true));

        final SessionData session = new SessionData(staticMap);

        assertEquals("${creds.password}", session.resolveNonSensitiveVariables("${creds.password}"));
        assertEquals("secret123", session.getRawSensitiveData().get("creds.password"));
    }

    /**
     * Verifies that when Neodymium.getData() mirrors static dataset entries (as NeodymiumAiRunner does),
     * sensitive static String variables retain sensitivity and remain unexpanded in resolveNonSensitiveVariables.
     */
    @Test
    public void testNeodymiumDataMirrorRetainsStaticSensitivityInGetEntryAndResolveNonSensitive()
    {
        final String key = "user.password";
        final String prev = Neodymium.getData().get(key);
        try
        {
            final Map<String, SessionData.DataEntry> staticMap = new HashMap<>();
            staticMap.put(key, new SessionData.DataEntry("secretPassword123", true));
            staticMap.put("user.name", new SessionData.DataEntry("alice", false));
            Neodymium.getData().put(key, "secretPassword123");

            final SessionData session = new SessionData(staticMap);
            final SessionData.DataEntry entry = session.getEntry(key);
            assertNotNull(entry);
            assertTrue(entry.sensitive(), "Sensitive flag from staticData must be preserved when mirrored in Neodymium.getData()");
            assertEquals("secretPassword123", entry.value());
            assertEquals("alice:${user.password}", session.resolveNonSensitiveVariables("${user.name}:${user.password}"));
            assertEquals("alice:secretPassword123", session.resolveVariables("${user.name}:${user.password}"));
        }
        finally
        {
            if (prev == null)
            {
                Neodymium.getData().remove(key);
            }
            else
            {
                Neodymium.getData().put(key, prev);
            }
        }
    }

    /**
     * Verifies that runtime overrides of a sensitive static key via Neodymium.getData() preserve sensitivity
     * and propagate the overridden secret into getRawSensitiveData() for downstream sanitizers.
     */
    @Test
    public void testNeodymiumDataOverrideOfSensitiveKeyPreservesSensitivityAndUpdatesRawSensitiveData()
    {
        final String key = "user.password";
        final String prev = Neodymium.getData().get(key);
        try
        {
            final Map<String, SessionData.DataEntry> staticMap = new HashMap<>();
            staticMap.put(key, new SessionData.DataEntry("initialSecret", true));
            Neodymium.getData().put(key, "runtimeOverrideSecret");

            final SessionData session = new SessionData(staticMap);
            final SessionData.DataEntry entry = session.getEntry(key);
            assertNotNull(entry);
            assertTrue(entry.sensitive(), "Overridden sensitive key must remain sensitive");
            assertEquals("runtimeOverrideSecret", entry.value());
            assertEquals("${user.password}", session.resolveNonSensitiveVariables("${user.password}"));
            assertEquals("runtimeOverrideSecret", session.resolveVariables("${user.password}"));
            assertEquals("runtimeOverrideSecret", session.getRawSensitiveData().get(key));
        }
        finally
        {
            if (prev == null)
            {
                Neodymium.getData().remove(key);
            }
            else
            {
                Neodymium.getData().put(key, prev);
            }
        }
    }

    /**
     * Verifies that nested sensitive Map entries keep flattened sensitivity and raw secret mapping even when
     * Neodymium.getData() mirrors the map's string representation or overrides a nested leaf key.
     */
    @Test
    public void testNeodymiumDataWithNestedSensitiveMapPreservesFlattenedSensitivity()
    {
        final String mapKey = "creds";
        final String leafKey = "creds.password";
        final String prevMap = Neodymium.getData().get(mapKey);
        final String prevLeaf = Neodymium.getData().get(leafKey);
        try
        {
            final Map<String, Object> credsMap = new HashMap<>();
            credsMap.put("password", "secret123");
            final Map<String, SessionData.DataEntry> staticMap = new HashMap<>();
            staticMap.put(mapKey, new SessionData.DataEntry(credsMap, true));

            Neodymium.getData().put(mapKey, String.valueOf(credsMap));

            final SessionData session = new SessionData(staticMap);
            assertEquals("${creds.password}", session.resolveNonSensitiveVariables("${creds.password}"));
            assertEquals("secret123", session.getRawSensitiveData().get(leafKey));

            Neodymium.getData().put(leafKey, "nestedOverrideSecret");
            final SessionData.DataEntry overriddenLeaf = session.getEntry(leafKey);
            assertNotNull(overriddenLeaf);
            assertTrue(overriddenLeaf.sensitive(), "Nested sensitive leaf overridden in Neodymium.getData() must remain sensitive");
            assertEquals("nestedOverrideSecret", overriddenLeaf.value());
            assertEquals("${creds.password}", session.resolveNonSensitiveVariables("${creds.password}"));
            assertEquals("nestedOverrideSecret", session.getRawSensitiveData().get(leafKey));
        }
        finally
        {
            if (prevMap == null)
            {
                Neodymium.getData().remove(mapKey);
            }
            else
            {
                Neodymium.getData().put(mapKey, prevMap);
            }
            if (prevLeaf == null)
            {
                Neodymium.getData().remove(leafKey);
            }
            else
            {
                Neodymium.getData().put(leafKey, prevLeaf);
            }
        }
    }

    /**
     * Verifies that {@link SessionData#getDynamicEntry(String)} resolves exact, nested, and case-insensitive
     * dynamic entries without falling back to static data, {@link Neodymium#getData()}, system properties,
     * or framework configuration.
     */
    @Test
    public void testGetDynamicEntryResolvesDynamicLayerOnlyWithoutFallbacks()
    {
        final String sysKey = "sessionDataTest.sysOnlyProp";
        final String prevSys = System.getProperty(sysKey);
        try
        {
            System.setProperty(sysKey, "sys-value");
            Neodymium.getData().put("neoDataOnly", "neo-value");
            Neodymium.getData().put("sharedKey", "neo-shared");

            final Map<String, Object> nestedStatic = new HashMap<>();
            nestedStatic.put("item", "static-nested");
            final Map<String, SessionData.DataEntry> staticMap = new HashMap<>();
            staticMap.put("staticOnly", new SessionData.DataEntry("static-value", true));
            staticMap.put("sharedKey", new SessionData.DataEntry("static-shared", false));
            staticMap.put("nestedStatic", new SessionData.DataEntry(nestedStatic, false));

            final SessionData session = new SessionData(staticMap);
            final Map<String, Object> nestedDynamic = new HashMap<>();
            nestedDynamic.put("child", "dynamic-nested");
            session.putDynamic("dynamicOnly", false, false);
            session.putDynamic("sharedKey", "dynamic-shared", true);
            session.putDynamic("nestedDyn", nestedDynamic, false);
            session.putDynamic("CamelCaseDyn", 42, false);

            final SessionData.DataEntry dynEntry = session.getDynamicEntry("dynamicOnly");
            assertNotNull(dynEntry);
            assertEquals(false, dynEntry.value());
            assertFalse(dynEntry.sensitive());

            final SessionData.DataEntry sharedEntry = session.getDynamicEntry("sharedKey");
            assertNotNull(sharedEntry);
            assertEquals("dynamic-shared", sharedEntry.value());
            assertTrue(sharedEntry.sensitive());

            final SessionData.DataEntry nestedEntry = session.getDynamicEntry("nestedDyn.child");
            assertNotNull(nestedEntry);
            assertEquals("dynamic-nested", nestedEntry.value());

            final SessionData.DataEntry caseInsensitiveEntry = session.getDynamicEntry("camelcasedyn");
            assertNotNull(caseInsensitiveEntry);
            assertEquals(42, caseInsensitiveEntry.value());

            assertNull(session.getDynamicEntry("staticOnly"));
            assertNull(session.getDynamicEntry("nestedStatic.item"));
            assertNull(session.getDynamicEntry("neoDataOnly"));
            assertNull(session.getDynamicEntry(sysKey));
            assertNull(session.getDynamicEntry(null));
        }
        finally
        {
            Neodymium.clearThreadContext();
            if (prevSys == null)
            {
                System.clearProperty(sysKey);
            }
            else
            {
                System.setProperty(sysKey, prevSys);
            }
        }
    }

    /**
     * Verifies that {@link SessionData#getStaticEntry(String)} resolves exact, nested, and case-insensitive
     * static entries without falling back to dynamic data, {@link Neodymium#getData()}, or system properties.
     */
    @Test
    public void testGetStaticEntryResolvesStaticLayerOnlyWithoutFallbacks()
    {
        final String sysKey = "sessionDataTest.sysOnlyStaticProp";
        final String prevSys = System.getProperty(sysKey);
        try
        {
            System.setProperty(sysKey, "sys-value");
            Neodymium.getData().put("neoDataOnly", "neo-value");
            Neodymium.getData().put("sharedKey", "neo-shared");

            final Map<String, Object> nestedStatic = new HashMap<>();
            nestedStatic.put("item", "static-nested");
            final Map<String, SessionData.DataEntry> staticMap = new HashMap<>();
            staticMap.put("staticOnly", new SessionData.DataEntry("static-value", true));
            staticMap.put("sharedKey", new SessionData.DataEntry("static-shared", false));
            staticMap.put("nestedStatic", new SessionData.DataEntry(nestedStatic, false));
            staticMap.put("StaticCase", new SessionData.DataEntry("case-val", false));

            final SessionData session = new SessionData(staticMap);
            session.putDynamic("dynamicOnly", "dyn-value", false);
            session.putDynamic("sharedKey", "dynamic-shared", false);

            final SessionData.DataEntry staticEntry = session.getStaticEntry("staticOnly");
            assertNotNull(staticEntry);
            assertEquals("static-value", staticEntry.value());
            assertTrue(staticEntry.sensitive());

            final SessionData.DataEntry sharedEntry = session.getStaticEntry("sharedKey");
            assertNotNull(sharedEntry);
            assertEquals("static-shared", sharedEntry.value());
            assertFalse(sharedEntry.sensitive());

            final SessionData.DataEntry nestedEntry = session.getStaticEntry("nestedStatic.item");
            assertNotNull(nestedEntry);
            assertEquals("static-nested", nestedEntry.value());

            final SessionData.DataEntry caseInsensitiveEntry = session.getStaticEntry("staticcase");
            assertNotNull(caseInsensitiveEntry);
            assertEquals("case-val", caseInsensitiveEntry.value());

            assertNull(session.getStaticEntry("dynamicOnly"));
            assertNull(session.getStaticEntry("neoDataOnly"));
            assertNull(session.getStaticEntry(sysKey));
            assertNull(session.getStaticEntry(null));
        }
        finally
        {
            Neodymium.clearThreadContext();
            if (prevSys == null)
            {
                System.clearProperty(sysKey);
            }
            else
            {
                System.setProperty(sysKey, prevSys);
            }
        }
    }

    @Test
    public void testIsSensitiveKeyDistinguishesSecretsFromTuningAndPolicyKeys()
    {
        // True sensitive keys
        assertTrue(SessionData.isSensitiveKey("neodymium.basicauth.password"));
        assertTrue(SessionData.isSensitiveKey("neodymium.basicAuth.password"));
        assertTrue(SessionData.isSensitiveKey("neodymium.proxy.socket.password"));
        assertTrue(SessionData.isSensitiveKey("neodymium.localproxy.certificate.password"));
        assertTrue(SessionData.isSensitiveKey("neodymium.ai.apiKey"));
        assertTrue(SessionData.isSensitiveKey("neodymium.ai.gemini.apiKey"));
        assertTrue(SessionData.isSensitiveKey("neodymium.ai.apiKey.mockTest"));
        assertTrue(SessionData.isSensitiveKey("xtc.api.key"));
        assertTrue(SessionData.isSensitiveKey("xtc.api.secret"));
        assertTrue(SessionData.isSensitiveKey("authToken"));
        assertTrue(SessionData.isSensitiveKey("credentials.password.primary"));
        assertTrue(SessionData.isSensitiveKey("private_key"));
        assertTrue(SessionData.isSensitiveKey("sensitiveField"));
        assertTrue(SessionData.isSensitiveKey("secretAccount"));
        assertTrue(SessionData.isSensitiveKey("password.account"));
        assertTrue(SessionData.isSensitiveKey("privateAccount"));
        assertTrue(SessionData.isSensitiveKey("passwordDiscount"));

        // Non-secret config/tuning/policy keys that must NOT false-positive
        assertFalse(SessionData.isSensitiveKey(null));
        assertFalse(SessionData.isSensitiveKey("   "));
        assertFalse(SessionData.isSensitiveKey("neodymium.basicauth.username"));
        assertFalse(SessionData.isSensitiveKey("neodymium.dataUtils.password.uppercaseCharAmount"));
        assertFalse(SessionData.isSensitiveKey("neodymium.dataUtils.password.specialChars"));
        assertFalse(SessionData.isSensitiveKey("neodymium.testData.password.digitAmount"));
        assertFalse(SessionData.isSensitiveKey("neodymium.ai.maxOutputTokens"));
        assertFalse(SessionData.isSensitiveKey("neodymium.ai.step.maxTokens"));
        assertFalse(SessionData.isSensitiveKey("neodymium.ai.tokenBudget.input"));
        assertFalse(SessionData.isSensitiveKey("neodymium.ai.tokenBudgetInput"));
        assertFalse(SessionData.isSensitiveKey("neodymium.proxy.bypassForHosts"));
        assertFalse(SessionData.isSensitiveKey("passwordMinLength"));
        assertFalse(SessionData.isSensitiveKey("tokenTimeout"));
        assertFalse(SessionData.isSensitiveKey("tokenCount"));
        assertFalse(SessionData.isSensitiveKey("TOKEN_COUNT"));
        assertFalse(SessionData.isSensitiveKey("maskPasswordEnabled"));

        // Property entry value guards (blank, boolean flags, and unresolved ${...} placeholders)
        assertFalse(SessionData.isSensitivePropertyEntry("neodymium.ai.gemini.apiKey", "   "));
        assertFalse(SessionData.isSensitivePropertyEntry("usePrivateBrowsing", "true"));
        assertFalse(SessionData.isSensitivePropertyEntry("maskPassword", "FALSE"));
        assertFalse(SessionData.isSensitivePropertyEntry("neodymium.ai.apiKey", "${GEMINI_API_KEY}"));
        assertTrue(SessionData.isSensitivePropertyEntry("neodymium.basicauth.password", "S3cr3t!"));
    }

    @Test
    public void testSensitiveSystemAndNeodymiumConfigPropertiesMarkedSensitiveAndCollected()
    {
        final String sysSecretKey = "neodymium.test.custom.authToken";
        final String blankSecretKey = "neodymium.test.blank.apiKey";
        final String boolSecretKey = "neodymium.test.usePrivateMode";
        final String shortAmbientKey = "neodymium.test.short.secret";
        final String prevSysSecret = System.getProperty(sysSecretKey);
        final String prevBlank = System.getProperty(blankSecretKey);
        final String prevBool = System.getProperty(boolSecretKey);
        final String prevShort = System.getProperty(shortAmbientKey);

        Neodymium.clearThreadContext();
        try
        {
            // Initialize Neodymium.configuration() before setting dynamic -D system properties so OWNER
            // does not snapshot sysSecretKey into its static config map.
            Neodymium.configuration().setProperty("neodymium.basicauth.password", "CfgBasicPass-7766");
            System.setProperty(sysSecretKey, "SysToken-9988");
            System.setProperty(blankSecretKey, "   ");
            System.setProperty(boolSecretKey, "true");
            System.setProperty(shortAmbientKey, "12");

            final SessionData session = new SessionData();

            // Fallback getEntry() must classify sensitive keys as sensitive=true
            final SessionData.DataEntry sysEntry = session.getEntry(sysSecretKey);
            assertNotNull(sysEntry);
            assertEquals("SysToken-9988", sysEntry.value());
            assertTrue(sysEntry.sensitive(), "Sensitive system property must have sensitive=true");

            final SessionData.DataEntry cfgEntry = session.getEntry("neodymium.basicauth.password");
            assertNotNull(cfgEntry);
            assertEquals("CfgBasicPass-7766", cfgEntry.value());
            assertTrue(cfgEntry.sensitive(), "Sensitive Neodymium config property must have sensitive=true");

            // resolveNonSensitiveVariables() must keep sensitive config/sys placeholders unexpanded
            assertEquals(
                "Auth ${neodymium.basicauth.password} / ${" + sysSecretKey + "}",
                session.resolveNonSensitiveVariables("Auth ${neodymium.basicauth.password} / ${" + sysSecretKey + "}")
            );

            // getRawSensitiveData() must include valid secrets and exclude blank/boolean/short-unreferenced properties
            final Map<String, String> rawSensitive = session.getRawSensitiveData();
            assertEquals("SysToken-9988", rawSensitive.get(sysSecretKey));
            assertEquals("CfgBasicPass-7766", rawSensitive.get("neodymium.basicauth.password"));
            assertFalse(rawSensitive.containsKey(blankSecretKey), "Blank property must not enter sensitive map");
            assertFalse(rawSensitive.containsKey(boolSecretKey), "Boolean flag property must not enter sensitive map");
            assertFalse(rawSensitive.containsKey(shortAmbientKey), "Short unreferenced ambient property must not enter sensitive map");
            assertFalse(rawSensitive.containsKey("neodymium.dataUtils.password.uppercaseCharAmount"), "Password generator policy must not enter sensitive map");

            // Clearing a system property must immediately reflect in getRawSensitiveData() (no stale cached value)
            System.clearProperty(sysSecretKey);
            assertFalse(session.getRawSensitiveData().containsKey(sysSecretKey));
        }
        finally
        {
            Neodymium.clearThreadContext();
            restoreSystemProperty(sysSecretKey, prevSysSecret);
            restoreSystemProperty(blankSecretKey, prevBlank);
            restoreSystemProperty(boolSecretKey, prevBool);
            restoreSystemProperty(shortAmbientKey, prevShort);
        }
    }

    @Test
    public void testExplicitStaticSensitiveVariableTakesPrecedenceOverAmbientConfigWithSameValue()
    {
        Neodymium.clearThreadContext();
        try
        {
            Neodymium.configuration().setProperty("neodymium.basicauth.password", "SharedSecret-4455");

            final Map<String, SessionData.DataEntry> staticMap = new HashMap<>();
            staticMap.put("storefrontPassword", new SessionData.DataEntry("${neodymium.basicauth.password}", true));
            final SessionData session = new SessionData(staticMap);

            final Map<String, String> rawSensitive = session.getRawSensitiveData();
            assertEquals("SharedSecret-4455", rawSensitive.get("storefrontPassword"));
            assertFalse(
                rawSensitive.containsKey("neodymium.basicauth.password"),
                "Ambient config key must not duplicate or hijack an explicit static variable sharing the same secret value"
            );
        }
        finally
        {
            Neodymium.clearThreadContext();
        }
    }

    /**
     * Verifies that {@link SessionData#putStored(String, Object, boolean)} tracks runtime-captured variables
     * separately from {@link SessionData#putDynamic(String, Object, boolean)} and participates in step snapshot rollback.
     */
    @Test
    public void testPutStoredTrackingAndSnapshotRollback()
    {
        final SessionData session = new SessionData();
        session.putDynamic("datasetTerm", "table", false);
        session.putStored("initialOrderId", "ORD-100", false);

        assertFalse(session.getStoredVariableNames().contains("datasetTerm"));
        assertTrue(session.getStoredVariableNames().contains("initialOrderId"));

        session.captureSnapshot(1);
        session.putStored("stepTwoOrderId", "ORD-200", false);
        assertTrue(session.getStoredVariableNames().contains("stepTwoOrderId"));
        assertEquals("ORD-200", session.get("stepTwoOrderId"));

        session.rollbackToStep(1);
        assertTrue(session.getStoredVariableNames().contains("initialOrderId"));
        assertFalse(session.getStoredVariableNames().contains("stepTwoOrderId"));
        assertNull(session.get("stepTwoOrderId"));
        assertEquals("table", session.get("datasetTerm"));

        // Blank/null putStored keys ignored safely and insertion order + isSensitiveKey aligned
        session.putStored(null, "ignored", false);
        session.putStored("   ", "ignored", false);
        assertNull(session.get("   "));
        session.putStored("secondVar", "v2", false);
        session.putStored("serviceToken", "secretTokVal", SessionData.isSensitiveKey("serviceToken"));
        assertTrue(session.getEntry("serviceToken").sensitive());
        assertFalse(SessionData.isSensitiveKey("passwordLength"));
        assertEquals(List.of("initialOrderId", "secondVar", "serviceToken"), List.copyOf(session.getStoredVariableNames()));
    }

    /**
     * Verifies that overwriting an explicitly sensitive non-heuristic key via {@link StoreAction}
     * preserves its sensitive flag instead of downgrading it to non-sensitive.
     *
     * @throws Exception if execution fails
     */
    @Test
    public void testStoreActionPreservesExistingSensitivityOnNonHeuristicKey() throws Exception
    {
        final SessionData session = new SessionData();
        session.putDynamic("pin", "9017", true);
        final ExecutionContext execCtx = new ExecutionContext(session);
        final Action storeAct = new Action("STORE", "", List.of("pin", "4321"), "Update pin", "");
        new StoreAction(execCtx).execute(storeAct);

        assertTrue(session.getEntry("pin").sensitive(), "Explicitly sensitive entry must retain sensitivity on overwrite");
        assertEquals("4321", session.get("pin"));
        assertTrue(session.getStoredVariableNames().contains("pin"));
    }

    /**
     * Verifies that the browser {@code store} tool preserves existing sensitivity on non-heuristic keys,
     * records stored variable names via {@link SessionData#putStored(String, Object, boolean)},
     * and masks sensitive values in its JSON response.
     *
     * @throws Exception if execution fails
     */
    @Test
    public void testBrowserStoreToolPreservesExistingSensitivityAndMasksResult() throws Exception
    {
        final ToolRegistry toolRegistry = new ToolRegistry();
        BrowserToolProvider.registerBrowserTools(toolRegistry);

        final SessionData session = new SessionData();
        session.putDynamic("pin", "9017", true);
        final ExecutionContext execCtx = new ExecutionContext(session);
        final SimpleToolContext toolCtx = new SimpleToolContext(toolRegistry);
        toolCtx.setVariable("neodymium.executionContext", execCtx);

        final ToolResult sensResult = toolRegistry.getTool("store").orElseThrow().execute(
            new ToolCall("st-sens", "store", JsonNodeFactory.instance.objectNode()
                .put("variableName", "pin")
                .put("value", "4321")),
            toolCtx);
        assertEquals(ToolResult.Status.SUCCESS, sensResult.status());
        assertTrue(sensResult.content().contains("${pin}"));
        assertFalse(sensResult.content().contains("4321"));
        assertTrue(session.getEntry("pin").sensitive(),
            "Browser store tool must preserve sensitivity on non-heuristic sensitive entry");
        assertEquals("4321", session.get("pin"));
        assertTrue(session.getStoredVariableNames().contains("pin"));

        final ToolResult pubResult = toolRegistry.getTool("store").orElseThrow().execute(
            new ToolCall("st-pub", "store", JsonNodeFactory.instance.objectNode()
                .put("variableName", "orderQty")
                .put("value", "5")),
            toolCtx);
        assertEquals(ToolResult.Status.SUCCESS, pubResult.status());
        assertTrue(pubResult.content().contains("5"));
        assertFalse(session.getEntry("orderQty").sensitive());
        assertEquals("5", session.get("orderQty"));
    }

    private static void restoreSystemProperty(final String key, final String previousValue)
    {
        if (previousValue == null)
        {
            System.clearProperty(key);
        }
        else
        {
            System.setProperty(key, previousValue);
        }
    }
}
