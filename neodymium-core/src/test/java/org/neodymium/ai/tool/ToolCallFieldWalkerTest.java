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
package org.neodymium.ai.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.action.LocatorCandidate;
import org.neodymium.ai.model.DomFeatureVector;
import org.neodymium.ai.tool.ToolCallFieldWalker.FieldRole;

/**
 * Unit tests for {@link ToolCallFieldWalker} verifying canonical recursive traversal and field-role classification
 * across nested {@link ToolCall} and {@link Action} structures.
 *
 * @author AI-generated: GPT-5.4
 * @author Xceptance GmbH 2026
 */
public final class ToolCallFieldWalkerTest
{
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    public void testFillFormArrayMapJsonStringAndActionParametersSymmetry()
    {
        final ObjectNode arrArgs = MAPPER.createObjectNode();
        final ArrayNode arr = arrArgs.putArray("fields");
        arr.addObject().put("selector", "#search").put("value", "literalVal");

        final AtomicInteger arrVisits = new AtomicInteger(0);
        final ToolCall rewrittenArr = ToolCallFieldWalker.walkToolCall(
            new ToolCall("c1", "fill_form", arrArgs),
            (val, role, meta) ->
            {
                arrVisits.incrementAndGet();
                if (role == FieldRole.DATA && "literalVal".equals(val))
                {
                    Assertions.assertTrue(meta.isBareSensitiveField());
                    return "${searchTerm}";
                }
                if (role == FieldRole.SELECTOR && "#search".equals(val))
                {
                    return "#search-updated";
                }
                return val;
            });
        Assertions.assertTrue(arrVisits.get() >= 2);
        Assertions.assertEquals("#search-updated", rewrittenArr.arguments().path("fields").get(0).path("selector").asText());
        Assertions.assertEquals("${searchTerm}", rewrittenArr.arguments().path("fields").get(0).path("value").asText());

        final ObjectNode mapArgs = MAPPER.createObjectNode();
        final ObjectNode mapObj = mapArgs.putObject("fields");
        mapObj.put("input[title='Old']", "rowVal");
        final AtomicInteger mapVisits = new AtomicInteger(0);
        final ToolCall rewrittenMap = ToolCallFieldWalker.walkToolCall(
            new ToolCall("c2", "browser_fill_form", mapArgs),
            (val, role, meta) ->
            {
                mapVisits.incrementAndGet();
                if (role == FieldRole.SELECTOR && val.contains("Old"))
                {
                    return val.replace("Old", "New");
                }
                if (role == FieldRole.DATA && "rowVal".equals(val))
                {
                    Assertions.assertTrue(meta.isBareSensitiveField());
                    return "${newRow}";
                }
                return val;
            });
        Assertions.assertTrue(mapVisits.get() >= 2);
        Assertions.assertEquals("${newRow}", rewrittenMap.arguments().path("fields").path("input[title='New']").asText());
        Assertions.assertFalse(rewrittenMap.arguments().path("fields").has("input[title='Old']"));

        // Action.fromToolCall(fill_form) populates value, parameters.fields, and toolCall simultaneously
        final ObjectNode jsonStrArgs = MAPPER.createObjectNode();
        jsonStrArgs.put("fields", "[{\"selector\":\"#email\",\"value\":\"a@b.com\"}]");
        final Action fillFormAction = Action.fromToolCall(new ToolCall("c3", "fill_form", jsonStrArgs));
        final Action rewrittenAction = ToolCallFieldWalker.walkAction(
            fillFormAction,
            (val, role, meta) -> role == FieldRole.DATA && "a@b.com".equals(val) ? "${email}" : val);
        Assertions.assertTrue(rewrittenAction.getValue().contains("${email}"));
        Assertions.assertTrue(String.valueOf(rewrittenAction.getParameters().get("fields")).contains("${email}"));
        Assertions.assertTrue(rewrittenAction.getToolCall().arguments().path("fields").asText().contains("${email}"));
    }

    @Test
    public void testBranchFlatSerializedActionWithEmbeddedToolCallAndMetadata() throws Exception
    {
        final Action nestedThen = Action.fromToolCall(new ToolCall(
            "t-nested",
            "click",
            MAPPER.createObjectNode().put("selector", ".modal 'oldText'").put("reasoning", "Confirm modal")));
        final JsonNode nestedNode = MAPPER.valueToTree(nestedThen);
        final ObjectNode branchArgs = MAPPER.createObjectNode();
        branchArgs.putArray("condition").addObject().put("type", "ASSERT_ELEMENT_STATE").put("target", "#modal").put("value", "visible");
        branchArgs.putArray("then").add(nestedNode);

        final ToolCall branchCall = new ToolCall("b1", "branch", branchArgs);
        final List<String> skippedFieldsVisited = new ArrayList<>();
        final ToolCall rewritten = ToolCallFieldWalker.walkToolCall(branchCall, (val, role, meta) ->
        {
            if (role == FieldRole.SELECTOR && val.contains("oldText"))
            {
                return val.replace("oldText", "${varText}");
            }
            if (role == FieldRole.SKIP)
            {
                skippedFieldsVisited.add(meta.fieldName() + "=" + val);
            }
            return val;
        });

        final JsonNode thenItem = rewritten.arguments().path("then").get(0);
        Assertions.assertEquals(".modal '${varText}'", thenItem.path("target").asText(),
            "Flat target on serialized Action inside branch must be visited");
        Assertions.assertEquals(".modal '${varText}'", thenItem.path("toolCall").path("arguments").path("selector").asText(),
            "Embedded toolCall inside serialized Action must also be visited");
        Assertions.assertEquals("ASSERT_ELEMENT_STATE", rewritten.arguments().path("condition").get(0).path("type").asText(),
            "Condition 'type' must remain unchanged when visitor preserves SKIP fields");
        Assertions.assertTrue(skippedFieldsVisited.contains("type=ASSERT_ELEMENT_STATE"));
    }

