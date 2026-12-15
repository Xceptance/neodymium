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
package org.neodymium.ai.prompt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.executor.MockSutState;
import org.neodymium.ai.model.SessionData;
import org.neodymium.util.Neodymium;

/**
 * Unit tests for {@link DefaultContextSanitizer}.
 * Validates sensitive secret masking in prompt strings and SUT DOM state.
 *
 * @author AI-generated: Gemini 3.5 Flash
 * @author Xceptance GmbH 2026
 */
public class DefaultContextSanitizerTest
{
    @Test
    public void testSanitizeSensitiveData()
    {
        final DefaultContextSanitizer sanitizer = new DefaultContextSanitizer();
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("password", "SuperSecret123!", true);

        final String rawPrompt = "Type 'SuperSecret123!' into input field #pass";
        final MockSutState sutState = new MockSutState("<input id='pass' value='SuperSecret123!'/>", "hash123");

        final SanitizedPayload sanitizedPayload = sanitizer.sanitize(rawPrompt, sutState, sessionData);

        assertNotNull(sanitizedPayload, "Sanitized payload should not be null.");
        assertFalse(sanitizedPayload.sanitizedPrompt().contains("SuperSecret123!"), "Prompt should not contain raw secret.");
        assertFalse(sanitizedPayload.sanitizedStateText().contains("SuperSecret123!"), "State text should not contain raw secret.");
        assertTrue(sanitizedPayload.sanitizedPrompt().contains("[MASKED_VAR_password]"), "Prompt should contain masked placeholder.");
        assertEquals("${password}", sanitizedPayload.maskToVariableMap().get("[MASKED_VAR_password]"), "Mask map should resolve back to variable placeholder.");
    }

