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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.pipeline.ExecutionContext;

/**
 * Unit tests for the simplified step-scoped {@link SanitizationContext} contract covering step and sub-step
 * placeholder collection, synthetic parent header filtering, stored variable gating, compound secret detection,
 * and template/execution-context factory methods.
 *
 * @author AI-generated: Claude Sonnet 4.6
 * @author Xceptance GmbH 2026
 */
public final class SanitizationContextTest
{
    @Test
    public void testForStepCollectsDescendantsSkipsSyntheticHeadersAndSeparatesStoredVariables()
    {
        final SessionData data = new SessionData();
        data.putDynamic("searchTerm", "table", false);
        data.putDynamic("childVar", "desk", false);
        data.putDynamic("synthVar", "IgnoredParent", false);
        data.putDynamic("secret.pin", "9017", true);
        data.putDynamic("unreferencedSecret", "Hidden!99", true);
        data.putStored("storedOrderId", "ORD-555", false);
        data.putStored("storedSecret", "S3cr3t!", true);

        final PlaybookStep synthParent = new PlaybookStep("Substeps begining with ${synthVar}");
        synthParent.setRawInstruction("Substeps beginning with ${synthVar}");

        final PlaybookStep parent = new PlaybookStep("Search ${searchTerm}");
        parent.setRawInstruction("Search ${searchTerm}");
        parent.setParent(synthParent);

        final PlaybookStep child = new PlaybookStep("Pick ${childVar} with ${secret.pin}");
        child.setRawInstruction("Pick ${childVar} with ${secret.pin}");
        parent.setSubSteps(List.of(child));

        final SanitizationContext withStored = SanitizationContext.forStep(parent, data);
        Assertions.assertTrue(withStored.strictStepScoped());
        Assertions.assertEquals(Set.of("searchTerm", "childVar", "secret.pin"), withStored.explicitStepVariables());
        Assertions.assertEquals(Set.of("storedOrderId", "storedSecret"), withStored.storedVariables());
        Assertions.assertTrue(withStored.allowedVariables().containsAll(
            Set.of("searchTerm", "childVar", "secret.pin", "storedOrderId", "storedSecret")));
        Assertions.assertFalse(withStored.allowedVariables().contains("synthVar"));
        Assertions.assertEquals(Set.of("secret.pin", "storedSecret"), withStored.sensitiveAllowedVariables());
        Assertions.assertTrue(withStored.redactOnlySecrets().containsKey("unreferencedSecret"));
        Assertions.assertEquals("Hidden!99", withStored.redactOnlySecrets().get("unreferencedSecret"));
        Assertions.assertFalse(withStored.redactOnlySecrets().containsKey("secret.pin"));
        Assertions.assertFalse(withStored.redactOnlySecrets().containsKey("storedSecret"));

        final SanitizationContext withoutStored = SanitizationContext.forStepWithoutStoredVariables(parent, data);
        Assertions.assertTrue(withoutStored.strictStepScoped());
        Assertions.assertEquals(Set.of("searchTerm", "childVar", "secret.pin"), withoutStored.explicitStepVariables());
        Assertions.assertTrue(withoutStored.storedVariables().isEmpty());
        Assertions.assertEquals(Set.of("searchTerm", "childVar", "secret.pin"), withoutStored.allowedVariables());
        Assertions.assertEquals(Set.of("secret.pin"), withoutStored.sensitiveAllowedVariables());
        Assertions.assertTrue(withoutStored.redactOnlySecrets().containsKey("storedSecret"));
        Assertions.assertTrue(withoutStored.redactOnlySecrets().containsKey("unreferencedSecret"));

        Assertions.assertTrue(SanitizationContext.isSyntheticSubstepsHeader("Substeps begining with ${foo}"));
        Assertions.assertTrue(SanitizationContext.isSyntheticSubstepsHeader("  Substeps beginning with Step 1  "));
        Assertions.assertFalse(SanitizationContext.isSyntheticSubstepsHeader("Search ${searchTerm}"));
        Assertions.assertFalse(SanitizationContext.isSyntheticSubstepsHeader(null));
    }

    @Test
    public void testForExecutionContextResolvesStepMergedInstructionsAndStrictWhenStepAbsent()
    {
        final SessionData data = new SessionData();
        data.putDynamic("searchTerm", "table", false);
        data.putDynamic("secret.pin", "9017", true);
        data.putDynamic("unrelatedVar", "chair", false);
        data.putDynamic("unreferencedSecret", "Hidden!99", true);
        data.putStored("storedOrderId", "ORD-555", false);

        // When KEY_CURRENT_PLAYBOOK_STEP is present, step templates win over unrelated transient instruction
        final ExecutionContext execCtx = new ExecutionContext(data);
        final PlaybookStep step = new PlaybookStep("Find ${searchTerm}");
        step.setRawInstruction("Find ${searchTerm}");
        execCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP, step);
        execCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Unrelated ${secret.pin}");