    @Test
    public void testAssertAttributeExecuteScriptArgsNestedIsolationMalformedFillFormAndRoles()
    {
        // 1. assert_attribute with separate 'attribute' key must NOT split 'value' on '='
        final ToolCall attrWithEquals = new ToolCall("aa1", "assert_attribute", MAPPER.createObjectNode()
            .put("selector", "#link")
            .put("attribute", "href")
            .put("value", "https://example.com/?k=1"));
        ToolCallFieldWalker.walkToolCall(attrWithEquals, (val, role, meta) ->
        {
            if ("value".equals(meta.fieldName()))
            {
                Assertions.assertEquals("https://example.com/?k=1", val);
                Assertions.assertEquals(FieldRole.DATA, role);
            }
            else if ("attribute".equals(meta.fieldName()))
            {
                Assertions.assertEquals(FieldRole.SKIP, role);
            }
            return val;
        });

        // 2. execute_script.args array items have isScriptCode == false while script has isScriptCode == true
        final ObjectNode jsArgs = MAPPER.createObjectNode().put("script", "return window.$el;");
        jsArgs.putArray("args").add("$userName");
        ToolCallFieldWalker.walkToolCall(new ToolCall("js2", "execute_script", jsArgs), (val, role, meta) ->
        {
            if ("script".equals(meta.fieldName()))
            {
                Assertions.assertTrue(meta.isScriptCode());
            }
            else if ("args".equals(meta.fieldName()))
            {
                Assertions.assertFalse(meta.isScriptCode());
                Assertions.assertEquals(FieldRole.DATA, role);
            }
            return val;
        });

        // 3. Nested unrelated objects (e.g. domFeatureVector) do NOT inherit outer fill bare-sensitive flags
        final ObjectNode fillWithVec = MAPPER.createObjectNode()
            .put("selector", "#pwd")
            .put("text", "passKey");
        fillWithVec.putObject("domFeatureVector").put("text", "passKey");
        ToolCallFieldWalker.walkToolCall(new ToolCall("fvec", "fill", fillWithVec), (val, role, meta) ->
        {
            if ("text".equals(meta.fieldName()) && "".equals(meta.toolOrActionName()))
            {
                Assertions.assertFalse(meta.isBareSensitiveField(),
                    "Nested domFeatureVector.text must not inherit fill bare-sensitive recovery");
            }
            return val;
        });

        // 4. Malformed fill_form JSON falls back to DATA traversal
        final ToolCall badForm = new ToolCall("ffbad", "fill_form",
            MAPPER.createObjectNode().put("fields", "[{\"selector\":\"#pw\",\"value\":\"SecretVal\""));
        final ToolCall scrubbedBadForm = ToolCallFieldWalker.walkToolCall(badForm,
            (val, role, meta) -> role == FieldRole.DATA ? val.replace("SecretVal", "[REDACTED]") : val);
        Assertions.assertTrue(scrubbedBadForm.arguments().path("fields").asText().contains("[REDACTED]"));

        // 5. Role symmetry for switch_tab.target, upload_file.file, and drag_to.source
        ToolCallFieldWalker.walkToolCall(new ToolCall("st1", "switch_tab", MAPPER.createObjectNode().put("target", "Checkout")),
            (val, role, meta) ->
            {
                Assertions.assertEquals(FieldRole.DATA, role);
                return val;
            });
        ToolCallFieldWalker.walkToolCall(new ToolCall("uf1", "upload_file", MAPPER.createObjectNode().put("selector", "#up").put("file", "a.pdf")),
            (val, role, meta) ->
            {
                if ("file".equals(meta.fieldName()))
                {
                    Assertions.assertEquals(FieldRole.DATA, role);
                }
                else
                {
                    Assertions.assertEquals(FieldRole.SELECTOR, role);
                }
                return val;
            });
        ToolCallFieldWalker.walkToolCall(new ToolCall("dt1", "drag_to", MAPPER.createObjectNode().put("source", ".card").put("target", "#drop")),
            (val, role, meta) ->
            {
                Assertions.assertEquals(FieldRole.SELECTOR, role);
                return val;
            });

        // 6. Branch containing serialized STORE Action and camelCase toolCall wrapper
        final ObjectNode branchArgs = MAPPER.createObjectNode();
        final ObjectNode storeNode = branchArgs.putArray("then").addObject();
        storeNode.put("type", "STORE").put("value", "storedKey");
        storeNode.putArray("values").add("storedKey").add("SuperSecret");
        final ObjectNode camelWrapper = branchArgs.putArray("else").addObject().putObject("toolCall");
        camelWrapper.put("toolName", "fill_form").putObject("arguments")
            .putArray("fields").addObject().put("selector", "#email").put("value", "a@b.com");
        ToolCallFieldWalker.walkToolCall(new ToolCall("b2", "branch", branchArgs), (val, role, meta) ->
        {
            if ("SuperSecret".equals(val))
            {
                Assertions.assertEquals("storedKey", meta.storeTargetVar());
                Assertions.assertTrue(meta.isStoreValueField());
            }
            if ("#email".equals(val))
            {
                Assertions.assertEquals(FieldRole.SELECTOR, role);
            }
            return val;
        });
    }

