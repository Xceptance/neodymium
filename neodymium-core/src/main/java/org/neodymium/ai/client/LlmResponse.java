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
package org.neodymium.ai.client;

import java.util.Collections;
import java.util.List;
import org.neodymium.ai.tool.ToolCall;

/**
 * Immutable record representing the response data returned by an LLM provider.
 * Supports both raw text output and native deserialized tool calls, as well as truncation metadata.
 *
 * @param content the raw text or JSON string content returned by the model
 * @param tokenUsage the token metrics for the executed request
 * @param modelName the identifier of the specific model that processed the request
 * @param toolCalls native deserialized tool calls returned by the model, if any
 * @param thinking internal reasoning or thinking process produced by the model, if any
 * @param truncated whether output generation was truncated due to hitting an output token limit
 * @param finishReason provider-neutral finish reason string (e.g. {@code "STOP"}, {@code "LENGTH"}), if available
 *
 * @author AI-generated: Gemini 3.7 Flash
 * @author Xceptance GmbH 2026
 */
public record LlmResponse(
    String content,
    TokenUsage tokenUsage,
    String modelName,
    List<ToolCall> toolCalls,
    String thinking,
    boolean truncated,
    String finishReason
)
{
    /**
     * Canonical constructor performing defensive copying of toolCalls and normalizing truncation metadata.
     */
    public LlmResponse(
        final String content,
        final TokenUsage tokenUsage,
        final String modelName,
        final List<ToolCall> toolCalls,
        final String thinking,
        final boolean truncated,
        final String finishReason
    )
    {
        this.content = content;
        this.tokenUsage = tokenUsage;
        this.modelName = modelName;
        this.toolCalls = toolCalls == null ? Collections.emptyList() : List.copyOf(toolCalls);
        this.thinking = thinking;
        this.finishReason = finishReason;
        this.truncated = truncated || "LENGTH".equalsIgnoreCase(finishReason);
    }

    /**
     * Convenience constructor with explicit truncation flag and inferred finish reason.
     */
    public LlmResponse(
        final String content,
        final TokenUsage tokenUsage,
        final String modelName,
        final List<ToolCall> toolCalls,
        final String thinking,
        final boolean truncated
    )
    {
        this(content, tokenUsage, modelName, toolCalls, thinking, truncated, truncated ? "LENGTH" : null);
    }

    /**
     * Convenience constructor without truncation metadata.
     */
    public LlmResponse(
        final String content,
        final TokenUsage tokenUsage,
        final String modelName,
        final List<ToolCall> toolCalls,
        final String thinking
    )
    {
        this(content, tokenUsage, modelName, toolCalls, thinking, false, null);
    }

    /**
     * Convenience constructor without thinking process or truncation metadata.
     */
    public LlmResponse(
        final String content,
        final TokenUsage tokenUsage,
        final String modelName,
        final List<ToolCall> toolCalls
    )
    {
        this(content, tokenUsage, modelName, toolCalls, null, false, null);
    }

    /**
     * Convenience constructor without native tool calls, thinking, or truncation metadata.
     */
    public LlmResponse(
        final String content,
        final TokenUsage tokenUsage,
        final String modelName
    )
    {
        this(content, tokenUsage, modelName, Collections.emptyList(), null, false, null);
    }

    /**
     * Whether this response contains one or more native tool calls.
     *
     * @return true if tool calls are present
     */
    public boolean hasToolCalls()
    {
        return this.toolCalls != null && !this.toolCalls.isEmpty();
    }

    /**
     * Whether this response contains thinking or reasoning text.
     *
     * @return true if thinking is present
     */
    public boolean hasThinking()
    {
        return this.thinking != null && !this.thinking.isBlank();
    }

    /**
     * Whether the model output was truncated (e.g., because {@code maxOutputTokens} was reached).
     *
     * @return true if the response was truncated
     */
    public boolean isTruncated()
    {
        return this.truncated;
    }
}
