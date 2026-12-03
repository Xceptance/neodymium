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
package org.neodymium.ai.pipeline.steps;

import com.fasterxml.jackson.databind.node.TextNode;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Unit tests verifying sensitive tool-call argument masking in {@link AgentToolLoopStep}.
 *
 * @author AI-generated: Gemini 4 Neon
 * @author Xceptance GmbH 2026
 */
public class AgentToolLoopStepLogRedactionTest
{
    @Test
    public void testLiteralPasswordIsMaskedWhilePlaceholderAndNormalArgsRemainVisible()
    {
        Assertions.assertEquals("\"***\"",
                AgentToolLoopStep.formatToolCallArgForLog("password", TextNode.valueOf("mySecret123")));
        Assertions.assertEquals("\"***\"",
                AgentToolLoopStep.formatToolCallArgForLog("Password", TextNode.valueOf("mySecret123")));
        Assertions.assertEquals("\"***\"",
                AgentToolLoopStep.formatToolCallArgForLog("token", TextNode.valueOf("tok_live_abc")));
        Assertions.assertEquals("\"${basicAuthPass}\"",
                AgentToolLoopStep.formatToolCallArgForLog("password", TextNode.valueOf("${basicAuthPass}")));
        Assertions.assertEquals("\"https://example.com\"",
                AgentToolLoopStep.formatToolCallArgForLog("url", TextNode.valueOf("https://example.com")));
        Assertions.assertEquals("\"\"",
                AgentToolLoopStep.formatToolCallArgForLog("password", TextNode.valueOf("")));
    }
}