    @Test
    public void testStoreAssertCountAssertAttributeExecuteScriptAndActionMetadata()
    {
        final ToolCall storeCall = new ToolCall("s1", "store",
            MAPPER.createObjectNode().put("variableName", "customOrder").put("selector", "#ord").put("value", "ORD-123"));
        ToolCallFieldWalker.walkToolCall(storeCall, (val, role, meta) ->
        {
            if ("customOrder".equals(val))
            {
                Assertions.assertEquals(FieldRole.SKIP, role);
                Assertions.assertTrue(meta.isVariableNameField());
            }
            else if ("ORD-123".equals(val))
            {
                Assertions.assertEquals(FieldRole.DATA, role);
                Assertions.assertTrue(meta.isStoreValueField());
                Assertions.assertEquals("customOrder", meta.storeTargetVar());
            }
            else if ("#ord".equals(val))
            {
                Assertions.assertEquals(FieldRole.SELECTOR, role);
            }
            return val;
        });

        final ToolCall countCall = new ToolCall("ac1", "assert_count",
            MAPPER.createObjectNode().put("selector", ".card").put("operator", "GT").put("compareToVariable", "${prev}"));
        ToolCallFieldWalker.walkToolCall(countCall, (val, role, meta) ->
        {
            if ("${prev}".equals(val))
            {
                Assertions.assertEquals(FieldRole.SKIP, role);
                Assertions.assertTrue(meta.isVariableNameField());
            }
            return val;
        });

        final ToolCall scriptCall = new ToolCall("js1", "execute_script",
            MAPPER.createObjectNode().put("script", "return window.$el;"));
        ToolCallFieldWalker.walkToolCall(scriptCall, (val, role, meta) ->
        {
            if ("script".equals(meta.fieldName()))
            {
                Assertions.assertTrue(meta.isScriptCode());
                Assertions.assertEquals(FieldRole.DATA, role);
            }
            return val;
        });

        final Action attrAction = new Action("ASSERT_ATTRIBUTE", "#el", List.of("title=HelloWorld"), "desc", "reason", true, true);
        attrAction.setHealed(true);
        attrAction.setExpectedTarget("#old-el");
        attrAction.setSubStepIndex(3);
        attrAction.setCandidateLocators(List.of(new LocatorCandidate("#alt-el", "ID", 0.9, "ok")));
        attrAction.getParameters().put("custom", "val");

        final Action updatedAttr = ToolCallFieldWalker.walkAction(attrAction, (val, role, meta) ->
        {
            if (role == FieldRole.DATA && "HelloWorld".equals(val))
            {
                return "${expectedTitle}";
            }
            if (role == FieldRole.SELECTOR && "#old-el".equals(val))
            {
                return "#new-old-el";
            }
            return val;
        });
        Assertions.assertEquals("title=${expectedTitle}", updatedAttr.getValue());
        Assertions.assertEquals("#new-old-el", updatedAttr.getExpectedTarget());
        Assertions.assertTrue(updatedAttr.isRegex());
        Assertions.assertTrue(updatedAttr.isNegated());
        Assertions.assertTrue(updatedAttr.isHealed());
        Assertions.assertEquals(3, updatedAttr.getSubStepIndex());
        Assertions.assertEquals("val", updatedAttr.getParameters().get("custom"));
    }