        final SanitizationContext stepWins = SanitizationContext.forExecutionContext(execCtx, data, true);
        Assertions.assertTrue(stepWins.strictStepScoped());
        Assertions.assertEquals(Set.of("searchTerm"), stepWins.explicitStepVariables());
        Assertions.assertFalse(stepWins.allowedVariables().contains("unrelatedVar"));
        Assertions.assertTrue(stepWins.storedVariables().contains("storedOrderId"));
        Assertions.assertTrue(stepWins.redactOnlySecrets().containsKey("secret.pin"));

        // When KEY_CURRENT_PLAYBOOK_STEP is absent, merged transient instructions supply placeholders
        final ExecutionContext steplessWithVars = new ExecutionContext(data);
        steplessWithVars.getTransientData().put("KEY_CURRENT_STEP_RAW_INSTRUCTION", "First ${searchTerm}");
        steplessWithVars.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Then ${secret.pin}");
        final SanitizationContext mergedOnly = SanitizationContext.forExecutionContext(steplessWithVars, data, false);
        Assertions.assertTrue(mergedOnly.strictStepScoped());
        Assertions.assertEquals(Set.of("searchTerm", "secret.pin"), mergedOnly.explicitStepVariables());

        // When step is absent and instruction has no ${...}, strictWhenStepAbsent controls strict scoping
        final ExecutionContext plainInstrCtx = new ExecutionContext(data);
        plainInstrCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Click Submit");

        final SanitizationContext strictPlain = SanitizationContext.forExecutionContext(plainInstrCtx, data, true);
        Assertions.assertTrue(strictPlain.strictStepScoped());
        Assertions.assertTrue(strictPlain.redactOnlySecrets().containsKey("unreferencedSecret"));

        final SanitizationContext laxPlain = SanitizationContext.forExecutionContext(plainInstrCtx, data, false);
        Assertions.assertFalse(laxPlain.strictStepScoped());
        Assertions.assertTrue(laxPlain.redactOnlySecrets().isEmpty());

