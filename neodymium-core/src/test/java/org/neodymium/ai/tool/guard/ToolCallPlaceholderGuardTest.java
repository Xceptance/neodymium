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
package org.neodymium.ai.tool.guard;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.tool.SimpleToolContext;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolRegistry;
import org.neodymium.ai.tool.guard.InterceptionVerdict.Decision;

/**
 * Unit tests for {@link ToolCallPlaceholderGuard} verifying the simplified Option 2 fail-safe contract:
 * sentinel blocking (raw and multi-pass percent-encoded), strict step-scoped recommendation gating,
 * step-scoped bare sensitive key recovery, standalone outer-quoted sensitive placeholder rejection,
 * and zero false-positive rejection on JSON/SQL payloads or spliced placeholders.
 *
 * @author AI-generated: Claude Sonnet 4.6
 * @author Xceptance GmbH 2026
 */
public final class ToolCallPlaceholderGuardTest
{
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private final ToolCallPlaceholderGuard guard = new ToolCallPlaceholderGuard();

    private static SimpleToolContext createContext(final SessionData sessionData, final String stepInstruction)
    {
        final ExecutionContext execCtx = new ExecutionContext(sessionData);
        if (stepInstruction != null)
        {
            final PlaybookStep step = new PlaybookStep(stepInstruction);
            step.setRawInstruction(stepInstruction);
            execCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step);
            execCtx.getTransientData().put("KEY_CURRENT_STEP_RAW_INSTRUCTION", stepInstruction);
            execCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, stepInstruction);
        }
        final SimpleToolContext toolCtx = new SimpleToolContext(new ToolRegistry());
        toolCtx.setVariable("neodymium.executionContext", execCtx);
        return toolCtx;
    }

    @Test
    public void testRejectsRawAndEncodedSentinelsWhileAllowingProseAndExemptTools()
    {
        final SessionData data = new SessionData();
        data.putDynamic("serviceSecret", "SecretVal!99", true);
        final SimpleToolContext scopedCtx = createContext(data, "Login using ${serviceSecret}");

        for (final String sentinel : new String[]{
            "[SENSITIVE_VALUE]",
            "[REDACTED]",
            "[MASKED_VAR_serviceSecret]",
            "[MASKED_URL_PASSWORD_1]",
            "%5BSENSITIVE_VALUE%5D",
            "%255BMASKED_VAR_serviceSecret%255D"
        })
        {
            final ToolCall badFill = new ToolCall("c-sent", "fill",
                MAPPER.createObjectNode().put("selector", "#pwd").put("text", sentinel));
            final InterceptionVerdict verdict = this.guard.intercept(badFill, scopedCtx);
            Assertions.assertEquals(Decision.RETRY_WITH_FEEDBACK, verdict.decision(),
                "Sentinel must be blocked: " + sentinel);
            Assertions.assertTrue(verdict.rejectionResult().content().contains("${serviceSecret}"),
                "Step-scoped rejection must recommend step sensitive placeholder: " + verdict.rejectionResult().content());
        }

        // Unscoped instruction must NOT leak available sensitive variable names in recommendation
        final SimpleToolContext unscopedCtx = createContext(data, null);
        final ToolCall unscopedBadNav = new ToolCall("c-unscoped", "navigate",
            MAPPER.createObjectNode().put("url", "https://example.test/api?token=[MASKED_VAR_serviceSecret]"));
        final InterceptionVerdict unscopedVerdict = this.guard.intercept(unscopedBadNav, unscopedCtx);
        Assertions.assertEquals(Decision.RETRY_WITH_FEEDBACK, unscopedVerdict.decision());
        Assertions.assertFalse(unscopedVerdict.rejectionResult().content().contains("${serviceSecret}"),
            "Unscoped rejection must not advertise step-external sensitive variable names");

        // Sentinels on PROSE fields and exempt meta tools remain allowed
        final ToolCall proseCall = new ToolCall("c-prose", "click",
            MAPPER.createObjectNode().put("selector", "#submit").put("reasoning", "Used [SENSITIVE_VALUE] safely"));
        Assertions.assertEquals(Decision.ALLOW, this.guard.intercept(proseCall, scopedCtx).decision());

        final ToolCall completeCall = new ToolCall("c-done", "complete_step",
            MAPPER.createObjectNode().put("summary", "Logged in with [REDACTED]"));
        Assertions.assertEquals(Decision.ALLOW, this.guard.intercept(completeCall, scopedCtx).decision());

        // ToolContext takes precedence over stale ThreadLocal ExecutionContext
        final ExecutionContext prevActive = ExecutionContext.getActiveContext();
        final SessionData staleData = new SessionData();
        final ExecutionContext staleThreadExec = new ExecutionContext(staleData);
        staleThreadExec.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Plain step");
        ExecutionContext.setActiveContext(staleThreadExec);
        try
        {
            final ToolCall badInToolCtx = new ToolCall("c-tl", "fill",
                MAPPER.createObjectNode().put("selector", "#pwd").put("text", "[SENSITIVE_VALUE]"));
            final InterceptionVerdict tlVerdict = this.guard.intercept(badInToolCtx, scopedCtx);
            Assertions.assertEquals(Decision.RETRY_WITH_FEEDBACK, tlVerdict.decision());
            Assertions.assertTrue(tlVerdict.rejectionResult().content().contains("${serviceSecret}"),
                "ToolContext ExecutionContext must win over stale ThreadLocal: " + tlVerdict.rejectionResult().content());
        }
        finally
        {
            ExecutionContext.setActiveContext(prevActive);
        }

        // Literal masking sentinels remain blocked even when SessionData is null
        final SimpleToolContext nullDataCtx = new SimpleToolContext(new ToolRegistry());
        final ToolCall nullDataBadFill = new ToolCall("c-nulldata", "fill",
            MAPPER.createObjectNode().put("selector", "#pwd").put("text", "[SENSITIVE_VALUE]"));
        final InterceptionVerdict nullDataVerdict = this.guard.intercept(nullDataBadFill, nullDataCtx);
        Assertions.assertEquals(Decision.RETRY_WITH_FEEDBACK, nullDataVerdict.decision());

        // Step-authored literal [REDACTED] is allowed on that step (both with and without SessionData), while other sentinels remain blocked
        final SimpleToolContext redactedAuthoredCtx = createContext(data, "Verify \".ssn-mask\" shows \"[REDACTED]\"");
        final SimpleToolContext redactedNullDataCtx = createContext(null, "Verify \".ssn-mask\" shows \"[REDACTED]\"");
        final ToolCall verifyRedacted = new ToolCall("c-redacted-ui", "assert_text",
            MAPPER.createObjectNode().put("selector", ".ssn-mask").put("expectedText", "[REDACTED]"));
        Assertions.assertEquals(Decision.ALLOW, this.guard.intercept(verifyRedacted, redactedAuthoredCtx).decision());
        Assertions.assertEquals(Decision.ALLOW, this.guard.intercept(verifyRedacted, redactedNullDataCtx).decision());

        for (final String stillBlocked : new String[]{"[SENSITIVE_VALUE]", "[MASKED_VAR_serviceSecret]", "[REDACTED] [SENSITIVE_VALUE]"})
        {
            final ToolCall badCall = new ToolCall("c-still-blocked", "assert_text",
                MAPPER.createObjectNode().put("selector", ".ssn-mask").put("expectedText", stillBlocked));
            Assertions.assertEquals(Decision.RETRY_WITH_FEEDBACK, this.guard.intercept(badCall, redactedAuthoredCtx).decision(),
                "Non-[REDACTED] sentinels must remain blocked even when [REDACTED] is authored: " + stillBlocked);
        }

        final SimpleToolContext plainCtx = createContext(data, "Verify \".ssn-mask\" shows masked data");
        for (final String unauthoredRedacted : new String[]{"[REDACTED]", "%5BREDACTED%5D"})
        {
            final ToolCall call = new ToolCall("c-unauthored", "assert_text",
                MAPPER.createObjectNode().put("selector", ".ssn-mask").put("expectedText", unauthoredRedacted));
            Assertions.assertEquals(Decision.RETRY_WITH_FEEDBACK, this.guard.intercept(call, plainCtx).decision());
        }
    }

    @Test
    public void testRecoversBareSensitiveKeyOnlyWithinStepExplicitAndSensitiveScope()
    {
        final SessionData data = new SessionData();
        data.putDynamic("serviceToken", "tok-nested-9876", true);
        data.putDynamic("otherSecret", "Other!456", true);
        data.putDynamic("labelWord", "username", false);

        final SimpleToolContext ctx = createContext(data, "Enter ${serviceToken} and fill labelWord");

        // Explicit sensitive key passed bare in DATA field -> deliberated to ${serviceToken}
        final ToolCall bareStepSecret = new ToolCall("c-bare-ok", "fill",
            MAPPER.createObjectNode().put("selector", "#tok").put("text", "serviceToken"));
        final InterceptionVerdict recovered = this.guard.intercept(bareStepSecret, ctx);
        Assertions.assertEquals(Decision.DELIBERATED, recovered.decision());
        Assertions.assertEquals("${serviceToken}", recovered.adjustedCall().arguments().path("text").asText());

        // Sensitive key NOT in explicit step scope stays literal
        final ToolCall unreferencedSecret = new ToolCall("c-bare-out", "fill",
            MAPPER.createObjectNode().put("selector", "#help").put("text", "otherSecret"));
        Assertions.assertEquals(Decision.ALLOW, this.guard.intercept(unreferencedSecret, ctx).decision());

        // Non-sensitive step variable stays literal (no over-aggressive rewriting of label text)
        final ToolCall nonSensitiveBare = new ToolCall("c-bare-nonsens", "fill",
            MAPPER.createObjectNode().put("selector", "#lbl").put("text", "labelWord"));
        Assertions.assertEquals(Decision.ALLOW, this.guard.intercept(nonSensitiveBare, ctx).decision());

        // Non-DATA field (selector) is never normalized as bare key
        final ToolCall selectorCall = new ToolCall("c-sel", "click",
            MAPPER.createObjectNode().put("selector", "serviceToken"));
        Assertions.assertEquals(Decision.ALLOW, this.guard.intercept(selectorCall, ctx).decision());
    }

    @Test
    public void testOuterQuotedSensitivePlaceholderRejectedOnlyForStandaloneWholeValue()
    {
        final SessionData data = new SessionData();
        data.putDynamic("serviceSecret", "Pass!99", true);
        data.putDynamic("searchTerm", "table", false);
        data.putDynamic("secret.pin", "9017", true);

        final SimpleToolContext ctx = createContext(data, "Submit ${serviceSecret} and ${searchTerm}");

        // Standalone single- or double-quoted whole sensitive placeholder -> rejected
        final ToolCall singleQuoted = new ToolCall("q1", "fill",
            MAPPER.createObjectNode().put("selector", "#pwd").put("text", "'${serviceSecret}'"));
        Assertions.assertEquals(Decision.RETRY_WITH_FEEDBACK, this.guard.intercept(singleQuoted, ctx).decision());

        final ToolCall doubleQuoted = new ToolCall("q2", "fill",
            MAPPER.createObjectNode().put("selector", "#pwd").put("text", "\"${serviceSecret}\""));
        Assertions.assertEquals(Decision.RETRY_WITH_FEEDBACK, this.guard.intercept(doubleQuoted, ctx).decision());

        // JSON / SQL / structured payloads embedding quoted sensitive placeholders -> ALLOWED (no deadlock!)
        final ObjectNode jsonArgs = MAPPER.createObjectNode()
            .put("selector", "#payload")
            .put("text", "{\"password\":\"${serviceSecret}\"}");
        Assertions.assertEquals(Decision.ALLOW,
            this.guard.intercept(new ToolCall("q3", "fill", jsonArgs), ctx).decision());

        final ObjectNode sqlArgs = MAPPER.createObjectNode()
            .put("selector", "#query")
            .put("text", "SELECT * FROM users WHERE pin = '${serviceSecret}'");
        Assertions.assertEquals(Decision.ALLOW,
            this.guard.intercept(new ToolCall("q4", "fill", sqlArgs), ctx).decision());

        // Non-sensitive outer-quoted placeholder -> ALLOWED
        final ToolCall nonSensQuoted = new ToolCall("q5", "fill",
            MAPPER.createObjectNode().put("selector", "#q").put("text", "\"${searchTerm}\""));
        Assertions.assertEquals(Decision.ALLOW, this.guard.intercept(nonSensQuoted, ctx).decision());

        // Spliced sensitive placeholder produced by LlmSanitizerHelper round-trip -> ALLOWED (breaks #487 Scenario 1 deadlock)
        final ToolCall spliced = new ToolCall("q6", "assert_text",
            MAPPER.createObjectNode().put("selector", "#order").put("expectedText", "82${secret.pin}49"));
        Assertions.assertEquals(Decision.ALLOW, this.guard.intercept(spliced, ctx).decision());
    }
}