    @Test
    public void testSanitizeMasksSensitiveConfigAndSystemProperties()
    {
        final String sysKey = "neodymium.test.sanitizer.apiSecret";
        final String prevSys = System.getProperty(sysKey);
        Neodymium.clearThreadContext();
        try
        {
            Neodymium.configuration().setProperty("neodymium.basicauth.password", "BasicAuthSecret987!");
            System.setProperty(sysKey, "SysApiSecret654!");

            final DefaultContextSanitizer sanitizer = new DefaultContextSanitizer();
            final SessionData sessionData = new SessionData();
            final String resolvedPrompt = sessionData.resolveAvailableVariables(
                "Navigate to https://dev.example.com with password '${neodymium.basicauth.password}' and token '${" + sysKey + "}'"
            );
            final MockSutState sutState = new MockSutState("<div>BasicAuthSecret987!</div>", "hash456");

            final SanitizedPayload payload = sanitizer.sanitize(resolvedPrompt, sutState, sessionData);

            assertFalse(payload.sanitizedPrompt().contains("BasicAuthSecret987!"), "Config password must not leak in prompt.");
            assertFalse(payload.sanitizedPrompt().contains("SysApiSecret654!"), "System secret must not leak in prompt.");
            assertFalse(payload.sanitizedStateText().contains("BasicAuthSecret987!"), "Config password must not leak in state.");
            assertTrue(payload.sanitizedPrompt().contains("[MASKED_VAR_neodymium.basicauth.password]"));
            assertTrue(payload.sanitizedPrompt().contains("[MASKED_VAR_" + sysKey + "]"));
            assertEquals("${neodymium.basicauth.password}", payload.maskToVariableMap().get("[MASKED_VAR_neodymium.basicauth.password]"));
            assertEquals("${" + sysKey + "}", payload.maskToVariableMap().get("[MASKED_VAR_" + sysKey + "]"));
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
    public void testSanitizeInlineUrlCredentialsReversibleInPromptAndOneWayInState()
    {
        Neodymium.clearThreadContext();
        try
        {
            Neodymium.configuration().setProperty("neodymium.basicauth.password", "ConfigUrlPass77!");

            final DefaultContextSanitizer sanitizer = new DefaultContextSanitizer();
            final SessionData sessionData = new SessionData();

            final String rawPrompt = "Open https://cfgUser:ConfigUrlPass77!@cfg.example.com and https://rawUser:HardcodedPass99@raw.example.com/shop";
            final MockSutState sutState = new MockSutState("<a href='https://domUser:DomInjectedPass@evil.example.com'>link</a>", "hash789");

            final SanitizedPayload payload = sanitizer.sanitize(rawPrompt, sutState, sessionData);

            // Config-backed URL password preserves reversible [MASKED_VAR_*] token
            assertTrue(payload.sanitizedPrompt().contains("https://cfgUser:[MASKED_VAR_neodymium.basicauth.password]@cfg.example.com"));
            // Hardcoded URL password in trusted prompt gets reversible [MASKED_URL_PASSWORD_1]
            assertTrue(payload.sanitizedPrompt().contains("https://rawUser:[MASKED_URL_PASSWORD_1]@raw.example.com/shop"));
            assertFalse(payload.sanitizedPrompt().contains("HardcodedPass99"));
            assertEquals("HardcodedPass99", payload.maskToVariableMap().get("[MASKED_URL_PASSWORD_1]"));

            // Untrusted DOM URL password gets one-way [REDACTED] and is NOT added to maskToVariableMap
            assertTrue(payload.sanitizedStateText().contains("https://domUser:[REDACTED]@evil.example.com"));
            assertFalse(payload.sanitizedStateText().contains("DomInjectedPass"));
            assertFalse(payload.maskToVariableMap().containsValue("DomInjectedPass"));
        }
        finally
        {
            Neodymium.clearThreadContext();
        }
    }

    @Test
    public void testStepScopedContextRedactsUnreferencedSecretsInDomAndEmbeddedPromptState()
    {
        final DefaultContextSanitizer sanitizer = new DefaultContextSanitizer();
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("refSecret", "RefSecret-111!", true);
        sessionData.putDynamic("unrefSecret", "UnrefSecret-222!", true);

        final String prompt = "Login using ${refSecret}\n\n"
            + "### Current Page State & Interactive Elements:\n"
            + "<div data-leaked='UnrefSecret-222!' data-ref='RefSecret-111!'></div>";
        final MockSutState sutState = new MockSutState("<input value='UnrefSecret-222!'/>", "hash-dom");

        final Set<String> matchedPromptKeys = new LinkedHashSet<>();
        final SanitizedPayload payload = sanitizer.sanitize(
            prompt, sutState, sessionData, Set.of("refSecret"), matchedPromptKeys);

        assertFalse(payload.sanitizedPrompt().contains("UnrefSecret-222!"));
        assertTrue(payload.sanitizedPrompt().contains("data-leaked='[REDACTED]'"),
            "Unreferenced secret in embedded DOM must redact to [REDACTED]");
        assertTrue(payload.sanitizedPrompt().contains("data-ref='[MASKED_VAR_refSecret]'"),
            "Referenced secret keeps reversible mask");
        assertTrue(payload.sanitizedStateText().contains("[REDACTED]"));
        assertFalse(payload.sanitizedStateText().contains("UnrefSecret-222!"));
        assertFalse(payload.maskToVariableMap().containsKey("[MASKED_VAR_unrefSecret]"),
            "Unreferenced secret must not enter reverse map");
        assertEquals("${refSecret}", payload.maskToVariableMap().get("[MASKED_VAR_refSecret]"));
        assertFalse(matchedPromptKeys.contains("unrefSecret"));
    }

    @Test
    public void testStepScopedPromptRedactsUnreferencedSecretsInCurrentPageHeaderAndVerbatimLiterals()
    {
        final DefaultContextSanitizer sanitizer = new DefaultContextSanitizer();
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("refSecret", "RefSecret-111!", true);
        sessionData.putDynamic("unrefSecret", "UnrefSecret-222!", true);
        sessionData.putDynamic("secret.pin", "9017", true);

        // 1. Turn 2+ "### Current Page:" header must redact unreferenced secrets & URL passwords one-way
        final String currentPagePrompt = "### Current Page:\n"
            + "URL: https://domUser:DomInjected@shop.example/orders/9017\n"
            + "Title: Order 9017 Confirmed with UnrefSecret-222!";
        final Set<String> turn2Matched = new LinkedHashSet<>();
        final SanitizedPayload turn2Payload = sanitizer.sanitize(
            currentPagePrompt, null, sessionData, Set.of("refSecret"), turn2Matched);

        assertFalse(turn2Payload.sanitizedPrompt().contains("9017"));
        assertFalse(turn2Payload.sanitizedPrompt().contains("UnrefSecret-222!"));
        assertFalse(turn2Payload.sanitizedPrompt().contains("DomInjected"));
        assertFalse(turn2Payload.sanitizedPrompt().contains("[MASKED_VAR_secret.pin]"));
        assertFalse(turn2Payload.sanitizedPrompt().contains("[MASKED_VAR_unrefSecret]"));
        assertFalse(turn2Payload.sanitizedPrompt().contains("[MASKED_URL_PASSWORD_"));
        assertTrue(turn2Payload.sanitizedPrompt().contains("https://domUser:[REDACTED]@shop.example/orders/[REDACTED]"));
        assertTrue(turn2Payload.sanitizedPrompt().contains("Title: Order [REDACTED] Confirmed with [REDACTED]"));
        assertFalse(turn2Payload.maskToVariableMap().containsKey("[MASKED_VAR_secret.pin]"));
        assertFalse(turn2Payload.maskToVariableMap().containsKey("[MASKED_VAR_unrefSecret]"));
        assertFalse(turn2Payload.maskToVariableMap().containsValue("DomInjected"));
        assertTrue(turn2Matched.isEmpty());

        // 2. Verbatim step literal matching an unreferenced secret must not promote to [MASKED_VAR_...]
        final String verbatimPrompt = "### Test Instruction:\nVerify code \"9017\"";
        final Set<String> verbatimMatched = new LinkedHashSet<>();
        final SanitizedPayload verbatimPayload = sanitizer.sanitize(
            verbatimPrompt, null, sessionData, Set.of(), verbatimMatched);

        assertEquals("### Test Instruction:\nVerify code \"[REDACTED]\"", verbatimPayload.sanitizedPrompt());
        assertTrue(verbatimPayload.maskToVariableMap().isEmpty());
        assertTrue(verbatimMatched.isEmpty());

        // 3. Trusted prefix before "### Current Page:" keeps [MASKED_URL_PASSWORD_1] while suffix stays one-way [REDACTED]
        final String mixedPrompt = "Open https://rawUser:TrustedPass@raw.example.com\n\n"
            + "### Current Page:\n"
            + "URL: https://domUser:DomInjected@evil.example.com";
        final SanitizedPayload mixedPayload = sanitizer.sanitize(
            mixedPrompt, null, sessionData, Set.of(), new LinkedHashSet<>());

        assertTrue(mixedPayload.sanitizedPrompt().contains("https://rawUser:[MASKED_URL_PASSWORD_1]@raw.example.com"));
        assertTrue(mixedPayload.sanitizedPrompt().contains("https://domUser:[REDACTED]@evil.example.com"));
        assertEquals("TrustedPass", mixedPayload.maskToVariableMap().get("[MASKED_URL_PASSWORD_1]"));
        assertFalse(mixedPayload.maskToVariableMap().containsValue("DomInjected"));
    }

    @Test
    public void testTrustedPromptPreservesKnownSensitiveAndNonSensitivePlaceholdersMatchingSecretValue()
    {
        final DefaultContextSanitizer sanitizer = new DefaultContextSanitizer();
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("user.password", "password", true);
        sessionData.putDynamic("password.label", "Enter password", false);

        final String rawPrompt = "Step: Enter ${user.password} into ${password.label} (literal password here)";
        final MockSutState sutState = new MockSutState("<input placeholder='Enter password' data-secret='password'/>", "hash-key-collision");

        final Set<String> matchedPromptKeys = new LinkedHashSet<>();
        final SanitizedPayload payload = sanitizer.sanitize(
            rawPrompt, sutState, sessionData, Set.of("user.password"), matchedPromptKeys);

        assertEquals(
            "Step: Enter ${user.password} into ${password.label} (literal [MASKED_VAR_user.password] here)",
            payload.sanitizedPrompt(),
            "Known sensitive and non-sensitive placeholders must stay intact while literal secret outside ${...} masks"
        );
        assertEquals(
            "<input placeholder='Enter [MASKED_VAR_user.password]' data-secret='[MASKED_VAR_user.password]'/>",
            payload.sanitizedStateText()
        );
        assertEquals("${user.password}", payload.maskToVariableMap().get("[MASKED_VAR_user.password]"));
    }

    @Test
    public void testJudgeVisualRcaAndInteractiveEditDomMarkersRedactOneWayWithoutPrefixPromotion()
    {
        final DefaultContextSanitizer sanitizer = new DefaultContextSanitizer();
        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("refSecret", "RefSecret-111!", true);
        sessionData.putDynamic("unrefSecret", "UnrefSecret-222!", true);

        final String judgePrompt = "## Execution Instruction\nLogin using ${refSecret}\n\n"
            + "## Proposed Action\nAction Value: \"UnrefSecret-222!\"\n\n"
            + "## Live SUT Probe Telemetry (Turn 1 of 3)\nCandidate 1: text=\"UnrefSecret-222!\"\n\n"
            + "## Current DOM Context\n<input value=\"UnrefSecret-222!\" data-ref=\"RefSecret-111!\"/>";
        final Set<String> judgeMatched = new LinkedHashSet<>();
        final SanitizedPayload judgePayload = sanitizer.sanitize(
            judgePrompt,
            null,
            sessionData,
            Set.of("refSecret"),
            judgeMatched,
            LlmSanitizerHelper.collectKnownPlaceholderKeys(sessionData, null),
            false
        );

        assertFalse(judgePayload.sanitizedPrompt().contains("UnrefSecret-222!"));
        assertFalse(judgePayload.sanitizedPrompt().contains("[MASKED_VAR_unrefSecret]"),
            "Non-agent JUDGE prompt must never emit reversible tokens for unreferenced secrets");
        assertTrue(judgePayload.sanitizedPrompt().contains("Action Value: \"[REDACTED]\""));
        assertTrue(judgePayload.sanitizedPrompt().contains("Candidate 1: text=\"[REDACTED]\""));
        assertTrue(judgePayload.sanitizedPrompt().contains("<input value=\"[REDACTED]\" data-ref=\"[MASKED_VAR_refSecret]\"/>"));
        assertTrue(judgeMatched.isEmpty());
        assertFalse(judgePayload.maskToVariableMap().containsKey("[MASKED_VAR_unrefSecret]"));

        // Even with allowPrefixSecretPromotion=true, untrusted VisualRca & Judge markers must redact one-way
        final String visualRcaPrompt = "Failed Instruction: Check RefSecret-111!\n"
            + "Current Page URL: https://u:UrlPass!99@app.example/cb?s=UnrefSecret-222!\n"
            + "Current Page Title: Profile UnrefSecret-222!\n\n"
            + "## Active Form Validation State\n- field validationMessage=\"UnrefSecret-222!\"";
        final Set<String> rcaMatched = new LinkedHashSet<>();
        final SanitizedPayload rcaPayload = sanitizer.sanitize(
            visualRcaPrompt, null, sessionData, Set.of("refSecret"), rcaMatched);
        assertFalse(rcaPayload.sanitizedPrompt().contains("UnrefSecret-222!"));
        assertFalse(rcaPayload.sanitizedPrompt().contains("UrlPass!99"));
        assertFalse(rcaPayload.sanitizedPrompt().contains("[MASKED_VAR_unrefSecret]"));
        assertFalse(rcaPayload.sanitizedPrompt().contains("[MASKED_URL_PASSWORD_"));
        assertTrue(rcaPayload.sanitizedPrompt().contains("https://u:[REDACTED]@app.example/cb?s=[REDACTED]"));
        assertTrue(rcaPayload.sanitizedPrompt().contains("validationMessage=\"[REDACTED]\""));
        assertFalse(rcaMatched.contains("unrefSecret"));
        assertFalse(rcaPayload.maskToVariableMap().containsValue("UrlPass!99"));

        final String interactiveEditPrompt = "Original failed instruction: \"Enter RefSecret-111!\"\n"
            + "Current simplified DOM state:\n```html\n<input value=\"UnrefSecret-222!\"/>\n```";
        final Set<String> editMatched = new LinkedHashSet<>();
        final SanitizedPayload editPayload = sanitizer.sanitize(
            interactiveEditPrompt, null, sessionData, Set.of("refSecret"), editMatched);
        assertFalse(editPayload.sanitizedPrompt().contains("UnrefSecret-222!"));
        assertFalse(editPayload.sanitizedPrompt().contains("[MASKED_VAR_unrefSecret]"));
        assertTrue(editPayload.sanitizedPrompt().contains("<input value=\"[REDACTED]\"/>"));
        assertFalse(editMatched.contains("unrefSecret"));
    }
}