        // Stepless transient fallback ignores synthetic "Substeps begining with ..." headers
        data.putDynamic("synthVar", "Ignored", false);
        final ExecutionContext synthOnlyCtx = new ExecutionContext(data);
        synthOnlyCtx.getTransientData().put("KEY_CURRENT_STEP_RAW_INSTRUCTION", "Substeps begining with ${synthVar}");
        synthOnlyCtx.getTransientData().put(ExecutionContext.KEY_CURRENT_INSTRUCTION, "Search ${searchTerm}");
        final SanitizationContext synthFiltered = SanitizationContext.forExecutionContext(synthOnlyCtx, data, true);
        Assertions.assertEquals(Set.of("searchTerm"), synthFiltered.explicitStepVariables());
        Assertions.assertFalse(synthFiltered.explicitStepVariables().contains("synthVar"));
    }

    @Test
    public void testFromTemplatesAndEmbedsSensitiveDataHandleCompoundsCyclesArraysAndBoundaries()
    {
        final SessionData data = new SessionData();
        data.putDynamic("serviceToken", "tok-nested-9876", true);
        data.putDynamic("storedLeak", "leak-secret-9017", true);
        data.putDynamic("authHeader", "Bearer ${serviceToken}", false);
        data.putDynamic("exactSecretCopy", "tok-nested-9876", false);
        data.putDynamic("pctSingleDelim", "https://host/item%2Ftok-nested-9876", false);
        data.putDynamic("pctDoubleEncoded", "https://host/item%252Ftok-nested-9876", false);
        data.putDynamic("pctAlnumPrefix", "https://host/item%41tok-nested-9876", false);
        data.putDynamic("alnumGlued", "https://host/itemXtok-nested-9876", false);
        data.putDynamic("nestedMap", Map.of("inner", List.of("tok-nested-9876")), false);
        data.putDynamic("nestedArray", new Object[]{new String[]{"${authHeader}"}}, false);
        data.putDynamic("shortSec", "42", true);
        data.putDynamic("shortPin", "421", true);
        data.putDynamic("blankSec", "    ", true);
        data.putDynamic("boolTrue", "true", true);
        data.putDynamic("boolFalse", "false", true);
        data.putDynamic("textWithIgnoredSecrets", "Check 42 421 true false    end", false);
        data.putDynamic("cyclicA", "${cyclicB}", false);
        data.putDynamic("cyclicB", "${cyclicA}", false);
        data.putDynamic("searchTerm", "table", false);
        data.putStored("capturedSecret", "cap-secret-4210", true);

        final List<Object> cyclicList = new ArrayList<>();
        cyclicList.add(cyclicList);
        cyclicList.add("benign-literal");
        data.putDynamic("cyclicContainer", cyclicList, false);

        Assertions.assertTrue(SanitizationContext.embedsSensitiveData(data.getEntry("authHeader"), data),
            "Compound non-sensitive variable referencing a sensitive variable must be treated as sensitive");
        Assertions.assertTrue(SanitizationContext.embedsSensitiveData(data.getEntry("exactSecretCopy"), data),
            "Exact secret copy must be treated as sensitive");
        Assertions.assertTrue(SanitizationContext.embedsSensitiveData(data.getEntry("pctSingleDelim"), data),
            "Bounded %2F-delimited secret inside URL must be treated as sensitive");
        Assertions.assertTrue(SanitizationContext.embedsSensitiveData(data.getEntry("pctDoubleEncoded"), data),
            "Double-encoded %252F delimiter before secret must be treated as sensitive");
        Assertions.assertTrue(SanitizationContext.embedsSensitiveData(data.getEntry("nestedMap"), data),
            "Nested Map/Collection holding a secret must be treated as sensitive");
        Assertions.assertTrue(SanitizationContext.embedsSensitiveData(data.getEntry("nestedArray"), data),
            "Nested array holding a secret placeholder must be treated as sensitive");

        Assertions.assertFalse(SanitizationContext.embedsSensitiveData(data.getEntry("cyclicA"), data),
            "Cyclic placeholders must terminate safely without infinite recursion");
        Assertions.assertFalse(SanitizationContext.embedsSensitiveData(data.getEntry("cyclicContainer"), data),
            "Cyclic container without secrets must terminate safely and return false");
        Assertions.assertFalse(SanitizationContext.embedsSensitiveData(data.getEntry("pctAlnumPrefix"), data),
            "Percent-encoded alnum %41 directly before secret must not match bounded scan");
        Assertions.assertFalse(SanitizationContext.embedsSensitiveData(data.getEntry("alnumGlued"), data),
            "Alphanumeric prefix glued directly before secret must not match bounded scan");
        Assertions.assertFalse(SanitizationContext.embedsSensitiveData(data.getEntry("textWithIgnoredSecrets"), data),
            "Short, blank, and boolean secrets must not match bounded scan inside non-sensitive text");
        Assertions.assertFalse(SanitizationContext.embedsSensitiveData(data.getEntry("searchTerm"), data));
        Assertions.assertFalse(SanitizationContext.embedsSensitiveData(null, data));

        final SanitizationContext strictTpl = SanitizationContext.fromTemplates(
            List.of("Use ${searchTerm}"), data, true);
        Assertions.assertTrue(strictTpl.strictStepScoped());
        Assertions.assertTrue(strictTpl.sensitiveAllowedVariables().contains("capturedSecret"));
        Assertions.assertTrue(strictTpl.redactOnlySecrets().containsKey("serviceToken"));
        Assertions.assertTrue(strictTpl.redactOnlySecrets().containsKey("storedLeak"));
        Assertions.assertFalse(strictTpl.redactOnlySecrets().containsKey("blankSec"));
        Assertions.assertFalse(strictTpl.redactOnlySecrets().containsKey("shortSec"));
        Assertions.assertFalse(strictTpl.redactOnlySecrets().containsKey("shortPin"));
        Assertions.assertFalse(strictTpl.redactOnlySecrets().containsKey("boolTrue"));
        Assertions.assertFalse(strictTpl.redactOnlySecrets().containsKey("boolFalse"));

        final SanitizationContext laxTpl = SanitizationContext.fromTemplates(
            List.of("Use ${searchTerm}"), data, false);
        Assertions.assertFalse(laxTpl.strictStepScoped());
        Assertions.assertTrue(laxTpl.redactOnlySecrets().isEmpty());
    }

    @Test
    public void testUnscopedAndEmptyFactoriesHaveExpectedScopingFlags()
    {
        final SessionData data = new SessionData();
        data.putDynamic("searchTerm", "table", false);
        data.putDynamic("secret.pin", "9017", true);
        data.putStored("storedOrder", "ORD-1", false);

        final SanitizationContext unscoped = SanitizationContext.unscoped(data);
        Assertions.assertFalse(unscoped.strictStepScoped());
        Assertions.assertTrue(unscoped.redactOnlySecrets().isEmpty());
        Assertions.assertEquals(unscoped.storedVariables(), unscoped.allowedVariables());
        Assertions.assertTrue(unscoped.sensitiveAllowedVariables().contains("secret.pin"));

        final SanitizationContext fromNullStep = SanitizationContext.forStep(null, data);
        Assertions.assertTrue(fromNullStep.strictStepScoped());
        Assertions.assertTrue(fromNullStep.explicitStepVariables().isEmpty());

        final SanitizationContext fromBlankInstr = SanitizationContext.fromInstruction("   ", data);
        Assertions.assertTrue(fromBlankInstr.strictStepScoped());
        Assertions.assertTrue(fromBlankInstr.explicitStepVariables().isEmpty());

        final SanitizationContext fromInstr = SanitizationContext.fromInstruction("Search ${searchTerm}", data);
        Assertions.assertTrue(fromInstr.strictStepScoped());
        Assertions.assertEquals(Set.of("searchTerm"), fromInstr.explicitStepVariables());
    }
}
