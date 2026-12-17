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

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.prompt.SanitizationContext;
import org.neodymium.ai.tool.ToolCall;
import org.neodymium.ai.tool.ToolCallFieldWalker;
import org.neodymium.ai.tool.ToolCallFieldWalker.FieldMeta;
import org.neodymium.ai.tool.ToolCallFieldWalker.FieldRole;
import org.neodymium.ai.tool.ToolContext;

/**
 * Lightweight pre-execution {@link ToolInterceptor} preventing masking sentinel substitution
 * (such as {@code [SENSITIVE_VALUE]}, {@code [REDACTED]}, {@code [MASKED_VAR_*]}, or
 * {@code [MASKED_URL_PASSWORD_*]} including percent-encoded variants), recovering allowlisted bare
 * sensitive keys into canonical {@code ${key}} placeholders, and rejecting standalone sensitive
 * placeholders wrapped in outer literal quotes.
 *
 * @author AI-generated: GPT-5.4
 * @author Xceptance GmbH 2026
 */
public final class ToolCallPlaceholderGuard implements ToolInterceptor
{
    private static final Set<String> EXEMPT_TOOLS = Set.of(
        "complete_step", "fail_step", "screenshot", "take_screenshot", "list_tabs", "request_context");

    private static final String REDACTED_MARKER = "[REDACTED]";

    private static final List<String> SENTINEL_MARKERS = List.of(
        "[SENSITIVE_VALUE]",
        REDACTED_MARKER,
        "[MASKED_VAR_",
        "[MASKED_URL_PASSWORD_");

    private record Rejection(String reason, String recommendation)
    {
    }

    /**
     * Constructs a {@link ToolCallPlaceholderGuard}.
     */
    public ToolCallPlaceholderGuard()
    {
    }

    @Override
    public InterceptionVerdict intercept(final ToolCall call, final ToolContext context)
    {
        if (call == null || call.toolName() == null || call.arguments() == null)
        {
            return InterceptionVerdict.allow("No tool call arguments to validate");
        }

        final String cleanTool = ToolCallFieldWalker.normalizeToolName(call.toolName());
        if (EXEMPT_TOOLS.contains(cleanTool))
        {
            return InterceptionVerdict.allow("Control tool exempt from placeholder guard");
        }

        final ExecutionContext execContext = resolveExecutionContext(context);
        final SessionData sessionData = execContext != null ? execContext.getSessionData() : null;
        final SanitizationContext sanitizationContext = execContext != null
            ? SanitizationContext.forExecutionContext(execContext, sessionData, true)
            : SanitizationContext.unscoped(null);
        final boolean allowLiteralRedacted = isLiteralRedactedAuthoredInStep(sanitizationContext);
        final AtomicReference<Rejection> rejectionRef = new AtomicReference<>();
        final AtomicBoolean rewrittenRef = new AtomicBoolean(false);

        final ToolCall walked = ToolCallFieldWalker.walkToolCall(call, (value, role, meta) ->
        {
            if (rejectionRef.get() != null || value == null || value.isEmpty() || meta.isDomMetadata())
            {
                return value;
            }
            return inspectAndMaybeRewriteField(
                value, role, meta, sanitizationContext, allowLiteralRedacted, rejectionRef, rewrittenRef);
        });

        final Rejection rejection = rejectionRef.get();
        if (rejection != null)
        {
            return InterceptionVerdict.retryWithFeedback(call.callId(), rejection.reason(), rejection.recommendation());
        }
        if (rewrittenRef.get() && walked != null)
        {
            return InterceptionVerdict.deliberated(walked, "Normalized step-scoped bare sensitive placeholder argument(s)");
        }
        return InterceptionVerdict.allow("Placeholder guard passed");
    }

    private String inspectAndMaybeRewriteField(
            final String value,
            final FieldRole role,
            final FieldMeta meta,
            final SanitizationContext ctx,
            final boolean allowLiteralRedacted,
            final AtomicReference<Rejection> rejectionRef,
            final AtomicBoolean rewrittenRef)
    {
        if (role != FieldRole.PROSE && containsSentinel(value, allowLiteralRedacted))
        {
            rejectionRef.set(new Rejection(
                "Tool argument '" + meta.fieldName() + "' contains a literal masking sentinel instead of a concrete value or placeholder.",
                buildSentinelRecommendation(ctx)));
            return value;
        }

        if (role == FieldRole.PROSE || meta.isScriptCode() || meta.isVariableNameField())
        {
            return value;
        }

        if (role != FieldRole.DATA && role != FieldRole.URL)
        {
            return value;
        }

        if (meta.isBareSensitiveField())
        {
            final String trimmed = value.trim();
            if (!trimmed.isEmpty()
                && !trimmed.contains("${")
                && !trimmed.startsWith("$")
                && ctx.explicitStepVariables().contains(trimmed)
                && ctx.sensitiveAllowedVariables().contains(trimmed))
            {
                rewrittenRef.set(true);
                return "${" + trimmed + "}";
            }
        }

        if (value.contains("${") && !ctx.sensitiveAllowedVariables().isEmpty())
        {
            final Rejection quoteRejection = checkOuterQuotedSensitivePlaceholder(value, meta, ctx);
            if (quoteRejection != null)
            {
                rejectionRef.set(quoteRejection);
                return value;
            }
        }

        return value;
    }

