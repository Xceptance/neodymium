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
package com.xceptance.aura.report.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonRawValue;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.xceptance.aura.report.service.AuraReportDataService;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.neodymium.util.TagUtils;

/**
 * Data transfer object representing a single test variation execution.
 * Aligned with console-execution-1.json schema while preserving bugs, comments, failure, etc.
 *
 * @author Xceptance GmbH 2026
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public final class TestExecutionDto
{
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private static final Pattern YAML_WRAPPER_CLASS_PATTERN =
        Pattern.compile("(?i)^Aura_(?:tests_)?(.+?)_(?:yaml|yml)_Test$");

    private static final Pattern LOWERCASE_FOLDER_PREFIX_PATTERN =
        Pattern.compile("^[a-z0-9]+(?:_[a-z0-9]+)*_([A-Z].*)$");

    private static final Set<String> NON_FAILING_STEP_STATUSES = Set.of(
        "passed",
        "success",
        "succeeded",
        "healed",
        "passed-healed",
        "passed-clean",
        "skipped",
        "ignored",
        "warning"
    );

    private static final Pattern FQCN_EXCEPTION_PATTERN =
        Pattern.compile("^([a-z][a-z0-9_]*\\.)+([A-Z][A-Za-z0-9_$]*(?:Exception|Error)|ElementNotFound|ElementShould|ElementShouldNot|UIAssertionError):\\s*");

    private static final Pattern WHITESPACE_RUN_PATTERN = Pattern.compile("\\s+");

    private static final Pattern STEP_PREFIX_PATTERN = Pattern.compile("^Step\\s+\\d+\\b", Pattern.CASE_INSENSITIVE);

    private static final Pattern STACK_FRAME_PATTERN =
        Pattern.compile("\\r?\\n\\s*at\\s+(?:[A-Za-z0-9_.$@-]+/+)?[A-Za-z0-9_.$]+\\.[A-Za-z0-9_$<>]+\\([^)]*\\)");

    private static final List<String> FAILURE_LEADING_HEADERS = List.of(
        "visual root cause analysis (rca):",
        "**root cause analysis:**"
    );

    private static final List<String> FAILURE_TAIL_FOOTERS = List.of(
        "build info:",
        "system info:",
        "driver info:",
        "for documentation on this error",
        "session id:",
        "(session info:",
        "capabilities {"
    );

    private static final int MAX_STEP_LABEL_CHARS = 70;
    private static final int MAX_FAILURE_SUMMARY_CHARS = 240;

    /**
     * Custom deserializer that safely extracts bug ticket IDs whether the incoming JSON property
     * is an array of strings, an array of structured bug objects (e.g. Jira issue objects with "id"),
     * a single string, or a single bug object.
     *
     * @author AI-generated: Gemini 3.8 Flash
     * @author Xceptance GmbH 2026
     */
    public static class FlexibleBugListDeserializer extends JsonDeserializer<List<String>>
    {
        @Override
        public List<String> deserialize(final JsonParser parser, final DeserializationContext context) throws IOException
        {
            final List<String> result = new ArrayList<>();
            final JsonNode node = parser.getCodec().readTree(parser);
            if (node == null || node.isNull())
            {
                return result;
            }
            if (node.isArray())
            {
                for (final JsonNode item : node)
                {
                    final String ticket = extractTicket(item);
                    if (!ticket.isBlank() && !result.contains(ticket))
                    {
                        result.add(ticket);
                    }
                }
            }
            else
            {
                final String ticket = extractTicket(node);
                if (!ticket.isBlank() && !result.contains(ticket))
                {
                    result.add(ticket);
                }
            }
            return result;
        }

        public static String extractTicket(final JsonNode node)
        {
            if (node == null || node.isNull() || node.isMissingNode())
            {
                return "";
            }
            if (node.isTextual())
            {
                return node.asText().trim();
            }
            if (node.isObject())
            {
                final String[] candidateFields = {"ticket", "bugTicket", "id", "key", "ticketId", "name"};
                for (final String field : candidateFields)
                {
                    if (node.hasNonNull(field) && !node.path(field).asText().isBlank())
                    {
                        return node.path(field).asText().trim();
                    }
                }
            }
            return node.asText().trim();
        }
    }

    /**
     * Nested DTO capturing detailed bug information including ticket ID, severity, and tag criteria.
     */
    public static class BugDetailDto
    {
        private final String ticket;
        private final String severity;
        private final String tagCriteria;

        public BugDetailDto()
        {
            this("", "MAJOR", "");
        }

        @JsonCreator
        public BugDetailDto(
            @JsonProperty("ticket") @JsonAlias({"bugTicket", "id", "ticketId", "key"}) final String ticket,
            @JsonProperty("severity") final String severity,
            @JsonProperty("tagCriteria") final String tagCriteria)
        {
            this.ticket = ticket != null ? ticket.trim() : "";
            this.severity = (severity != null && !severity.trim().isEmpty()) ? severity.trim().toUpperCase(Locale.ROOT) : "MAJOR";
            this.tagCriteria = tagCriteria != null ? tagCriteria.trim() : "";
        }

        public String getTicket()
        {
            return ticket;
        }

        public String getBugTicket()
        {
            return ticket;
        }

        public String getSeverity()
        {
            return severity != null ? severity : "MAJOR";
        }

        public String getTagCriteria()
        {
            return tagCriteria;
        }
    }

    private String id;
    private final String runId;
    private final String testClass;
    private final String testMethod;
    private final String title;
    private final String testName;
    private final String playbookFile;
    private final String testFile;
    private String status;
    private final String engine;
    private final String location;
    private final String browser;
    private final String failure;
    @JsonDeserialize(using = FlexibleBugListDeserializer.class)
    private final List<String> bugs;
    private final List<BugDetailDto> bugDetails = new ArrayList<>();
    private final List<BugDetailDto> inactiveBugDetails = new ArrayList<>();
    private final String comment;
    private final String areaName;
    private final String subArea;
    private final List<String> junitTags;
    private final Map<String, String> dataBindings;
    private final Map<String, String> localDataBindings;
    private JsonNode blocks;
    private JsonNode steps;
    private String executionMode;
    private final String startTime;
    private final String dateFormatted;
    private final String timeFormatted;
    private final long timestampMs;
    private final int totalStepsCount;
    private final int failedStepsCount;
    private int healedStepsCount;
    private Boolean healed;
    private final long durationMs;
    private final String durationFormatted;
    private final int llmCallsCount;
    private final long llmTotalTokens;
    private final double llmCost;
    private String failureSnippet;
    private final String failureReason;
    private final String failureStackTrace;
    private final String visualRcaExplanation;
    private final JsonNode llmResponsibility;
    private final JsonNode metrics;
    private final String videoUrl;
    private final JsonNode linterFindings;
    private final JsonNode postFlightFindings;
    private final Map<String, List<String>> tags;
    private String environment;
    private String batchName;
    private String threadName;
    private Boolean flaky = false;
    private Integer flakyFailureCount = 0;
    private Integer flakyTotalRuns = 0;
    private String flakyReason;
    private final Long inputTokensCount;
    private final Long outputTokensCount;
    private final Long cachedTokensCount;
    private final JsonNode llmCalls;
    private final String playbookContent;
    private List<ExecutionAttachmentDto> attachments;
    private List<String> warnings = new ArrayList<>();
    private int warningsCount;
    private int verificationFailedStepsCount;
    private int verifiedStepsCount;
    private boolean verificationCountsComputed;
    private String cachedFailedStepPrefix = "";
    private String cachedFailedStepInstruction = "";
    private String cachedFailedStepError = "";
    private boolean failedStepContextComputed;

    public TestExecutionDto()
    {
        this("", "", "", "", "", "", "", "", "running", "Java", "UNKNOWN", null, "Unknown", "NONE", new ArrayList<>(), null, "Default", null, new ArrayList<>(), new HashMap<>(), new HashMap<>(), null, null, null, null, null, null, null, null, null, 0L, 0, 0, 0L, null, 0, 0L, 0.0, null, "", "", "", null, null, "", false, null, null, Collections.emptyMap(), null, false, 0, 0, null, null, null, null, null, null, new ArrayList<>());
    }

    public TestExecutionDto(
        final String id,
        final String runId,
        final String testClass,
        final String testMethod,
        final String title,
        final String testName,
        final String playbookFile,
        final String testFile,
        final String status,
        final String engine,
        final String location,
        final String locale,
        final String browser,
        final String failure,
        final List<String> bugs,
        final String comment,
        final String areaName,
        final List<String> junitTags,
        final Map<String, String> dataBindings,
        final Map<String, String> localDataBindings,
        final JsonNode blocks,
        final JsonNode steps,
        final String testId,
        final String datasetId,
        final String executionMode,
        final String mode,
        final String startTime,
        final String dateFormatted,
        final String timeFormatted,
        final Long timestampMs,
        final Integer totalStepsCount,
        final Integer failedStepsCount,
        final Long durationMs,
        final String durationFormatted,
        final Integer llmCallsCount,
        final Long llmTotalTokens,
        final Double llmCost,
        final String failureSnippet,
        final String failureReason,
        final String failureStackTrace,
        final String visualRcaExplanation,
        final JsonNode llmResponsibility,
        final JsonNode metrics,
        final String videoUrl,
        final Boolean healed,
        final JsonNode linterFindings,
        final JsonNode postFlightFindings,
        final Long inputTokensCount,
        final Long outputTokensCount,
        final Long cachedTokensCount,
        final JsonNode llmCalls)
    {
        this(id, runId, testClass, testMethod, title, testName, playbookFile, testFile, status, engine, location, locale, browser, failure, bugs, comment, areaName, null, junitTags, dataBindings, localDataBindings, blocks, steps, testId, datasetId, executionMode, mode, startTime, dateFormatted, timeFormatted, timestampMs, totalStepsCount, failedStepsCount, durationMs, durationFormatted, llmCallsCount, llmTotalTokens, llmCost, failureSnippet, failureReason, failureStackTrace, visualRcaExplanation, llmResponsibility, metrics, videoUrl, healed, linterFindings, postFlightFindings, Collections.emptyMap(), null, false, 0, 0, null, inputTokensCount, outputTokensCount, cachedTokensCount, llmCalls, null, new ArrayList<>());
    }

    public TestExecutionDto(
        final String id,
        final String runId,
        final String testClass,
        final String testMethod,
        final String title,
        final String testName,
        final String playbookFile,
        final String testFile,
        final String status,
        final String engine,
        final String location,
        final String locale,
        final String browser,
        final String failure,
        final List<String> bugs,
        final String comment,
        final String areaName,
        final List<String> junitTags,
        final Map<String, String> dataBindings,
        final Map<String, String> localDataBindings,
        final JsonNode blocks,
        final JsonNode steps,
        final String testId,
        final String datasetId,
        final String executionMode,
        final String mode,
        final String startTime,
        final String dateFormatted,
        final String timeFormatted,
        final Long timestampMs,
        final Integer totalStepsCount,
        final Integer failedStepsCount,
        final Long durationMs,
        final String durationFormatted,
        final Integer llmCallsCount,
        final Long llmTotalTokens,
        final Double llmCost,
        final String failureSnippet,
        final String failureReason,
        final String failureStackTrace,
        final String visualRcaExplanation,
        final JsonNode llmResponsibility,
        final JsonNode metrics,
        final String videoUrl,
        final Boolean healed,
        final JsonNode linterFindings,
        final JsonNode postFlightFindings,
        final Map<String, ?> tags)
    {
        this(id, runId, testClass, testMethod, title, testName, playbookFile, testFile, status, engine, location, locale, browser, failure, bugs, comment, areaName, null, junitTags, dataBindings, localDataBindings, blocks, steps, testId, datasetId, executionMode, mode, startTime, dateFormatted, timeFormatted, timestampMs, totalStepsCount, failedStepsCount, durationMs, durationFormatted, llmCallsCount, llmTotalTokens, llmCost, failureSnippet, failureReason, failureStackTrace, visualRcaExplanation, llmResponsibility, metrics, videoUrl, healed, linterFindings, postFlightFindings, tags, null, false, 0, 0, null, null, null, null, null, null, new ArrayList<>());
    }

    public TestExecutionDto(
        @JsonProperty("id") final String id,
        @JsonProperty("runId") final String runId,
        @JsonProperty("testClass") final String testClass,
        @JsonProperty("testMethod") final String testMethod,
        @JsonProperty("title") final String title,
        @JsonProperty("testName") final String testName,
        @JsonProperty("playbookFile") final String playbookFile,
        @JsonProperty("testFile") final String testFile,
        @JsonProperty("status") final String status,
        @JsonProperty("engine") final String engine,
        @JsonProperty("location") final String location,
        @JsonProperty("locale") final String locale,
        @JsonProperty("browser") final String browser,
        @JsonProperty("failure") final String failure,
        @JsonProperty("bugs") @JsonDeserialize(using = FlexibleBugListDeserializer.class) final List<String> bugs,
        @JsonProperty("comment") final String comment,
        @JsonProperty("areaName") @JsonAlias({"area", "areaTag"}) final String areaName,
        @JsonProperty("junitTags") final List<String> junitTags,
        @JsonProperty("dataBindings") final Map<String, String> dataBindings,
        @JsonProperty("localDataBindings") final Map<String, String> localDataBindings,
        @JsonProperty("blocks") final JsonNode blocks,
        @JsonProperty("steps") final JsonNode steps,
        @JsonProperty("testId") final String testId,
        @JsonProperty("datasetId") final String datasetId,
        @JsonProperty("executionMode") final String executionMode,
        @JsonProperty("mode") final String mode,
        @JsonProperty("startTime") final String startTime,
        @JsonProperty("dateFormatted") final String dateFormatted,
        @JsonProperty("timeFormatted") final String timeFormatted,
        @JsonProperty("timestampMs") final Long timestampMs,
        @JsonProperty("totalStepsCount") final Integer totalStepsCount,
        @JsonProperty("failedStepsCount") final Integer failedStepsCount,
        @JsonProperty("durationMs") final Long durationMs,
        @JsonProperty("durationFormatted") final String durationFormatted,
        @JsonProperty("llmCallsCount") final Integer llmCallsCount,
        @JsonProperty("llmTotalTokens") final Long llmTotalTokens,
        @JsonProperty("llmCost") final Double llmCost,
        @JsonProperty("failureSnippet") final String failureSnippet,
        @JsonProperty("failureReason") @JsonAlias({"error", "errorMessage", "failure"}) final String failureReason,
        @JsonProperty("failureStackTrace") @JsonAlias({"failureStacktrace", "stackTrace", "stacktrace", "trace"}) final String failureStackTrace,
        @JsonProperty("visualRcaExplanation") final String visualRcaExplanation,
        @JsonProperty("llmResponsibility") final JsonNode llmResponsibility,
        @JsonProperty("metrics") final JsonNode metrics,
        @JsonProperty("videoUrl") @JsonAlias({"videoPath", "video"}) final String videoUrl,
        @JsonProperty("healed") final Boolean healed,
        @JsonProperty("linterFindings") final JsonNode linterFindings,
        @JsonProperty("postFlightFindings") final JsonNode postFlightFindings,
        @JsonProperty("tags") final Map<String, ?> tags,
        @JsonProperty("bugDetails") final List<BugDetailDto> bugDetails)
    {
        this(id, runId, testClass, testMethod, title, testName, playbookFile, testFile, status, engine, location, locale, browser, failure, bugs, comment, areaName, null, junitTags, dataBindings, localDataBindings, blocks, steps, testId, datasetId, executionMode, mode, startTime, dateFormatted, timeFormatted, timestampMs, totalStepsCount, failedStepsCount, durationMs, durationFormatted, llmCallsCount, llmTotalTokens, llmCost, failureSnippet, failureReason, failureStackTrace, visualRcaExplanation, llmResponsibility, metrics, videoUrl, healed, linterFindings, postFlightFindings, tags, bugDetails, false, 0, 0, null, null, null, null, null, null, new ArrayList<>());
    }

    @JsonCreator
    public TestExecutionDto(
        @JsonProperty("id") final String id,
        @JsonProperty("runId") final String runId,
        @JsonProperty("testClass") final String testClass,
        @JsonProperty("testMethod") final String testMethod,
        @JsonProperty("title") final String title,
        @JsonProperty("testName") final String testName,
        @JsonProperty("playbookFile") final String playbookFile,
        @JsonProperty("testFile") final String testFile,
        @JsonProperty("status") final String status,
        @JsonProperty("engine") final String engine,
        @JsonProperty("location") final String location,
        @JsonProperty("locale") final String locale,
        @JsonProperty("browser") final String browser,
        @JsonProperty("failure") final String failure,
        @JsonProperty("bugs") @JsonDeserialize(using = FlexibleBugListDeserializer.class) final List<String> bugs,
        @JsonProperty("comment") final String comment,
        @JsonProperty("areaName") @JsonAlias({"area", "areaTag"}) final String areaName,
        @JsonProperty("subArea") @JsonAlias({"sub_area", "subAreaName"}) final String subArea,
        @JsonProperty("junitTags") final List<String> junitTags,
        @JsonProperty("dataBindings") final Map<String, String> dataBindings,
        @JsonProperty("localDataBindings") final Map<String, String> localDataBindings,
        @JsonProperty("blocks") final JsonNode blocks,
        @JsonProperty("steps") final JsonNode steps,
        @JsonProperty("testId") final String testId,
        @JsonProperty("datasetId") final String datasetId,
        @JsonProperty("executionMode") final String executionMode,
        @JsonProperty("mode") final String mode,
        @JsonProperty("startTime") final String startTime,
        @JsonProperty("dateFormatted") final String dateFormatted,
        @JsonProperty("timeFormatted") final String timeFormatted,
        @JsonProperty("timestampMs") final Long timestampMs,
        @JsonProperty("totalStepsCount") final Integer totalStepsCount,
        @JsonProperty("failedStepsCount") final Integer failedStepsCount,
        @JsonProperty("durationMs") final Long durationMs,
        @JsonProperty("durationFormatted") final String durationFormatted,
        @JsonProperty("llmCallsCount") final Integer llmCallsCount,
        @JsonProperty("llmTotalTokens") final Long llmTotalTokens,
        @JsonProperty("llmCost") final Double llmCost,
        @JsonProperty("failureSnippet") final String failureSnippet,
        @JsonProperty("failureReason") @JsonAlias({"error", "errorMessage", "failure"}) final String failureReason,
        @JsonProperty("failureStackTrace") @JsonAlias({"failureStacktrace", "stackTrace", "stacktrace", "trace"}) final String failureStackTrace,
        @JsonProperty("visualRcaExplanation") final String visualRcaExplanation,
        @JsonProperty("llmResponsibility") final JsonNode llmResponsibility,
        @JsonProperty("metrics") final JsonNode metrics,
        @JsonProperty("videoUrl") @JsonAlias({"videoPath", "video"}) final String videoUrl,
        @JsonProperty("healed") final Boolean healed,
        @JsonProperty("linterFindings") final JsonNode linterFindings,
        @JsonProperty("postFlightFindings") final JsonNode postFlightFindings,
        @JsonProperty("tags") final Map<String, ?> tags,
        @JsonProperty("bugDetails") final List<BugDetailDto> bugDetails,
        @JsonProperty("flaky") final Boolean flaky,
        @JsonProperty("flakyFailureCount") final Integer flakyFailureCount,
        @JsonProperty("flakyTotalRuns") final Integer flakyTotalRuns,
        @JsonProperty("flakyReason") final String flakyReason,
        @JsonProperty("inputTokensCount") final Long inputTokensCount,
        @JsonProperty("outputTokensCount") final Long outputTokensCount,
        @JsonProperty("cachedTokensCount") final Long cachedTokensCount,
        @JsonProperty("llmCalls") final JsonNode llmCalls,
        @JsonProperty("playbookContent") final String playbookContent,
        @JsonProperty("attachments") final List<ExecutionAttachmentDto> attachments)
    {
        final String effectiveTestClass;
        final String trimmedTestClass = testClass != null ? testClass.trim() : "";
        if (!trimmedTestClass.isEmpty() && !"yaml".equalsIgnoreCase(trimmedTestClass))
        {
            effectiveTestClass = trimmedTestClass;
        }
        else if (playbookFile != null && !playbookFile.trim().isEmpty())
        {
            effectiveTestClass = playbookFile.trim();
        }
        else if (testFile != null && !testFile.trim().isEmpty())
        {
            String tf = testFile.trim();
            if (tf.contains("#"))
            {
                tf = tf.substring(0, tf.indexOf('#')).trim();
            }
            final String lowerTf = tf.toLowerCase(Locale.ROOT);
            if (lowerTf.endsWith(".yaml") || lowerTf.endsWith(".yml") || lowerTf.endsWith(".steps"))
            {
                effectiveTestClass = tf;
            }
            else
            {
                if (tf.contains("."))
                {
                    tf = tf.substring(tf.lastIndexOf('.') + 1);
                }
                effectiveTestClass = !tf.trim().isEmpty() ? tf.trim() : "DefaultClass";
            }
        }
        else
        {
            final String yamlFromTestName = extractYamlFilePrefix(testName);
            if (yamlFromTestName != null)
            {
                effectiveTestClass = yamlFromTestName;
            }
            else if (junitTags != null && !junitTags.isEmpty() && !junitTags.get(0).trim().isEmpty()
                && !"yaml".equalsIgnoreCase(junitTags.get(0).trim()))
            {
                effectiveTestClass = junitTags.get(0).trim();
            }
            else
            {
                effectiveTestClass = !trimmedTestClass.isEmpty() ? trimmedTestClass : "DefaultClass";
            }
        }
        this.testClass = effectiveTestClass;

        if (id != null && !id.trim().isEmpty())
        {
            this.id = id.trim();
        }
        else if (testId != null && !testId.trim().isEmpty())
        {
            this.id = testId.trim();
        }
        else if (datasetId != null && !datasetId.trim().isEmpty())
        {
            this.id = datasetId.trim();
        }
        else
        {
            this.id = "";
        }

        if (title != null && !title.trim().isEmpty())
        {
            this.title = title.trim();
        }
        else if (datasetId != null && !datasetId.trim().isEmpty())
        {
            this.title = datasetId.trim();
        }
        else if (testId != null && !testId.trim().isEmpty())
        {
            this.title = testId.trim();
        }
        else
        {
            this.title = "";
        }

        this.runId = runId != null ? runId : "";
        this.playbookFile = playbookFile != null ? playbookFile : "";
        this.testFile = testFile != null ? testFile : "";
        this.junitTags = junitTags != null ? new ArrayList<>(junitTags) : new ArrayList<>();

        final String effectiveTestMethod;
        if (testMethod != null && !testMethod.trim().isEmpty() && !"executeTest".equalsIgnoreCase(testMethod.trim()))
        {
            effectiveTestMethod = testMethod.trim();
        }
        else if (this.junitTags.size() >= 2 && !this.junitTags.get(1).trim().isEmpty() && !this.junitTags.get(1).trim().startsWith("Dataset:") && !this.junitTags.get(1).trim().startsWith("Location:") && !this.junitTags.get(1).trim().startsWith("Browser:") && !this.junitTags.get(1).trim().equalsIgnoreCase(this.testClass) && !"executeTest".equalsIgnoreCase(this.junitTags.get(1).trim()))
        {
            effectiveTestMethod = this.junitTags.get(1).trim();
        }
        else if (this.testFile.contains("#"))
        {
            final String tm = this.testFile.substring(this.testFile.indexOf('#') + 1).trim();
            effectiveTestMethod = (!tm.isEmpty() && !"executeTest".equalsIgnoreCase(tm)) ? tm : "";
        }
        else if (this.id != null && (this.id.contains("#") || this.id.contains("%23")))
        {
            String decodedId = this.id;
            if (decodedId.contains("%23"))
            {
                try
                {
                    decodedId = java.net.URLDecoder.decode(decodedId, java.nio.charset.StandardCharsets.UTF_8);
                }
                catch (final Exception ignored)
                {
                }
            }
            final String[] parts = decodedId.split("#");
            final String tm = (parts.length > 1 && !parts[1].trim().isEmpty()) ? parts[1].trim() : "";
            effectiveTestMethod = !"executeTest".equalsIgnoreCase(tm) ? tm : "";
        }
        else
        {
            effectiveTestMethod = "";
        }
        this.testMethod = effectiveTestMethod;

        this.testName = (testName != null && !testName.isEmpty()) ? testName : (this.testClass + " " + (this.testMethod.isEmpty() ? this.title : (this.testMethod + " [" + this.title + "]"))).trim();
        this.status = (status != null && !status.isBlank()) ? status : "running";
        this.engine = engine != null ? engine : "Java";

        final String effectiveLocation;
        if (locale != null && !locale.trim().isEmpty() && !"unknown".equalsIgnoreCase(locale.trim()))
        {
            effectiveLocation = locale.trim();
        }
        else if (location != null && !location.trim().isEmpty() && !"unknown".equalsIgnoreCase(location.trim()))
        {
            effectiveLocation = location.trim();
        }
        else
        {
            effectiveLocation = "Default";
        }
        this.location = effectiveLocation;

        this.browser = AuraReportDataService.normalizeBrowser(browser);
        this.failure = failure != null ? failure : "NONE";
        this.bugs = bugs != null ? new ArrayList<>(bugs) : new ArrayList<>();
        if (bugDetails != null && !bugDetails.isEmpty())
        {
            this.bugDetails.addAll(bugDetails);
            for (final BugDetailDto d : bugDetails)
            {
                if (d.getTicket() != null && !d.getTicket().isBlank() && !this.bugs.contains(d.getTicket()))
                {
                    this.bugs.add(d.getTicket());
                }
            }
        }
        else if (bugs != null)
        {
            for (final String b : bugs)
            {
                if (b != null && !b.isBlank())
                {
                    this.bugDetails.add(new BugDetailDto(b, "MAJOR", ""));
                }
            }
        }
        this.comment = comment;
        this.dataBindings = dataBindings != null ? new HashMap<>(dataBindings) : new HashMap<>();
        this.localDataBindings = localDataBindings != null ? new HashMap<>(localDataBindings) : new HashMap<>();
        this.blocks = blocks;
        if (this.blocks != null)
        {
            getHealedStepsCount();
            computeVerificationCountsIfNeeded();
            cacheFailedStepContextIfNeeded();
        }
        this.steps = steps;
        this.executionMode = (executionMode != null && !executionMode.isBlank()) ? executionMode : ((mode != null && !mode.isBlank()) ? mode : null);
        this.startTime = startTime != null ? startTime : "";
        this.dateFormatted = dateFormatted != null ? dateFormatted : "";
        this.timeFormatted = timeFormatted != null ? timeFormatted : "";
        this.timestampMs = timestampMs != null ? timestampMs : 0L;
        this.totalStepsCount = totalStepsCount != null ? totalStepsCount : 0;
        this.failedStepsCount = failedStepsCount != null ? failedStepsCount : 0;
        this.durationMs = durationMs != null ? durationMs : 0L;
        this.durationFormatted = durationFormatted != null ? durationFormatted : (this.durationMs > 0 ? String.format("%,d ms", this.durationMs) : "0 ms");
        this.llmCallsCount = llmCallsCount != null ? llmCallsCount : 0;
        this.llmTotalTokens = llmTotalTokens != null ? llmTotalTokens : 0L;
        this.llmCost = llmCost != null ? llmCost : 0.0;
        this.failureSnippet = failureSnippet != null ? failureSnippet : "";
        this.failureReason = failureReason != null ? failureReason : "";
        this.failureStackTrace = failureStackTrace != null ? failureStackTrace : "";
        this.visualRcaExplanation = visualRcaExplanation != null ? visualRcaExplanation : "";
        this.llmResponsibility = llmResponsibility;
        this.metrics = metrics;
        this.videoUrl = videoUrl != null ? videoUrl : "";
        this.healed = Boolean.TRUE.equals(healed);
        this.linterFindings = linterFindings;
        this.postFlightFindings = postFlightFindings;
        this.inputTokensCount = inputTokensCount;
        this.outputTokensCount = outputTokensCount;
        this.cachedTokensCount = cachedTokensCount;
        this.llmCalls = llmCalls;
        this.playbookContent = playbookContent;
        this.attachments = attachments != null ? new ArrayList<>(attachments) : new ArrayList<>();
        this.tags = tags != null ? TagUtils.parseTags(tags) : Collections.emptyMap();

        String resolvedAreaName = (areaName != null && AuraReportDataService.isRealArea(areaName)) ? areaName.trim() : null;
        if (resolvedAreaName == null && !this.tags.isEmpty())
        {
            for (final Map.Entry<String, List<String>> entry : this.tags.entrySet())
            {
                if ("area".equalsIgnoreCase(entry.getKey()) && entry.getValue() != null && !entry.getValue().isEmpty())
                {
                    final String primary = entry.getValue().get(0);
                    if (primary != null && !primary.isBlank())
                    {
                        resolvedAreaName = primary.trim();
                        break;
                    }
                }
            }
        }
        if (resolvedAreaName == null && this.localDataBindings != null && this.localDataBindings.containsKey("areaName"))
        {
            final String a = this.localDataBindings.get("areaName");
            if (a != null && !a.isBlank())
            {
                resolvedAreaName = a.trim();
            }
        }
        if (resolvedAreaName == null && this.localDataBindings != null && this.localDataBindings.containsKey("Area"))
        {
            final String a = this.localDataBindings.get("Area");
            if (a != null && !a.isBlank())
            {
                resolvedAreaName = a.trim();
            }
        }
        if (resolvedAreaName != null && !resolvedAreaName.isEmpty())
        {
            while (resolvedAreaName.startsWith("@"))
            {
                resolvedAreaName = resolvedAreaName.substring(1).trim();
            }
            if ("Browsing (default)".equalsIgnoreCase(resolvedAreaName)
                || "Default".equalsIgnoreCase(resolvedAreaName)
                || "General".equalsIgnoreCase(resolvedAreaName)
                || resolvedAreaName.isEmpty())
            {
                this.areaName = "Default";
            }
            else
            {
                this.areaName = resolvedAreaName;
            }
        }
        else
        {
            this.areaName = "Default";
        }

        String resolvedSubArea = (subArea != null && !subArea.isBlank()) ? subArea.trim() : null;
        if (resolvedSubArea == null && !this.tags.isEmpty())
        {
            for (final Map.Entry<String, List<String>> entry : this.tags.entrySet())
            {
                if ("area".equalsIgnoreCase(entry.getKey()) && entry.getValue() != null && entry.getValue().size() > 1)
                {
                    final String sec = entry.getValue().get(1);
                    if (sec != null && !sec.isBlank())
                    {
                        resolvedSubArea = sec.trim();
                        break;
                    }
                }
            }
        }
        if (resolvedSubArea == null && this.localDataBindings != null && this.localDataBindings.containsKey("subArea"))
        {
            final String s = this.localDataBindings.get("subArea");
            if (s != null && !s.isBlank())
            {
                resolvedSubArea = s.trim();
            }
        }
        if (resolvedSubArea != null && !resolvedSubArea.isEmpty())
        {
            while (resolvedSubArea.startsWith("@"))
            {
                resolvedSubArea = resolvedSubArea.substring(1).trim();
            }
            this.subArea = resolvedSubArea.isEmpty() ? null : resolvedSubArea;
        }
        else
        {
            this.subArea = null;
        }
        this.flaky = Boolean.TRUE.equals(flaky);
        this.flakyFailureCount = flakyFailureCount != null ? flakyFailureCount : 0;
        this.flakyTotalRuns = flakyTotalRuns != null ? flakyTotalRuns : 0;
        this.flakyReason = flakyReason != null ? flakyReason : "";
    }

    public TestExecutionDto(
        final String id,
        final String runId,
        final String testClass,
        final String title,
        final String testName,
        final String playbookFile,
        final String testFile,
        final String status,
        final String engine,
        final String location,
        final String locale,
        final String browser,
        final String failure,
        final List<String> bugs,
        final String comment,
        final String areaName,
        final List<String> junitTags,
        final Map<String, String> dataBindings,
        final Map<String, String> localDataBindings,
        final JsonNode blocks,
        final JsonNode steps,
        final String testId,
        final String datasetId,
        final String executionMode,
        final String mode,
        final String startTime,
        final String dateFormatted,
        final String timeFormatted,
        final Long timestampMs,
        final Integer totalStepsCount,
        final Integer failedStepsCount,
        final Long durationMs,
        final String durationFormatted,
        final Integer llmCallsCount,
        final Long llmTotalTokens,
        final Double llmCost,
        final String failureSnippet)
    {
        this(id, runId, testClass, null, title, testName, playbookFile, testFile, status, engine, location, locale, browser, failure, bugs, comment, areaName, null, junitTags, dataBindings, localDataBindings, blocks, steps, testId, datasetId, executionMode, mode, startTime, dateFormatted, timeFormatted, timestampMs, totalStepsCount, failedStepsCount, durationMs, durationFormatted, llmCallsCount, llmTotalTokens, llmCost, failureSnippet, "", "", "", null, null, "", false, null, null, Collections.emptyMap(), null, false, 0, 0, null, null, null, null, null, null, new ArrayList<>());
    }

    public TestExecutionDto(
        final String id,
        final String runId,
        final String testClass,
        final String title,
        final String testName,
        final String playbookFile,
        final String testFile,
        final String status,
        final String engine,
        final String location,
        final String locale,
        final String browser,
        final String failure,
        final List<String> bugs,
        final String comment,
        final String areaName,
        final List<String> junitTags,
        final Map<String, String> dataBindings,
        final Map<String, String> localDataBindings,
        final JsonNode blocks,
        final JsonNode steps,
        final String testId,
        final String datasetId,
        final String executionMode,
        final String mode,
        final String startTime,
        final String dateFormatted,
        final String timeFormatted,
        final Long timestampMs,
        final Integer totalStepsCount,
        final Integer failedStepsCount,
        final Long durationMs,
        final String durationFormatted,
        final Integer llmCallsCount,
        final Long llmTotalTokens,
        final Double llmCost,
        final String failureSnippet,
        final String failureReason,
        final String failureStackTrace,
        final String visualRcaExplanation)
    {
        this(id, runId, testClass, null, title, testName, playbookFile, testFile, status, engine, location, locale, browser, failure, bugs, comment, areaName, null, junitTags, dataBindings, localDataBindings, blocks, steps, testId, datasetId, executionMode, mode, startTime, dateFormatted, timeFormatted, timestampMs, totalStepsCount, failedStepsCount, durationMs, durationFormatted, llmCallsCount, llmTotalTokens, llmCost, failureSnippet, failureReason, failureStackTrace, visualRcaExplanation, null, null, "", false, null, null, Collections.emptyMap(), null, false, 0, 0, null, null, null, null, null, null, new ArrayList<>());
    }

    public TestExecutionDto(
        final String id,
        final String runId,
        final String testClass,
        final String testMethod,
        final String title,
        final String testName,
        final String playbookFile,
        final String testFile,
        final String status,
        final String engine,
        final String location,
        final String browser,
        final String failure,
        final List<String> bugs,
        final String comment,
        final String areaName,
        final List<String> junitTags,
        final Map<String, String> dataBindings,
        final Map<String, String> localDataBindings,
        final JsonNode blocks,
        final JsonNode steps)
    {
        this(id, runId, testClass, testMethod, title, testName, playbookFile, testFile, status, engine, location, null, browser, failure, bugs, comment, areaName, null, junitTags, dataBindings, localDataBindings, blocks, steps, null, null, null, null, null, null, null, 0L, 0, 0, 0L, null, 0, 0L, 0.0, null, "", "", "", null, null, "", false, null, null, Collections.emptyMap(), null, false, 0, 0, null, null, null, null, null, null, new ArrayList<>());
    }

    public TestExecutionDto(
        final String id,
        final String runId,
        final String testClass,
        final String title,
        final String testName,
        final String playbookFile,
        final String testFile,
        final String status,
        final String engine,
        final String location,
        final String browser,
        final String failure,
        final List<String> bugs,
        final String comment,
        final String areaName,
        final List<String> junitTags,
        final Map<String, String> dataBindings,
        final Map<String, String> localDataBindings,
        final JsonNode blocks,
        final JsonNode steps)
    {
        this(id, runId, testClass, null, title, testName, playbookFile, testFile, status, engine, location, null, browser, failure, bugs, comment, areaName, null, junitTags, dataBindings, localDataBindings, blocks, steps, null, null, null, null, null, null, null, 0L, 0, 0, 0L, null, 0, 0L, 0.0, null, "", "", "", null, null, "", false, null, null, Collections.emptyMap(), null, false, 0, 0, null, null, null, null, null, null, new ArrayList<>());
    }

    public TestExecutionDto(
        final String id,
        final String testClass,
        final String title,
        final String status,
        final String engine,
        final String location,
        final String browser,
        final String failure,
        final List<String> bugs)
    {
        this(id, "", testClass, null, title, testClass + " " + title, "", "", status, engine, location, null, browser, failure, bugs, null, "Default", null, new ArrayList<>(), new HashMap<>(), new HashMap<>(), null, null, null, null, null, null, null, null, null, 0L, 0, 0, 0L, null, 0, 0L, 0.0, null, "", "", "", null, null, "", false, null, null, Collections.emptyMap(), null, false, 0, 0, null, null, null, null, null, null, new ArrayList<>());
    }

    public TestExecutionDto(
        final String id,
        final String runId,
        final String testClass,
        final String testMethod,
        final String title,
        final String status,
        final String location,
        final String browser,
        final Map<String, ?> tags)
    {
        this(id, runId, testClass, testMethod, title, testClass + " " + title, "", "", status, "Java", location != null ? location : "US", null, browser, null, new ArrayList<>(), null, null, null, new ArrayList<>(), new HashMap<>(), new HashMap<>(), null, null, null, null, null, null, null, null, null, 0L, 0, 0, 0L, null, 0, 0L, 0.0, null, "", "", "", null, null, "", false, null, null, tags, null, false, 0, 0, null, null, null, null, null, null, new ArrayList<>());
    }

    public TestExecutionDto(
        final String id,
        final String runId,
        final String testClass,
        final String testMethod,
        final String title,
        final String status,
        final String browser,
        final Map<String, ?> tags)
    {
        this(id, runId, testClass, testMethod, title, status, "US", browser, tags);
    }

    public TestExecutionDto(
        final String id,
        final String runId,
        final String testClass,
        final String testMethod,
        final String title,
        final String status,
        final String location,
        final String browser,
        final double llmCost,
        final long llmTotalTokens,
        final Map<String, ?> tags)
    {
        this(id, runId, testClass, testMethod, title, testClass + " " + title, "", "", status, "Java", location != null ? location : "US", location, browser, null, new ArrayList<>(), null, null, null, new ArrayList<>(), new HashMap<>(), new HashMap<>(), null, null, null, null, null, null, null, null, null, 0L, 0, 0, 0L, null, 0, llmTotalTokens, llmCost, null, "", "", "", null, null, "", false, null, null, tags, null, false, 0, 0, null, null, null, null, null, null, new ArrayList<>());
    }

    @JsonProperty("tags")
    public Map<String, List<String>> getTags()
    {
        return this.tags;
    }

    public String getTagsSummary()
    {
        if (tags == null || tags.isEmpty())
        {
            return "";
        }
        final List<String> parts = new ArrayList<>();
        for (final Map.Entry<String, List<String>> entry : tags.entrySet())
        {
            final String key = entry.getKey();
            final List<String> values = entry.getValue();
            if (values == null || values.isEmpty())
            {
                parts.add(key);
            }
            else
            {
                for (final String val : values)
                {
                    parts.add(key + ": " + val);
                }
            }
        }
        return String.join(", ", parts);
    }

    public String getId()
    {
        return id;
    }

    /**
     * Alias for {@link #getId()} to support templates referencing {@code rowId}.
     *
     * @return execution ID
     */
    public String getRowId()
    {
        return getId();
    }

    public void setId(final String id)
    {
        this.id = id != null ? id.trim() : "";
    }

    public String getRunId()
    {
        return runId;
    }

    public String getTestClass()
    {
        return testClass;
    }

    /**
     * Alias for {@link #getTestClass()} to support templates referencing {@code className}.
     *
     * @return test class name
     */
    public String getClassName()
    {
        return getTestClass();
    }

    /**
     * Returns the simple class name derived from the fully qualified {@link #testClass},
     * while preserving YAML/playbook file extensions (e.g. {@code .yaml}, {@code .yml}, {@code .steps}).
     *
     * @return the simple class name without package prefix, or "DefaultClass" if empty
     */
    public String getSimpleClassName()
    {
        if (testClass == null || testClass.isBlank())
        {
            return "DefaultClass";
        }
        final String trimmed = testClass.trim();
        final String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".yaml") || lower.endsWith(".yml") || lower.endsWith(".steps"))
        {
            return trimmed;
        }
        final int lastDot = trimmed.lastIndexOf('.');
        return (lastDot >= 0 && lastDot < trimmed.length() - 1) ? trimmed.substring(lastDot + 1) : trimmed;
    }

    private static String extractYamlFilePrefix(final String rawTestName)
    {
        if (rawTestName == null || rawTestName.isBlank())
        {
            return null;
        }
        String prefix = rawTestName.trim();
        if (prefix.contains("#"))
        {
            prefix = prefix.substring(0, prefix.indexOf('#'));
        }
        if (prefix.contains(" · "))
        {
            prefix = prefix.substring(0, prefix.indexOf(" · "));
        }
        else if (prefix.contains(" "))
        {
            prefix = prefix.substring(0, prefix.indexOf(' '));
        }
        prefix = prefix.trim();
        final String lower = prefix.toLowerCase(Locale.ROOT);
        return (lower.endsWith(".yaml") || lower.endsWith(".yml") || lower.endsWith(".steps")) ? prefix : null;
    }

    public String getTestMethod()
    {
        return testMethod != null ? testMethod : "";
    }

    /**
     * Alias for {@link #getTestMethod()} to support templates referencing {@code methodName}.
     *
     * @return test method name
     */
    public String getMethodName()
    {
        return getTestMethod();
    }

    public String getTitle()
    {
        return title;
    }

    public String getTestName()
    {
        return testName;
    }

    public String getPlaybookFile()
    {
        return playbookFile;
    }

    public String getPlaybookContent()
    {
        return playbookContent;
    }

    public String getTestFile()
    {
        return testFile;
    }

    public String getStatus()
    {
        return (status != null && !status.isBlank()) ? status : "running";
    }

    public boolean isFinished()
    {
        if (status == null || status.isBlank())
        {
            return false;
        }
        final String st = status.toLowerCase(Locale.ROOT);
        return !"running".equals(st) && !"in_progress".equals(st) && !"executing".equals(st) && !"pending".equals(st);
    }

    public void setStatus(final String status)
    {
        this.status = (status != null && !status.isBlank()) ? status : "running";
    }

    /**
     * Computes normalized status key for UI filtering and badge styling.
     *
     * @return normalized status key (RUNNING, PASSED, SUCCEEDED_FIXED, FAILED_KNOWN, FAILED_UNKNOWN, SKIPPED)
     */
    public String getDisplayStatusKey()
    {
        final String st = status != null ? status.trim().toLowerCase(Locale.ROOT) : "running";
        if ("running".equals(st) || "in_progress".equals(st) || "executing".equals(st) || "pending".equals(st))
        {
            return "RUNNING";
        }
        if ("failed-known".equals(st) || "known".equals(st))
        {
            return "FAILED_KNOWN";
        }
        if ("succeeded-fixed".equals(st) || "fixed".equals(st))
        {
            return "SUCCEEDED_FIXED";
        }
        if ("ignored".equals(st) || "skipped".equals(st) || "cancelled".equals(st))
        {
            return "SKIPPED";
        }

        final boolean hasBugs = bugs != null && !bugs.isEmpty();
        final String eff = AuraReportDataService.computeEffectiveStatus(
            status,
            getTotalStepsCount(),
            getFailedStepsCount(),
            hasBugs,
            AuraReportDataService.extractFailureText(this),
            true);
        return switch (eff)
        {
            case "running" -> "RUNNING";
            case "passed-clean" -> "PASSED";
            case "succeeded-fixed" -> "SUCCEEDED_FIXED";
            case "failed-known" -> "FAILED_KNOWN";
            case "ignored", "skipped" -> "SKIPPED";
            default -> "FAILED_UNKNOWN";
        };
    }

    public String getEngine()
    {
        return engine;
    }

    public String getLocation()
    {
        return location;
    }

    public String getLocale()
    {
        return location;
    }

    public String getBrowser()
    {
        return browser;
    }

    public String getFailure()
    {
        return failure;
    }

    public List<String> getBugs()
    {
        return bugs;
    }

    @JsonDeserialize(using = FlexibleBugListDeserializer.class)
    public void setBugs(final List<String> bugs)
    {
        this.bugs.clear();
        if (bugs != null)
        {
            this.bugs.addAll(bugs);
        }
        final Map<String, BugDetailDto> existingByTicket = new HashMap<>();
        for (final BugDetailDto d : this.bugDetails)
        {
            existingByTicket.put(d.getTicket().replaceAll("^#+", "").toLowerCase(Locale.ROOT), d);
        }
        this.bugDetails.clear();
        if (bugs != null)
        {
            for (final String b : bugs)
            {
                if (b != null && !b.isBlank())
                {
                    final String norm = b.replaceAll("^#+", "").toLowerCase(Locale.ROOT);
                    if (existingByTicket.containsKey(norm))
                    {
                        this.bugDetails.add(existingByTicket.get(norm));
                    }
                    else
                    {
                        this.bugDetails.add(new BugDetailDto(b, "MAJOR", ""));
                    }
                }
            }
        }
    }

    @JsonProperty("bugDetails")
    public List<BugDetailDto> getBugDetails()
    {
        return bugDetails;
    }

    public void setBugDetails(final List<BugDetailDto> details)
    {
        this.bugDetails.clear();
        this.bugs.clear();
        if (details != null)
        {
            this.bugDetails.addAll(details);
            for (final BugDetailDto d : details)
            {
                if (d.getTicket() != null && !d.getTicket().isBlank() && !this.bugs.contains(d.getTicket()))
                {
                    this.bugs.add(d.getTicket());
                }
            }
        }
    }

    @JsonProperty("inactiveBugDetails")
    public List<BugDetailDto> getInactiveBugDetails()
    {
        return inactiveBugDetails;
    }

    public void setInactiveBugDetails(final List<BugDetailDto> details)
    {
        this.inactiveBugDetails.clear();
        if (details != null)
        {
            this.inactiveBugDetails.addAll(details);
        }
    }

    public String getBugSeverity()
    {
        if (this.bugDetails != null && !this.bugDetails.isEmpty())
        {
            return this.bugDetails.get(0).getSeverity();
        }
        return "MAJOR";
    }

    public String getBugSeverity(final String ticket)
    {
        if (ticket == null || ticket.isBlank())
        {
            return "MAJOR";
        }
        final String clean = ticket.trim().replaceAll("^#+", "");
        for (final BugDetailDto d : this.bugDetails)
        {
            if (clean.equalsIgnoreCase(d.getTicket().replaceAll("^#+", "")))
            {
                return d.getSeverity();
            }
        }
        return "MAJOR";
    }

    public String getComment()
    {
        return comment;
    }

    public String getAreaName()
    {
        return (areaName != null && !areaName.trim().isEmpty()
            && !"General".equalsIgnoreCase(areaName.trim())
            && !"Browsing (default)".equalsIgnoreCase(areaName.trim())
            && !"@Browsing (default)".equalsIgnoreCase(areaName.trim())) ? areaName.trim() : "Default";
    }

    @JsonProperty("subArea")
    public String getSubArea()
    {
        return subArea;
    }

    public List<String> getJunitTags()
    {
        return junitTags;
    }

    public Map<String, String> getDataBindings()
    {
        return dataBindings;
    }

    public Map<String, String> getLocalDataBindings()
    {
        return localDataBindings;
    }

    @JsonIgnore
    public JsonNode getBlocks()
    {
        return blocks;
    }

    @JsonIgnore
    public JsonNode getSteps()
    {
        return steps;
    }

    @JsonProperty("blocks")
    @JsonRawValue
    public String getBlocksRaw()
    {
        if (blocks != null && !blocks.isMissingNode() && !blocks.isNull())
        {
            try
            {
                return OBJECT_MAPPER.writeValueAsString(blocks);
            }
            catch (final Exception ignored)
            {
            }
        }
        return null;
    }

    @JsonProperty("steps")
    @JsonRawValue
    public String getStepsRaw()
    {
        if (steps != null && !steps.isMissingNode() && !steps.isNull())
        {
            try
            {
                return OBJECT_MAPPER.writeValueAsString(steps);
            }
            catch (final Exception ignored)
            {
            }
        }
        return null;
    }

    public String getPrimaryBug()
    {
        return (bugs != null && !bugs.isEmpty()) ? bugs.get(0) : "";
    }

    @JsonIgnore
    public String getBlocksJson()
    {
        final String raw = getBlocksRaw();
        return raw != null ? raw : "{}";
    }

    @JsonIgnore
    public String getStepsJson()
    {
        final String raw = getStepsRaw();
        return raw != null ? raw : "{}";
    }

    public void setBlocks(final JsonNode blocks)
    {
        if (this.blocks != null)
        {
            computeVerificationCountsIfNeeded();
            cacheFailedStepContextIfNeeded();
        }
        if (blocks != null)
        {
            getHealedStepsCount();
        }
        this.blocks = blocks;
        if (blocks != null)
        {
            this.verificationCountsComputed = false;
            final int[] counts = countVerificationResults(blocks);
            this.verifiedStepsCount = counts[0];
            this.verificationFailedStepsCount = counts[1];
            this.verificationCountsComputed = true;

            this.failedStepContextComputed = false;
            cacheFailedStepContextIfNeeded();
        }
    }

    public void setSteps(final JsonNode steps)
    {
        this.steps = steps;
    }

    public String getLocalDataBindingsJson()
    {
        if (localDataBindings != null)
        {
            try
            {
                return OBJECT_MAPPER.writeValueAsString(localDataBindings);
            }
            catch (final Exception ignored)
            {
            }
        }
        return "{}";
    }

    public String getExecutionMode()
    {
        return executionMode;
    }

    public void setExecutionMode(final String executionMode)
    {
        this.executionMode = executionMode;
    }

    public String getMode()
    {
        return getDisplayMode();
    }

    /**
     * Resolves the user-facing display mode for the All Tests tab mode column.
     * <p>
     * - If REPLAY_WITH_HEALING (or AUTO) and healing was performed: HEALED
     * - If REPLAY_WITH_HEALING (or AUTO or REPLAY_STRICT) and no healing was performed: RECORDING
     * - If LLM_RECORDING (or LLM_ONLY or FORCE_RECORDING): AI
     * - If no mode was configured or test is standard non-AI: JAVA
     *
     * @return display mode string (RECORDING, HEALED, AI, or JAVA)
     */
    @JsonProperty("displayMode")
    public String getDisplayMode()
    {
        final String rawMode = this.executionMode != null ? this.executionMode.trim() : "";
        if (rawMode.isEmpty() || "JAVA".equalsIgnoreCase(rawMode))
        {
            return "JAVA";
        }
        final String upper = rawMode.toUpperCase();
        if ("REPLAY_WITH_HEALING".equals(upper) || "AUTO".equals(upper))
        {
            return isHealed() ? "HEALED" : "RECORDING";
        }
        if ("REPLAY_STRICT".equals(upper) || "PLAYBOOK".equals(upper) || "RECORDING".equals(upper))
        {
            return "RECORDING";
        }
        if ("LLM_RECORDING".equals(upper) || "LLM_ONLY".equals(upper) || "FORCE_RECORDING".equals(upper) || "AI".equals(upper))
        {
            return "AI";
        }
        if (isHealed())
        {
            return "HEALED";
        }
        return upper;
    }

    public String getStartTime()
    {
        return startTime;
    }

    public String getDateFormatted()
    {
        return dateFormatted;
    }

    public String getTimeFormatted()
    {
        return timeFormatted;
    }

    public long getTimestampMs()
    {
        if (timestampMs > 0L)
        {
            return timestampMs;
        }
        if (startTime != null && !startTime.isBlank())
        {
            final Long parsed = com.xceptance.aura.report.service.RunStorageSyncService.parseTimestampToMs(startTime);
            if (parsed != null && parsed > 0L)
            {
                return parsed;
            }
        }
        return 0L;
    }

    public int getTotalStepsCount()
    {
        return totalStepsCount;
    }

    public int getFailedStepsCount()
    {
        return failedStepsCount;
    }

    public long getDurationMs()
    {
        return durationMs;
    }

    public String getDurationFormatted()
    {
        if (durationFormatted != null && !durationFormatted.isBlank())
        {
            return durationFormatted;
        }
        return String.format("%,d ms", durationMs);
    }

    /**
     * Alias for {@link #getDurationFormatted()} to support templates referencing {@code duration}.
     *
     * @return formatted duration string
     */
    public String getDuration()
    {
        return getDurationFormatted();
    }

    public int getLlmCallsCount()
    {
        if (llmCallsCount > 0)
        {
            return llmCallsCount;
        }
        if (metrics != null && metrics.has("totalLlmCalls") && metrics.get("totalLlmCalls").isInt())
        {
            return metrics.get("totalLlmCalls").asInt();
        }
        if (llmCalls != null && llmCalls.isArray())
        {
            return llmCalls.size();
        }
        return 0;
    }

    public long getLlmTotalTokens()
    {
        if (llmTotalTokens > 0L)
        {
            return llmTotalTokens;
        }
        return getTotalTokensCount();
    }

    public String getLlmTotalTokensFormatted()
    {
        return String.format("%,d", getLlmTotalTokens());
    }

    public double getLlmCost()
    {
        if (llmCost > 0.0)
        {
            return llmCost;
        }
        if (metrics != null && metrics.has("estimatedCostUsd") && metrics.get("estimatedCostUsd").isNumber())
        {
            return metrics.get("estimatedCostUsd").asDouble();
        }
        return llmCost;
    }

    public String getLlmCostFormatted()
    {
        final double cost = getLlmCost();
        if (Double.isNaN(cost) || Double.isInfinite(cost) || cost <= 0.0)
        {
            return "0.0000";
        }
        return BigDecimal.valueOf(cost).setScale(4, RoundingMode.CEILING).toPlainString();
    }

    public String getFailureSnippet()
    {
        return failureSnippet;
    }

    /**
     * Sets the concise failure snippet (used when hydrating compact reports from execution JSON).
     *
     * @param failureSnippet failure snippet text
     */
    public void setFailureSnippet(final String failureSnippet)
    {
        this.failureSnippet = failureSnippet != null ? failureSnippet.trim() : "";
    }

    @JsonProperty("healedStepsCount")
    public void setHealedStepsCount(final int healedStepsCount)
    {
        this.healedStepsCount = healedStepsCount;
    }

    public int getHealedStepsCount()
    {
        if (healedStepsCount > 0)
        {
            return healedStepsCount;
        }
        if (blocks != null)
        {
            int count = 0;
            for (final String key : List.of("before", "steps", "after"))
            {
                final JsonNode arr = blocks.path(key);
                if (arr.isArray())
                {
                    for (final JsonNode stepNode : arr)
                    {
                        if ("healed".equalsIgnoreCase(stepNode.path("status").asText("")) || stepNode.path("healed").asBoolean(false))
                        {
                            count++;
                        }
                    }
                }
            }
            if (count > 0)
            {
                this.healedStepsCount = count;
                return count;
            }
        }
        return "healed".equalsIgnoreCase(status) ? 1 : 0;
    }

    @JsonProperty("healed")
    public void setHealed(final Boolean healed)
    {
        this.healed = healed;
    }

    @JsonProperty("flaky")
    public Boolean getFlaky()
    {
        return flaky != null ? flaky : false;
    }

    public boolean isFlaky()
    {
        return flaky != null && flaky;
    }

    public void setFlaky(final Boolean flaky)
    {
        this.flaky = flaky != null ? flaky : false;
    }

    @JsonProperty("flakyFailureCount")
    public Integer getFlakyFailureCount()
    {
        return flakyFailureCount != null ? flakyFailureCount : 0;
    }

    public void setFlakyFailureCount(final Integer flakyFailureCount)
    {
        this.flakyFailureCount = flakyFailureCount != null ? flakyFailureCount : 0;
    }

    @JsonProperty("flakyTotalRuns")
    public Integer getFlakyTotalRuns()
    {
        return flakyTotalRuns != null ? flakyTotalRuns : 0;
    }

    public void setFlakyTotalRuns(final Integer flakyTotalRuns)
    {
        this.flakyTotalRuns = flakyTotalRuns != null ? flakyTotalRuns : 0;
    }

    @JsonProperty("flakyReason")
    public String getFlakyReason()
    {
        return flakyReason != null ? flakyReason : "";
    }

    public void setFlakyReason(final String flakyReason)
    {
        this.flakyReason = flakyReason;
    }

    @JsonProperty("healed")
    public boolean isHealed()
    {
        return Boolean.TRUE.equals(healed) || getHealedStepsCount() > 0 || "healed".equalsIgnoreCase(status);
    }

    public boolean isPassedHealed()
    {
        if (!isHealed())
        {
            return false;
        }
        final String st = getDisplayStatusKey();
        return "PASSED".equals(st) || "SUCCEEDED_FIXED".equals(st);
    }

    public boolean isPassHealed()
    {
        return isHealed() && "PASSED".equals(getDisplayStatusKey());
    }

    public boolean isFixedHealed()
    {
        return isHealed() && "SUCCEEDED_FIXED".equals(getDisplayStatusKey());
    }

    public boolean isFailedHealed()
    {
        if (!isHealed())
        {
            return false;
        }
        final String st = getDisplayStatusKey();
        return "FAILED_KNOWN".equals(st) || "FAILED_UNKNOWN".equals(st);
    }

    public boolean isKnownHealed()
    {
        return isHealed() && "FAILED_KNOWN".equals(getDisplayStatusKey());
    }

    public boolean isUnknownHealed()
    {
        return isHealed() && "FAILED_UNKNOWN".equals(getDisplayStatusKey());
    }

    @JsonProperty("aiDriven")
    public boolean isAiDriven()
    {
        if (isHealed())
        {
            return false;
        }
        return "AI".equalsIgnoreCase(getDisplayMode())
            || (getLlmCallsCount() > 0)
            || (getLlmTotalTokens() > 0L)
            || "LLM_RECORDING".equalsIgnoreCase(this.executionMode)
            || "LLM_ONLY".equalsIgnoreCase(this.executionMode);
    }

    public boolean isPassAi()
    {
        return isAiDriven() && "PASSED".equals(getDisplayStatusKey());
    }

    public boolean isFixedAi()
    {
        return isAiDriven() && "SUCCEEDED_FIXED".equals(getDisplayStatusKey());
    }

    public boolean isKnownAi()
    {
        return isAiDriven() && "FAILED_KNOWN".equals(getDisplayStatusKey());
    }

    public boolean isUnknownAi()
    {
        return isAiDriven() && "FAILED_UNKNOWN".equals(getDisplayStatusKey());
    }

    public long getTotalTokensCount()
    {
        if (metrics != null && metrics.has("totalTokens") && metrics.get("totalTokens").isNumber())
        {
            return metrics.get("totalTokens").asLong();
        }
        final long in = getInputTokensCount();
        final long out = getOutputTokensCount();
        if (in > 0 || out > 0)
        {
            return in + out;
        }
        if (llmCalls != null && llmCalls.isArray() && !llmCalls.isEmpty())
        {
            long sum = 0L;
            for (final JsonNode call : llmCalls)
            {
                if (call.has("totalTokens") && call.path("totalTokens").isNumber())
                {
                    sum += call.path("totalTokens").asLong();
                }
                else
                {
                    sum += (call.path("inputTokens").asLong(0L) + call.path("outputTokens").asLong(0L));
                }
            }
            if (sum > 0L)
            {
                return sum;
            }
        }
        return llmTotalTokens;
    }

    public long getInputTokensCount()
    {
        if (inputTokensCount != null && inputTokensCount > 0)
        {
            return inputTokensCount;
        }
        if (metrics != null)
        {
            if (metrics.has("tokenUsageInput") && metrics.get("tokenUsageInput").isNumber())
            {
                return metrics.get("tokenUsageInput").asLong();
            }
            if (metrics.has("inputTokens") && metrics.get("inputTokens").isNumber())
            {
                return metrics.get("inputTokens").asLong();
            }
        }
        return (long) (llmTotalTokens * 0.85);
    }

    public long getOutputTokensCount()
    {
        if (outputTokensCount != null && outputTokensCount > 0)
        {
            return outputTokensCount;
        }
        if (metrics != null)
        {
            if (metrics.has("tokenUsageOutput") && metrics.get("tokenUsageOutput").isNumber())
            {
                return metrics.get("tokenUsageOutput").asLong();
            }
            if (metrics.has("outputTokens") && metrics.get("outputTokens").isNumber())
            {
                return metrics.get("outputTokens").asLong();
            }
        }
        return (long) (llmTotalTokens * 0.15);
    }

    public long getCachedTokensCount()
    {
        if (cachedTokensCount != null && cachedTokensCount > 0)
        {
            return cachedTokensCount;
        }
        if (metrics != null)
        {
            if (metrics.has("tokenUsageCached") && metrics.get("tokenUsageCached").isNumber())
            {
                return metrics.get("tokenUsageCached").asLong();
            }
            if (metrics.has("cachedTokens") && metrics.get("cachedTokens").isNumber())
            {
                return metrics.get("cachedTokens").asLong();
            }
        }
        return 0L;
    }

    public JsonNode getLlmCalls()
    {
        return llmCalls;
    }

    public String getEstimatedCostUsd()
    {
        return getLlmCostFormatted();
    }

    public String getLlmResponsibilityJson()
    {
        if (llmResponsibility != null && !llmResponsibility.isNull() && !llmResponsibility.isEmpty())
        {
            return llmResponsibility.toString();
        }
        if (metrics != null && !metrics.isNull())
        {
            if (metrics.has("categories") && metrics.get("categories").isObject() && !metrics.get("categories").isEmpty())
            {
                return metrics.get("categories").toString();
            }
            if (metrics.has("action") || metrics.has("verification") || metrics.has("total"))
            {
                return metrics.toString();
            }
        }
        return "";
    }

    public String getContextLevelCountsJson()
    {
        if (metrics == null || metrics.isNull())
        {
            return "";
        }
        final JsonNode counts = metrics.path("contextLevelCounts");
        if (counts == null || counts.isNull() || !counts.isObject() || counts.isEmpty())
        {
            return "";
        }
        return counts.toString();
    }

    public String getFormattedTime()
    {
        if (timestampMs > 0L)
        {
            final java.time.LocalDateTime ldt = java.time.LocalDateTime.ofInstant(
                java.time.Instant.ofEpochMilli(timestampMs),
                java.time.ZoneId.systemDefault()
            );
            return ldt.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        }
        if (dateFormatted != null && !dateFormatted.isBlank() && timeFormatted != null && !timeFormatted.isBlank())
        {
            return dateFormatted + " " + timeFormatted;
        }
        return startTime != null ? startTime : "";
    }

    public boolean isHasVisualChanges()
    {
        return false;
    }

    public boolean getHasVisualChanges()
    {
        return false;
    }

    public String getVideoUrl()
    {
        return videoUrl != null ? videoUrl : "";
    }

    public String getVideoPath()
    {
        return videoUrl != null ? videoUrl : "";
    }

    public String getLogPath()
    {
        return "";
    }

    public long getStartTimeMs()
    {
        return timestampMs;
    }

    public String getStartTimeDate()
    {
        return dateFormatted != null && !dateFormatted.isBlank() ? dateFormatted : "2026-08-20";
    }

    public String getStartTimeClock()
    {
        return timeFormatted != null && !timeFormatted.isBlank() ? timeFormatted : "12:31:21";
    }

    public String getFailureReason()
    {
        return failureReason != null ? failureReason : "";
    }

    public String getFailureStackTrace()
    {
        return failureStackTrace != null ? failureStackTrace : "";
    }

    public String getVisualRcaExplanation()
    {
        return visualRcaExplanation != null ? visualRcaExplanation : "";
    }

    @JsonIgnore
    public JsonNode getLinterFindings()
    {
        return linterFindings;
    }

    @JsonIgnore
    public JsonNode getPostFlightFindings()
    {
        return postFlightFindings;
    }

    @JsonProperty("linterFindings")
    @JsonRawValue
    public String getLinterFindingsRaw()
    {
        return (linterFindings != null && !linterFindings.isNull()) ? linterFindings.toString() : null;
    }

    @JsonProperty("postFlightFindings")
    @JsonRawValue
    public String getPostFlightFindingsRaw()
    {
        return (postFlightFindings != null && !postFlightFindings.isNull()) ? postFlightFindings.toString() : null;
    }

    public String getLinterFindingsJson()
    {
        return (linterFindings != null && !linterFindings.isNull()) ? linterFindings.toString() : "";
    }

    public String getPostFlightFindingsJson()
    {
        return (postFlightFindings != null && !postFlightFindings.isNull()) ? postFlightFindings.toString() : "";
    }

    public List<ExecutionAttachmentDto> getAttachments()
    {
        return attachments != null ? attachments : new ArrayList<>();
    }

    public void setAttachments(final List<ExecutionAttachmentDto> attachments)
    {
        this.attachments = attachments != null ? new ArrayList<>(attachments) : new ArrayList<>();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class ExecutionAttachmentDto
    {
        private String name;
        private String path;
        private String relativePath;
        private String fileUri;
        private String type;
        private String contentType;
        private boolean openByDefault;
        private Long size;
        private String content;

        public ExecutionAttachmentDto()
        {
        }

        @JsonCreator
        public ExecutionAttachmentDto(
            @JsonProperty("name") final String name,
            @JsonProperty("path") final String path,
            @JsonProperty("type") final String type,
            @JsonProperty("contentType") final String contentType,
            @JsonProperty("openByDefault") final Boolean openByDefault,
            @JsonProperty("size") final Long size,
            @JsonProperty("relativePath") final String relativePath,
            @JsonProperty("fileUri") final String fileUri,
            @JsonProperty("content") final String content)
        {
            this.name = name != null ? name : "";
            this.path = path != null ? path : this.name;
            this.type = type != null ? type : "file";
            this.contentType = contentType != null ? contentType : "application/octet-stream";
            this.openByDefault = Boolean.TRUE.equals(openByDefault);
            this.size = size;
            this.relativePath = (relativePath != null && !relativePath.isBlank()) ? relativePath : this.path;
            this.fileUri = fileUri;
            this.content = content;
        }

        public ExecutionAttachmentDto(
            final String name,
            final String path,
            final String type,
            final String contentType,
            final Boolean openByDefault,
            final Long size)
        {
            this(name, path, type, contentType, openByDefault, size, path, null, null);
        }

        public String getName()
        {
            return this.name;
        }

        public void setName(final String name)
        {
            this.name = name;
        }

        public String getPath()
        {
            return this.path;
        }

        public void setPath(final String path)
        {
            this.path = path;
        }

        public String getRelativePath()
        {
            return this.relativePath != null ? this.relativePath : this.path;
        }

        public void setRelativePath(final String relativePath)
        {
            this.relativePath = relativePath;
        }

        public String getFileUri()
        {
            return this.fileUri;
        }

        public void setFileUri(final String fileUri)
        {
            this.fileUri = fileUri;
        }

        public String getType()
        {
            return this.type;
        }

        public void setType(final String type)
        {
            this.type = type;
        }

        public String getContentType()
        {
            return this.contentType;
        }

        public void setContentType(final String contentType)
        {
            this.contentType = contentType;
        }

        public boolean isOpenByDefault()
        {
            return this.openByDefault;
        }

        public void setOpenByDefault(final boolean openByDefault)
        {
            this.openByDefault = openByDefault;
        }

        public Long getSize()
        {
            return this.size;
        }

        public void setSize(final Long size)
        {
            this.size = size;
        }

        public String getContent()
        {
            return this.content;
        }

        public void setContent(final String content)
        {
            this.content = content;
        }
    }

    /**
     * Counts verified (passed) and verification-failed steps across {@code before}, {@code steps},
     * and {@code after} blocks, including nested {@code subSteps}.
     *
     * @param blocksNode the {@code blocks} JSON node
     * @return two-element array {@code [verifiedCount, verificationFailedCount]}
     */
    public static int[] countVerificationResults(final JsonNode blocksNode)
    {
        final int[] counts = new int[2];
        if (blocksNode == null || !blocksNode.isObject())
        {
            return counts;
        }
        for (final String key : List.of("before", "steps", "after"))
        {
            final JsonNode arr = blocksNode.path(key);
            if (arr.isArray())
            {
                accumulateVerificationCounts(arr, counts);
            }
        }
        return counts;
    }

    private static void accumulateVerificationCounts(final JsonNode stepsArray, final int[] counts)
    {
        for (final JsonNode stepNode : stepsArray)
        {
            if (stepNode == null || !stepNode.isObject())
            {
                continue;
            }
            final String stepStatus = stepNode.path("status").asText("");
            final JsonNode vr = stepNode.path("verificationResult");
            if (vr.isObject())
            {
                final boolean passed = vr.has("passed")
                    ? vr.path("passed").asBoolean(false)
                    : vr.path("overallVerdict").path("passed").asBoolean(false);
                if (!"failed".equalsIgnoreCase(stepStatus) || !passed)
                {
                    if (passed)
                    {
                        counts[0]++;
                    }
                    else
                    {
                        counts[1]++;
                    }
                }
            }
            final JsonNode subSteps = stepNode.has("subSteps") ? stepNode.path("subSteps") : stepNode.path("sub_steps");
            if (subSteps.isArray() && !subSteps.isEmpty())
            {
                accumulateVerificationCounts(subSteps, counts);
            }
        }
    }

    private void computeVerificationCountsIfNeeded()
    {
        if (this.verificationCountsComputed || this.blocks == null)
        {
            return;
        }
        final int[] counts = countVerificationResults(this.blocks);
        this.verifiedStepsCount = Math.max(this.verifiedStepsCount, counts[0]);
        this.verificationFailedStepsCount = Math.max(this.verificationFailedStepsCount, counts[1]);
        this.verificationCountsComputed = true;
    }

    /**
     * Returns the count of steps whose semantic outcome verification passed.
     *
     * @return verified step count
     */
    @JsonProperty("verifiedStepsCount")
    public int getVerifiedStepsCount()
    {
        computeVerificationCountsIfNeeded();
        return this.verifiedStepsCount;
    }

    /**
     * Sets the cached count of verified steps.
     *
     * @param verifiedStepsCount verified step count
     */
    @JsonProperty("verifiedStepsCount")
    public void setVerifiedStepsCount(final int verifiedStepsCount)
    {
        this.verifiedStepsCount = Math.max(0, verifiedStepsCount);
    }

    /**
     * Returns the count of steps whose semantic outcome verification failed.
     *
     * @return verification-failed step count
     */
    @JsonProperty("verificationFailedStepsCount")
    public int getVerificationFailedStepsCount()
    {
        computeVerificationCountsIfNeeded();
        return this.verificationFailedStepsCount;
    }

    /**
     * Sets the cached count of verification-failed steps.
     *
     * @param verificationFailedStepsCount verification-failed step count
     */
    @JsonProperty("verificationFailedStepsCount")
    public void setVerificationFailedStepsCount(final int verificationFailedStepsCount)
    {
        this.verificationFailedStepsCount = Math.max(0, verificationFailedStepsCount);
    }

    /**
     * Returns non-fatal execution and semantic verification warnings for this test execution.
     *
     * @return unmodifiable list of warning messages
     */
    @JsonProperty("warnings")
    public List<String> getWarnings()
    {
        return this.warnings != null ? Collections.unmodifiableList(this.warnings) : Collections.emptyList();
    }

    /**
     * Sets non-fatal execution and semantic verification warnings for this test execution.
     *
     * @param warnings list of warning strings
     */
    @JsonProperty("warnings")
    public void setWarnings(final List<String> warnings)
    {
        final List<String> sanitized = new ArrayList<>();
        if (warnings != null)
        {
            for (final String w : warnings)
            {
                if (w != null && !w.isBlank())
                {
                    sanitized.add(w.trim());
                }
            }
        }
        this.warnings = sanitized;
        this.warningsCount = Math.max(this.warningsCount, sanitized.size());
    }

    /**
     * Returns the execution warnings serialized as a JSON array string, or empty string when absent.
     *
     * @return JSON string of warnings or empty string
     */
    public String getWarningsJson()
    {
        if (this.warnings != null && !this.warnings.isEmpty())
        {
            return OBJECT_MAPPER.valueToTree(this.warnings).toString();
        }
        return "";
    }

    /**
     * Returns the count of execution/verification warnings recorded for this execution.
     *
     * @return warnings count
     */
    @JsonProperty("warningsCount")
    public int getWarningsCount()
    {
        return Math.max(this.warnings != null ? this.warnings.size() : 0, this.warningsCount);
    }

    /**
     * Sets the cached count of execution/verification warnings.
     *
     * @param warningsCount warnings count
     */
    @JsonProperty("warningsCount")
    public void setWarningsCount(final int warningsCount)
    {
        this.warningsCount = Math.max(0, warningsCount);
    }

    public String getEnvironment()
    {
        return environment != null ? environment : "";
    }

    public void setEnvironment(final String environment)
    {
        this.environment = environment;
    }

    public String getBatchName()
    {
        return batchName != null ? batchName : "";
    }

    public void setBatchName(final String batchName)
    {
        this.batchName = batchName;
    }

    /**
     * Returns the execution thread or worker name recorded for this test execution.
     *
     * @return thread name, or empty string if unavailable
     */
    @JsonProperty("threadName")
    public String getThreadName()
    {
        return this.threadName != null ? this.threadName : "";
    }

    /**
     * Sets the execution thread or worker name for timeline lane grouping.
     *
     * @param threadName thread or worker name
     */
    @JsonProperty("threadName")
    @JsonAlias({"thread", "worker", "workerName"})
    public void setThreadName(final String threadName)
    {
        this.threadName = threadName != null ? threadName.trim() : "";
    }

    /**
     * Resolves a concise, human-readable test label for the Run Report table by stripping
     * synthetic YAML JUnit wrapper prefixes ({@code Aura_tests_..._yaml_Test}) and generic
     * runner methods ({@code executeYamlTest}, {@code executeTest}).
     *
     * @return clean display test label
     */
    @JsonIgnore
    public String getDisplayTestLabel()
    {
        final String baseName = resolveCleanTestBaseName();
        final String method = this.testMethod != null ? this.testMethod.trim() : "";
        final boolean hasDescriptiveMethod = !method.isEmpty()
            && !"executeYamlTest".equalsIgnoreCase(method)
            && !"executeTest".equalsIgnoreCase(method);

        if (hasDescriptiveMethod)
        {
            if (baseName.isEmpty() || "DefaultClass".equals(baseName))
            {
                return method;
            }
            return baseName + "." + method;
        }
        if (!baseName.isEmpty() && !"DefaultClass".equals(baseName))
        {
            return baseName;
        }
        if (this.title != null && !this.title.isBlank())
        {
            return this.title.trim();
        }
        return this.testClass != null ? this.testClass : "";
    }

    private String resolveCleanTestBaseName()
    {
        if (this.playbookFile != null && !this.playbookFile.isBlank())
        {
            return stripPlaybookExtension(stripDirectoryPrefix(this.playbookFile.trim()));
        }

        final String simple = stripPlaybookExtension(stripDirectoryPrefix(getSimpleClassName()));
        final Matcher wrapperMatcher = YAML_WRAPPER_CLASS_PATTERN.matcher(simple);
        if (wrapperMatcher.matches())
        {
            final String inner = wrapperMatcher.group(1);
            final Matcher folderPrefixMatcher = LOWERCASE_FOLDER_PREFIX_PATTERN.matcher(inner);
            if (folderPrefixMatcher.matches())
            {
                return folderPrefixMatcher.group(1);
            }
            return inner;
        }
        return simple;
    }

    private static String stripDirectoryPrefix(final String path)
    {
        if (path == null)
        {
            return "";
        }
        final int slashIdx = Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\'));
        if (slashIdx >= 0 && slashIdx < path.length() - 1)
        {
            return path.substring(slashIdx + 1).trim();
        }
        return path.trim();
    }

    private static String stripPlaybookExtension(final String name)
    {
        if (name == null)
        {
            return "";
        }
        final String trimmed = name.trim();
        final String lower = trimmed.toLowerCase(Locale.ROOT);
        for (final String ext : List.of(".yaml", ".yml", ".steps"))
        {
            if (lower.endsWith(ext) && trimmed.length() > ext.length())
            {
                return trimmed.substring(0, trimmed.length() - ext.length());
            }
        }
        return trimmed;
    }

    /**
     * Resolves a clean dataset label for the Run Report table, returning empty string when
     * no meaningful dataset exists or when it duplicates the test label.
     *
     * @return dataset string, or empty string
     */
    @JsonIgnore
    public String getDisplayDataset()
    {
        if (this.title == null || this.title.isBlank())
        {
            return "";
        }
        String cleaned = this.title.trim();
        if (cleaned.startsWith("[") && cleaned.endsWith("]") && cleaned.indexOf(']') == cleaned.length() - 1 && cleaned.length() >= 2)
        {
            cleaned = cleaned.substring(1, cleaned.length() - 1).trim();
        }
        if (cleaned.regionMatches(true, 0, "Data Set:", 0, 9))
        {
            cleaned = cleaned.substring(9).trim();
        }
        if (cleaned.isEmpty() || "default".equalsIgnoreCase(cleaned))
        {
            return "";
        }
        if (cleaned.equalsIgnoreCase(getDisplayTestLabel()))
        {
            return "";
        }
        return cleaned;
    }

    /**
     * Formats browser and non-default location into a compact environment string for inline display.
     * Omits {@code Default} and {@code Unknown} placeholders.
     *
     * @return environment string (e.g. {@code CHROME_1500X1000} or {@code CHROME_1500X1000 · DE}), or empty string
     */
    @JsonIgnore
    public String getDisplayEnvironment()
    {
        final String cleanBrowser = (this.browser != null && !this.browser.isBlank()
            && !"unknown".equalsIgnoreCase(this.browser.trim()))
            ? this.browser.trim()
            : "";
        final String cleanLocation = (this.location != null && !this.location.isBlank()
            && !"default".equalsIgnoreCase(this.location.trim())
            && !"unknown".equalsIgnoreCase(this.location.trim()))
            ? this.location.trim()
            : "";

        if (!cleanBrowser.isEmpty() && !cleanLocation.isEmpty())
        {
            return cleanBrowser + " · " + cleanLocation;
        }
        return !cleanBrowser.isEmpty() ? cleanBrowser : cleanLocation;
    }

    /**
     * Pre-computes and caches the first failed step context from {@link #blocks} so it remains
     * available even after {@link #setBlocks(JsonNode)} clears {@code blocks} to {@code null}.
     */
    public void cacheFailedStepContextIfNeeded()
    {
        if (this.failedStepContextComputed || this.blocks == null)
        {
            return;
        }
        final String[] context = extractFirstFailedStepContext(this.blocks);
        this.cachedFailedStepPrefix = context[0];
        this.cachedFailedStepInstruction = context[1];
        this.cachedFailedStepError = context[2];
        this.failedStepContextComputed = true;
    }

    /**
     * Returns a distilled, single-paragraph failure summary (including failing step context when available)
     * for inline display on failed rows in the Run Report table. Returns empty string for non-failed tests.
     *
     * @return distilled failure summary, or empty string
     */
    @JsonIgnore
    public String getDisplayFailureSummary()
    {
        final String statusKey = getDisplayStatusKey();
        if (!"FAILED_UNKNOWN".equals(statusKey) && !"FAILED_KNOWN".equals(statusKey))
        {
            return "";
        }

        cacheFailedStepContextIfNeeded();
        final String stepPrefix = this.cachedFailedStepPrefix;
        final String stepInstruction = this.cachedFailedStepInstruction;
        final String stepError = this.cachedFailedStepError;

        String raw = "";
        if (isMeaningfulFailureText(this.failureSnippet))
        {
            raw = this.failureSnippet.trim();
        }
        else if (isMeaningfulFailureText(this.failureReason))
        {
            raw = this.failureReason.trim();
        }
        else if (isMeaningfulFailureText(stepError))
        {
            raw = stepError.trim();
        }
        else if (isMeaningfulFailureText(this.failure))
        {
            raw = this.failure.trim();
        }

        return formatFailureSummary(raw, stepPrefix, stepInstruction);
    }

    /**
     * Extracts and formats a concise failure summary directly from a raw execution JSON node
     * (used when building compact {@code run.json} metrics before omitting step trees).
     *
     * @param execNode raw execution JSON object
     * @return distilled failure summary, or empty string
     */
    public static String extractFailureSummaryFromJson(final JsonNode execNode)
    {
        if (execNode == null || !execNode.isObject())
        {
            return "";
        }
        final JsonNode stepContainer = (execNode.has("blocks") && execNode.path("blocks").isObject())
            ? execNode.path("blocks")
            : execNode;
        final String[] stepContext = extractFirstFailedStepContext(stepContainer);
        final String stepPrefix = stepContext[0];
        final String stepInstruction = stepContext[1];
        final String stepError = stepContext[2];

        String raw = "";
        for (final String field : List.of("failureSnippet", "failureReason", "errorMessage", "error"))
        {
            if (execNode.hasNonNull(field))
            {
                final String val = execNode.path(field).asText("").trim();
                if (isMeaningfulFailureText(val))
                {
                    raw = val;
                    break;
                }
            }
        }
        if (raw.isEmpty() && isMeaningfulFailureText(stepError))
        {
            raw = stepError.trim();
        }
        if (raw.isEmpty() && execNode.hasNonNull("failure"))
        {
            final String val = execNode.path("failure").asText("").trim();
            if (isMeaningfulFailureText(val))
            {
                raw = val;
            }
        }
        return formatFailureSummary(raw, stepPrefix, stepInstruction);
    }

    private static String formatFailureSummary(final String raw, final String stepPrefix, final String stepInstruction)
    {
        final String distilled = distillFailureText(raw);
        if (distilled.isEmpty())
        {
            return truncateWithEllipsis(stepPrefix, MAX_FAILURE_SUMMARY_CHARS);
        }

        final boolean alreadyHasStepPrefix = STEP_PREFIX_PATTERN.matcher(distilled).find()
            || distilled.regionMatches(true, 0, "Before (", 0, 8)
            || distilled.regionMatches(true, 0, "Before —", 0, 8)
            || distilled.regionMatches(true, 0, "Before -", 0, 8)
            || distilled.regionMatches(true, 0, "After (", 0, 7)
            || distilled.regionMatches(true, 0, "After —", 0, 7)
            || distilled.regionMatches(true, 0, "After -", 0, 7);

        final String combined;
        if (!stepPrefix.isEmpty()
            && !alreadyHasStepPrefix
            && (stepInstruction.isEmpty() || !distilled.toLowerCase(Locale.ROOT).contains(stepInstruction.toLowerCase(Locale.ROOT))))
        {
            combined = stepPrefix + " — " + distilled;
        }
        else
        {
            combined = distilled;
        }
        return truncateWithEllipsis(combined, MAX_FAILURE_SUMMARY_CHARS);
    }

    /**
     * Checks whether {@code candidate} contains non-blank failure text other than the {@code NONE} placeholder.
     *
     * @param candidate raw failure text or snippet
     * @return {@code true} when meaningful failure text is present
     */
    public static boolean isMeaningfulFailureText(final String candidate)
    {
        return candidate != null && !candidate.isBlank() && !"NONE".equalsIgnoreCase(candidate.trim());
    }

    /**
     * Extracts {@code [stepPrefix, stepInstruction, stepError]} for the first failed step in {@code blocksNode}.
     *
     * @param blocksNode execution {@code blocks} JSON node
     * @return 3-element array with prefix, instruction, and error text (all empty when absent)
     */
    public static String[] extractFirstFailedStepContext(final JsonNode blocksNode)
    {
        final String[] empty = {"", "", ""};
        if (blocksNode == null || !blocksNode.isObject())
        {
            return empty;
        }

        final int[] stepCounter = {0};
        for (final String blockKey : List.of("before", "steps", "after"))
        {
            final JsonNode arr = blocksNode.path(blockKey);
            if (arr.isArray())
            {
                final String[] found = findFailedStepInArray(arr, stepCounter, blockKey, null);
                if (found != null)
                {
                    return found;
                }
            }
        }
        return empty;
    }

    private static String[] findFailedStepInArray(
        final JsonNode arr,
        final int[] stepCounter,
        final String blockKey,
        final String inheritedLabel)
    {
        for (final JsonNode stepNode : arr)
        {
            if (stepNode == null || !stepNode.isObject())
            {
                continue;
            }
            if (inheritedLabel == null && "steps".equals(blockKey))
            {
                stepCounter[0]++;
            }

            if (stepNode.path("optional").asBoolean(false) || stepNode.path("expectedFailure").asBoolean(false))
            {
                continue;
            }

            final String currentLabel = inheritedLabel != null
                ? inheritedLabel
                : ("steps".equals(blockKey)
                    ? ("Step " + stepCounter[0])
                    : (blockKey.substring(0, 1).toUpperCase(Locale.ROOT) + blockKey.substring(1)));

            final String stepStatus = stepNode.path("status").asText("").trim();
            final String stepStatusLower = stepStatus.toLowerCase(Locale.ROOT);
            final boolean hasPassedFlag = stepNode.has("passed") && stepNode.path("passed").isBoolean();
            final boolean explicitPassedTrue = hasPassedFlag && stepNode.path("passed").asBoolean(false);
            final boolean explicitNotPassed = hasPassedFlag && !stepNode.path("passed").asBoolean(true);
            final String stepErr = extractStepErrorText(stepNode);
            final boolean isNonFailingStatus = !stepStatusLower.isEmpty() && NON_FAILING_STEP_STATUSES.contains(stepStatusLower);
            final boolean stepFailed = "failed".equalsIgnoreCase(stepStatus)
                || stepNode.path("failed").asBoolean(false)
                || explicitNotPassed
                || (!isNonFailingStatus && !explicitPassedTrue && isMeaningfulFailureText(stepErr));

            final JsonNode subSteps = stepNode.has("subSteps") ? stepNode.path("subSteps") : stepNode.path("sub_steps");
            if (subSteps.isArray() && !subSteps.isEmpty())
            {
                final String[] subFound = findFailedStepInArray(subSteps, stepCounter, blockKey, currentLabel);
                if (subFound != null && (!stepFailed || isMeaningfulFailureText(subFound[2]) || !isMeaningfulFailureText(stepErr)))
                {
                    return subFound;
                }
            }

            if (stepFailed)
            {
                final String instruction = extractStepInstruction(stepNode);
                final String cappedInstr = truncateWithEllipsis(instruction, MAX_STEP_LABEL_CHARS);
                final String prefix = cappedInstr.isEmpty() ? currentLabel : (currentLabel + " (" + cappedInstr + ")");
                return new String[] {prefix, instruction, stepErr};
            }
        }
        return null;
    }

    private static String extractStepInstruction(final JsonNode stepNode)
    {
        for (final String field : List.of("instruction", "stepInstruction", "title", "name"))
        {
            if (stepNode.hasNonNull(field))
            {
                final String val = stepNode.path(field).asText("").trim();
                if (!val.isEmpty())
                {
                    return WHITESPACE_RUN_PATTERN.matcher(val).replaceAll(" ").trim();
                }
            }
        }
        return "";
    }

    private static String extractStepErrorText(final JsonNode stepNode)
    {
        for (final String field : List.of("failureReason", "errorMessage", "error", "failure"))
        {
            if (stepNode.hasNonNull(field))
            {
                final String val = stepNode.path(field).asText("").trim();
                if (isMeaningfulFailureText(val))
                {
                    return val;
                }
            }
        }
        return "";
    }

    private static String distillFailureText(final String raw)
    {
        if (!isMeaningfulFailureText(raw))
        {
            return "";
        }
        String text = raw.trim();
        final Matcher stackMatcher = STACK_FRAME_PATTERN.matcher(text);
        if (stackMatcher.find() && stackMatcher.start() > 0)
        {
            text = text.substring(0, stackMatcher.start()).trim();
        }
        boolean strippedHeader;
        do
        {
            strippedHeader = false;
            final String lowerStart = text.toLowerCase(Locale.ROOT);
            for (final String marker : FAILURE_LEADING_HEADERS)
            {
                if (lowerStart.startsWith(marker))
                {
                    text = text.substring(marker.length()).trim();
                    strippedHeader = true;
                    break;
                }
            }
        }
        while (strippedHeader && !text.isEmpty());

        final String lower = text.toLowerCase(Locale.ROOT);
        int earliestCut = text.length();
        for (final String marker : FAILURE_TAIL_FOOTERS)
        {
            final int idx = lower.indexOf(marker);
            if (idx > 0 && idx < earliestCut)
            {
                earliestCut = idx;
            }
        }
        text = text.substring(0, earliestCut).trim();
        text = WHITESPACE_RUN_PATTERN.matcher(text).replaceAll(" ").trim();
        if (text.isEmpty())
        {
            return "";
        }
        final Matcher fqcnMatcher = FQCN_EXCEPTION_PATTERN.matcher(text);
        if (fqcnMatcher.find())
        {
            text = fqcnMatcher.group(2) + ": " + text.substring(fqcnMatcher.end());
        }
        return text.trim();
    }

    private static String truncateWithEllipsis(final String text, final int maxChars)
    {
        if (text == null || text.isEmpty() || text.length() <= maxChars)
        {
            return text != null ? text : "";
        }
        return text.substring(0, maxChars - 1).trim() + "…";
    }

    /**
     * Returns a compact currency cost string for the Run Report table (e.g. {@code $0.42} or {@code $0.0012}),
     * or empty string when no AI usage occurred.
     *
     * @return compact cost string, or empty string
     */
    @JsonIgnore
    public String getLlmCostDisplay()
    {
        final double cost = getLlmCost();
        if (getLlmCallsCount() <= 0 && getLlmTotalTokens() <= 0L && cost <= 0.0)
        {
            return "";
        }
        if (Double.isNaN(cost) || Double.isInfinite(cost) || cost <= 0.0)
        {
            return "$0.00";
        }
        final BigDecimal roundedUp = BigDecimal.valueOf(cost).setScale(4, RoundingMode.CEILING);
        if (roundedUp.compareTo(new BigDecimal("0.0100")) >= 0)
        {
            return String.format(Locale.US, "$%.2f", roundedUp.doubleValue());
        }
        return "$" + roundedUp.toPlainString();
    }

    /**
     * Returns a compact rounded token count string (e.g. {@code 480k tok} or {@code 1.17M tok}),
     * or empty string when zero tokens were used.
     *
     * @return compact token string, or empty string
     */
    @JsonIgnore
    public String getLlmTokensCompact()
    {
        final long tokens = getLlmTotalTokens();
        if (tokens >= 999_500L)
        {
            return String.format(Locale.US, "%.2fM tok", tokens / 1_000_000.0);
        }
        if (tokens >= 1_000L)
        {
            return Math.round(tokens / 1_000.0) + "k tok";
        }
        if (tokens > 0L)
        {
            return tokens + " tok";
        }
        return "";
    }

    /**
     * Returns detailed AI usage breakdown text for hover tooltips.
     *
     * @return tooltip summary string
     */
    @JsonIgnore
    public String getAiUsageTooltip()
    {
        final String tokensUs = String.format(Locale.US, "%,d", getLlmTotalTokens());
        return getLlmCallsCount() + " calls · " + tokensUs + " tokens ($" + getLlmCostFormatted() + ")";
    }

    /**
     * Returns numeric sort priority placing failures first:
     * {@code FAIL (0) -> KNOWN FAIL (1) -> RUNNING (2) -> SUCCEEDED-FIXED (3) -> PASSED (4) -> SKIPPED (5)}.
     *
     * @return numeric rank for default Run Report ordering
     */
    @JsonIgnore
    public int getStatusSortRank()
    {
        return switch (getDisplayStatusKey())
        {
            case "FAILED_UNKNOWN" -> 0;
            case "FAILED_KNOWN" -> 1;
            case "RUNNING" -> 2;
            case "SUCCEEDED_FIXED" -> 3;
            case "PASSED" -> 4;
            case "SKIPPED" -> 5;
            default -> 6;
        };
    }

    /**
     * Comparator for ordering executions in the Run Report table with failures first,
     * followed by clean test label and dataset alphabetically.
     *
     * @param a first execution
     * @param b second execution
     * @return comparison result
     */
    public static int compareForRunReport(final TestExecutionDto a, final TestExecutionDto b)
    {
        if (a == b)
        {
            return 0;
        }
        if (a == null)
        {
            return 1;
        }
        if (b == null)
        {
            return -1;
        }
        final int rankDiff = Integer.compare(a.getStatusSortRank(), b.getStatusSortRank());
        if (rankDiff != 0)
        {
            return rankDiff;
        }
        final int labelDiff = a.getDisplayTestLabel().compareToIgnoreCase(b.getDisplayTestLabel());
        if (labelDiff != 0)
        {
            return labelDiff;
        }
        return a.getDisplayDataset().compareToIgnoreCase(b.getDisplayDataset());
    }

    /**
     * Flattens all executions from the given test class summaries and sorts them with
     * {@link #compareForRunReport(TestExecutionDto, TestExecutionDto)}.
     *
     * @param classes test class summaries
     * @return sorted list of executions
     */
    public static List<TestExecutionDto> collectAndSortForRunReport(final List<TestClassSummaryDto> classes)
    {
        if (classes == null || classes.isEmpty())
        {
            return List.of();
        }
        final List<TestExecutionDto> collected = new ArrayList<>();
        for (final TestClassSummaryDto cls : classes)
        {
            if (cls != null && cls.getExecutions() != null)
            {
                for (final TestExecutionDto exec : cls.getExecutions())
                {
                    if (exec != null)
                    {
                        collected.add(exec);
                    }
                }
            }
        }
        collected.sort(TestExecutionDto::compareForRunReport);
        return collected;
    }
}