    @Test
    public void testDomFeatureVectorBranchSiblingsAliasesStateActionsAndFillFormJsonArray()
    {
        // H6: domFeatureVector skips structural tag/parentTag/role/visualHash/tileSsim and walks text/attributes with isDomMetadata=true
        final ObjectNode domArgs = MAPPER.createObjectNode().put("selector", ".products table");
        final ObjectNode domVec = domArgs.putObject("domFeatureVector")
            .put("tag", "table")
            .put("parentTag", "table")
            .put("role", "table")
            .put("visualHash", "table")
            .put("text", "Cell Secret99");
        domVec.putArray("classes").add("table");
        domVec.putObject("attributes").put("data-val", "Secret99");
        final ToolCall scrubbedDom = ToolCallFieldWalker.walkToolCall(new ToolCall("d1", "click", domArgs),
            (val, role, meta) ->
            {
                if (meta.isDomMetadata())
                {
                    Assertions.assertEquals(FieldRole.SKIP, role);
                    return val.replace("Secret99", "[REDACTED]");
                }
                return "table".equals(val) && role == FieldRole.DATA ? "${searchTerm}" : val;
            });
        Assertions.assertEquals("table", scrubbedDom.arguments().path("domFeatureVector").path("tag").asText());
        Assertions.assertEquals("table", scrubbedDom.arguments().path("domFeatureVector").path("parentTag").asText());
        Assertions.assertEquals("table", scrubbedDom.arguments().path("domFeatureVector").path("role").asText());
        Assertions.assertEquals("Cell [REDACTED]", scrubbedDom.arguments().path("domFeatureVector").path("text").asText());
        Assertions.assertEquals("[REDACTED]", scrubbedDom.arguments().path("domFeatureVector").path("attributes").path("data-val").asText());

        // Action.getDomFeatureVector walked with isDomMetadata
        final Action domAct = new Action("CLICK", ".btn", List.of(), "Click", "");
        domAct.setDomFeatureVector(new DomFeatureVector(
            "table", "Secret99", Set.of("table"), Map.of("title", "Secret99"), "table", "Secret99", "table", 0, 0, 0, 10, 10));
        final Action walkedDomAct = ToolCallFieldWalker.walkAction(domAct, (val, role, meta) ->
            meta.isDomMetadata() ? val.replace("Secret99", "[REDACTED]") : val);
        Assertions.assertEquals("[REDACTED]", walkedDomAct.getDomFeatureVector().getText());
        Assertions.assertEquals("[REDACTED]", walkedDomAct.getDomFeatureVector().getAccessibleName());
        Assertions.assertEquals("[REDACTED]", walkedDomAct.getDomFeatureVector().getAttributes().get("title"));
        Assertions.assertEquals("table", walkedDomAct.getDomFeatureVector().getTag());

        // H8 & M3: branch siblings (reasoning alongside toolCall, text alongside parameters) + allCandidateLocators + flat tool
        final ObjectNode branchArgs = MAPPER.createObjectNode();
        final ArrayNode thenArr = branchArgs.putArray("then");
        final ObjectNode item1 = thenArr.addObject();
        item1.put("reasoning", "Enter Secret99");
        item1.putObject("toolCall").put("toolName", "fill").putObject("arguments")
            .put("selector", "#pw").put("text", "Secret99");
        final ObjectNode item2 = branchArgs.putArray("else").addObject();
        item2.put("tool", "click").put("selector", "#ok").put("text", "Secret99");
        item2.putObject("parameters").put("clearFirst", true);
        final ObjectNode item3 = thenArr.addObject();
        item3.put("type", "CLICK").put("target", ".products table #row");
        item3.putArray("allCandidateLocators").add(".products table #row");
        item3.put("tool", "click");
        final ToolCall branchWalked = ToolCallFieldWalker.walkToolCall(new ToolCall("br", "branch", branchArgs),
            (val, role, meta) ->
            {
                if (role == FieldRole.PROSE || role == FieldRole.DATA)
                {
                    return val.replace("Secret99", "[REDACTED]").replace("table", "${searchTerm}").replace("click", "${word}");
                }
                if (role == FieldRole.SELECTOR)
                {
                    Assertions.assertFalse("table".equals(val));
                }
                return val;
            });
        Assertions.assertEquals("Enter [REDACTED]", branchWalked.arguments().path("then").get(0).path("reasoning").asText());
        Assertions.assertEquals("[REDACTED]", branchWalked.arguments().path("else").get(0).path("text").asText());
        Assertions.assertEquals("click", branchWalked.arguments().path("else").get(0).path("tool").asText());
        Assertions.assertEquals(".products table #row",
            branchWalked.arguments().path("then").get(1).path("allCandidateLocators").get(0).asText());
        Assertions.assertEquals("click", branchWalked.arguments().path("then").get(1).path("tool").asText());

        // M4: file -> DATA, custom tool target -> DATA
        ToolCallFieldWalker.walkToolCall(new ToolCall("dl1", "download_report",
            MAPPER.createObjectNode().put("file", "inv.pdf").put("target", "ACC-1")), (val, role, meta) ->
        {
            Assertions.assertEquals(FieldRole.DATA, role);
            return val;
        });

        // M5: Single-state ASSERT_EDITABLE keeps "editable" as SKIP on Action and serialized Action inside branch
        final Action editAct = Action.fromToolCall(new ToolCall("es1", "assert_element_state",
            MAPPER.createObjectNode().put("selector", "#f").put("state", "editable")));
        final Action walkedEdit = ToolCallFieldWalker.walkAction(editAct, (val, role, meta) ->
        {
            if ("editable".equals(val))
            {
                Assertions.assertEquals(FieldRole.SKIP, role);
            }
            return val;
        });
        Assertions.assertEquals("editable", walkedEdit.getValue());

        // M6: assert_attribute attr/name -> SKIP, serialized values[] split, blank attribute splits, Action.fromToolCall URL ?k=1 -> DATA
        final ToolCall attrAlias = new ToolCall("aa2", "assert_attribute",
            MAPPER.createObjectNode().put("selector", "#x").put("attr", "title").put("name", "title").put("expectedValue", "Hi"));
        ToolCallFieldWalker.walkToolCall(attrAlias, (val, role, meta) ->
        {
            if ("title".equals(val))
            {
                Assertions.assertEquals(FieldRole.SKIP, role);
            }
            return val;
        });
        final Action sepAttrUrl = Action.fromToolCall(new ToolCall("aa3", "assert_attribute",
            MAPPER.createObjectNode().put("selector", "#a").put("attribute", "href").put("value", "https://example.com/cart?k=1")));
        ToolCallFieldWalker.walkAction(sepAttrUrl, (val, role, meta) ->
        {
            if ("https://example.com/cart?k=1".equals(val))
            {
                Assertions.assertEquals(FieldRole.DATA, role);
            }
            return val;
        });
        final ObjectNode blankAttrBranch = MAPPER.createObjectNode();
        final ObjectNode attrNode = blankAttrBranch.putArray("then").addObject();
        attrNode.put("type", "ASSERT_ATTRIBUTE").put("attribute", "").put("value", "title=Hello");
        attrNode.putArray("values").add("title=Hello");
        final ToolCall walkedAttrBranch = ToolCallFieldWalker.walkToolCall(new ToolCall("b3", "branch", blankAttrBranch),
            (val, role, meta) -> role == FieldRole.DATA ? val.replace("Hello", "${v}").replace("title", "WRONG") : val);
        Assertions.assertEquals("title=${v}", walkedAttrBranch.arguments().path("then").get(0).path("value").asText());
        Assertions.assertEquals("title=${v}", walkedAttrBranch.arguments().path("then").get(0).path("values").get(0).asText());

        // L6: JSON-string array in fill_form visits textual elements
        final ToolCall jsonArrForm = new ToolCall("ffArr", "fill_form",
            MAPPER.createObjectNode().put("fields", "[\"SecretVal\"]"));
        final ToolCall walkedForm = ToolCallFieldWalker.walkToolCall(jsonArrForm,
            (val, role, meta) -> role == FieldRole.DATA ? val.replace("SecretVal", "[REDACTED]") : val);
        Assertions.assertTrue(walkedForm.arguments().path("fields").asText().contains("[REDACTED]"));

        // Pass 3 M1, M4, M5, M6, L2, L3: WAIT Action target -> SELECTOR; custom Action target -> DATA;
        // custom message -> DATA vs UI message -> PROSE; domFeatureVector.attributes.role/tag + parameters.domFeatureVector;
        // branch flat toolName / wrapped store "name":"store" / blank toolName / flat toolCall name / assert_attribute presence / assert_has_attribute
        final Action waitAct = Action.fromToolCall(new ToolCall("w1", "wait",
            MAPPER.createObjectNode().put("selector", ".cart-item:has-text('Running Shoes')")));
        ToolCallFieldWalker.walkAction(waitAct, (val, role, meta) ->
        {
            if (".cart-item:has-text('Running Shoes')".equals(val))
            {
                Assertions.assertEquals(FieldRole.SELECTOR, role);
            }
            return val;
        });

        final Action customAct = Action.fromToolCall(new ToolCall("dlAct", "download_report",
            MAPPER.createObjectNode().put("target", "ACC-1")));
        ToolCallFieldWalker.walkAction(customAct, (val, role, meta) ->
        {
            if ("ACC-1".equals(val) && "target".equals(meta.fieldName()))
            {
                Assertions.assertEquals(FieldRole.DATA, role);
            }
            return val;
        });

        ToolCallFieldWalker.walkToolCall(new ToolCall("msg1", "custom_notify",
            MAPPER.createObjectNode().put("message", "Hello").put("description", "Desc")),
            (val, role, meta) ->
            {
                Assertions.assertEquals(FieldRole.DATA, role);
                return val;
            });
        ToolCallFieldWalker.walkToolCall(new ToolCall("msg2", "click",
            MAPPER.createObjectNode().put("selector", "#ok").put("description", "Desc")),
            (val, role, meta) ->
            {
                if ("Desc".equals(val))
                {
                    Assertions.assertEquals(FieldRole.PROSE, role);
                }
                return val;
            });

        // M5: nested attributes named 'role' / 'tag' inside domFeatureVector are visited (not skipped)
        final ObjectNode attrRoleDom = MAPPER.createObjectNode().put("selector", "#x");
        final ObjectNode domObj = attrRoleDom.putObject("domFeatureVector").put("tag", "table").put("role", "button");
        domObj.putObject("attributes").put("role", "Secret99").put("tag", "Secret99");
        final ToolCall walkedAttrRoleDom = ToolCallFieldWalker.walkToolCall(new ToolCall("dr1", "click", attrRoleDom),
            (val, role, meta) -> meta.isDomMetadata() ? val.replace("Secret99", "[REDACTED]").replace("table", "${wrong}") : val);
        Assertions.assertEquals("[REDACTED]", walkedAttrRoleDom.arguments().path("domFeatureVector").path("attributes").path("role").asText());
        Assertions.assertEquals("[REDACTED]", walkedAttrRoleDom.arguments().path("domFeatureVector").path("attributes").path("tag").asText());
        Assertions.assertEquals("table", walkedAttrRoleDom.arguments().path("domFeatureVector").path("tag").asText());

        // M5: Action.parameters with DomFeatureVector instance and ObjectNode/Map domFeatureVector
        final Action paramVecAct = new Action("CLICK", "#btn", List.of(), "Click", "");
        paramVecAct.getParameters().put("domFeatureVector", new DomFeatureVector(
            "table", "Secret99", Set.of(), Map.of("role", "Secret99"), "table", "", "table", 0, 0, 0, 10, 10));
        final Action walkedParamVecAct = ToolCallFieldWalker.walkAction(paramVecAct, (val, role, meta) ->
        {
            if (meta.isDomMetadata())
            {
                Assertions.assertEquals(FieldRole.SKIP, role);
                return val.replace("Secret99", "[REDACTED]");
            }
            return val;
        });
        final DomFeatureVector walkedParamVec = (DomFeatureVector) walkedParamVecAct.getParameters().get("domFeatureVector");
        Assertions.assertEquals("[REDACTED]", walkedParamVec.getText());
        Assertions.assertEquals("[REDACTED]", walkedParamVec.getAttributes().get("role"));
        Assertions.assertEquals("table", walkedParamVec.getTag());

        final Action paramMapVecAct = new Action("CLICK", "#btn", List.of(), "Click", "");
        paramMapVecAct.getParameters().put("domFeatureVector", Map.of("tag", "table", "role", "table", "text", "table"));
        final Action walkedParamMapAct = ToolCallFieldWalker.walkAction(paramMapVecAct,
            (val, role, meta) -> role == FieldRole.DATA ? val.replace("table", "${WRONG}") : val);
        @SuppressWarnings("unchecked")
        final Map<String, Object> walkedParamMap = (Map<String, Object>) walkedParamMapAct.getParameters().get("domFeatureVector");
        Assertions.assertEquals("table", walkedParamMap.get("tag"));
        Assertions.assertEquals("table", walkedParamMap.get("role"));
        Assertions.assertEquals("table", walkedParamMap.get("text"));

        // M6 & L3: branch flat toolName, wrapped store with "name":"store", blank toolName, flat toolCall name, ASSERT_ATTRIBUTE presence, assert_has_attribute
        final ObjectNode m6BranchArgs = MAPPER.createObjectNode();
        final ArrayNode m6Then = m6BranchArgs.putArray("then");
        m6Then.addObject().put("toolName", "click").put("target", ".products table");
        m6Then.addObject().put("toolName", "store").put("variableName", "fresh.password").put("value", "Secret1");
        m6Then.addObject().put("toolName", "execute_script").put("script", "return window.$el;");
        final ObjectNode wrappedStore = m6Then.addObject();
        wrappedStore.put("name", "store").put("reasoning", "Store TopSecret999");
        wrappedStore.putObject("arguments").put("variableName", "apiSecret").put("value", "TopSecret999");
        final ObjectNode blankToolNameNode = m6Then.addObject();
        blankToolNameNode.put("toolName", "").put("tool", "click").putObject("arguments").put("target", ".products table");
        m6Then.addObject().putObject("toolCall").put("name", "click").put("selector", "#btn");
        m6Then.addObject().put("type", "ASSERT_ATTRIBUTE").put("target", "#el").put("value", "table").putArray("values").add("table");

        final ToolCall walkedM6 = ToolCallFieldWalker.walkToolCall(new ToolCall("m6", "branch", m6BranchArgs),
            (val, role, meta) ->
            {
                if (meta.isStoreValueField() && "fresh.password".equals(meta.storeTargetVar()))
                {
                    return "[REDACTED]";
                }
                if ("store".equals(meta.toolOrActionName()) && "reasoning".equals(meta.fieldName()))
                {
                    Assertions.assertEquals("apiSecret", meta.storeTargetVar());
                    return val.replace("TopSecret999", "[REDACTED]");
                }
                if (meta.isScriptCode())
                {
                    Assertions.assertEquals("return window.$el;", val);
                    return val;
                }
                if (role == FieldRole.DATA)
                {
                    return val.replace("table", "${searchTerm}").replace("click", "${word}");
                }
                return val;
            });
        final ArrayNode resThen = (ArrayNode) walkedM6.arguments().path("then");
        Assertions.assertEquals(".products table", resThen.get(0).path("target").asText());
        Assertions.assertEquals("[REDACTED]", resThen.get(1).path("value").asText());
        Assertions.assertEquals("return window.$el;", resThen.get(2).path("script").asText());
        Assertions.assertEquals("Store [REDACTED]", resThen.get(3).path("reasoning").asText());
        Assertions.assertEquals(".products table", resThen.get(4).path("arguments").path("target").asText());
        Assertions.assertEquals("click", resThen.get(5).path("toolCall").path("name").asText());
        Assertions.assertEquals("table", resThen.get(6).path("value").asText());

        final Action hasAttrAct = new Action("ASSERT_HAS_ATTRIBUTE", "#el", List.of("table"), "Check", "");
        final AtomicInteger hasAttrVisits = new AtomicInteger(0);
        ToolCallFieldWalker.walkAction(hasAttrAct, (val, role, meta) ->
        {
            if ("table".equals(val))
            {
                hasAttrVisits.incrementAndGet();
                Assertions.assertEquals(FieldRole.SKIP, role);
            }
            return val;
        });
        Assertions.assertEquals(1, hasAttrVisits.get());
    }