    private static Rejection checkOuterQuotedSensitivePlaceholder(
            final String value,
            final FieldMeta meta,
            final SanitizationContext ctx)
    {
        final String trimmed = value.trim();
        if (trimmed.length() < 5)
        {
            return null;
        }
        final char first = trimmed.charAt(0);
        final char last = trimmed.charAt(trimmed.length() - 1);
        if ((first != '\'' && first != '"') || first != last)
        {
            return null;
        }
        final String inner = trimmed.substring(1, trimmed.length() - 1).trim();
        if (!inner.startsWith("${") || !inner.endsWith("}") || inner.indexOf('}') != inner.length() - 1)
        {
            return null;
        }
        final String secretKey = inner.substring(2, inner.length() - 1);
        if (ctx.sensitiveAllowedVariables().contains(secretKey))
        {
            return new Rejection(
                "Sensitive placeholder '${" + secretKey + "}' in '" + meta.fieldName() + "' is wrapped in literal outer quotes.",
                "Pass ${" + secretKey + "} directly without outer quotes so its runtime value resolves cleanly.");
        }
        return null;
    }

    private static boolean isLiteralRedactedAuthoredInStep(final SanitizationContext ctx)
    {
        if (ctx == null || ctx.stepTemplates().isEmpty())
        {
            return false;
        }
        for (final String template : ctx.stepTemplates())
        {
            if (template != null && template.toUpperCase(Locale.ROOT).contains(REDACTED_MARKER))
            {
                return true;
            }
        }
        return false;
    }

    private static boolean containsSentinel(final String value, final boolean allowLiteralRedacted)
    {
        String current = value;
        for (int pass = 0; pass <= 2; pass++)
        {
            if (hasSentinelMarker(current, allowLiteralRedacted))
            {
                return true;
            }
            if (pass == 2 || current.indexOf('%') < 0)
            {
                break;
            }
            final String decoded = decodePercentSinglePass(current);
            if (decoded.equals(current))
            {
                break;
            }
            current = decoded;
        }
        return false;
    }

    private static boolean hasSentinelMarker(final String value, final boolean allowLiteralRedacted)
    {
        final String upper = value.toUpperCase(Locale.ROOT);
        for (final String marker : SENTINEL_MARKERS)
        {
            if (allowLiteralRedacted && REDACTED_MARKER.equals(marker))
            {
                continue;
            }
            if (upper.contains(marker))
            {
                return true;
            }
        }
        return false;
    }

    private static String decodePercentSinglePass(final String input)
    {
        final int len = input.length();
        final StringBuilder out = new StringBuilder(len);
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int i = 0;
        while (i < len)
        {
            if (input.charAt(i) == '%' && i + 2 < len)
            {
                final int hi = Character.digit(input.charAt(i + 1), 16);
                final int lo = Character.digit(input.charAt(i + 2), 16);
                if (hi >= 0 && lo >= 0)
                {
                    bytes.write((hi << 4) | lo);
                    i += 3;
                    continue;
                }
            }
            if (bytes.size() > 0)
            {
                out.append(bytes.toString(StandardCharsets.UTF_8));
                bytes.reset();
            }
            out.append(input.charAt(i));
            i++;
        }
        if (bytes.size() > 0)
        {
            out.append(bytes.toString(StandardCharsets.UTF_8));
        }
        return out.toString();
    }

    private static String buildSentinelRecommendation(final SanitizationContext ctx)
    {
        if (ctx.strictStepScoped() && !ctx.sensitiveAllowedVariables().isEmpty())
        {
            final StringBuilder sb = new StringBuilder("Do not substitute masking markers. Pass the exact placeholder(s) verbatim: ");
            boolean first = true;
            for (final String key : ctx.sensitiveAllowedVariables())
            {
                if (!first)
                {
                    sb.append(", ");
                }
                sb.append("${").append(key).append("}");
                first = false;
            }
            sb.append(".");
            return sb.toString();
        }
        return "Do not use masking sentinels like '[SENSITIVE_VALUE]' or '[REDACTED]'. Use the concrete literal or the step's ${variable} placeholder.";
    }

    private static ExecutionContext resolveExecutionContext(final ToolContext context)
    {
        if (context != null)
        {
            final ExecutionContext fromTool = context.getVariable("neodymium.executionContext", ExecutionContext.class).orElse(null);
            if (fromTool != null)
            {
                return fromTool;
            }
        }
        return ExecutionContext.getActiveContext();
    }
}
