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
package org.neodymium.ai.action;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.neodymium.ai.executor.selenide.frame.FrameContextManager;
import org.neodymium.ai.executor.selenide.plugins.ClickAction;
import org.neodymium.ai.model.DomFeatureVector;
import org.neodymium.ai.tool.ToolCall;

/**
 * Represents a single executable action parsed from LLM response or recording.
 *
 * @author AI-generated: Gemini 3.5 Flash
 * @author Xceptance GmbH 2026
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class Action
{
    /**
     * Action types whose {@code target} is not an element selector (URL, script, include path) and therefore must
     * never be interpreted as a frame-prefixed compound selector.
     */
    private static final Set<String> FRAME_PREFIX_EXEMPT_TYPES = Set.of(
        "NAVIGATE", "ASSERT_URL", "ASSERT_TITLE", "WAIT", "EXECUTE_SCRIPT", "SCRIPT", "INCLUDE",
        "BACK", "FORWARD", "REFRESH", "SWITCH_TAB", "CLOSE_TAB", "HANDLE_ALERT",
        "GET", "POST", "PUT", "DELETE");

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private List<Action> condition;
    private List<Action> then;
    @JsonProperty("else")
    private List<Action> elseActions;
    @JsonProperty("hasElse")
    private Boolean hasElse;
    private boolean adjust = false;
    /**
     * The domain action type (e.g. "CLICK", "TYPE", "NAVIGATE").
     */
    private final String type;

    /**
     * The selector or target locator string.
     */
    private final String target;

    /**
     * List of values/arguments for the action.
     */
    private final List<String> value;

    /**
     * Human-readable description of what this action does.
     */
    private final String description;

    /**
     * LLM reasoning for why this action was chosen.
     */
    private final String reasoning;

    @JsonProperty("isRegex")
    private boolean isRegex = false;

    /**
     * Flag indicating if the assertion is negated (e.g. asserts absence or non-matching).
     */
    @JsonProperty("negated")
    private boolean negated = false;

    private String stepInstruction;
    private int stepLine = -1;
    private String stepFile;
    private String stepScreenshotHash;
    private Long durationMs;
    private Long delayMs;

    @JsonProperty("subStepIndex")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Integer subStepIndex;

    @JsonProperty("subStepInstruction")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String subStepInstruction;

    /**
     * Self-critique generated during recording for playbook quality tracking.
     */
    @JsonProperty("selfCritique")
    private String selfCritique;

    /**
     * Ranked alternative candidate locators provided by LLM extraction or recording.
     */
    @JsonProperty("candidateLocators")
    private List<LocatorCandidate> candidateLocators = new ArrayList<>();

    /**
     * The DOM Feature Vector snapshot of the target interactive element.
     */
    @JsonProperty("domFeatureVector")
    private DomFeatureVector domFeatureVector;

    /**
     * Associated structured tool call for unified tooling execution and serialization.
     */
    @JsonProperty("toolCall")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private ToolCall toolCall;

    @JsonProperty("expectedTarget")
    @JsonAlias({"expectedTarget", "originalTarget", "healedFrom"})
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String expectedTarget;

    @JsonProperty("healed")
    private boolean healed = false;

    /**
     * Hierarchical frame path (e.g. {@code "#pact1 >>> #pact2"}) indicating the iframe context.
     */
    @JsonProperty("frame")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String frame;

    /**
     * Dynamic parameter binding bindings for extensible runtime properties.
     */
    private final transient Map<String, Object> parameters = new HashMap<>();

    /**
     * Constructs a default empty action.
     */
    public Action()
    {
        this.type = "";
        this.target = "";
        this.value = new ArrayList<>();
        this.description = "";
        this.reasoning = "";
    }

    /**
     * JsonCreator constructor for Jackson deserialization of final fields.
     */
    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public Action(
            @JsonProperty(value = "type", required = false) @JsonAlias({"type", "action"}) final String type,
            @JsonProperty(value = "target", required = false) @JsonAlias({"locator", "target", "selector", "url", "script"}) final String target,
            @JsonProperty(value = "value", required = false) @JsonAlias({"values", "value", "text", "expectedText", "key"}) final Object value,
            @JsonProperty(value = "description", required = false) final String description,
            @JsonProperty(value = "reasoning", required = false) @JsonAlias({"reasoning", "thought"}) final String reasoning,
            @JsonProperty(value = "isRegex", required = false) @JsonAlias({"isRegex", "regex"}) final Boolean isRegex,
            @JsonProperty(value = "negated", required = false) @JsonAlias({"negated", "not", "inverted"}) final Boolean negated)
    {
        this.type = type != null ? type : "";
        this.target = target != null ? target : "";
        this.value = new ArrayList<>();
        if (value instanceof List<?> list)
        {
            for (final Object item : list)
            {
                if (item != null)
                {
                    this.value.add(item.toString());
                }
            }
        }
        else if (value instanceof String str && !str.isEmpty())
        {
            this.value.add(str);
        }
        else if (value != null)
        {
            final String str = value.toString().replaceAll("^\"|\"$", "");
            if (!str.isEmpty())
            {
                this.value.add(str);
            }
        }
        this.description = description != null ? description : "";
        this.reasoning = reasoning != null ? reasoning : "";
        this.isRegex = Boolean.TRUE.equals(isRegex);
        this.negated = Boolean.TRUE.equals(negated);
    }

    /**
     * Constructs an action with basic type, target, and description.
     *
     * @param type the action type (e.g. "CLICK")
     * @param target the target selector or URL
     * @param description the human-readable description
     */
    public Action(final String type, final String target, final String description)
    {
        this.type = type;
        this.target = target;
        this.value = new ArrayList<>();
        this.description = description;
        this.reasoning = "";
    }

    /**
     * Constructs a fully detailed action including regex flag with generic value object.
     *
     * @param type the action type (e.g. "TYPE")
     * @param target the target selector or URL
     * @param value the action value (String, List, or Object)
     * @param description the human-readable description
     * @param reasoning the reasoning of the action
     * @param isRegex whether target is a regex pattern
     */
    public Action(
            final String type,
            final String target,
            final Object value,
            final String description,
            final String reasoning,
            final Boolean isRegex)
    {
        this(type, target, value, description, reasoning, isRegex, false);
    }

    /**
     * Constructs a fully detailed action.
     *
     * @param type the action type (e.g. "TYPE")
     * @param target the target selector or URL
     * @param value the action values list
     * @param description the human-readable description
     * @param reasoning the reasoning of the action
     */
    public Action(final String type, final String target, final List<String> value, final String description, final String reasoning)
    {
        this(type, target, (Object) value, description, reasoning, false, false);
    }

    /**
     * Constructs a fully detailed action including regex flag.
     *
     * @param type the action type (e.g. "TYPE")
     * @param target the target selector or URL
     * @param value the action values list
     * @param description the human-readable description
     * @param reasoning the reasoning of the action
     * @param isRegex whether target is a regex pattern
     */
    public Action(final String type, final String target, final List<String> value, final String description, final String reasoning, final boolean isRegex)
    {
        this(type, target, (Object) value, description, reasoning, isRegex, false);
    }

    /**
     * Constructs a fully detailed action including regex and negated flags.
     *
     * @param type the action type (e.g. "TYPE")
     * @param target the target selector or URL
     * @param value the action values list
     * @param description the human-readable description
     * @param reasoning the reasoning of the action
     * @param isRegex whether target is a regex pattern
     * @param negated whether the assertion is negated
     */
    public Action(final String type, final String target, final List<String> value, final String description, final String reasoning, final boolean isRegex, final boolean negated)
    {
        this(type, target, (Object) value, description, reasoning, isRegex, negated);
    }

    /**
     * Returns the action type.
     *
     * @return the action type string
     */
    public final String getType()
    {
        return this.type;
    }

    /**
     * Returns the target selector or URL.
     *
     * @return the target selector or URL string
     */
    public final String getTarget()
    {
        return this.target;
    }

    /**
     * Creates a new Action copy with an updated target selector.
     *
     * @param newTarget the new target selector
     * @return a new Action instance with the updated target
     */
    public Action withTarget(final String newTarget)
    {
        final Action copy = new Action(this.type, newTarget, this.value, this.description, this.reasoning, this.isRegex, this.negated);
        copy.condition = this.condition;
        copy.then = this.then;
        copy.elseActions = this.elseActions;
        copy.hasElse = this.hasElse;
        copy.adjust = this.adjust;
        copy.stepInstruction = this.stepInstruction;
        copy.stepLine = this.stepLine;
        copy.stepFile = this.stepFile;
        copy.stepScreenshotHash = this.stepScreenshotHash;
        copy.selfCritique = this.selfCritique;
        copy.candidateLocators = new ArrayList<>(this.candidateLocators);
        copy.domFeatureVector = this.domFeatureVector;
        copy.toolCall = this.toolCall;
        copy.durationMs = this.durationMs;
        copy.delayMs = this.delayMs;
        copy.expectedTarget = this.expectedTarget;
        copy.healed = this.healed;
        copy.frame = this.frame;
        copy.parameters.putAll(this.parameters);
        return copy;
    }

    /**
     * Gets the hierarchical frame path (e.g. {@code "#pact1 >>> #pact2"}) indicating the iframe context.
     *
     * @return the frame path, or null if at default content
     */
    @JsonProperty("frame")
    public final String getFrame()
    {
        return this.frame;
    }

    /**
     * Sets the hierarchical frame path (e.g. {@code "#pact1 >>> #pact2"}) indicating the iframe context.
     *
     * @param frame the frame path
     */
    @JsonProperty("frame")
    public final void setFrame(final String frame)
    {
        this.frame = frame;
    }

    /**
     * Creates a new Action copy with an updated frame path.
     *
     * @param newFrame the new frame path
     * @return a new Action instance with the updated frame
     */
    public Action withFrame(final String newFrame)
    {
        final Action copy = new Action(this.type, this.target, this.value, this.description, this.reasoning, this.isRegex, this.negated);
        copy.condition = this.condition;
        copy.then = this.then;
        copy.elseActions = this.elseActions;
        copy.hasElse = this.hasElse;
        copy.adjust = this.adjust;
        copy.stepInstruction = this.stepInstruction;
        copy.stepLine = this.stepLine;
        copy.stepFile = this.stepFile;
        copy.stepScreenshotHash = this.stepScreenshotHash;
        copy.selfCritique = this.selfCritique;
        copy.candidateLocators = new ArrayList<>(this.candidateLocators);
        copy.domFeatureVector = this.domFeatureVector;
        copy.toolCall = this.toolCall;
        copy.durationMs = this.durationMs;
        copy.delayMs = this.delayMs;
        copy.expectedTarget = this.expectedTarget;
        copy.healed = this.healed;
        copy.frame = newFrame;
        copy.parameters.putAll(this.parameters);
        return copy;
    }

    public String getExpectedTarget()
    {
        return this.expectedTarget;
    }

    public String getOriginalTarget()
    {
        return this.expectedTarget;
    }

    public String getHealedFrom()
    {
        return this.expectedTarget;
    }

    public void setExpectedTarget(final String expectedTarget)
    {
        this.expectedTarget = expectedTarget;
    }

    public void setOriginalTarget(final String originalTarget)
    {
        this.expectedTarget = originalTarget;
    }

    public void setHealedFrom(final String healedFrom)
    {
        this.expectedTarget = healedFrom;
    }

    public boolean isHealed()
    {
        return this.healed;
    }

    public void setHealed(final boolean healed)
    {
        this.healed = healed;
    }

    @JsonProperty("isRegex")
    public final boolean isRegex()
    {
        return this.isRegex;
    }

    @JsonProperty("isRegex")
    public final void setIsRegex(final boolean isRegex)
    {
        this.isRegex = isRegex;
    }

    public Action withIsRegex(final boolean isRegex)
    {
        final Action copy = new Action(this.type, this.target, this.value, this.description, this.reasoning, isRegex, this.negated);
        copy.condition = this.condition;
        copy.then = this.then;
        copy.elseActions = this.elseActions;
        copy.hasElse = this.hasElse;
        copy.adjust = this.adjust;
        copy.stepInstruction = this.stepInstruction;
        copy.stepLine = this.stepLine;
        copy.stepFile = this.stepFile;
        copy.stepScreenshotHash = this.stepScreenshotHash;
        copy.selfCritique = this.selfCritique;
        copy.candidateLocators = new ArrayList<>(this.candidateLocators);
        copy.domFeatureVector = this.domFeatureVector;
        copy.toolCall = this.toolCall;
        copy.durationMs = this.durationMs;
        copy.delayMs = this.delayMs;
        copy.frame = this.frame;
        copy.parameters.putAll(this.parameters);
        return copy;
    }

    /**
     * Creates a new Action copy with an updated target value.
     *
     * @param newValue the new action value string
     * @return a new Action instance with the updated value
     */
    public Action withValue(final String newValue)
    {
        final List<String> newValues = newValue != null && !newValue.isEmpty() ? List.of(newValue) : List.of();
        final Action copy = new Action(this.type, this.target, newValues, this.description, this.reasoning, this.isRegex, this.negated);
        copy.condition = this.condition;
        copy.then = this.then;
        copy.elseActions = this.elseActions;
        copy.hasElse = this.hasElse;
        copy.adjust = this.adjust;
        copy.stepInstruction = this.stepInstruction;
        copy.stepLine = this.stepLine;
        copy.stepFile = this.stepFile;
        copy.stepScreenshotHash = this.stepScreenshotHash;
        copy.selfCritique = this.selfCritique;
        copy.candidateLocators = new ArrayList<>(this.candidateLocators);
        copy.domFeatureVector = this.domFeatureVector;
        copy.toolCall = this.toolCall;
        copy.durationMs = this.durationMs;
        copy.delayMs = this.delayMs;
        copy.frame = this.frame;
        copy.parameters.putAll(this.parameters);
        return copy;
    }

    /**
     * Creates a new Action copy with an updated reasoning string.
     *
     * @param newReasoning the new reasoning string
     * @return a new Action instance with the updated reasoning
     */
    public Action withReasoning(final String newReasoning)
    {
        final Action copy = new Action(this.type, this.target, this.value, this.description, newReasoning, this.isRegex, this.negated);
        copy.condition = this.condition;
        copy.then = this.then;
        copy.elseActions = this.elseActions;
        copy.hasElse = this.hasElse;
        copy.adjust = this.adjust;
        copy.stepInstruction = this.stepInstruction;
        copy.stepLine = this.stepLine;
        copy.stepFile = this.stepFile;
        copy.stepScreenshotHash = this.stepScreenshotHash;
        copy.selfCritique = this.selfCritique;
        copy.candidateLocators = new ArrayList<>(this.candidateLocators);
        copy.domFeatureVector = this.domFeatureVector;
        copy.toolCall = this.toolCall;
        copy.durationMs = this.durationMs;
        copy.delayMs = this.delayMs;
        copy.frame = this.frame;
        copy.parameters.putAll(this.parameters);
        return copy;
    }

    /**
     * Creates a new Action copy with an updated DOM Feature Vector.
     *
     * @param featureVector the new DOM feature vector
     * @return a new Action instance with the updated feature vector
     */
    public Action withDomFeatureVector(final DomFeatureVector featureVector)
    {
        final Action copy = new Action(this.type, this.target, this.value, this.description, this.reasoning, this.isRegex, this.negated);
        copy.condition = this.condition;
        copy.then = this.then;
        copy.elseActions = this.elseActions;
        copy.hasElse = this.hasElse;
        copy.adjust = this.adjust;
        copy.stepInstruction = this.stepInstruction;
        copy.stepLine = this.stepLine;
        copy.stepFile = this.stepFile;
        copy.stepScreenshotHash = this.stepScreenshotHash;
        copy.selfCritique = this.selfCritique;
        copy.candidateLocators = new ArrayList<>(this.candidateLocators);
        copy.domFeatureVector = featureVector;
        copy.toolCall = this.toolCall;
        copy.durationMs = this.durationMs;
        copy.delayMs = this.delayMs;
        copy.frame = this.frame;
        copy.parameters.putAll(this.parameters);
        return copy;
    }

    @JsonProperty("negated")
    public final boolean isNegated()
    {
        return this.negated;
    }

    @JsonProperty("negated")
    public final void setNegated(final boolean negated)
    {
        this.negated = negated;
    }

    public Action withNegated(final boolean negated)
    {
        final Action copy = new Action(this.type, this.target, this.value, this.description, this.reasoning, this.isRegex, negated);
        copy.condition = this.condition;
        copy.then = this.then;
        copy.elseActions = this.elseActions;
        copy.hasElse = this.hasElse;
        copy.adjust = this.adjust;
        copy.stepInstruction = this.stepInstruction;
        copy.stepLine = this.stepLine;
        copy.stepFile = this.stepFile;
        copy.stepScreenshotHash = this.stepScreenshotHash;
        copy.selfCritique = this.selfCritique;
        copy.candidateLocators = new ArrayList<>(this.candidateLocators);
        copy.domFeatureVector = this.domFeatureVector;
        copy.toolCall = this.toolCall;
        copy.durationMs = this.durationMs;
        copy.delayMs = this.delayMs;
        copy.frame = this.frame;
        copy.parameters.putAll(this.parameters);
        return copy;
    }

    /**
     * Returns the DOM Feature Vector snapshot of the target element.
     *
     * @return the DOM feature vector, or {@code null} if not set
     */
    public final DomFeatureVector getDomFeatureVector()
    {
        return this.domFeatureVector;
    }

    /**
     * Sets the DOM Feature Vector snapshot of the target element.
     *
     * @param domFeatureVector the DOM feature vector to set
     */
    public final void setDomFeatureVector(final DomFeatureVector domFeatureVector)
    {
        this.domFeatureVector = domFeatureVector;
    }

    /**
     * Returns the self-judging critique string.
     *
     * @return self-critique reasoning or empty string
     */
    public final String getSelfCritique()
    {
        return this.selfCritique != null ? this.selfCritique : "";
    }

    /**
     * Sets the self-judging critique string.
     *
     * @param selfCritique self-critique reasoning string
     */
    public final void setSelfCritique(final String selfCritique)
    {
        this.selfCritique = selfCritique != null ? selfCritique : "";
    }

    /**
     * Returns the list of alternative candidate locators.
     *
     * @return candidate locators list
     */
    public final List<LocatorCandidate> getCandidateLocators()
    {
        return this.candidateLocators != null ? this.candidateLocators : new ArrayList<>();
    }

    /**
     * Sets the list of alternative candidate locators.
     *
     * @param candidateLocators candidate locators to set
     */
    public final void setCandidateLocators(final List<LocatorCandidate> candidateLocators)
    {
        this.candidateLocators = candidateLocators != null ? new ArrayList<>(candidateLocators) : new ArrayList<>();
    }

    /**
     * Resolves the best candidate locator available. Returns the locator with the highest confidence
     * score, falling back to the primary target selector if no candidates exist.
     *
     * @return the resolved best candidate locator string
     */
    public final String getBestCandidateLocator()
    {
        if (this.candidateLocators == null || this.candidateLocators.isEmpty())
        {
            return this.target;
        }

        LocatorCandidate best = null;
        for (final LocatorCandidate candidate : this.candidateLocators)
        {
            if (candidate != null && candidate.getLocator() != null && !candidate.getLocator().isEmpty())
            {
                if (best == null || candidate.getScore() > best.getScore())
                {
                    best = candidate;
                }
            }
        }
        return best != null ? best.getLocator() : this.target;
    }

    /**
     * Resolves all unique candidate locator strings ordered by confidence score descending,
     * prepended with the primary target locator.
     *
     * @return ordered list of unique locator strings
     */
    public final List<String> getAllCandidateLocators()
    {
        final java.util.Set<String> set = new java.util.LinkedHashSet<>();
        if (this.target != null && !this.target.isBlank())
        {
            set.add(this.target.trim());
        }
        if (this.candidateLocators != null)
        {
            final List<LocatorCandidate> sorted = new ArrayList<>(this.candidateLocators);
            sorted.sort((a, b) -> Double.compare(b.getScore(), a.getScore()));
            for (final LocatorCandidate candidate : sorted)
            {
                if (candidate != null && candidate.getLocator() != null && !candidate.getLocator().isBlank())
                {
                    set.add(candidate.getLocator().trim());
                }
            }
        }
        return new ArrayList<>(set);
    }

    /**
     * Returns the primary value of this action, or null if no values exist.
     *
     * @return the first value in the values list, or null
     */
    @JsonProperty("value")
    public final String getValue()
    {
        return (this.value != null && !this.value.isEmpty()) ? this.value.get(0) : null;
    }

    /**
     * Returns the complete values list of this action.
     *
     * @return the values list
     */
    @JsonProperty("values")
    public final List<String> getValues()
    {
        return this.value != null ? new ArrayList<>(this.value) : new ArrayList<>();
    }

    /**
     * Returns the human-readable description of this action.
     *
     * @return the description string
     */
    public final String getDescription()
    {
        return this.description;
    }

    /**
     * Returns the reasoning behind this action.
     *
     * @return the reasoning string
     */
    public final String getReasoning()
    {
        return this.reasoning;
    }

    /**
     * Returns the dynamic extensibility parameters map.
     *
     * @return the parameters map
     */
    public final Map<String, Object> getParameters()
    {
        return this.parameters;
    }

    public final String getStepInstruction()
    {
        return this.stepInstruction;
    }

    public final void setStepInstruction(final String stepInstruction)
    {
        this.stepInstruction = stepInstruction;
    }

    public final Integer getSubStepIndex()
    {
        return this.subStepIndex;
    }

    public final void setSubStepIndex(final Integer subStepIndex)
    {
        this.subStepIndex = subStepIndex;
    }

    public final String getSubStepInstruction()
    {
        return this.subStepInstruction;
    }

    public final void setSubStepInstruction(final String subStepInstruction)
    {
        this.subStepInstruction = subStepInstruction;
    }

    public final int getStepLine()
    {
        return this.stepLine;
    }

    public final void setStepLine(final int stepLine)
    {
        this.stepLine = stepLine;
    }

    public final String getStepFile()
    {
        return this.stepFile;
    }

    public final void setStepFile(final String stepFile)
    {
        this.stepFile = stepFile;
    }

    public final String getStepScreenshotHash()
    {
        return this.stepScreenshotHash;
    }

    public final void setStepScreenshotHash(final String stepScreenshotHash)
    {
        this.stepScreenshotHash = stepScreenshotHash;
    }

    public final List<Action> getCondition()
    {
        return this.condition;
    }

    public final void setCondition(final List<Action> condition)
    {
        this.condition = condition;
    }

    public final List<Action> getThen()
    {
        return this.then;
    }

    public final void setThen(final List<Action> then)
    {
        this.then = then;
    }

    public final List<Action> getElseActions()
    {
        return this.elseActions;
    }

    public final void setElseActions(final List<Action> elseActions)
    {
        this.elseActions = elseActions;
    }

    @JsonProperty("hasElse")
    public final Boolean getHasElse()
    {
        return this.hasElse;
    }

    @JsonProperty("hasElse")
    public final void setHasElse(final Boolean hasElse)
    {
        this.hasElse = hasElse;
    }

    public final boolean hasElse()
    {
        if (this.hasElse != null)
        {
            return this.hasElse;
        }
        return this.elseActions != null && !this.elseActions.isEmpty();
    }

    public final boolean getAdjust()
    {
        return this.adjust;
    }

    public final void setAdjust(final boolean adjust)
    {
        this.adjust = adjust;
    }

    /**
     * Gets the recorded execution duration of this action in milliseconds.
     *
     * @return the execution duration in milliseconds, or {@code null} if not set
     */
    public final Long getDurationMs()
    {
        return this.durationMs;
    }

    /**
     * Sets the recorded execution duration of this action in milliseconds.
     *
     * @param durationMs the execution duration in milliseconds
     */
    public final void setDurationMs(final Long durationMs)
    {
        this.durationMs = durationMs;
    }

    /**
     * Gets the recorded delay in milliseconds before this action was executed.
     *
     * @return the pre-action delay in milliseconds, or {@code null} if not set
     */
    public final Long getDelayMs()
    {
        return this.delayMs;
    }

    /**
     * Sets the recorded delay in milliseconds before this action was executed.
     *
     * @param delayMs the pre-action delay in milliseconds
     */
    public final void setDelayMs(final Long delayMs)
    {
        this.delayMs = delayMs;
    }

    /**
     * Gets the associated tool call, or null if none.
     *
     * @return tool call or null
     */
    public ToolCall getToolCall()
    {
        return this.toolCall;
    }

    /**
     * Sets the associated tool call.
     *
     * @param toolCall the tool call
     */
    public void setToolCall(final ToolCall toolCall)
    {
        this.toolCall = toolCall;
    }

    /**
     * Converts this action into a typed {@link ToolCall}, either returning its stored
     * tool call or synthesizing one from its legacy type, target, and value properties.
     *
     * @return equivalent ToolCall
     */
    public ToolCall toToolCall()
    {
        if (this.toolCall != null)
        {
            return this.toolCall;
        }

        final ObjectNode args = MAPPER.createObjectNode();
        final String actionType = this.type != null ? this.type.toUpperCase(Locale.ROOT) : "";
        final String toolName = switch (actionType)
        {
            case "CLICK" -> "click";
            case "FILL", "TYPE" -> "fill";
            case "FILL_FORM" ->
            {
                if (this.parameters.containsKey("fields"))
                {
                    args.set("fields", MAPPER.valueToTree(this.parameters.get("fields")));
                }
                else
                {
                    final String valStr = getValue();
                    if (valStr != null && (valStr.startsWith("[") || valStr.startsWith("{")))
                    {
                        try
                        {
                            args.set("fields", MAPPER.readTree(valStr));
                        }
                        catch (final Exception ignored)
                        {
                        }
                    }
                }
                yield "fill_form";
            }
            case "NAVIGATE", "OPEN" -> "navigate";
            case "SELECT" -> "select";
            case "CHECK" -> "check";
            case "HOVER" -> "hover";
            case "ASSERT_URL" -> "assert_url";
            case "ASSERT_TITLE" -> "assert_title";
            case "ASSERT_TEXT" -> "assert_text";
            case "ASSERT_ATTRIBUTE" -> "assert_attribute";
            case "ASSERT_VISIBLE", "ASSERT_HIDDEN", "ASSERT_ENABLED", "ASSERT_DISABLED",
                 "ASSERT_EDITABLE", "ASSERT_READONLY", "ASSERT_CHECKED", "ASSERT_UNCHECKED",
                 "ASSERT_SELECTED", "ASSERT_UNSELECTED", "ASSERT_FOCUSED", "ASSERT_UNFOCUSED", "ASSERT_EXISTS",
                 "ASSERT_ABSENT", "ASSERT_ELEMENT_STATE" -> "assert_element_state";
            case "ASSERT" -> {
                if ("url".equalsIgnoreCase(this.target) || "currentUrl".equalsIgnoreCase(this.target) || "pageUrl".equalsIgnoreCase(this.target))
                {
                    yield "assert_url";
                }
                if ("title".equalsIgnoreCase(this.target) || "pageTitle".equalsIgnoreCase(this.target))
                {
                    yield "assert_title";
                }
                yield "assert_text";
            }
            case "ASSERT_COUNT" -> "assert_count";
            case "EXECUTE_SCRIPT", "SCRIPT" -> "execute_script";
            case "SCROLL" -> "scroll";
            default -> {
                if (this.type != null && this.type.startsWith("browser_"))
                {
                    yield this.type.substring("browser_".length());
                }
                yield this.type != null && !this.type.isBlank() ? this.type.toLowerCase(Locale.ROOT) : "click";
            }
        };

        if ("navigate".equals(toolName) || "browser_navigate".equals(toolName))
        {
            args.put("url", this.target != null ? this.target : "");
        }
        else if ("assert_url".equals(toolName) || "browser_assert_url".equals(toolName))
        {
            final String urlVal = (this.value != null && !this.value.isEmpty()) ? this.value.get(0) : this.target;
            args.put("expectedUrl", urlVal != null ? urlVal : "");
        }
        else if ("assert_title".equals(toolName) || "browser_assert_title".equals(toolName))
        {
            final String titleVal = (this.value != null && !this.value.isEmpty()) ? this.value.get(0) : this.target;
            args.put("expectedTitle", titleVal != null ? titleVal : "");
        }
        else if ("assert_text".equals(toolName) || "browser_assert_text".equals(toolName))
        {
            final String txt = (this.value != null && !this.value.isEmpty()) ? this.value.get(0) : this.target;
            args.put("text", txt != null ? txt : "");
            if (this.target != null && !this.target.isBlank() && !"url".equalsIgnoreCase(this.target) && !"title".equalsIgnoreCase(this.target))
            {
                args.put("selector", this.target);
            }
        }
        else if ("check".equals(toolName) || "browser_check".equals(toolName))
        {
            args.put("selector", this.target != null ? this.target : "");
            if (this.value != null && !this.value.isEmpty())
            {
                args.put("checked", Boolean.parseBoolean(this.value.get(0)));
            }
            else
            {
                args.put("checked", true);
            }
        }
        else if ("assert_count".equals(toolName) || "browser_assert_count".equals(toolName))
        {
            args.put("selector", this.target != null ? this.target : "");
            if (this.value != null && !this.value.isEmpty())
            {
                final String v = this.value.get(0).trim();
                final String op;
                final String operand;
                if (v.startsWith("!="))
                {
                    op = "NOT_EQUALS";
                    operand = v.substring(2).trim();
                }
                else if (v.startsWith(">="))
                {
                    op = "MIN";
                    operand = v.substring(2).trim();
                }
                else if (v.startsWith(">"))
                {
                    op = "GT";
                    operand = v.substring(1).trim();
                }
                else if (v.startsWith("<="))
                {
                    op = "MAX";
                    operand = v.substring(2).trim();
                }
                else if (v.startsWith("<"))
                {
                    op = "LT";
                    operand = v.substring(1).trim();
                }
                else
                {
                    op = this.negated ? "NOT_EQUALS" : "EXACT";
                    operand = v;
                }

                if (operand.startsWith("${") && operand.endsWith("}") && operand.length() > 3)
                {
                    args.put("compareToVariable", operand.substring(2, operand.length() - 1).trim());
                    args.put("operator", op);
                }
                else
                {
                    try
                    {
                        final int parsed = Integer.parseInt(operand);
                        args.put("count", parsed);
                        args.put("operator", op);
                        if ("MIN".equals(op))
                        {
                            args.put("minCount", parsed);
                        }
                        else if ("MAX".equals(op))
                        {
                            args.put("maxCount", parsed);
                        }
                        else if ("EXACT".equals(op))
                        {
                            args.put("expectedCount", parsed);
                        }
                    }
                    catch (final NumberFormatException ignored)
                    {
                    }
                }
            }
        }
        else if ("assert_element_state".equals(toolName) || "browser_assert_element_state".equals(toolName))
        {
            args.put("selector", this.target != null ? this.target : "");
            final String state;
            if ("ASSERT_ELEMENT_STATE".equals(actionType))
            {
                state = (this.value != null && !this.value.isEmpty()) ? this.value.get(0).toLowerCase(Locale.ROOT) : "visible";
            }
            else if (actionType.startsWith("ASSERT_"))
            {
                state = actionType.substring("ASSERT_".length()).toLowerCase(Locale.ROOT);
            }
            else
            {
                state = (this.value != null && !this.value.isEmpty()) ? this.value.get(0).toLowerCase(Locale.ROOT) : "visible";
            }
            args.put("state", state);
        }
        else if ("assert_attribute".equals(toolName) || "browser_assert_attribute".equals(toolName))
        {
            args.put("selector", this.target != null ? this.target : "");
            if (this.value != null && !this.value.isEmpty())
            {
                final String rawVal = this.value.get(0);
                final int eqIdx = rawVal.indexOf('=');
                if (eqIdx > 0)
                {
                    args.put("attribute", rawVal.substring(0, eqIdx).trim());
                    String expectedVal = rawVal.substring(eqIdx + 1).trim();
                    if ((expectedVal.startsWith("\"") && expectedVal.endsWith("\"")) || (expectedVal.startsWith("'") && expectedVal.endsWith("'")))
                    {
                        expectedVal = expectedVal.substring(1, expectedVal.length() - 1);
                    }
                    args.put("expectedValue", expectedVal);
                }
                else
                {
                    args.put("attribute", rawVal.trim());
                }
            }
        }
        else if ("execute_script".equals(toolName) || "browser_execute_script".equals(toolName))
        {
            args.put("script", this.target != null ? this.target : "");
        }
        else if ("store".equals(toolName) || "browser_store".equals(toolName))
        {
            if (this.value != null && !this.value.isEmpty())
            {
                final String varName = this.value.get(0);
                args.put("variableName", varName);
                if (this.value.size() >= 2)
                {
                    args.put("value", this.value.get(1));
                }
            }
            if (this.target != null && !this.target.isBlank())
            {
                args.put("selector", this.target);
                args.put("target", this.target);
            }
        }
        else
        {
            args.put("target", this.target != null ? this.target : "");
            final ClickAction.CoordinateTarget coord = ClickAction.parseCoordinateTarget(this.target);
            if (coord != null)
            {
                args.put("x", coord.x());
                args.put("y", coord.y());
                if (coord.anchorSelector() != null && !coord.anchorSelector().isBlank())
                {
                    args.put("selector", coord.anchorSelector());
                }
            }
            else if (this.target != null && !this.target.isBlank())
            {
                args.put("selector", this.target);
            }

            if (this.value != null && !this.value.isEmpty())
            {
                args.put("text", this.value.get(0));
                args.put("value", this.value.get(0));
            }
        }

        if (this.condition != null && !this.condition.isEmpty())
        {
            final ArrayNode condArray = args.putArray("condition");
            for (final Action act : this.condition)
            {
                condArray.add(MAPPER.valueToTree(act));
            }
        }
        if (this.then != null && !this.then.isEmpty())
        {
            final ArrayNode thenArray = args.putArray("then");
            for (final Action act : this.then)
            {
                thenArray.add(MAPPER.valueToTree(act));
            }
        }
        if (this.elseActions != null && !this.elseActions.isEmpty())
        {
            final ArrayNode elseArray = args.putArray("else");
            for (final Action act : this.elseActions)
            {
                elseArray.add(MAPPER.valueToTree(act));
            }
        }
        if (this.hasElse != null)
        {
            args.put("hasElse", this.hasElse);
        }

        if (this.domFeatureVector != null)
        {
            args.set("domFeatureVector", MAPPER.valueToTree(this.domFeatureVector));
        }

        if (this.negated)
        {
            args.put("negated", true);
        }

        return new ToolCall(UUID.randomUUID().toString(), toolName, args);
    }

    /**
     * Factory method creating an Action from a {@link ToolCall}.
     *
     * @param call tool call
     * @return equivalent Action instance
     */
    public static Action fromToolCall(final ToolCall call)
    {
        if (call == null)
        {
            return null;
        }

        final String rawName = call.toolName() != null ? call.toolName() : "";
        final String name = (rawName.startsWith("browser_") ? rawName.substring("browser_".length()) : rawName).toLowerCase(Locale.ROOT);
        final JsonNode args = call.arguments();
        final boolean negated = args != null && (args.path("negated").asBoolean(false)
                || args.path("not").asBoolean(false)
                || args.path("invert").asBoolean(false)
                || args.path("inverted").asBoolean(false));

        final String type = switch (name)
        {
            case "navigate" -> "NAVIGATE";
            case "click" -> "CLICK";
            case "fill", "type" -> "TYPE";
            case "fill_form" -> "FILL_FORM";
            case "hover" -> "HOVER";
            case "scroll" -> "SCROLL";
            case "select" -> "SELECT";
            case "check" -> "CHECK";
            case "clear" -> "CLEAR";
            case "clear_cookies" -> "CLEAR_COOKIES";
            case "back" -> "BACK";
            case "forward" -> "FORWARD";
            case "refresh" -> "REFRESH";
            case "wait" -> "WAIT";
            case "assert" -> "ASSERT";
            case "assert_text" -> "ASSERT_TEXT";
            case "assert_count" -> "ASSERT_COUNT";
            case "assert_url" -> "ASSERT_URL";
            case "assert_title" -> "ASSERT_TITLE";
            case "assert_element_state", "assert_state" -> {
                final List<String> statesList = new ArrayList<>();
                if (args != null && args.hasNonNull("states") && args.path("states").isArray())
                {
                    for (final JsonNode s : args.path("states"))
                    {
                        if (s.isTextual() && !s.asText().isBlank())
                        {
                            statesList.add(s.asText().trim());
                        }
                    }
                }
                final String rawState = args != null && args.hasNonNull("state")
                        ? args.path("state").asText().trim()
                        : (args != null && args.hasNonNull("expectedState")
                                ? args.path("expectedState").asText().trim()
                                : (args != null && args.hasNonNull("value") ? args.path("value").asText().trim() : ""));
                if (statesList.isEmpty() && !rawState.isBlank())
                {
                    final String[] parts = rawState.split("[,&]|\\band\\b");
                    for (final String part : parts)
                    {
                        final String trimmed = part.trim();
                        if (!trimmed.isBlank())
                        {
                            statesList.add(trimmed);
                        }
                    }
                }

                if (statesList.size() > 1)
                {
                    yield "ASSERT_ELEMENT_STATE";
                }

                final String singleState = statesList.isEmpty() ? rawState.toUpperCase(Locale.ROOT) : statesList.get(0).toUpperCase(Locale.ROOT);
                final String baseType = switch (singleState)
                {
                    case "VISIBLE" -> "ASSERT_VISIBLE";
                    case "HIDDEN" -> "ASSERT_HIDDEN";
                    case "ENABLED" -> "ASSERT_ENABLED";
                    case "DISABLED" -> "ASSERT_DISABLED";
                    case "EDITABLE" -> "ASSERT_EDITABLE";
                    case "READONLY", "READ_ONLY", "READ-ONLY" -> "ASSERT_READONLY";
                    case "CHECKED" -> "ASSERT_CHECKED";
                    case "UNCHECKED", "NOT_CHECKED", "UN-CHECKED" -> "ASSERT_UNCHECKED";
                    case "SELECTED" -> "ASSERT_SELECTED";
                    case "UNSELECTED", "NOT_SELECTED", "UN-SELECTED" -> "ASSERT_UNSELECTED";
                    case "FOCUSED" -> "ASSERT_FOCUSED";
                    case "UNFOCUSED", "NOT_FOCUSED" -> "ASSERT_UNFOCUSED";
                    case "EXISTS", "PRESENT" -> "ASSERT_EXISTS";
                    case "ABSENT", "NOT_EXIST", "NOT_EXISTS", "NON-EXISTENT" -> "ASSERT_ABSENT";
                    default -> "ASSERT_ELEMENT_STATE";
                };
                if (negated)
                {
                    yield switch (baseType)
                    {
                        case "ASSERT_VISIBLE" -> "ASSERT_HIDDEN";
                        case "ASSERT_HIDDEN" -> "ASSERT_VISIBLE";
                        case "ASSERT_ENABLED" -> "ASSERT_DISABLED";
                        case "ASSERT_DISABLED" -> "ASSERT_ENABLED";
                        case "ASSERT_CHECKED" -> "ASSERT_UNCHECKED";
                        case "ASSERT_UNCHECKED" -> "ASSERT_CHECKED";
                        case "ASSERT_SELECTED" -> "ASSERT_UNSELECTED";
                        case "ASSERT_UNSELECTED" -> "ASSERT_SELECTED";
                        case "ASSERT_FOCUSED" -> "ASSERT_UNFOCUSED";
                        case "ASSERT_UNFOCUSED" -> "ASSERT_FOCUSED";
                        case "ASSERT_EXISTS" -> "ASSERT_ABSENT";
                        case "ASSERT_ABSENT" -> "ASSERT_EXISTS";
                        default -> baseType;
                    };
                }
                yield baseType;
            }
            case "assert_attribute", "assert_attr" -> "ASSERT_ATTRIBUTE";
            case "press_key", "key_press" -> "KEY_PRESS";
            case "branch" -> "BRANCH";
            case "store" -> "STORE";
            case "include" -> "INCLUDE";
            case "execute_script" -> "EXECUTE_SCRIPT";
            default -> {
                if (args != null && args.hasNonNull("action") && !args.path("action").asText().isBlank())
                {
                    yield args.path("action").asText().toUpperCase(Locale.ROOT);
                }
                if (args != null && args.hasNonNull("type") && !args.path("type").asText().isBlank())
                {
                    yield args.path("type").asText().toUpperCase(Locale.ROOT);
                }
                yield name.toUpperCase(Locale.ROOT);
            }
        };

        String target = "";
        if (args != null && args.isObject())
        {
            if ("navigate".equals(name))
            {
                if (args.hasNonNull("url") && !args.path("url").asText().isBlank())
                {
                    target = args.path("url").asText();
                }
                else if (args.hasNonNull("target") && !args.path("target").asText().isBlank())
                {
                    target = args.path("target").asText();
                }
                else if (args.hasNonNull("locator") && !args.path("locator").asText().isBlank())
                {
                    target = args.path("locator").asText();
                }
                else if (args.hasNonNull("value") && !args.path("value").asText().isBlank())
                {
                    target = args.path("value").asText();
                }
            }
            else if ("execute_script".equals(name))
            {
                if (args.hasNonNull("script") && !args.path("script").asText().isBlank())
                {
                    target = args.path("script").asText();
                }
                else if (args.hasNonNull("target") && !args.path("target").asText().isBlank())
                {
                    target = args.path("target").asText();
                }
            }
            else if ("fill_form".equals(name))
            {
                target = args.hasNonNull("form") ? args.path("form").asText() : "form";
            }
            else if (args.hasNonNull("target") && args.path("target").asText().startsWith("coord:"))
            {
                target = args.path("target").asText();
            }
            else if (args.hasNonNull("selector") && !args.path("selector").asText().isBlank())
            {
                target = args.path("selector").asText();
            }
            else if (args.hasNonNull("target") && !args.path("target").asText().isBlank())
            {
                target = args.path("target").asText();
            }
            else if (args.hasNonNull("path") && !args.path("path").asText().isBlank())
            {
                target = args.path("path").asText();
            }
            else if (args.hasNonNull("file") && !args.path("file").asText().isBlank())
            {
                target = args.path("file").asText();
            }
            else if (args.hasNonNull("locator") && !args.path("locator").asText().isBlank())
            {
                target = args.path("locator").asText();
            }
            else if (args.hasNonNull("url") && !args.path("url").asText().isBlank())
            {
                target = args.path("url").asText();
            }
            else if (args.hasNonNull("x") && args.hasNonNull("y"))
            {
                target = "coord: " + args.path("x").asInt() + "," + args.path("y").asInt();
            }
            else if (args.hasNonNull("text") && !args.path("text").asText().isBlank()
                    && ("click".equals(name) || "hover".equals(name)))
            {
                target = "text:" + args.path("text").asText();
            }
            else if ("assert_url".equals(name))
            {
                target = "url";
            }
            else if ("assert_title".equals(name))
            {
                target = "title";
            }
        }

        Object value = null;
        if (args != null && args.isObject())
        {
            if ("store".equals(name))
            {
                final String varName;
                if (args.hasNonNull("variableName") && !args.path("variableName").asText().isBlank())
                {
                    varName = args.path("variableName").asText();
                }
                else if (args.hasNonNull("variable") && !args.path("variable").asText().isBlank())
                {
                    varName = args.path("variable").asText();
                }
                else if (args.hasNonNull("name") && !args.path("name").asText().isBlank())
                {
                    varName = args.path("name").asText();
                }
                else if (args.hasNonNull("key") && !args.path("key").asText().isBlank())
                {
                    varName = args.path("key").asText();
                }
                else
                {
                    varName = "";
                }

                if (args.hasNonNull("value") && !args.path("value").asText().isBlank())
                {
                    value = List.of(varName, args.path("value").asText());
                }
                else
                {
                    value = varName;
                }
            }
            else if ("fill_form".equals(name))
            {
                if (args.hasNonNull("fields"))
                {
                    value = args.path("fields").toString();
                }
            }
            else if (args.hasNonNull("text") && !args.path("text").asText().isBlank())
            {
                value = args.path("text").asText();
            }
            else if (args.hasNonNull("value") && !args.path("value").asText().isBlank())
            {
                value = args.path("value").asText();
            }
            else if (args.hasNonNull("expectedText") && !args.path("expectedText").asText().isBlank())
            {
                value = args.path("expectedText").asText();
            }
            else if (args.hasNonNull("expectedUrl") && !args.path("expectedUrl").asText().isBlank())
            {
                value = args.path("expectedUrl").asText();
            }
            else if (args.hasNonNull("expectedTitle") && !args.path("expectedTitle").asText().isBlank())
            {
                value = args.path("expectedTitle").asText();
            }
            else if ("assert_element_state".equals(name) || "assert_state".equals(name))
            {
                if (args.hasNonNull("state") && !args.path("state").asText().isBlank())
                {
                    value = args.path("state").asText();
                }
                else if (args.hasNonNull("states") && args.path("states").isArray())
                {
                    final List<String> list = new ArrayList<>();
                    for (final JsonNode n : args.path("states"))
                    {
                        if (n.isTextual() && !n.asText().isBlank())
                        {
                            list.add(n.asText().trim());
                        }
                    }
                    if (!list.isEmpty())
                    {
                        value = String.join(", ", list);
                    }
                }
                else if (args.hasNonNull("expectedState") && !args.path("expectedState").asText().isBlank())
                {
                    value = args.path("expectedState").asText();
                }
                else if (args.hasNonNull("value") && !args.path("value").asText().isBlank())
                {
                    value = args.path("value").asText();
                }
            }
            else if ("assert_attribute".equals(name) || "assert_attr".equals(name))
            {
                final String attr = args.hasNonNull("attribute") ? args.path("attribute").asText()
                        : (args.hasNonNull("name") ? args.path("name").asText() : "");
                if (args.hasNonNull("expectedValue"))
                {
                    value = attr + "=" + args.path("expectedValue").asText();
                }
                else if (args.hasNonNull("value"))
                {
                    value = attr + "=" + args.path("value").asText();
                }
                else
                {
                    value = attr;
                }
            }
            else if (args.hasNonNull("title") && !args.path("title").asText().isBlank())
            {
                value = args.path("title").asText();
            }
            else if ("assert_count".equals(name) && args.hasNonNull("compareToVariable") && !args.path("compareToVariable").asText().isBlank())
            {
                final String rawVar = args.path("compareToVariable").asText().trim();
                final String varName;
                if (rawVar.startsWith("${") && rawVar.endsWith("}") && rawVar.length() > 3)
                {
                    varName = rawVar.substring(2, rawVar.length() - 1).trim();
                }
                else if (rawVar.startsWith("$") && !rawVar.startsWith("${") && rawVar.length() > 1)
                {
                    varName = rawVar.substring(1).trim();
                }
                else
                {
                    varName = rawVar;
                }
                final String op = args.path("operator").asText("EXACT").trim().toUpperCase(Locale.ROOT);
                value = formatCountOperatorPrefix(op, negated) + "${" + varName + "}";
            }
            else if (args.hasNonNull("expectedCount"))
            {
                value = String.valueOf(args.path("expectedCount").asInt());
            }
            else if (args.hasNonNull("count"))
            {
                final int c = args.path("count").asInt();
                final String op = args.path("operator").asText("EXACT").trim().toUpperCase(Locale.ROOT);
                value = formatCountOperatorPrefix(op, negated) + c;
            }
            else if (args.hasNonNull("minCount"))
            {
                value = ">=" + args.path("minCount").asInt();
            }
            else if (args.hasNonNull("maxCount"))
            {
                value = "<=" + args.path("maxCount").asInt();
            }
            else if (args.hasNonNull("key") && !args.path("key").asText().isBlank())
            {
                value = args.path("key").asText();
            }
            else if (args.hasNonNull("durationMs") && !args.path("durationMs").asText().isBlank())
            {
                value = args.path("durationMs").asText();
            }
            else if (args.hasNonNull("time") && !args.path("time").asText().isBlank())
            {
                value = args.path("time").asText();
            }
            else if ("direction".equals(name) || (args.hasNonNull("direction") && !args.path("direction").asText().isBlank()))
            {
                value = args.hasNonNull("direction") ? args.path("direction").asText() : "";
            }
            else if ("check".equals(name))
            {
                final boolean chk = !args.hasNonNull("checked") || args.path("checked").asBoolean(true);
                value = Boolean.toString(chk);
            }
            else if (args.hasNonNull("values") && args.path("values").isArray())
            {
                final List<String> valList = new ArrayList<>();
                for (final JsonNode node : args.path("values"))
                {
                    valList.add(node.asText());
                }
                value = valList;
            }
        }

        String description = "";
        if (args != null && args.hasNonNull("description") && !args.path("description").asText().isBlank())
        {
            description = args.path("description").asText();
        }
        else
        {
            description = switch (type)
            {
                case "NAVIGATE" -> "Navigate to " + target;
                case "CLICK" -> !target.isBlank() ? "Click " + target : "Click element";
                case "TYPE" -> "Type '" + (value != null ? value : "") + "' into " + target;
                case "FILL_FORM" -> "Fill form fields";
                case "ASSERT_TEXT" -> "Assert text '" + (value != null ? value : "") + "'" + (!target.isBlank() ? " on " + target : "");
                case "ASSERT_URL" -> "Assert URL '" + (value != null ? value : "") + "'";
                case "ASSERT_TITLE" -> "Assert page title '" + (value != null ? value : "") + "'";
                case "ASSERT_VISIBLE", "ASSERT_HIDDEN", "ASSERT_ENABLED", "ASSERT_DISABLED",
                     "ASSERT_EDITABLE", "ASSERT_READONLY", "ASSERT_CHECKED", "ASSERT_UNCHECKED",
                     "ASSERT_SELECTED", "ASSERT_UNSELECTED", "ASSERT_FOCUSED", "ASSERT_UNFOCUSED", "ASSERT_EXISTS",
                     "ASSERT_ABSENT", "ASSERT_ELEMENT_STATE" -> "Assert " + (!target.isBlank() ? target + " " : "") + "is " + (value != null ? value : type.substring("ASSERT_".length()).toLowerCase(Locale.ROOT));
                case "ASSERT_ATTRIBUTE" -> "Assert attribute '" + (value != null ? value : "") + "'" + (!target.isBlank() ? " on " + target : "");
                case "SELECT" -> "Select '" + (value != null ? value : "") + "' on " + target;
                case "HOVER" -> "Hover over " + target;
                case "KEY_PRESS" -> "Press key '" + (value != null ? value : "") + "'" + (!target.isBlank() ? " on " + target : "");
                case "SCROLL" -> "Scroll " + (!target.isBlank() ? target : (value != null ? value : ""));
                case "WAIT" -> "Wait " + (value != null ? value : "") + " ms";
                case "CLEAR" -> "Clear " + target;
                case "CLEAR_COOKIES" -> "Clear browser cookies";
                case "BACK" -> "Navigate back";
                case "FORWARD" -> "Navigate forward";
                case "REFRESH" -> "Refresh page";
                case "STORE" -> {
                    final String varName = value instanceof List<?> l && !l.isEmpty() ? String.valueOf(l.get(0)) : String.valueOf(value != null ? value : "");
                    yield !target.isBlank() ? "Store text from " + target + " as variable '" + varName + "'" : "Store variable '" + varName + "'";
                }
                default -> "Tool call: " + name;
            };
        }

        String reasoning = "";
        if (args != null && args.hasNonNull("reasoning") && !args.path("reasoning").asText().isBlank())
        {
            reasoning = args.path("reasoning").asText().trim();
        }
        else if (args != null && args.hasNonNull("thought") && !args.path("thought").asText().isBlank())
        {
            reasoning = args.path("thought").asText().trim();
        }

        final boolean isRegex = args != null && (args.path("regex").asBoolean(false)
                || (value != null && (value.toString().contains("[0-9]") || value.toString().contains("\\d")
                    || value.toString().contains(".*") || value.toString().contains(".+"))));

        final boolean adjust = args != null && args.path("adjust").asBoolean(false);

        // Selector-based actions may carry a frame prefix ("#a >>> #btn"); free-text/URL targets must stay untouched
        final FrameContextManager.FrameTarget framed = !FRAME_PREFIX_EXEMPT_TYPES.contains(type) && !target.contains("://")
            ? FrameContextManager.splitFrameTarget(target)
            : new FrameContextManager.FrameTarget(null, target);

        final Action action = new Action(type, framed.target(), value, description, reasoning, isRegex, negated);
        action.setAdjust(adjust);
        action.setToolCall(call);

        if (args != null && args.isObject())
        {
            if (args.hasNonNull("condition"))
            {
                final JsonNode condNode = args.path("condition");
                final List<Action> conditionList = new ArrayList<>();
                if (condNode.isArray())
                {
                    for (final JsonNode item : condNode)
                    {
                        final Action parsed = parseNestedAction(item);
                        if (parsed != null)
                        {
                            conditionList.add(parsed);
                        }
                    }
                }
                else if (condNode.isObject())
                {
                    final Action parsed = parseNestedAction(condNode);
                    if (parsed != null)
                    {
                        conditionList.add(parsed);
                    }
                }
                action.setCondition(conditionList);
            }

            if (args.hasNonNull("then"))
            {
                final JsonNode thenNode = args.path("then");
                final List<Action> thenList = new ArrayList<>();
                if (thenNode.isArray())
                {
                    for (final JsonNode item : thenNode)
                    {
                        final Action parsed = parseNestedAction(item);
                        if (parsed != null)
                        {
                            thenList.add(parsed);
                        }
                    }
                }
                else if (thenNode.isObject())
                {
                    final Action parsed = parseNestedAction(thenNode);
                    if (parsed != null)
                    {
                        thenList.add(parsed);
                    }
                }
                action.setThen(thenList);
            }

            final JsonNode elseNode = args.hasNonNull("else") ? args.path("else") : args.path("elseActions");
            if (elseNode != null && !elseNode.isNull())
            {
                final List<Action> elseList = new ArrayList<>();
                if (elseNode.isArray())
                {
                    for (final JsonNode item : elseNode)
                    {
                        final Action parsed = parseNestedAction(item);
                        if (parsed != null)
                        {
                            elseList.add(parsed);
                        }
                    }
                }
                else if (elseNode.isObject())
                {
                    final Action parsed = parseNestedAction(elseNode);
                    if (parsed != null)
                    {
                        elseList.add(parsed);
                    }
                }
                action.setElseActions(elseList);
            }

            if (args.hasNonNull("hasElse"))
            {
                action.setHasElse(args.path("hasElse").asBoolean());
            }
            else if (action.getElseActions() != null && !action.getElseActions().isEmpty())
            {
                action.setHasElse(true);
            }

            if (args.hasNonNull("fields"))
            {
                action.getParameters().put("fields", args.get("fields"));
            }

            if (args.hasNonNull("frame"))
            {
                action.setFrame(args.path("frame").asText());
            }
            else if (args.hasNonNull("frameId"))
            {
                action.setFrame(args.path("frameId").asText());
            }
        }

        if (framed.frame() != null)
        {
            // Merge (not replace) so an explicit 'frame' argument and a selector prefix both contribute
            action.setFrame(FrameContextManager.combine(action.getFrame(), framed.frame()));
        }

        if (args != null && args.has("domFeatureVector") && !args.path("domFeatureVector").isNull())
        {
            try
            {
                final DomFeatureVector vector = MAPPER.treeToValue(args.path("domFeatureVector"), DomFeatureVector.class);
                action.setDomFeatureVector(vector);
            }
            catch (final Exception ignored)
            {
            }
        }

        return action;
    }

    private static Action parseNestedAction(final JsonNode node)
    {
        if (node == null || node.isNull() || !node.isObject())
        {
            return null;
        }

        if (node.hasNonNull("tool_call"))
        {
            return parseNestedAction(node.path("tool_call"));
        }

        final String callId = node.hasNonNull("id") && !node.path("id").asText().isBlank()
                ? node.path("id").asText()
                : UUID.randomUUID().toString();

        if (node.hasNonNull("name") || node.hasNonNull("tool") || node.hasNonNull("toolName"))
        {
            final String toolName = node.hasNonNull("name") ? node.path("name").asText()
                    : (node.hasNonNull("tool") ? node.path("tool").asText() : node.path("toolName").asText());
            final JsonNode args = node.hasNonNull("arguments") ? node.path("arguments")
                    : (node.hasNonNull("parameters") ? node.path("parameters")
                    : (node.hasNonNull("args") ? node.path("args") : node));
            return fromToolCall(new ToolCall(callId, toolName, args));
        }

        final String actionName = node.hasNonNull("action") ? node.path("action").asText()
                : (node.hasNonNull("type") ? node.path("type").asText() : "");
        if (!actionName.isBlank())
        {
            return fromToolCall(new ToolCall(callId, actionName, node));
        }

        final Iterator<String> it = node.fieldNames();
        while (it.hasNext())
        {
            final String field = it.next();
            final JsonNode child = node.path(field);
            if (child.isObject())
            {
                return fromToolCall(new ToolCall(callId, field, child));
            }
        }

        try
        {
            return MAPPER.treeToValue(node, Action.class);
        }
        catch (final Exception ignored)
        {
            return null;
        }
    }

    /**
     * Maps normalized or alias {@code assert_count} operator tokens to symbolic value prefixes
     * for {@link Action} serialization.
     *
     * @param operator uppercased operator string
     * @param negated  whether the assertion is negated
     * @return prefix string ({@code >=}, {@code <=}, {@code >}, {@code <}, {@code !=}, or empty string)
     */
    private static String formatCountOperatorPrefix(final String operator, final boolean negated)
    {
        return switch (operator)
        {
            case "MIN", ">=", "GTE", "AT_LEAST", "GREATER_THAN_OR_EQUAL" -> ">=";
            case "MAX", "<=", "LTE", "AT_MOST", "LESS_THAN_OR_EQUAL" -> "<=";
            case "GT", ">", "GREATER_THAN", "MORE_THAN" -> ">";
            case "LT", "<", "LESS_THAN", "FEWER_THAN" -> "<";
            case "NOT_EQUALS", "NOT_EQUAL", "NEQ", "!=", "NOT" -> "!=";
            default -> negated ? "!=" : "";
        };
    }
}