    @Test
    public void testWrapperPrecedenceExactNameFieldAndStoreLiteralValuePropagation()
    {
        final ObjectNode thenArrayHolder = MAPPER.createObjectNode();
        final ArrayNode thenItems = thenArrayHolder.putArray("then");

        // 1. Flat "toolName" + "type":"literal" -> toolName takes precedence and type is not treated as Action type
        thenItems.addObject()
            .put("toolName", "store")
            .put("type", "literal")
            .put("variableName", "pin")
            .put("value", "9017")
            .put("selector", "#s");

        // 2. Wrapped "tool" + "action":"save" -> tool takes precedence and wrapper propagates inner store literal value
        final ObjectNode wrappedTool = thenItems.addObject()
            .put("tool", "store")
            .put("action", "save");
        wrappedTool.putObject("arguments")
            .put("variableName", "pin")
            .put("value", "9017")
            .put("selector", "#w");

        // 3. Wrapped "name":"store" -> exact wrapperNameField skips "name" while keeping "variableName" = "pin"
        final ObjectNode wrappedName = thenItems.addObject()
            .put("name", "store");
        wrappedName.putObject("arguments")
            .put("variableName", "pin")
            .put("value", "9017")
            .put("selector", "#n");

        // 4. Flat "name":"store" -> skips "name" while still detecting "variableName" = "pin" and storeLiteralValue = "9017"
        thenItems.addObject()
            .put("name", "store")
            .put("variableName", "pin")
            .put("value", "9017")
            .put("selector", "#fn");

        final Map<String, FieldRole> seenRoles = new LinkedHashMap<>();
        final Map<String, String> selectorStoreTargets = new LinkedHashMap<>();
        final Map<String, String> selectorStoreLiterals = new LinkedHashMap<>();
        final AtomicInteger visits = new AtomicInteger(0);

        ToolCallFieldWalker.walkToolCall(new ToolCall("b-step", "branch", thenArrayHolder), (val, role, meta) ->
        {
            visits.incrementAndGet();
            seenRoles.put(meta.fieldName() + ":" + val, role);
            if (role == FieldRole.SELECTOR)
            {
                selectorStoreTargets.put(val, meta.storeTargetVar());
                selectorStoreLiterals.put(val, meta.storeLiteralValue());
            }
            return val;
        });

        Assertions.assertTrue(visits.get() >= 12);
        Assertions.assertEquals(FieldRole.SKIP, seenRoles.get("toolName:store"));
        Assertions.assertEquals(FieldRole.SKIP, seenRoles.get("tool:store"));
        Assertions.assertEquals(FieldRole.SKIP, seenRoles.get("name:store"));

        for (final String sel : List.of("#s", "#w", "#n", "#fn"))
        {
            Assertions.assertEquals("pin", selectorStoreTargets.get(sel), "Expected storeTargetVariable for " + sel);
            Assertions.assertEquals("9017", selectorStoreLiterals.get(sel), "Expected storeLiteralValue for " + sel);
        }

        // inspect_visual is recognized as UI action tool and NAVIGATE/Action expectedTarget uses URL role
        final ObjectNode visualArgs = MAPPER.createObjectNode()
            .put("selector", "#hero")
            .put("description", "Verify hero banner")
            .put("prompt", "Check contrast");
        final Map<String, FieldRole> visualRoles = new LinkedHashMap<>();
        ToolCallFieldWalker.walkToolCall(new ToolCall("iv1", "inspect_visual", visualArgs), (val, role, meta) ->
        {
            visualRoles.put(meta.fieldName(), role);
            return val;
        });
        Assertions.assertEquals(FieldRole.SELECTOR, visualRoles.get("selector"));
        Assertions.assertEquals(FieldRole.PROSE, visualRoles.get("description"));
        Assertions.assertEquals(FieldRole.DATA, visualRoles.get("prompt"));

        final Action visualAction = new Action("INSPECT_VISUAL", "#hero", List.of(), "Inspect hero", "");
        final Map<String, FieldRole> visualActionRoles = new LinkedHashMap<>();
        ToolCallFieldWalker.walkAction(visualAction, (val, role, meta) ->
        {
            visualActionRoles.put(meta.fieldName(), role);
            return val;
        });
        Assertions.assertEquals(FieldRole.SELECTOR, visualActionRoles.get("target"));

        final Action navAction = new Action("NAVIGATE", "https://example.test/checkout", List.of(), "Go", "");
        navAction.setExpectedTarget("https://example.test/done");
        final Map<String, FieldRole> navRoles = new LinkedHashMap<>();
        ToolCallFieldWalker.walkAction(navAction, (val, role, meta) ->
        {
            navRoles.put(meta.fieldName(), role);
            return val;
        });
        Assertions.assertEquals(FieldRole.URL, navRoles.get("target"));
        Assertions.assertEquals(FieldRole.URL, navRoles.get("expectedTarget"));
    }

    @Test
    public void testStoreMetadataPropagationMixedBranchParametersAndAttributeNameAlias()
    {
        // 1. STORE Action propagates storeTargetVar + storeLiteralValue to candidateLocators, parameters, and domFeatureVector
        final Action storeAct = new Action("STORE", "#pin-9017", List.of("pin", "9017"), "Store 9017", "");
        storeAct.setCandidateLocators(List.of(new LocatorCandidate("#cand-9017", "CSS", 0.9, "Found 9017")));
        storeAct.getParameters().put("note", "9017");
        storeAct.setDomFeatureVector(new DomFeatureVector(
            "input", "9017", Set.of("cls-9017"), Map.of("data-pin", "9017"), "textbox", "9017", "div", 0, 0, 0, 10, 10));

        final AtomicInteger actHits = new AtomicInteger(0);
        ToolCallFieldWalker.walkAction(storeAct, (val, role, meta) ->
        {
            if (val != null && val.contains("9017") && !meta.isStoreValueField())
            {
                actHits.incrementAndGet();
                Assertions.assertEquals("pin", meta.storeTargetVar(), "Missing storeTargetVar on " + meta.fieldName());
                Assertions.assertEquals("9017", meta.storeLiteralValue(), "Missing storeLiteralValue on " + meta.fieldName());
            }
            return val;
        });
        Assertions.assertTrue(actHits.get() >= 7, "Expected >=7 metadata visits containing 9017, got " + actHits.get());

        // 2. Mixed flat branch store node with auxiliary parameters object + domFeatureVector + candidateLocators
        final ObjectNode mixedStore = MAPPER.createObjectNode()
            .put("tool", "store")
            .put("variableName", "fresh.password")
            .put("value", "FreshSecret99")
            .put("selector", "#pin-FreshSecret99");
        mixedStore.putObject("parameters").put("note", "FreshSecret99");
        mixedStore.putObject("domFeatureVector").put("text", "FreshSecret99").put("accessibleName", "FreshSecret99");
        mixedStore.putArray("candidateLocators").addObject().put("locator", "#cand-FreshSecret99");

        final ObjectNode branchArgs = MAPPER.createObjectNode();
        branchArgs.putArray("then").add(mixedStore);

        final AtomicInteger mixedHits = new AtomicInteger(0);
        ToolCallFieldWalker.walkToolCall(new ToolCall("b-mix", "branch", branchArgs), (val, role, meta) ->
        {
            if (meta.isStoreValueField())
            {
                Assertions.assertEquals("fresh.password", meta.storeTargetVar());
            }
            if ("FreshSecret99".equals(val) || "#pin-FreshSecret99".equals(val) || "#cand-FreshSecret99".equals(val))
            {
                mixedHits.incrementAndGet();
                Assertions.assertEquals("fresh.password", meta.storeTargetVar(), "Missing storeTargetVar on " + meta.fieldName());
                Assertions.assertEquals("FreshSecret99", meta.storeLiteralValue(), "Missing storeLiteralValue on " + meta.fieldName());
            }
            return val;
        });
        Assertions.assertEquals(6, mixedHits.get());

        // 3. assert_attribute attributeName alias marks value as DATA and attributeName as SKIP
        final ObjectNode attrArgs = MAPPER.createObjectNode()
            .put("selector", "#mode")
            .put("attributeName", "data-mode")
            .put("value", "table");
        final Map<String, FieldRole> attrRoles = new LinkedHashMap<>();
        final AtomicInteger attrVisits = new AtomicInteger(0);
        ToolCallFieldWalker.walkToolCall(new ToolCall("aa-1", "assert_attribute", attrArgs), (val, role, meta) ->
        {
            attrVisits.incrementAndGet();
            attrRoles.put(meta.fieldName(), role);
            return val;
        });
        Assertions.assertEquals(3, attrVisits.get());
        Assertions.assertEquals(FieldRole.SKIP, attrRoles.get("attributeName"));
        Assertions.assertEquals(FieldRole.DATA, attrRoles.get("value"));
    }
}
