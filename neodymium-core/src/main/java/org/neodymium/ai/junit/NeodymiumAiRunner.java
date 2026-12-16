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
package org.neodymium.ai.junit;

import com.codeborne.selenide.WebDriverRunner;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.neodymium.util.TagUtils;
import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.Extension;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.InvocationInterceptor;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolver;
import org.junit.jupiter.api.extension.ReflectiveInvocationContext;
import org.junit.jupiter.api.extension.TestTemplateInvocationContext;
import org.junit.jupiter.api.extension.TestTemplateInvocationContextProvider;
import org.neodymium.ai.client.LlmRegistry;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.ai.config.ExecutionMode;
import org.neodymium.ai.event.ExecutionEventBus;
import org.neodymium.ai.event.InteractiveConsoleListener;
import org.neodymium.ai.event.structural.SessionFinishedEvent;
import org.neodymium.ai.executor.selenide.HoverStateManager;
import org.neodymium.ai.executor.selenide.SelenideTargetExecutor;
import org.neodymium.ai.executor.selenide.frame.FrameContextManager;
import org.neodymium.ai.model.Playbook;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.pipeline.steps.ExecuteActionsStep;
import org.neodymium.ai.playbook.PlaybookParser;
import org.neodymium.ai.playbook.YamlPlaybookParser;
import org.neodymium.ai.recorder.PlaybookRecorder;
import org.neodymium.ai.report.PreliminaryReportListener;
import org.neodymium.ai.resources.ClasspathResourceManager;
import org.neodymium.ai.resources.PlaybookResourceManager;
import org.neodymium.ai.runner.StateMachineRunner;
import org.neodymium.ai.session.AiSession;
import org.neodymium.ai.tool.browser.BasicAuthHelper;
import org.neodymium.common.browser.BrowserData;
import org.neodymium.common.browser.BrowserMethodData;
import org.neodymium.common.browser.WebDriverCache;
import org.neodymium.common.browser.WebDriverStateContainer;
import org.neodymium.common.recording.FilmTestExecution;
import org.neodymium.common.recording.config.VideoRecordingConfigurations;
import org.neodymium.common.recording.writers.VideoWriter;
import org.neodymium.common.testdata.DataFile;
import org.neodymium.junit5.browser.BrowserExecutionCallback;
import org.neodymium.util.Neodymium;
import org.openqa.selenium.WebDriver;

import com.xceptance.neodymium.ai.console.InteractiveConsoleEngine;
import com.xceptance.neodymium.ai.console.InteractiveConsoleServer;
import com.xceptance.neodymium.ai.console.InteractiveStateBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * JUnit 5 {@link TestTemplateInvocationContextProvider} implementation for Neodymium AI tests.
 * Resolves playbooks, filters datasets, maps sequential executions, and manages lifecycle context.
 *
 * @author AI-generated: Gemini 3.6 Flash
 * @author Xceptance GmbH 2026
 */
public final class NeodymiumAiRunner implements TestTemplateInvocationContextProvider
{
    private static final Logger LOGGER = LoggerFactory.getLogger(NeodymiumAiRunner.class);

    /**
     * In-memory storage for inline playbooks registered at test runtime.
     */
    private static final Map<String, String> INLINE_PLAYBOOKS = new ConcurrentHashMap<>();

    /**
     * Supplier providing {@link AiConfiguration} instances for invocation setup and execution.
     */
    private final Supplier<AiConfiguration> configurationSupplier;

    /**
     * Constructs a default NeodymiumAiRunner backed by {@link AiConfiguration#getInstance()}.
     */
    public NeodymiumAiRunner()
    {
        this(AiConfiguration::getInstance);
    }

    /**
     * Constructs a NeodymiumAiRunner using a custom {@link AiConfiguration} supplier for deterministic unit tests.
     *
     * @param configurationSupplier supplier resolving the configuration instance to use
     */
    NeodymiumAiRunner(final Supplier<AiConfiguration> configurationSupplier)
    {
        this.configurationSupplier = Objects.requireNonNull(configurationSupplier, "configurationSupplier must not be null");
    }

    @Override
    public boolean supportsTestTemplate(final ExtensionContext context)
    {
        if (context.getTestMethod().isEmpty())
        {
            return false;
        }
        final Class<?> testClass = context.getRequiredTestClass();
        final Method method = context.getRequiredTestMethod();
        return testClass.isAnnotationPresent(NeodymiumAiTest.class)
            || testClass.isAnnotationPresent(AiPlaybook.class)
            || method.isAnnotationPresent(AiPlaybook.class)
            || method.isAnnotationPresent(AiInlinePlaybook.class)
            || testClass.isAnnotationPresent(org.neodymium.common.testdata.DataFile.class)
            || method.isAnnotationPresent(org.neodymium.common.testdata.DataFile.class)
            || testClass.isAnnotationPresent(com.xceptance.neodymium.common.testdata.DataFile.class)
            || method.isAnnotationPresent(com.xceptance.neodymium.common.testdata.DataFile.class);
    }

    @Override
    public boolean mayReturnZeroTestTemplateInvocationContexts(final ExtensionContext context)
    {
        return true;
    }

    @Override
    public Stream<TestTemplateInvocationContext> provideTestTemplateInvocationContexts(final ExtensionContext context)
    {
        Neodymium.clearThreadContext();

        final Method method = context.getRequiredTestMethod();
        final Class<?> testClass = context.getRequiredTestClass();

        if (method.isAnnotationPresent(org.junit.jupiter.api.BeforeEach.class)
            || method.isAnnotationPresent(org.junit.jupiter.api.AfterEach.class)
            || method.isAnnotationPresent(org.junit.jupiter.api.BeforeAll.class)
            || method.isAnnotationPresent(org.junit.jupiter.api.AfterAll.class))
        {
            return Stream.empty();
        }

        // 1. Resolve playbook paths or inline playbooks
        final List<String> playbookPaths = new ArrayList<>();
        final AiInlinePlaybook methodInlinePlaybook = method.getAnnotation(AiInlinePlaybook.class);
        final AiPlaybook methodPlaybook = method.getAnnotation(AiPlaybook.class);
        final AiPlaybook classPlaybook = testClass.getAnnotation(AiPlaybook.class);

        if (methodInlinePlaybook != null && !methodInlinePlaybook.value().isEmpty())
        {
            final String yamlContent = methodInlinePlaybook.value();
            final String key = "inline-" + Math.abs(yamlContent.hashCode()) + ".yaml";
            INLINE_PLAYBOOKS.put(key, yamlContent);
            playbookPaths.add(key);
        }
        else
        {
            final String testFileFilter = com.xceptance.neodymium.util.Neodymium.configuration().getTestFileFilter();
            if (org.apache.commons.lang3.StringUtils.isNotBlank(testFileFilter))
            {
                String cleanFilter = testFileFilter.replace("\\.", ".").replaceAll("^\\^\\(|\\)\\$$", "");
                if (!cleanFilter.endsWith(".yaml") && !cleanFilter.endsWith(".yml"))
                {
                    cleanFilter = cleanFilter + ".yaml";
                }
                playbookPaths.add(cleanFilter);
            }
            else if (methodPlaybook != null && !methodPlaybook.value().isEmpty())
            {
                playbookPaths.add(methodPlaybook.value());
            }
            else
            {
                if (classPlaybook != null && !classPlaybook.value().isEmpty())
                {
                    playbookPaths.add(classPlaybook.value());
                }
                else
                {
                    final NeodymiumAiTest classAiTest = testClass.getAnnotation(NeodymiumAiTest.class);
                    if (classAiTest != null && classAiTest.value().length > 0)
                    {
                        for (final String path : classAiTest.value())
                        {
                            if (path != null && !path.isEmpty())
                            {
                                playbookPaths.add(path);
                            }
                        }
                    }
                    else
                    {
                        final DataFile dataFileClass = testClass.getAnnotation(DataFile.class);
                        if (dataFileClass == null)
                        {
                            final com.xceptance.neodymium.common.testdata.DataFile legacyDataFileClass = testClass.getAnnotation(com.xceptance.neodymium.common.testdata.DataFile.class);
                            if (legacyDataFileClass != null)
                            {
                                playbookPaths.add(legacyDataFileClass.value());
                            }
                        }
                        else if (!dataFileClass.value().isEmpty())
                        {
                            playbookPaths.add(dataFileClass.value());
                        }

                        if (playbookPaths.isEmpty())
                        {
                            final DataFile dataFileMethod = method.getAnnotation(DataFile.class);
                            if (dataFileMethod == null)
                            {
                                final com.xceptance.neodymium.common.testdata.DataFile legacyDataFileMethod = method.getAnnotation(com.xceptance.neodymium.common.testdata.DataFile.class);
                                if (legacyDataFileMethod != null && !legacyDataFileMethod.value().isEmpty())
                                {
                                    playbookPaths.add(legacyDataFileMethod.value());
                                }
                            }
                            else if (!dataFileMethod.value().isEmpty())
                            {
                                playbookPaths.add(dataFileMethod.value());
                            }
                        }
                    }
                }
            }
        }

        // Default to class/method/dataset convention if no explicit playbook path is configured
        if (playbookPaths.isEmpty())
        {
            final String dsLabel;
            final AiDataSet methodDS = method.getAnnotation(AiDataSet.class);
            if (methodDS != null && methodDS.value().length > 0)
            {
                dsLabel = "_" + methodDS.value()[0];
            }
            else
            {
                final AiDataSet classDS = testClass.getAnnotation(AiDataSet.class);
                if (classDS != null && classDS.value().length > 0)
                {
                    dsLabel = "_" + classDS.value()[0];
                }
                else
                {
                    dsLabel = "";
                }
            }

            final String defaultPlaybookName = testClass.getSimpleName() + "_" + method.getName() + dsLabel + ".yaml";
            final String resourcePath = testClass.getPackageName().replace('.', '/') + "/" + defaultPlaybookName;
            playbookPaths.add(resourcePath);
        }

        // 2. Resolve execution modes
        final List<ExecutionMode> modes = new ArrayList<>();
        final AiMode methodMode = method.getAnnotation(AiMode.class);
        if (methodMode != null)
        {
            for (final ExecutionMode m : methodMode.value())
            {
                if (m != null)
                {
                    modes.add(m);
                }
            }
        }
        else
        {
            final AiMode classMode = testClass.getAnnotation(AiMode.class);
            if (classMode != null)
            {
                for (final ExecutionMode m : classMode.value())
                {
                    if (m != null)
                    {
                        modes.add(m);
                    }
                }
            }
        }
        if (modes.isEmpty())
        {
            modes.add(this.configurationSupplier.get().getExecutionMode());
        }

        // 2b. Resolve Judge variations
        final List<Boolean> judgeVariants = new ArrayList<>();
        final AiJudge methodJudge = method.getAnnotation(AiJudge.class);
        if (methodJudge != null)
        {
            for (final boolean j : methodJudge.value())
            {
                judgeVariants.add(j);
            }
        }
        else
        {
            final AiJudge classJudge = testClass.getAnnotation(AiJudge.class);
            if (classJudge != null)
            {
                for (final boolean j : classJudge.value())
                {
                    judgeVariants.add(j);
                }
            }
        }
        if (judgeVariants.isEmpty())
        {
            judgeVariants.add(null);
        }

        // 2c. Resolve Linter variations
        final List<Boolean> linterVariants = new ArrayList<>();
        final AiLinter methodLinter = method.getAnnotation(AiLinter.class);
        final AiLinter classLinter = testClass.getAnnotation(AiLinter.class);
        if (methodLinter != null)
        {
            for (final boolean l : methodLinter.value())
            {
                linterVariants.add(l);
            }
        }
        else if (classLinter != null)
        {
            for (final boolean l : classLinter.value())
            {
                linterVariants.add(l);
            }
        }
        if (linterVariants.isEmpty())
        {
            linterVariants.add(null);
        }

        final Boolean linterFailOnFindings;
        if (methodLinter != null && methodLinter.failOnFindings())
        {
            linterFailOnFindings = true;
        }
        else if (classLinter != null && classLinter.failOnFindings())
        {
            linterFailOnFindings = true;
        }
        else
        {
            linterFailOnFindings = false;
        }

        final Boolean linterPostFlight;
        if (methodLinter != null && methodLinter.postFlight())
        {
            linterPostFlight = true;
        }
        else if (classLinter != null && classLinter.postFlight())
        {
            linterPostFlight = true;
        }
        else
        {
            linterPostFlight = null;
        }

        // 2d. Resolve Outcome Verification variations
        final List<Boolean> outcomeVariants = new ArrayList<>();
        final AiOutcomeVerification methodOutcome = method.getAnnotation(AiOutcomeVerification.class);
        final AiOutcomeVerification classOutcome = testClass.getAnnotation(AiOutcomeVerification.class);
        if (methodOutcome != null)
        {
            if (methodOutcome.value().length > 0)
            {
                for (final boolean o : methodOutcome.value())
                {
                    outcomeVariants.add(o);
                }
            }
            else
            {
                // Bare @AiOutcomeVerification on method enables outcome verification
                outcomeVariants.add(true);
            }
        }
        else if (classOutcome != null && classOutcome.value().length > 0)
        {
            for (final boolean o : classOutcome.value())
            {
                outcomeVariants.add(o);
            }
        }
        if (outcomeVariants.isEmpty())
        {
            outcomeVariants.add(null);
        }

        // Resolve failOnError: method level overrides class level, fallback to config
        final Boolean outcomeFailOnError;
        if (methodOutcome != null && (methodOutcome.failOnError() || methodOutcome.onError()))
        {
            outcomeFailOnError = true;
        }
        else if (classOutcome != null && (classOutcome.failOnError() || classOutcome.onError()))
        {
            outcomeFailOnError = true;
        }
        else
        {
            outcomeFailOnError = false;
        }

        // 2e. Resolve Visual Assertion Threshold override
        final Double visualThreshold;
        final AiVisual methodVisual = method.getAnnotation(AiVisual.class);
        final AiVisual classVisual = testClass.getAnnotation(AiVisual.class);
        if (methodVisual != null)
        {
            visualThreshold = methodVisual.threshold() != 0.99 ? methodVisual.threshold() : methodVisual.value();
        }
        else if (classVisual != null)
        {
            visualThreshold = classVisual.threshold() != 0.99 ? classVisual.threshold() : classVisual.value();
        }
        else
        {
            visualThreshold = null;
        }

        // 3. Resolve dataset filters
        final List<AiDataSet> datasetFilters = new ArrayList<>();
        final AiDataSet methodDataSet = method.getAnnotation(AiDataSet.class);
        if (methodDataSet != null)
        {
            datasetFilters.add(methodDataSet);
        }
        final AiDataSets methodDataSets = method.getAnnotation(AiDataSets.class);
        if (methodDataSets != null)
        {
            Collections.addAll(datasetFilters, methodDataSets.value());
        }
        
        final AiDataSet classDataSet = testClass.getAnnotation(AiDataSet.class);
        if (classDataSet != null)
        {
            datasetFilters.add(classDataSet);
        }
        final AiDataSets classDataSets = testClass.getAnnotation(AiDataSets.class);
        if (classDataSets != null)
        {
            Collections.addAll(datasetFilters, classDataSets.value());
        }

        final org.neodymium.common.testdata.DataSet neoDataSet = method.getAnnotation(org.neodymium.common.testdata.DataSet.class);
        final com.xceptance.neodymium.common.testdata.DataSet legacyDataSet = method.getAnnotation(com.xceptance.neodymium.common.testdata.DataSet.class);
        final String legacyDsIdFilter = (neoDataSet != null && !neoDataSet.id().isEmpty()) ? neoDataSet.id()
                : (legacyDataSet != null && !legacyDataSet.id().isEmpty()) ? legacyDataSet.id() : null;

        final PlaybookResourceManager manager = new HybridResourceManager(new ClasspathResourceManager());
        final List<String> resolvedPaths = new ArrayList<>();
        for (final String path : playbookPaths)
        {
            if (path != null && !path.isEmpty())
            {
                if (INLINE_PLAYBOOKS.containsKey(path))
                {
                    resolvedPaths.add(path);
                }
                else if (AiPlaybook.PROGRAMMATIC.equalsIgnoreCase(path))
                {
                    resolvedPaths.add(AiPlaybook.PROGRAMMATIC);
                }
                else if (path.startsWith("/"))
                {
                    // Absolute path from classpath root (leading slash stripped)
                    resolvedPaths.add(path.substring(1));
                }
                else
                {
                    // Relative path from test class package unless it contains path separators or exists at root
                    final String packagePath = testClass.getPackageName().replace('.', '/');
                    if (path.startsWith(packagePath + "/") || path.contains("/"))
                    {
                        resolvedPaths.add(path);
                    }
                    else
                    {
                        boolean existsAtRoot = false;
                        try (final java.io.InputStream in = manager.read(path))
                        {
                            if (in != null)
                            {
                                existsAtRoot = true;
                            }
                        }
                        catch (final Exception ignored)
                        {
                        }

                        if (existsAtRoot)
                        {
                            resolvedPaths.add(path);
                        }
                        else
                        {
                            resolvedPaths.add(packagePath + "/" + path);
                        }
                    }
                }
            }
        }

        final List<TestTemplateInvocationContext> invocationContexts = new ArrayList<>();
        final PlaybookParser parser = new YamlPlaybookParser();

        final BrowserData browserData = new BrowserData(testClass);
        final List<BrowserMethodData> browsers = browserData.createIterationData(method);
        if (browsers.isEmpty())
        {
            browsers.add(null);
        }

        final String effectivePlaybookValue = (methodPlaybook != null && !methodPlaybook.value().isEmpty())
            ? methodPlaybook.value()
            : (classPlaybook != null ? classPlaybook.value() : null);
        final boolean isMethodOrClassProgrammatic = AiPlaybook.PROGRAMMATIC.equalsIgnoreCase(effectivePlaybookValue);

        final String dataFilePath = resolveDataFilePath(testClass, method, manager);

        for (final String playbookPath : resolvedPaths)
        {
            Playbook playbook;
            try
            {
                final boolean isProgrammatic = isMethodOrClassProgrammatic
                    || AiPlaybook.PROGRAMMATIC.equalsIgnoreCase(playbookPath)
                    || (playbookPath != null && playbookPath.startsWith("playbooks/integration/programmatic/"));
                if (isProgrammatic)
                {
                    if (dataFilePath != null)
                    {
                        final Playbook dataPlaybook = parser.parse(dataFilePath, manager, true);
                        playbook = new Playbook(Collections.emptyList(), dataPlaybook.getDataSets(), dataPlaybook.getPromptAddons(), dataPlaybook.getDescription());
                    }
                    else
                    {
                        playbook = new Playbook(Collections.emptyList(), Collections.emptyList());
                    }
                }
                else
                {
                    final Playbook stepsPlaybook = parser.parse(playbookPath, manager);
                    if (dataFilePath != null && !dataFilePath.equalsIgnoreCase(playbookPath))
                    {
                        final Playbook dataPlaybook = parser.parse(dataFilePath, manager, true);
                        final Map<String, String> mergedPromptAddons = new HashMap<>(stepsPlaybook.getPromptAddons());
                        mergedPromptAddons.putAll(dataPlaybook.getPromptAddons());
                        playbook = new Playbook(stepsPlaybook.getSteps(), dataPlaybook.getDataSets(), mergedPromptAddons, stepsPlaybook.getDescription());
                    }
                    else
                    {
                        playbook = stepsPlaybook;
                    }
                }
            }
            catch (final Exception e)
            {
                throw new RuntimeException("Failed to parse playbook: " + playbookPath, e);
            }

            final List<Map<String, SessionData.DataEntry>> allDataSets = playbook.getDataSets();
            final List<Map<String, SessionData.DataEntry>> filteredDataSets = new ArrayList<>();

            if (allDataSets.isEmpty())
            {
                if (!datasetFilters.isEmpty())
                {
                    final List<String> filterValues = new ArrayList<>();
                    for (final AiDataSet ads : datasetFilters)
                    {
                        Collections.addAll(filterValues, ads.value());
                        Collections.addAll(filterValues, ads.include());
                        if (ads.exclude().length > 0)
                        {
                            filterValues.add("exclude=" + Arrays.toString(ads.exclude()));
                        }
                    }
                    throw new IllegalArgumentException(String.format(
                            "No datasets defined in playbook '%s', but @AiDataSet filter %s was specified.",
                            playbookPath, filterValues));
                }
                // Run once with empty dataset
                filteredDataSets.add(Collections.emptyMap());
            }
            else
            {
                if (!datasetFilters.isEmpty())
                {
                    boolean anyMatched = false;
                    int checkIndex = 1;
                    final List<String> availableIds = new ArrayList<>();
                    for (final Map<String, SessionData.DataEntry> ds : allDataSets)
                    {
                        final String dsId = getDataSetId(ds);
                        final String indexStr = String.valueOf(checkIndex);
                        availableIds.add(dsId != null ? dsId : indexStr);
                        if (shouldIncludeDataSet(dsId, datasetFilters) || shouldIncludeDataSet(indexStr, datasetFilters))
                        {
                            anyMatched = true;
                        }
                        checkIndex++;
                    }

                    if (!anyMatched)
                    {
                        final List<String> filterValues = new ArrayList<>();
                        for (final AiDataSet ads : datasetFilters)
                        {
                            Collections.addAll(filterValues, ads.value());
                            Collections.addAll(filterValues, ads.include());
                            if (ads.exclude().length > 0)
                            {
                                filterValues.add("exclude=" + Arrays.toString(ads.exclude()));
                            }
                        }
                        throw new IllegalArgumentException(String.format(
                                "No datasets in playbook '%s' matched @AiDataSet filter %s. Available dataset IDs: %s",
                                playbookPath, filterValues, availableIds));
                    }
                }

                final String globalTestIdFilter = Neodymium.configuration().getTestIdFilter();
                final Pattern globalTestIdPattern = StringUtils.isNotBlank(globalTestIdFilter)
                        ? Pattern.compile(globalTestIdFilter)
                        : null;

                int dsIndex = 1;
                for (final Map<String, SessionData.DataEntry> ds : allDataSets)
                {
                    String dsId = getDataSetId(ds);
                    final String indexStr = String.valueOf(dsIndex);
                    if (dsId == null)
                    {
                        dsId = indexStr;
                    }
                    final boolean legacyMatch = (legacyDsIdFilter == null) || legacyDsIdFilter.equalsIgnoreCase(dsId) || legacyDsIdFilter.equalsIgnoreCase(indexStr);
                    final boolean globalMatch = (globalTestIdPattern == null) || globalTestIdPattern.matcher(dsId).find() || globalTestIdPattern.matcher(indexStr).find();
                    final boolean includesDataSet = shouldIncludeDataSet(dsId, datasetFilters) || shouldIncludeDataSet(indexStr, datasetFilters);
                    if (legacyMatch && globalMatch && includesDataSet)
                    {
                        filteredDataSets.add(ds);
                    }
                    dsIndex++;
                }
            }

            // Create template invocation context for Cartesian product of browsers, playbooks, datasets, execution modes, judge variations, and linter variations
            for (final BrowserMethodData browser : browsers)
            {
                for (final ExecutionMode mode : modes)
                {
                    for (final Boolean judgeEnabled : judgeVariants)
                    {
                        for (final Boolean linterEnabled : linterVariants)
                        {
                            for (final Boolean outcomeEnabled : outcomeVariants)
                            {
                                for (final Map<String, SessionData.DataEntry> dataset : filteredDataSets)
                                {
                                    final String dsId = getDataSetId(dataset);
                                    invocationContexts.add(new TestTemplateInvocationContext()
                                    {
                                        @Override
                                        public String getDisplayName(final int invocationIndex)
                                        {
                                            final String name = playbookPath.substring(playbookPath.lastIndexOf('/') + 1);
                                            final String datasetLabel = dsId != null ? dsId : "default";
                                            final String browserLabel = browser != null ? " :: Browser " + browser.getBrowserTag() : "";
                                            final String judgeLabel = judgeEnabled != null ? (judgeEnabled ? " [Judge: ON]" : " [Judge: OFF]") : "";
                                            final String linterLabel = linterEnabled != null ? (linterEnabled ? " [Linter: ON]" : " [Linter: OFF]") : "";
                                            final String outcomeLabel = outcomeEnabled != null ? (outcomeEnabled ? " [Outcome: ON]" : " [Outcome: OFF]") : "";
                                            return String.format("[%d] playbook=%s, dataset=%s, mode=%s%s%s%s%s", invocationIndex, name, datasetLabel, mode, judgeLabel, linterLabel, outcomeLabel, browserLabel);
                                        }

                                        @Override
                                        public List<Extension> getAdditionalExtensions()
                                        {
                                            Neodymium.clearThreadContext();
                                            final List<Extension> extensions = new ArrayList<>();
                                            if (browser != null)
                                            {
                                                extensions.add(new BrowserExecutionCallback(browser, method.getName()));
                                            }
                                            extensions.add(new AiInvocationExtension(playbookPath, dataset, mode, dsId, browser, judgeEnabled, linterEnabled, linterFailOnFindings, linterPostFlight, outcomeEnabled, outcomeFailOnError, visualThreshold, NeodymiumAiRunner.this.configurationSupplier));
                                            return extensions;
                                        }
                                    });
                                }
                            }
                        }
                    }
                }
            }
        }

        return invocationContexts.stream();
    }

    private String getDataSetId(final Map<String, SessionData.DataEntry> dataSet)
    {
        for (final String key : new String[]{"testId", "testid", "id", "testID"})
        {
            if (dataSet.containsKey(key))
            {
                final Object val = dataSet.get(key).value();
                if (val != null)
                {
                    return String.valueOf(val);
                }
            }
        }
        return null;
    }

    private boolean shouldIncludeDataSet(final String dsId, final List<AiDataSet> filters)
    {
        if (filters.isEmpty())
        {
            return true;
        }

        boolean included = false;
        boolean hasInclusions = false;

        for (final AiDataSet filter : filters)
        {
            final List<String> includesList = new ArrayList<>();
            Collections.addAll(includesList, filter.value());
            Collections.addAll(includesList, filter.include());

            if (!includesList.isEmpty())
            {
                hasInclusions = true;
                if (matchesAny(dsId, includesList))
                {
                    included = true;
                }
            }

            if (filter.exclude().length > 0 && matchesAny(dsId, Arrays.asList(filter.exclude())))
            {
                return false;
            }
        }

        return hasInclusions ? included : true;
    }

    private boolean matchesAny(final String val, final List<String> patterns)
    {
        if (val == null)
        {
            return false;
        }
        for (final String pattern : patterns)
        {
            if (val.equals(pattern))
            {
                return true;
            }
            try
            {
                if (val.matches(pattern))
                {
                    return true;
                }
            }
            catch (final Exception e)
            {
                // Fall back to literal check on error
            }
        }
        return false;
    }

    private static class AiInvocationExtension implements BeforeEachCallback, AfterEachCallback, ParameterResolver, InvocationInterceptor
    {
        private final String playbookPath;
        private final Map<String, SessionData.DataEntry> dataset;
        private final ExecutionMode mode;
        private ExecutionMode effectiveMode;
        private final String datasetId;
        private final BrowserMethodData browser;
        private final Boolean judgeEnabled;
        private final Boolean linterEnabled;
        private final Boolean linterFailOnFindings;
        private final Boolean linterPostFlight;
        private final Boolean outcomeEnabled;
        private final Boolean outcomeFailOnError;
        private final Double visualThreshold;
        private final Supplier<AiConfiguration> configurationSupplier;
        private AiSession session;
        private String recordingPath;
        private PlaybookResourceManager resourceManager;
        private boolean sessionFinishedHandled = false;

        public AiInvocationExtension(
            final String playbookPath,
            final Map<String, SessionData.DataEntry> dataset,
            final ExecutionMode mode,
            final String datasetId,
            final BrowserMethodData browser,
            final Boolean judgeEnabled,
            final Boolean linterEnabled,
            final Boolean linterFailOnFindings,
            final Boolean linterPostFlight,
            final Boolean outcomeEnabled,
            final Boolean outcomeFailOnError,
            final Double visualThreshold,
            final Supplier<AiConfiguration> configurationSupplier
        )
        {
            this.playbookPath = playbookPath;
            this.dataset = dataset;
            this.mode = mode;
            this.effectiveMode = mode;
            this.datasetId = datasetId;
            this.browser = browser;
            this.judgeEnabled = judgeEnabled;
            this.linterEnabled = linterEnabled;
            this.linterFailOnFindings = linterFailOnFindings;
            this.linterPostFlight = linterPostFlight;
            this.outcomeEnabled = outcomeEnabled;
            this.outcomeFailOnError = outcomeFailOnError;
            this.visualThreshold = visualThreshold;
            this.configurationSupplier = Objects.requireNonNull(configurationSupplier, "configurationSupplier must not be null");
        }

        @Override
        public void beforeEach(final ExtensionContext context) throws Exception
        {
            try
            {
                executeBeforeEach(context);
            }
            catch (final Throwable t)
            {
                handleEarlyFailure(context, t);
                if (t instanceof Exception e)
                {
                    throw e;
                }
                else if (t instanceof Error err)
                {
                    throw err;
                }
                else
                {
                    throw new RuntimeException(t);
                }
            }
        }

        private void executeBeforeEach(final ExtensionContext context) throws Exception
        {
            // Set test name dynamically in the Neodymium context
            if (context.getRequiredTestMethod() != null && context.getRequiredTestClass() != null)
            {
                final String testName = context.getRequiredTestClass().getSimpleName() + "." + context.getRequiredTestMethod().getName();
                Neodymium.setTestName(testName);
                com.xceptance.neodymium.util.Neodymium.setTestName(testName);
            }

            if (this.browser != null)
            {
                Neodymium.setBrowserProfileName(this.browser.getBrowserTag());
            }

            syncWebDriverWithSelenide();

            // Resolve declarative AI provider override or preserve global system property
            final Method testMethod = context.getTestMethod().orElse(null);
            final Class<?> targetClass = context.getTestClass().orElse(null);
            final AiProvider aiProvider = findAiProviderAnnotation(testMethod, targetClass);
            if (aiProvider != null && !aiProvider.value().isBlank())
            {
                Neodymium.getData().put("neodymium.ai.global.provider", aiProvider.value().trim());
            }
            else
            {
                final String sysPropProvider = System.getProperty("neodymium.ai.global.provider");
                if (sysPropProvider != null && !sysPropProvider.isBlank())
                {
                    Neodymium.getData().put("neodymium.ai.global.provider", sysPropProvider.trim());
                }
            }

            // Copy playbook dataset variables to Neodymium.getData() for thread-local overrides
            if (dataset != null)
            {
                dataset.forEach((key, entry) -> {
                    if (entry != null && entry.value() != null)
                    {
                        Neodymium.getData().put(key, String.valueOf(entry.value()));
                    }
                });
            }

            if (this.judgeEnabled != null)
            {
                Neodymium.getData().put("neodymium.ai.judge.enabled", String.valueOf(this.judgeEnabled));
                com.xceptance.neodymium.util.Neodymium.getData().put("neodymium.ai.judge.enabled", String.valueOf(this.judgeEnabled));
            }

            if (this.linterEnabled != null)
            {
                Neodymium.getData().put("neodymium.ai.linter.enabled", String.valueOf(this.linterEnabled));
                com.xceptance.neodymium.util.Neodymium.getData().put("neodymium.ai.linter.enabled", String.valueOf(this.linterEnabled));
            }

            if (this.linterFailOnFindings != null)
            {
                Neodymium.getData().put("neodymium.ai.linter.failOnFindings", String.valueOf(this.linterFailOnFindings));
            }

            if (this.linterPostFlight != null)
            {
                Neodymium.getData().put("neodymium.ai.linter.postFlight.enabled", String.valueOf(this.linterPostFlight));
            }

            if (this.outcomeEnabled != null)
            {
                Neodymium.getData().put("neodymium.ai.semanticVerification.enabled", String.valueOf(this.outcomeEnabled));
            }

            if (this.outcomeFailOnError != null)
            {
                Neodymium.getData().put("neodymium.ai.semanticVerification.failOnError", String.valueOf(this.outcomeFailOnError));
            }

            if (this.visualThreshold != null)
            {
                Neodymium.getData().put("neodymium.ai.ssim.minScore", String.valueOf(this.visualThreshold));
                com.xceptance.neodymium.util.Neodymium.getData().put("neodymium.ai.ssim.minScore", String.valueOf(this.visualThreshold));
            }

            final SessionData sessionData = new SessionData(this.dataset != null ? new HashMap<>(this.dataset) : new HashMap<>());
            
            final LlmRegistry registry = new LlmRegistry();
            final AiConfiguration config = this.configurationSupplier.get();
            LlmRegistry.bootstrap(registry, config, this.mode);

            final ExecutionEventBus eventBus = new ExecutionEventBus();
            final SelenideTargetExecutor executor = new SelenideTargetExecutor();

            this.session = AiSession.mock(this.mode, sessionData, registry, eventBus, executor);
            if (this.judgeEnabled != null)
            {
                this.session.data().putDynamic("neodymium.ai.judge.enabled", String.valueOf(this.judgeEnabled), false);
            }
            if (this.linterEnabled != null)
            {
                this.session.data().putDynamic("neodymium.ai.linter.enabled", String.valueOf(this.linterEnabled), false);
            }
            if (this.linterFailOnFindings != null)
            {
                this.session.data().putDynamic("neodymium.ai.linter.failOnFindings", String.valueOf(this.linterFailOnFindings), false);
            }
            if (this.linterPostFlight != null)
            {
                this.session.data().putDynamic("neodymium.ai.linter.postFlight.enabled", String.valueOf(this.linterPostFlight), false);
            }
            if (this.outcomeEnabled != null)
            {
                this.session.data().putDynamic("neodymium.ai.semanticVerification.enabled", String.valueOf(this.outcomeEnabled), false);
            }
            if (this.outcomeFailOnError != null)
            {
                this.session.data().putDynamic("neodymium.ai.semanticVerification.failOnError", String.valueOf(this.outcomeFailOnError), false);
            }
            if (this.visualThreshold != null)
            {
                this.session.data().putDynamic("neodymium.ai.ssim.minScore", String.valueOf(this.visualThreshold), false);
            }
            final ExecutionContext executionContext = this.session.getExecutionContext();
            if (this.linterFailOnFindings != null)
            {
                executionContext.getTransientData().put("neodymium.ai.linter.failOnFindings", this.linterFailOnFindings);
            }
            if (this.linterPostFlight != null)
            {
                executionContext.getTransientData().put("neodymium.ai.linter.postFlight.enabled", this.linterPostFlight);
            }
            if (this.outcomeFailOnError != null)
            {
                executionContext.getTransientData().put("neodymium.ai.semanticVerification.failOnError", this.outcomeFailOnError);
            }
            executor.setExecutionContext(executionContext);

            final boolean isInteractive = config.isInteractive();
            final boolean isManagerActive = config.isManagerActive();
            final boolean isConsoleExecutionLogsEnabled = config.isConsoleExecutionLogsEnabled();
            InteractiveConsoleEngine activeConsoleEngine = null;
            InteractiveConsoleListener activeInteractiveListener = null;

            if (isInteractive || isManagerActive || isConsoleExecutionLogsEnabled)
            {
                final String explicitRunId = InteractiveConsoleEngine.resolveExplicitRunFolder(
                    key -> config.getProperty(key, "")
                );
                final String runId = explicitRunId != null ? explicitRunId : InteractiveConsoleEngine.getRunFolder();
                final InteractiveConsoleEngine consoleEngine = new InteractiveConsoleEngine(runId);
                activeConsoleEngine = consoleEngine;
                final ExtensionContext rootContext = context.getRoot();
                if (rootContext != null)
                {
                    final ExtensionContext.Store rootStore = rootContext.getStore(
                        ExtensionContext.Namespace.create(NeodymiumAiRunner.class, "JUnitRunLifecycle", runId));
                    if (rootStore != null)
                    {
                        InteractiveConsoleEngine.markRunActive(runId, consoleEngine);
                        synchronized (NeodymiumAiRunner.class)
                        {
                            if (rootStore.get(runId) == null)
                            {
                                rootStore.put(runId, new JUnitRunLifecycleResource(runId));
                            }
                        }
                    }
                }

                if (isInteractive && !isManagerActive)
                {
                    try
                    {
                        final InteractiveConsoleServer consoleServer = new InteractiveConsoleServer(consoleEngine);
                        executionContext.getTransientData().put("interactiveConsoleServer", consoleServer);
                        consoleServer.openBrowser();
                    }
                    catch (final Exception e)
                    {
                        org.slf4j.LoggerFactory.getLogger(NeodymiumAiRunner.class).error("Failed to start standalone InteractiveConsoleServer", e);
                    }
                }

                final InteractiveConsoleListener interactiveListener = new InteractiveConsoleListener(consoleEngine, this.session, isInteractive);
                activeInteractiveListener = interactiveListener;
                eventBus.registerListener(interactiveListener);
            }

            final Class<?> testClass = context.getRequiredTestClass();
            final Method method = context.getRequiredTestMethod();
            final String browserProfile = Neodymium.getBrowserProfileName();
            final PlaybookParser parser = new YamlPlaybookParser();
            final PlaybookResourceManager manager = new HybridResourceManager(new ClasspathResourceManager());
            this.resourceManager = manager;

            final VideoRecordingConfigurations videoConfig = FilmTestExecution.getContextVideo();
            final boolean browserRunnerFilming = this.browser != null && videoConfig.filmAutomatically();
            if (videoConfig.enableFilming())
            {
                if (!VideoWriter.isFfmpegAvailable(videoConfig))
                {
                    if (videoConfig.failOnMissingFfmpeg() && !browserRunnerFilming)
                    {
                        final String recordingID = (testClass != null ? testClass.getSimpleName() + "_" : "") + UUID.randomUUID();
                        executionContext.getTransientData().put("recordingID", recordingID);
                        FilmTestExecution.startVideoRecording(recordingID);
                    }
                    else
                    {
                        VideoWriter.logMissingFfmpegWarningOnce(videoConfig);
                        final String baseWarning = VideoWriter.buildMissingFfmpegWarningMessage(videoConfig);
                        if (baseWarning != null)
                        {
                            final String reportWarning = FilmTestExecution.getContextGif().enableFilming()
                                ? baseWarning + " Animated GIF fallback recording remains active."
                                : baseWarning;
                            addExecutionWarning(executionContext, reportWarning);
                        }
                    }
                }
                else if (!browserRunnerFilming)
                {
                    final String recordingID = (testClass != null ? testClass.getSimpleName() + "_" : "") + UUID.randomUUID();
                    executionContext.getTransientData().put("recordingID", recordingID);
                    FilmTestExecution.startVideoRecording(recordingID);
                }
            }

            if (testClass != null)
            {
                executionContext.getTransientData().put("testClass", testClass.getName());
            }
            if (method != null)
            {
                executionContext.getTransientData().put("testMethod", method.getName());
            }
            final Set<String> tags = context.getTags();
            if (tags != null && !tags.isEmpty())
            {
                final List<String> sortedTags = new ArrayList<>(tags);
                Collections.sort(sortedTags);
                executionContext.getTransientData().put("testTags", sortedTags);
            }
            if (playbookPath != null)
            {
                executionContext.getTransientData().put("playbookFile", playbookPath);
            }
            if (this.datasetId != null)
            {
                executionContext.getTransientData().put(ExecutionContext.KEY_ACTIVE_DATASET_LABEL, this.datasetId);
            }
            if (browserProfile != null && !browserProfile.isEmpty())
            {
                executionContext.getTransientData().put("browser", browserProfile);
            }
            else
            {
                final String browserName = Neodymium.getBrowserName();
                if (browserName != null && !browserName.isEmpty())
                {
                    executionContext.getTransientData().put("browser", browserName);
                }
            }

            final AiContext methodContextAnnot = method != null ? method.getAnnotation(AiContext.class) : null;
            final AiContext classContextAnnot = testClass != null ? testClass.getAnnotation(AiContext.class) : null;

            int resolvedInputBudget = -1;
            int resolvedOutputBudget = -1;

            if (methodContextAnnot != null && methodContextAnnot.tokenBudgetInput() > 0)
            {
                resolvedInputBudget = methodContextAnnot.tokenBudgetInput();
            }
            else if (classContextAnnot != null && classContextAnnot.tokenBudgetInput() > 0)
            {
                resolvedInputBudget = classContextAnnot.tokenBudgetInput();
            }

            if (methodContextAnnot != null && methodContextAnnot.tokenBudgetOutput() > 0)
            {
                resolvedOutputBudget = methodContextAnnot.tokenBudgetOutput();
            }
            else if (classContextAnnot != null && classContextAnnot.tokenBudgetOutput() > 0)
            {
                resolvedOutputBudget = classContextAnnot.tokenBudgetOutput();
            }

            if (resolvedInputBudget > 0)
            {
                Neodymium.getData().put("neodymium.ai.tokenBudget.input", String.valueOf(resolvedInputBudget));
                executionContext.getTransientData().put(ExecutionContext.KEY_TOKEN_BUDGET_INPUT, resolvedInputBudget);
            }
            if (resolvedOutputBudget > 0)
            {
                Neodymium.getData().put("neodymium.ai.tokenBudget.output", String.valueOf(resolvedOutputBudget));
                executionContext.getTransientData().put(ExecutionContext.KEY_TOKEN_BUDGET_OUTPUT, resolvedOutputBudget);
            }

            String recMethod = null;
            String recFileName = null;
            String recDir = null;
            final AiPlaybook methodPb = method.getAnnotation(AiPlaybook.class);
            final AiPlaybook classPb = testClass != null ? testClass.getAnnotation(AiPlaybook.class) : null;
            final String effectivePb = (methodPb != null && !methodPb.value().isEmpty())
                ? methodPb.value()
                : (classPb != null ? classPb.value() : null);
            final boolean isProgrammatic = AiPlaybook.PROGRAMMATIC.equalsIgnoreCase(effectivePb)
                || AiPlaybook.PROGRAMMATIC.equalsIgnoreCase(this.playbookPath)
                || (this.playbookPath != null && this.playbookPath.startsWith("playbooks/integration/programmatic/"));
            if (methodPb != null && !methodPb.recordingMethod().isEmpty())
            {
                recMethod = methodPb.recordingMethod();
            }
            else if (classPb != null && !classPb.recordingMethod().isEmpty())
            {
                recMethod = classPb.recordingMethod();
            }
            if (methodPb != null && !methodPb.recordingFileName().isEmpty())
            {
                recFileName = methodPb.recordingFileName();
            }
            else if (methodPb != null && !methodPb.name().isEmpty())
            {
                recFileName = methodPb.name();
            }
            else if (classPb != null && !classPb.recordingFileName().isEmpty())
            {
                recFileName = classPb.recordingFileName();
            }
            else if (classPb != null && !classPb.name().isEmpty())
            {
                recFileName = classPb.name();
            }

            if (methodPb != null && !methodPb.recordingDirectory().isEmpty())
            {
                recDir = methodPb.recordingDirectory();
            }
            else if (classPb != null && !classPb.recordingDirectory().isEmpty())
            {
                recDir = classPb.recordingDirectory();
            }

            String resolvedPlaybookPath = playbookPath;
            if (this.mode == ExecutionMode.AUTO || this.mode.isReplay())
            {
                // Replay or AUTO modes: try candidate paths using recordingMethod / recordingFileName, then method defaults
                final List<String> candidatePaths = new ArrayList<>();
                candidatePaths.add(computeRecordingPath(playbookPath, testClass, method, this.datasetId, browserProfile, recMethod, recFileName, recDir));
                candidatePaths.add(computeRecordingPath(playbookPath, testClass, method, this.datasetId, null, recMethod, recFileName, recDir));
                candidatePaths.add(computeRecordingPath(playbookPath, testClass, null, this.datasetId, browserProfile, null, recFileName, recDir));
                candidatePaths.add(computeRecordingPath(playbookPath, testClass, null, this.datasetId, null, null, recFileName, recDir));
                candidatePaths.add(computeLegacyRecordingPath(playbookPath, this.datasetId));

                String companionJsonPath = null;
                for (final String candidate : candidatePaths)
                {
                    if (candidate == null || candidate.isEmpty())
                    {
                        continue;
                    }
                    try (final java.io.InputStream in = manager.read(candidate))
                    {
                        if (in != null)
                        {
                            companionJsonPath = candidate;
                            break;
                        }
                    }
                    catch (final Exception ignored)
                    {
                    }
                }

                if (companionJsonPath != null)
                {
                    String companionYamlPath = (playbookPath != null && !playbookPath.isEmpty()) ? playbookPath : resolvedPlaybookPath;
                    if (companionYamlPath != null && companionYamlPath.endsWith(".json"))
                    {
                        final String fallbackYamlPath = companionYamlPath.substring(0, companionYamlPath.length() - 5) + ".yaml";
                        try (final InputStream in = manager.read(fallbackYamlPath))
                        {
                            if (in != null)
                            {
                                companionYamlPath = fallbackYamlPath;
                            }
                        }
                        catch (final Exception ignored)
                        {
                        }
                    }

                    final String freshYamlHash = computeResourceSha256(manager, companionYamlPath);
                    final String recordedHash = readRecordingSourceYamlHash(manager, companionJsonPath);

                    if (freshYamlHash != null && recordedHash != null && !freshYamlHash.equalsIgnoreCase(recordedHash))
                    {
                        if (this.mode == ExecutionMode.REPLAY_STRICT)
                        {
                            final String msg = String.format(
                                "Replay mode '%s' failed for test '%s.%s': Source YAML '%s' (SHA-256: %s...) has been modified since recording '%s' (SHA-256: %s...) was generated.",
                                this.mode,
                                testClass != null ? testClass.getSimpleName() : "UnknownClass",
                                method != null ? method.getName() : "unknownMethod",
                                companionYamlPath,
                                freshYamlHash.substring(0, Math.min(8, freshYamlHash.length())),
                                companionJsonPath,
                                recordedHash.substring(0, Math.min(8, recordedHash.length()))
                            );
                            LOGGER.error("❌ {}", msg);
                            throw new IllegalStateException(msg);
                        }
                        else
                        {
                            final String warning = String.format(
                                "⚠️ Stale companion recording '%s' (SHA-256: %s...) discarded: source YAML '%s' was modified (SHA-256: %s...). Executing in live LLM_RECORDING mode to regenerate recording.",
                                companionJsonPath,
                                recordedHash.substring(0, Math.min(8, recordedHash.length())),
                                companionYamlPath,
                                freshYamlHash.substring(0, Math.min(8, freshYamlHash.length()))
                            );
                            LOGGER.warn(warning);
                            addExecutionWarning(executionContext, warning);
                            executionContext.getTransientData().put(ExecutionContext.KEY_YAML_MISMATCH_WARNING, warning);
                            companionJsonPath = null;
                        }
                    }
                }

                if (this.mode == ExecutionMode.AUTO)
                {
                    if (companionJsonPath != null)
                    {
                        this.effectiveMode = ExecutionMode.REPLAY_WITH_HEALING;
                        resolvedPlaybookPath = companionJsonPath;
                        executionContext.getTransientData().put("playbookRecordingFile", companionJsonPath);
                        LOGGER.info(
                            "AUTO mode: Found recorded companion JSON at '{}'. Executing in REPLAY_WITH_HEALING mode.", companionJsonPath);
                    }
                    else
                    {
                        this.effectiveMode = ExecutionMode.LLM_RECORDING;
                        LOGGER.info(
                            "AUTO mode: No valid recorded companion JSON found for '{}.{}'. Falling back to live LLM_RECORDING mode.",
                            testClass != null ? testClass.getSimpleName() : "UnknownClass",
                            method != null ? method.getName() : "unknownMethod"
                        );
                    }
                    this.session.setExecutionMode(this.effectiveMode);
                }
                else
                {
                    if (companionJsonPath != null)
                    {
                        executionContext.getTransientData().put("playbookRecordingFile", companionJsonPath);
                        resolvedPlaybookPath = companionJsonPath;
                    }
                    else if (this.mode == ExecutionMode.REPLAY_WITH_HEALING)
                    {
                        this.effectiveMode = ExecutionMode.LLM_RECORDING;
                        this.session.setExecutionMode(this.effectiveMode);
                        LOGGER.info(
                            "REPLAY_WITH_HEALING mode: Discarded stale recording for '{}.{}'. Falling back to live LLM_RECORDING mode to record fresh execution.",
                            testClass != null ? testClass.getSimpleName() : "UnknownClass",
                            method != null ? method.getName() : "unknownMethod"
                        );
                    }
                    else
                    {
                        final String msg = String.format(
                            "Replay mode '%s' failed for test '%s.%s': No recorded companion JSON file found. Candidate paths searched:\n  - %s\n"
                            + "Please run the live recording test first to generate the recording.",
                            this.mode,
                            testClass != null ? testClass.getSimpleName() : "UnknownClass",
                            method != null ? method.getName() : "unknownMethod",
                            String.join("\n  - ", candidatePaths.stream().filter(p -> p != null && !p.isEmpty()).distinct().toList())
                        );
                        LOGGER.error("❌ {}", msg);
                        throw new FileNotFoundException(msg);
                    }
                }
            }
            if (this.effectiveMode.isLive())
            {
                // Live/recording modes: automatically prefer companion YAML file if present (so we start from original instructions)
                String companionYamlPath = playbookPath;
                if (companionYamlPath.endsWith(".json"))
                {
                    companionYamlPath = companionYamlPath.substring(0, companionYamlPath.length() - 5) + ".yaml";
                    boolean found = false;
                    try (final java.io.InputStream in = manager.read(companionYamlPath))
                    {
                        if (in != null)
                        {
                            resolvedPlaybookPath = companionYamlPath;
                            found = true;
                        }
                    }
                    catch (final Exception e)
                    {
                        // Fall back to .yml
                    }
                    if (!found)
                    {
                        companionYamlPath = playbookPath.substring(0, playbookPath.length() - 5) + ".yml";
                        try (final java.io.InputStream in = manager.read(companionYamlPath))
                        {
                            if (in != null)
                            {
                                resolvedPlaybookPath = companionYamlPath;
                            }
                        }
                        catch (final Exception e)
                        {
                            // Fall back to original path
                        }
                    }
                }
            }

            Playbook playbook;
            if (isProgrammatic && !this.effectiveMode.isReplay())
            {
                final String dataFilePath = resolveDataFilePath(testClass, method, manager);
                if (dataFilePath != null)
                {
                    final Playbook dataPlaybook = parser.parse(dataFilePath, manager, true);
                    playbook = new Playbook(Collections.emptyList(), dataPlaybook.getDataSets(), dataPlaybook.getPromptAddons(), dataPlaybook.getDescription());
                }
                else
                {
                    playbook = Playbook.builder().build();
                }
            }
            else
            {
                playbook = parser.parse(resolvedPlaybookPath, manager);
            }

            final String companionYamlPath = (playbookPath != null && !playbookPath.isEmpty()) ? playbookPath : resolvedPlaybookPath;
            String yamlHash = null;
            if (this.effectiveMode.isReplay() && !isProgrammatic)
            {
                if (resolvedPlaybookPath != null && resolvedPlaybookPath.endsWith(".json")
                    && companionYamlPath != null && !companionYamlPath.endsWith(".json")
                    && !companionYamlPath.equals(resolvedPlaybookPath)
                    && YamlPlaybookParser.hasMissingSourcePath(playbook.getAllSteps()))
                {
                    try
                    {
                        final Playbook companionYamlPlaybook = parser.parse(companionYamlPath, manager);
                        if (companionYamlPlaybook != null)
                        {
                            YamlPlaybookParser.backfillMissingSourcePaths(playbook.getAllSteps(), companionYamlPlaybook.getAllSteps());
                        }
                    }
                    catch (final Exception e)
                    {
                        LOGGER.debug("Skipping sourcePath backfill from companion YAML '{}': {}", companionYamlPath, e.getMessage());
                    }
                }
                yamlHash = computeResourceSha256(manager, companionYamlPath);
                if (yamlHash == null && companionYamlPath.endsWith(".json"))
                {
                    final String fallbackYamlPath = companionYamlPath.substring(0, companionYamlPath.length() - 5) + ".yaml";
                    yamlHash = computeResourceSha256(manager, fallbackYamlPath);
                }
            }

            final List<PlaybookStep> beforeSteps = new ArrayList<>(playbook.getBeforeSteps());
            final List<PlaybookStep> playbookSteps = new ArrayList<>(playbook.getSteps());
            final List<PlaybookStep> afterSteps = new ArrayList<>(playbook.getAfterSteps());
            final List<PlaybookStep> allSteps = new ArrayList<>(playbook.getAllSteps());

            if (resolvedPlaybookPath != null)
            {
                executionContext.getTransientData().put("playbookFile", resolvedPlaybookPath);
            }

            String playbookYamlContent = readResourceContent(manager, companionYamlPath);
            if (playbookYamlContent == null && companionYamlPath != null && companionYamlPath.endsWith(".json"))
            {
                final String fallbackYamlPath = companionYamlPath.substring(0, companionYamlPath.length() - 5) + ".yaml";
                playbookYamlContent = readResourceContent(manager, fallbackYamlPath);
                if (playbookYamlContent == null)
                {
                    final String fallbackYmlPath = companionYamlPath.substring(0, companionYamlPath.length() - 5) + ".yml";
                    playbookYamlContent = readResourceContent(manager, fallbackYmlPath);
                }
            }
            if (playbookYamlContent == null && resolvedPlaybookPath != null)
            {
                playbookYamlContent = readResourceContent(manager, resolvedPlaybookPath);
            }
            if (playbookYamlContent != null && !playbookYamlContent.isEmpty())
            {
                executionContext.getTransientData().put("playbookContent", playbookYamlContent);
            }

            if (this.effectiveMode.isRecording() && !allSteps.isEmpty())
            {
                final String freshYamlHash = computeResourceSha256(manager, companionYamlPath);
                if (freshYamlHash != null)
                {
                    for (final PlaybookStep step : allSteps)
                    {
                        step.setSourceYamlHash(freshYamlHash);
                    }
                }
            }

            if (yamlHash != null && !allSteps.isEmpty())
            {
                String recordedHash = null;
                for (final PlaybookStep step : allSteps)
                {
                    if (step.getSourceYamlHash() != null && !step.getSourceYamlHash().isEmpty())
                    {
                        recordedHash = step.getSourceYamlHash();
                        break;
                    }
                }
                if (recordedHash != null && !recordedHash.equalsIgnoreCase(yamlHash))
                {
                    final String warning = String.format(
                        "Source YAML file '%s' (SHA-256: %s...) has been modified since recording '%s' (SHA-256: %s...) was generated.",
                        companionYamlPath,
                        yamlHash.substring(0, Math.min(8, yamlHash.length())),
                        resolvedPlaybookPath,
                        recordedHash.substring(0, Math.min(8, recordedHash.length()))
                    );
                    LOGGER.warn("⚠️ [YAML Coherence Mismatch] {}", warning);
                    executionContext.getTransientData().put(ExecutionContext.KEY_YAML_MISMATCH_WARNING, warning);
                    addExecutionWarning(executionContext, warning);
                }
            }

            final List<PlaybookStep> beforeFlat = new ArrayList<>();
            flattenSteps(beforeSteps, beforeFlat);
            final List<PlaybookStep> afterFlat = new ArrayList<>();
            flattenSteps(afterSteps, afterFlat);

            executionContext.getTransientData().put("playbook.beforeSteps", beforeFlat);
            // The executed-step history starts empty and grows chronologically as phases run. The one exception is
            // programmatic replay: AiSession.execute() derives its replay cursor from this list, so it must hold the
            // recorded steps, otherwise recorded statuses and tool calls are never applied to the live execute() calls.
            final List<PlaybookStep> initialExecutedSteps = new ArrayList<>();
            if (isProgrammatic && this.effectiveMode.isReplay())
            {
                initialExecutedSteps.addAll(playbookSteps);
            }
            executionContext.getTransientData().put("playbook.steps", initialExecutedSteps);
            executionContext.getTransientData().put("playbook.afterSteps", afterFlat);

            executionContext.getTransientData().put("playbook.flatSteps", new ArrayList<PlaybookStep>());
            executionContext.getTransientData().put("playbook.beforeStepsToRun", new ArrayList<>(beforeSteps));
            executionContext.getTransientData().put("playbook.afterStepsToRun", new ArrayList<>(afterSteps));

            if (playbook.getPromptAddons() != null)
            {
                executionContext.getTransientData().put("playbook.promptAddons", playbook.getPromptAddons());
            }

            // Resolve variation tags (dataset tags or playbook root tags + CLI overrides)
            Map<String, List<String>> variationTags = Collections.emptyMap();
            final Map<String, List<String>> rootTags = playbook.getTags() != null ? playbook.getTags() : Collections.emptyMap();
            if (this.dataset != null)
            {
                final SessionData.DataEntry tagEntry = this.dataset.get("tags") != null ? this.dataset.get("tags") : this.dataset.get("_tags");
                if (tagEntry != null && tagEntry.value() instanceof Map<?, ?> map)
                {
                    variationTags = TagUtils.resolveTags(rootTags, map);
                }
            }
            if (variationTags.isEmpty())
            {
                variationTags = TagUtils.resolveTags(rootTags, null);
            }
            if (!variationTags.isEmpty())
            {
                executionContext.getTransientData().put("variationTags", variationTags);
            }

            executionContext.getTransientData().put("playbook.resolvedPath", resolvedPlaybookPath);
            executionContext.getTransientData().put(ExecutionContext.KEY_ACTIVE_MODEL, Neodymium.aiConfiguration().aiModel());
            executionContext.getTransientData().put(ExecutionContext.KEY_RESOURCE_MANAGER, manager);
            executionContext.getTransientData().put(ExecutionContext.KEY_PLAYBOOK_PARSER, parser);
            executionContext.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, this.effectiveMode);
            executionContext.getTransientData().put(ExecutionContext.KEY_CONFIGURED_EXECUTION_MODE, this.mode);
            executionContext.getTransientData().put(ExecutionContext.KEY_ACTIVE_DATASET_LABEL, this.datasetId != null ? this.datasetId : "default");
            executionContext.getTransientData().put(ExecutionContext.KEY_CURRENT_CONTEXT_LEVEL, org.neodymium.ai.model.ContextLevel.MINIMAL);
            executionContext.getTransientData().put(ExecutionContext.KEY_TOTAL_LLM_CALLS, 0);
            executionContext.getTransientData().put(ExecutionContext.KEY_TOTAL_REPLAYS, 0);
            executionContext.getTransientData().put("junit.testInstance", context.getRequiredTestInstance());

            if (isProgrammatic)
            {
                executionContext.getTransientData().put(AiPlaybook.PROGRAMMATIC, true);
                executionContext.getTransientData().put("playbook.programmatic", true);
            }

            this.recordingPath = computeRecordingPath(playbookPath, testClass, method, this.datasetId, browserProfile, recMethod, recFileName, recDir);
            if (this.recordingPath != null)
            {
                // FORCE_RECORDING wipes out any pre-existing recording upfront so failure never leaves stale traces
                if (this.effectiveMode == ExecutionMode.FORCE_RECORDING)
                {
                    try
                    {
                        manager.delete(this.recordingPath);
                    }
                    catch (final Exception ignored)
                    {
                    }
                }
                // LLM_ONLY and LINTER_ONLY must never write a recording (see ExecutionMode#persistsRecording)
                if (this.effectiveMode.persistsRecording())
                {
                    final PlaybookRecorder recorder = new PlaybookRecorder(manager, this.recordingPath, allSteps, this.effectiveMode);
                    eventBus.registerListener(recorder);
                }
            }

            if (!isProgrammatic)
            {
                executionContext.getTransientData().put("playbook.mainSteps", new ArrayList<>(playbookSteps));
                executionContext.getTransientData().put("playbook.mainStepsToRun", new ArrayList<>(playbookSteps));
            }
            executionContext.getTransientData().put(ExecutionContext.KEY_MANAGED_LIFECYCLE, Boolean.TRUE);
            executionContext.getTransientData().put(ExecutionContext.KEY_MANAGED_START_TIME, System.currentTimeMillis());

            final ExtensionContext.Store store = context.getStore(ExtensionContext.Namespace.create(context.getRequiredTestInstance()));
            store.put(AiSession.class, this.session);
            store.put(ExecutionContext.class, executionContext);

            if (isManagerActive && activeConsoleEngine != null)
            {
                final String initialStateJson = InteractiveStateBuilder.buildStateJson(
                    this.session,
                    executionContext,
                    activeConsoleEngine.getRunId(),
                    0,
                    "running",
                    null,
                    activeInteractiveListener != null ? activeInteractiveListener.getReport() : null
                );
                activeConsoleEngine.pushState(initialStateJson);
            }
        }

        @Override
        public void interceptBeforeEachMethod(
            final Invocation<Void> invocation,
            final ReflectiveInvocationContext<Method> invocationContext,
            final ExtensionContext extensionContext
        ) throws Throwable
        {
            invocation.proceed();
            runPlaybookForMethod(invocationContext.getExecutable());
        }

        @Override
        public void interceptTestMethod(
            final Invocation<Void> invocation,
            final ReflectiveInvocationContext<Method> invocationContext,
            final ExtensionContext extensionContext
        ) throws Throwable
        {
            executeTestLifecycle(invocation);
        }

        @Override
        public void interceptTestTemplateMethod(
            final Invocation<Void> invocation,
            final ReflectiveInvocationContext<Method> invocationContext,
            final ExtensionContext extensionContext
        ) throws Throwable
        {
            executeTestLifecycle(invocation);
        }

        @Override
        public void interceptAfterEachMethod(
            final Invocation<Void> invocation,
            final ReflectiveInvocationContext<Method> invocationContext,
            final ExtensionContext extensionContext
        ) throws Throwable
        {
            try
            {
                runPlaybookForMethod(invocationContext.getExecutable());
            }
            finally
            {
                invocation.proceed();
            }
        }

        private void syncWebDriverWithSelenide()
        {
            if (Neodymium.hasDriver())
            {
                final WebDriverStateContainer legacyCont = Neodymium.getWebDriverStateContainer();
                if (legacyCont != null && legacyCont.getWebDriver() != null)
                {
                    final WebDriver driver = legacyCont.getDecoratedWebDriver() != null
                        ? legacyCont.getDecoratedWebDriver()
                        : legacyCont.getWebDriver();
                    WebDriverRunner.setWebDriver(driver);
                }
            }
        }

        private void runPlaybookForMethod(final Method method) throws Exception
        {
            if (method != null && method.isAnnotationPresent(AiPlaybook.class) && this.session != null)
            {
                syncWebDriverWithSelenide();
                final ExecutionContext execCtx = this.session.getExecutionContext();
                if (execCtx != null
                    && (Boolean.TRUE.equals(execCtx.getTransientData().get(AiPlaybook.PROGRAMMATIC))
                        || Boolean.TRUE.equals(execCtx.getTransientData().get("playbook.programmatic"))))
                {
                    return;
                }
                final AiPlaybook playbookAnnot = method.getAnnotation(AiPlaybook.class);
                final String path = playbookAnnot.value();

                final PlaybookParser parser = (PlaybookParser) execCtx.getTransientData().get(ExecutionContext.KEY_PLAYBOOK_PARSER);
                final PlaybookResourceManager manager = (PlaybookResourceManager) execCtx.getTransientData().get(ExecutionContext.KEY_RESOURCE_MANAGER);

                if (parser != null && manager != null)
                {
                    final Playbook playbook = parser.parse(path, manager);
                    final List<PlaybookStep> playbookSteps = new ArrayList<>(playbook.getSteps());
                    final List<PlaybookStep> flat = new ArrayList<>();
                    flattenSteps(playbookSteps, flat);

                    if (method.isAnnotationPresent(org.junit.jupiter.api.BeforeEach.class))
                    {
                        @SuppressWarnings("unchecked")
                        List<PlaybookStep> beforeSteps = (List<PlaybookStep>) execCtx.getTransientData().get("playbook.beforeSteps");
                        if (beforeSteps == null)
                        {
                            beforeSteps = new ArrayList<>();
                            execCtx.getTransientData().put("playbook.beforeSteps", beforeSteps);
                        }
                        beforeSteps.addAll(flat);
                    }
                    else if (method.isAnnotationPresent(org.junit.jupiter.api.AfterEach.class))
                    {
                        @SuppressWarnings("unchecked")
                        List<PlaybookStep> afterSteps = (List<PlaybookStep>) execCtx.getTransientData().get("playbook.afterSteps");
                        if (afterSteps == null)
                        {
                            afterSteps = new ArrayList<>();
                            execCtx.getTransientData().put("playbook.afterSteps", afterSteps);
                        }
                        afterSteps.addAll(flat);
                        execCtx.clearSteps();
                    }

                    appendExecutedSteps(execCtx, playbookSteps);

                    for (int i = playbookSteps.size() - 1; i >= 0; i--)
                    {
                        execCtx.pushStep(ExecuteActionsStep.mapPlaybookStepToPipelineStep(playbookSteps.get(i), this.session, execCtx));
                    }

                    final StateMachineRunner runner = new StateMachineRunner(this.session);
                    runner.run();
                }
            }
        }

        private void executeTestLifecycle(final Invocation<Void> invocation) throws Throwable
        {
            if (this.session != null && this.session.getExecutionContext() != null)
            {
                this.session.getExecutionContext().getTransientData().put("playbook.deferSessionFinished", Boolean.TRUE);
            }
            Throwable primaryFailure = null;
            try
            {
                runBeforePlaybook();
                runMainTestPlaybook();
                invocation.proceed();
            }
            catch (final Throwable t)
            {
                primaryFailure = t;
                if (this.session != null && this.session.getExecutionContext() != null)
                {
                    this.session.getExecutionContext().getTransientData().put(ExecutionContext.KEY_LAST_EXECUTION_ERROR, t);
                }
            }
            finally
            {
                try
                {
                    runAfterPlaybook();
                }
                catch (final Throwable afterEx)
                {
                    if (this.session != null && this.session.getExecutionContext() != null)
                    {
                        this.session.getExecutionContext().getTransientData().put(ExecutionContext.KEY_LAST_EXECUTION_ERROR, afterEx);
                    }
                    if (primaryFailure != null)
                    {
                        primaryFailure.addSuppressed(afterEx);
                    }
                    else
                    {
                        primaryFailure = afterEx;
                    }
                }
                finally
                {
                    if (this.session != null && this.session.getExecutionContext() != null)
                    {
                        final ExecutionContext execCtx = this.session.getExecutionContext();
                        execCtx.getTransientData().remove("playbook.deferSessionFinished");
                    }
                }
            }

            if (primaryFailure != null)
            {
                throw primaryFailure;
            }
        }

        private void runBeforePlaybook() throws Exception
        {
            final boolean isProgrammatic = this.session != null
                && (this.session.getExecutionContext().getTransientData().containsKey(AiPlaybook.PROGRAMMATIC)
                    || this.session.getExecutionContext().getTransientData().containsKey("playbook.programmatic"));

            if (this.session != null && !isProgrammatic)
            {
                final ExecutionContext execCtx = this.session.getExecutionContext();
                @SuppressWarnings("unchecked")
                final List<PlaybookStep> beforeSteps = (List<PlaybookStep>) execCtx.getTransientData().remove("playbook.beforeStepsToRun");
                if (beforeSteps != null && !beforeSteps.isEmpty())
                {
                    appendExecutedSteps(execCtx, beforeSteps);
                    @SuppressWarnings("unchecked")
                    final List<PlaybookStep> mainSteps = (List<PlaybookStep>) execCtx.getTransientData().get("playbook.mainSteps");
                    @SuppressWarnings("unchecked")
                    final List<PlaybookStep> afterSteps = (List<PlaybookStep>) execCtx.getTransientData().get("playbook.afterStepsToRun");
                    if ((mainSteps != null && !mainSteps.isEmpty()) || (afterSteps != null && !afterSteps.isEmpty()))
                    {
                        execCtx.getTransientData().put("playbook.deferSessionFinished", Boolean.TRUE);
                    }
                    syncWebDriverWithSelenide();
                    for (int i = beforeSteps.size() - 1; i >= 0; i--)
                    {
                        execCtx.pushStep(ExecuteActionsStep.mapPlaybookStepToPipelineStep(beforeSteps.get(i), this.session, execCtx));
                    }
                    final StateMachineRunner runner = new StateMachineRunner(this.session);
                    runner.run();
                }
            }
        }

        private void runMainTestPlaybook() throws Exception
        {
            final boolean isProgrammatic = this.session != null
                && (this.session.getExecutionContext().getTransientData().containsKey(AiPlaybook.PROGRAMMATIC)
                    || this.session.getExecutionContext().getTransientData().containsKey("playbook.programmatic"));

            if (this.session != null && !isProgrammatic)
            {
                final ExecutionContext execCtx = this.session.getExecutionContext();
                @SuppressWarnings("unchecked")
                final List<PlaybookStep> playbookSteps = (List<PlaybookStep>) execCtx.getTransientData().remove("playbook.mainStepsToRun");
                if (playbookSteps != null && !playbookSteps.isEmpty())
                {
                    appendExecutedSteps(execCtx, playbookSteps);
                    execCtx.getTransientData().put("playbook.deferSessionFinished", Boolean.TRUE);
                    syncWebDriverWithSelenide();
                    for (int i = playbookSteps.size() - 1; i >= 0; i--)
                    {
                        execCtx.pushStep(ExecuteActionsStep.mapPlaybookStepToPipelineStep(playbookSteps.get(i), this.session, execCtx));
                    }
                    final StateMachineRunner runner = new StateMachineRunner(this.session);
                    runner.run();
                }
            }
        }

        private void runAfterPlaybook() throws Exception
        {
            final boolean isProgrammatic = this.session != null
                && (this.session.getExecutionContext().getTransientData().containsKey(AiPlaybook.PROGRAMMATIC)
                    || this.session.getExecutionContext().getTransientData().containsKey("playbook.programmatic"));

            if (this.session != null && !isProgrammatic)
            {
                final ExecutionContext execCtx = this.session.getExecutionContext();
                if (execCtx.getTransientData().put("playbook.afterStepsExecuted", Boolean.TRUE) != null)
                {
                    return;
                }
                execCtx.clearSteps();
                @SuppressWarnings("unchecked")
                final List<PlaybookStep> afterSteps = (List<PlaybookStep>) execCtx.getTransientData().remove("playbook.afterStepsToRun");
                if (afterSteps != null && !afterSteps.isEmpty())
                {
                    appendExecutedSteps(execCtx, afterSteps);
                    syncWebDriverWithSelenide();
                    for (int i = afterSteps.size() - 1; i >= 0; i--)
                    {
                        execCtx.pushStep(ExecuteActionsStep.mapPlaybookStepToPipelineStep(afterSteps.get(i), this.session, execCtx));
                    }
                    final StateMachineRunner runner = new StateMachineRunner(this.session);
                    runner.run();
                }
            }
        }

        @Override
        public void afterEach(final ExtensionContext context) throws Exception
        {
            Throwable afterPlaybookError = null;
            try
            {
                if (this.session != null)
                {
                    final ExecutionContext execCtx = this.session.getExecutionContext();
                    if (execCtx != null && !Boolean.TRUE.equals(execCtx.getTransientData().get("playbook.afterStepsExecuted")))
                    {
                        try
                        {
                            runAfterPlaybook();
                        }
                        catch (final Throwable t)
                        {
                            LOGGER.warn("⚠️ Error executing deferred after-playbook steps in afterEach: {}", t.getMessage(), t);
                            execCtx.getTransientData().put(ExecutionContext.KEY_LAST_EXECUTION_ERROR, t);
                            afterPlaybookError = t;
                        }
                    }

                    finalizeManagedSession(context, afterPlaybookError);

                    if (execCtx != null)
                    {
                        final String recordingID = (String) execCtx.getTransientData().get("recordingID");
                        if (recordingID != null)
                        {
                            final boolean hasExecutionError = (context == null && execCtx.getTransientData().containsKey(ExecutionContext.KEY_LAST_EXECUTION_ERROR));
                            final boolean testFailed = (context != null && context.getExecutionException().isPresent())
                                || afterPlaybookError != null
                                || hasExecutionError;
                            try
                            {
                                FilmTestExecution.finishVideoFilming(recordingID, testFailed);
                            }
                            catch (final Exception e)
                            {
                                org.slf4j.LoggerFactory.getLogger(NeodymiumAiRunner.class).warn("Failed to finish video recording: {}", e.getMessage());
                            }
                        }
                    }
                    try
                    {
                        this.session.close();
                    }
                    catch (final Throwable closeEx)
                    {
                        LOGGER.warn("⚠️ Error closing session in afterEach: {}", closeEx.getMessage(), closeEx);
                        if (afterPlaybookError != null)
                        {
                            afterPlaybookError.addSuppressed(closeEx);
                        }
                        else if (context != null && context.getExecutionException().isPresent())
                        {
                            context.getExecutionException().get().addSuppressed(closeEx);
                        }
                        else
                        {
                            afterPlaybookError = closeEx;
                        }
                    }
                }
            }
            finally
            {
                if (this.session != null && this.session.getExecutionContext() != null
                    && this.session.getExecutionContext().getTransientData().remove("interactiveConsoleServer") instanceof InteractiveConsoleServer consoleServer)
                {
                    try
                    {
                        consoleServer.stop();
                    }
                    catch (final Exception e)
                    {
                        LOGGER.warn("⚠️ Failed to stop standalone InteractiveConsoleServer in afterEach: {}", e.getMessage());
                    }
                }
                // Never leak the tracked iframe context into the next test running on this (pooled) thread
                if (WebDriverRunner.hasWebDriverStarted() && FrameContextManager.getActiveFramePath() != null)
                {
                    try
                    {
                        FrameContextManager.switchToDefaultContent(WebDriverRunner.getWebDriver());
                    }
                    catch (final Exception ignored)
                    {
                    }
                }
                FrameContextManager.resetActiveFramePath();
                HoverStateManager.clear();
                if (WebDriverRunner.hasWebDriverStarted())
                {
                    WebDriver currentDriver = null;
                    try
                    {
                        currentDriver = WebDriverRunner.getWebDriver();
                    }
                    catch (final Exception ignored)
                    {
                    }
                    try
                    {
                        BasicAuthHelper.clearForDriver(currentDriver);
                    }
                    catch (final Exception ignored)
                    {
                    }

                    if (!Neodymium.hasDriver())
                    {
                        final boolean isCached = currentDriver != null && WebDriverCache.instance.containsWebDriver(currentDriver);

                        if (isCached)
                        {
                            // Driver is safely stored in WebDriverCache. Detach Selenide's ThreadLocal reference
                            // without quitting the driver, preventing ghost-driver leaks and subsequent session crashes.
                            WebDriverRunner.resetWebDriver();
                        }
                        else if (this.browser == null)
                        {
                            // Standalone unmanaged AI test: close the unmanaged browser so it doesn't leak.
                            try
                            {
                                WebDriverRunner.closeWebDriver();
                            }
                            catch (final Exception ignored)
                            {
                            }
                        }
                        else
                        {
                            // Managed test whose driver was already handled by BrowserRunner (either kept open or quit).
                            // Detach Selenide's ThreadLocal without re-quitting.
                            WebDriverRunner.resetWebDriver();
                        }
                    }
                }
                final boolean hasExecutionError = (context == null
                    && this.session != null
                    && this.session.getExecutionContext() != null
                    && this.session.getExecutionContext().getTransientData().containsKey(ExecutionContext.KEY_LAST_EXECUTION_ERROR));
                final boolean hasFailed = (context != null && context.getExecutionException().isPresent())
                    || afterPlaybookError != null
                    || hasExecutionError;
                if (hasFailed && this.effectiveMode == ExecutionMode.FORCE_RECORDING && this.recordingPath != null && this.resourceManager != null)
                {
                    try
                    {
                        this.resourceManager.delete(this.recordingPath);
                        final Method m = context != null ? context.getTestMethod().orElse(null) : null;
                        org.slf4j.LoggerFactory.getLogger(NeodymiumAiRunner.class).warn(
                            "⚠️ Test method '{}' failed. Voided invalid recorded playbook at {}",
                            m != null ? m.getName() : "unknown",
                            this.recordingPath
                        );
                    }
                    catch (final Exception e)
                    {
                        org.slf4j.LoggerFactory.getLogger(NeodymiumAiRunner.class).warn("Failed to void recorded playbook at {}", this.recordingPath, e);
                    }
                }


                if (this.visualThreshold != null)
                {
                    Neodymium.getData().remove("neodymium.ai.ssim.minScore");
                    com.xceptance.neodymium.util.Neodymium.getData().remove("neodymium.ai.ssim.minScore");
                }

                final boolean testSucceededInJunit = (context != null && context.getExecutionException().isEmpty()) && afterPlaybookError == null;
                final Throwable uncaught = context != null ? context.getExecutionException().orElse(afterPlaybookError) : afterPlaybookError;
                if (this.session != null && this.session.getEventBus() != null)
                {
                    for (final Object listener : this.session.getEventBus().getListeners())
                    {
                        if (listener instanceof InteractiveConsoleListener icl)
                        {
                            icl.reconcileTestOutcome(testSucceededInJunit, uncaught);
                        }
                        else if (listener instanceof PreliminaryReportListener prl)
                        {
                            prl.reconcileTestOutcome(testSucceededInJunit, uncaught);
                        }
                    }
                }
            }

            if (afterPlaybookError != null)
            {
                if (context != null && context.getExecutionException().isPresent())
                {
                    context.getExecutionException().get().addSuppressed(afterPlaybookError);
                }
                else if (afterPlaybookError instanceof Exception exception)
                {
                    throw exception;
                }
                else if (afterPlaybookError instanceof Error error)
                {
                    throw error;
                }
                else
                {
                    throw new RuntimeException(afterPlaybookError);
                }
            }
        }

        private void finalizeManagedSession(final ExtensionContext context, final Throwable afterPlaybookError)
        {
            if (this.sessionFinishedHandled)
            {
                return;
            }
            if (this.session == null || this.session.getExecutionContext() == null)
            {
                return;
            }
            final ExecutionContext execCtx = this.session.getExecutionContext();
            if (Boolean.TRUE.equals(execCtx.getTransientData().get(ExecutionContext.KEY_SESSION_FINISHED_HANDLED)))
            {
                this.sessionFinishedHandled = true;
                return;
            }
            this.sessionFinishedHandled = true;
            execCtx.getTransientData().put(ExecutionContext.KEY_SESSION_FINISHED_HANDLED, true);

            final Throwable testException = context != null ? context.getExecutionException().orElse(null) : null;
            final Throwable failure = testException != null
                ? testException
                : (afterPlaybookError != null
                    ? afterPlaybookError
                    : (context == null ? (Throwable) execCtx.getTransientData().get(ExecutionContext.KEY_LAST_EXECUTION_ERROR) : null));
            if (failure != null)
            {
                execCtx.getTransientData().put(ExecutionContext.KEY_LAST_EXECUTION_ERROR, failure);
            }
            final boolean overallSuccess = (failure == null);

            final Long startTime = (Long) execCtx.getTransientData().get(ExecutionContext.KEY_MANAGED_START_TIME);
            final long totalDurationMs = (startTime != null)
                ? Math.max(1, System.currentTimeMillis() - startTime)
                : 0;

            final List<String> warnings = StateMachineRunner.collectSessionWarnings(execCtx);

            final ExecutionContext prev = ExecutionContext.getActiveContext();
            try
            {
                ExecutionContext.setActiveContext(execCtx);
                this.session.getEventBus().dispatch(new SessionFinishedEvent(totalDurationMs, overallSuccess, warnings));
                StateMachineRunner.logFinalStatsSummary(execCtx, totalDurationMs, overallSuccess, failure);
                this.session.runPostHooks(overallSuccess);
            }
            finally
            {
                ExecutionContext.setActiveContext(prev);
                FilmTestExecution.clearThreadContexts();
            }
        }

        private void handleEarlyFailure(final ExtensionContext context, final Throwable t)
        {
            if (this.sessionFinishedHandled)
            {
                return;
            }
            if (this.session != null && Boolean.TRUE.equals(this.session.getExecutionContext().getTransientData().get(ExecutionContext.KEY_SESSION_FINISHED_HANDLED)))
            {
                this.sessionFinishedHandled = true;
                return;
            }
            this.sessionFinishedHandled = true;

            try
            {
                final ExecutionMode activeMode = this.effectiveMode != null ? this.effectiveMode : this.mode;
                if (this.session == null)
                {
                    final SessionData sessionData = new SessionData(this.dataset != null ? new HashMap<>(this.dataset) : new HashMap<>());
                    final LlmRegistry registry = new LlmRegistry();
                    final ExecutionEventBus eventBus = new ExecutionEventBus();
                    final SelenideTargetExecutor executor = new SelenideTargetExecutor();
                    this.session = AiSession.mock(activeMode, sessionData, registry, eventBus, executor);
                }

                final ExecutionContext execCtx = this.session.getExecutionContext();
                execCtx.getTransientData().put(ExecutionContext.KEY_SESSION_FINISHED_HANDLED, true);

                final Class<?> testClass = context.getTestClass().orElse(null);
                final Method method = context.getTestMethod().orElse(null);

                if (testClass != null)
                {
                    execCtx.getTransientData().put("testClass", testClass.getName());
                }
                if (method != null)
                {
                    execCtx.getTransientData().put("testMethod", method.getName());
                }
                final Set<String> tags = context.getTags();
                if (tags != null && !tags.isEmpty())
                {
                    final List<String> sortedTags = new ArrayList<>(tags);
                    Collections.sort(sortedTags);
                    execCtx.getTransientData().put("testTags", sortedTags);
                }
                if (this.playbookPath != null)
                {
                    execCtx.getTransientData().put("playbookFile", this.playbookPath);
                }
                if (this.datasetId != null)
                {
                    execCtx.getTransientData().put(ExecutionContext.KEY_ACTIVE_DATASET_LABEL, this.datasetId);
                }
                execCtx.getTransientData().put(ExecutionContext.KEY_EXECUTION_MODE, activeMode);
                execCtx.getTransientData().put(ExecutionContext.KEY_CONFIGURED_EXECUTION_MODE, this.mode);
                execCtx.getTransientData().put(ExecutionContext.KEY_LAST_EXECUTION_ERROR, t);

                final ExecutionContext prev = ExecutionContext.getActiveContext();
                try
                {
                    ExecutionContext.setActiveContext(execCtx);
                    this.session.getEventBus().dispatch(new SessionFinishedEvent(0, false, StateMachineRunner.collectSessionWarnings(execCtx)));
                }
                finally
                {
                    ExecutionContext.setActiveContext(prev);
                }
            }
            catch (final Exception ex)
            {
                org.slf4j.LoggerFactory.getLogger(NeodymiumAiRunner.class).warn("Failed to dispatch early failure event", ex);
            }
        }

        @Override
        public boolean supportsParameter(final ParameterContext parameterContext, final ExtensionContext extensionContext)
        {
            final Class<?> type = parameterContext.getParameter().getType();
            return type == AiSession.class || type == ExecutionContext.class;
        }

        @Override
        public Object resolveParameter(final ParameterContext parameterContext, final ExtensionContext extensionContext)
        {
            final Class<?> type = parameterContext.getParameter().getType();
            if (type == AiSession.class)
            {
                return this.session;
            }
            if (type == ExecutionContext.class && this.session != null)
            {
                return this.session.getExecutionContext();
            }
            return null;
        }
    }

    /**
     * Root-scoped JUnit lifecycle resource that notifies {@link InteractiveConsoleEngine}
     * once the entire JUnit test plan completes, with a JVM shutdown hook fallback.
     *
     * @author AI-generated: Antigravity
     * @author Xceptance GmbH 2026
     */
    @SuppressWarnings("deprecation")
    private static final class JUnitRunLifecycleResource implements ExtensionContext.Store.CloseableResource, AutoCloseable
    {
        private final String runId;
        private final AtomicBoolean closed = new AtomicBoolean(false);
        private final Thread shutdownHook;

        private JUnitRunLifecycleResource(final String runId)
        {
            this.runId = runId;
            this.shutdownHook = new Thread(() -> finishRun(false), "neo-junit-run-lifecycle-" + runId);
            try
            {
                Runtime.getRuntime().addShutdownHook(this.shutdownHook);
            }
            catch (final IllegalStateException | SecurityException ignored)
            {
            }
        }

        private void finishRun(final boolean removeHook)
        {
            if (this.closed.compareAndSet(false, true))
            {
                if (removeHook)
                {
                    try
                    {
                        Runtime.getRuntime().removeShutdownHook(this.shutdownHook);
                    }
                    catch (final IllegalStateException | SecurityException ignored)
                    {
                    }
                }
                InteractiveConsoleEngine.markRunFinished(this.runId);
            }
        }

        @Override
        public void close()
        {
            finishRun(true);
        }
    }

    static String readResourceContent(final PlaybookResourceManager manager, final String path)
    {
        if (path == null || path.isEmpty())
        {
            return null;
        }
        if (INLINE_PLAYBOOKS.containsKey(path))
        {
            return INLINE_PLAYBOOKS.get(path);
        }
        if (manager != null)
        {
            try (final InputStream in = manager.read(path))
            {
                if (in != null)
                {
                    return new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
            catch (final Exception ignored)
            {
            }
        }
        return null;
    }

    static String computeResourceSha256(final PlaybookResourceManager manager, final String path)
    {
        if (manager == null || path == null || path.isEmpty())
        {
            return null;
        }
        try (final InputStream in = manager.read(path))
        {
            if (in == null)
            {
                return null;
            }
            final byte[] rawBytes = in.readAllBytes();
            final String normalized = new String(rawBytes, StandardCharsets.UTF_8).replace("\r\n", "\n").replace("\r", "\n");
            final byte[] bytes = normalized.getBytes(StandardCharsets.UTF_8);
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            final byte[] hash = digest.digest(bytes);
            final StringBuilder hex = new StringBuilder();
            for (final byte b : hash)
            {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        }
        catch (final Exception e)
        {
            return null;
        }
    }

    static String readRecordingSourceYamlHash(final PlaybookResourceManager manager, final String jsonPath)
    {
        if (manager == null || jsonPath == null || jsonPath.isEmpty())
        {
            return null;
        }
        try (final InputStream in = manager.read(jsonPath))
        {
            if (in == null)
            {
                return null;
            }
            final JsonNode root = new ObjectMapper().readTree(in);
            if (root.isArray())
            {
                for (final JsonNode stepNode : root)
                {
                    if (stepNode.hasNonNull("sourceYamlHash"))
                    {
                        final String hash = stepNode.get("sourceYamlHash").asText();
                        if (!hash.isBlank())
                        {
                            return hash;
                        }
                    }
                }
            }
            else if (root.isObject())
            {
                if (root.hasNonNull("sourceYamlHash"))
                {
                    final String hash = root.get("sourceYamlHash").asText();
                    if (!hash.isBlank())
                    {
                        return hash;
                    }
                }
                if (root.has("steps") && root.get("steps").isArray())
                {
                    for (final JsonNode stepNode : root.get("steps"))
                    {
                        if (stepNode.hasNonNull("sourceYamlHash"))
                        {
                            final String hash = stepNode.get("sourceYamlHash").asText();
                            if (!hash.isBlank())
                            {
                                return hash;
                            }
                        }
                    }
                }
            }
        }
        catch (final Exception e)
        {
            LOGGER.debug("Could not read sourceYamlHash from recording JSON {}: {}", jsonPath, e.getMessage());
        }
        return null;
    }

    private static void addExecutionWarning(final ExecutionContext context, final String warning)
    {
        if (context == null || warning == null || warning.isBlank())
        {
            return;
        }
        @SuppressWarnings("unchecked")
        List<String> warningsList = (List<String>) context.getTransientData().get(ExecutionContext.KEY_EXECUTION_WARNINGS);
        if (warningsList == null)
        {
            warningsList = new ArrayList<>();
            context.getTransientData().put(ExecutionContext.KEY_EXECUTION_WARNINGS, warningsList);
        }
        warningsList.add(warning);
    }

    private static void flattenSteps(final List<PlaybookStep> source, final List<PlaybookStep> target)
    {
        for (final PlaybookStep step : source)
        {
            if (step.isComposite())
            {
                flattenSteps(step.getSubSteps(), target);
            }
            else
            {
                target.add(step);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void appendExecutedSteps(final ExecutionContext execCtx, final List<PlaybookStep> steps)
    {
        if (execCtx == null || steps == null || steps.isEmpty())
        {
            return;
        }
        List<PlaybookStep> currentSteps = (List<PlaybookStep>) execCtx.getTransientData().get("playbook.steps");
        if (currentSteps == null)
        {
            currentSteps = new ArrayList<>();
            execCtx.getTransientData().put("playbook.steps", currentSteps);
        }
        else if (!(currentSteps instanceof ArrayList))
        {
            currentSteps = new ArrayList<>(currentSteps);
            execCtx.getTransientData().put("playbook.steps", currentSteps);
        }
        for (final PlaybookStep step : steps)
        {
            if (!containsIdentity(currentSteps, step))
            {
                currentSteps.add(step);
            }
        }

        List<PlaybookStep> flatSteps = (List<PlaybookStep>) execCtx.getTransientData().get("playbook.flatSteps");
        if (flatSteps == null)
        {
            flatSteps = new ArrayList<>();
            execCtx.getTransientData().put("playbook.flatSteps", flatSteps);
        }
        else if (!(flatSteps instanceof ArrayList))
        {
            flatSteps = new ArrayList<>(flatSteps);
            execCtx.getTransientData().put("playbook.flatSteps", flatSteps);
        }
        final List<PlaybookStep> flattened = new ArrayList<>();
        flattenSteps(steps, flattened);
        for (final PlaybookStep step : flattened)
        {
            if (!containsIdentity(flatSteps, step))
            {
                flatSteps.add(step);
            }
        }
    }

    /**
     * Identity-based membership check. Steps are mutable model objects, so the same instance must never be
     * recorded twice in the executed-step history, while distinct steps with equal content must both be kept.
     *
     * @param steps the list to search
     * @param step  the step instance to look for
     * @return {@code true} if the very same instance is already contained
     */
    private static boolean containsIdentity(final List<PlaybookStep> steps, final PlaybookStep step)
    {
        for (final PlaybookStep candidate : steps)
        {
            if (candidate == step)
            {
                return true;
            }
        }
        return false;
    }

    /**
     * A hybrid resource manager that intercepts inline playbooks stored in memory,
     * falling back to classpath/filesystem resolution for standard file paths.
     *
     * @author AI-generated: Gemini 3.5 Flash
     * @author Xceptance GmbH 2026
     */
    public static final class HybridResourceManager implements PlaybookResourceManager
    {
        private final PlaybookResourceManager delegate;

        /**
         * Constructs a HybridResourceManager wrapping a delegate.
         *
         * @param delegate the fallback resource manager delegate
         */
        public HybridResourceManager(final PlaybookResourceManager delegate)
        {
            this.delegate = delegate;
        }

        /**
         * Reads the raw resource stream. Intercepts inline keys.
         *
         * @param identifier the resource key
         * @return the raw stream
         * @throws IOException on resolution failure
         */
        @Override
        public InputStream read(final String identifier) throws IOException
        {
            if (identifier != null)
            {
                if (INLINE_PLAYBOOKS.containsKey(identifier))
                {
                    return new ByteArrayInputStream(INLINE_PLAYBOOKS.get(identifier).getBytes(StandardCharsets.UTF_8));
                }
                if (identifier.contains("/programmatic/") && (identifier.endsWith(".yaml") || identifier.endsWith(".yml")))
                {
                    return new ByteArrayInputStream("steps: []".getBytes(StandardCharsets.UTF_8));
                }
            }
            return this.delegate.read(identifier);
        }

        /**
         * Writes raw content. Redirects inline keys to memory.
         *
         * @param identifier the resource key
         * @param content the content payload
         * @throws IOException on I/O failure
         */
        @Override
        public void write(final String identifier, final String content) throws IOException
        {
            if (identifier != null && identifier.startsWith("inline-"))
            {
                INLINE_PLAYBOOKS.put(identifier, content);
                return;
            }
            this.delegate.write(identifier, content);
        }

        /**
         * Deletes a resource. Removes from memory if inline.
         *
         * @param identifier the resource key
         * @throws IOException on I/O failure
         */
        @Override
        public void delete(final String identifier) throws IOException
        {
            if (identifier != null && INLINE_PLAYBOOKS.containsKey(identifier))
            {
                INLINE_PLAYBOOKS.remove(identifier);
                return;
            }
            this.delegate.delete(identifier);
        }

        /**
         * Resolves relative inclusions against parent resources.
         *
         * @param parentIdentifier the parent resource key
         * @param relativePath the relative path to resolve
         * @return the resolved normalized path
         */
        @Override
        public String resolveInclude(final String parentIdentifier, final String relativePath)
        {
            return this.delegate.resolveInclude(parentIdentifier, relativePath);
        }
    }

    private static String extractParentDir(final String path)
    {
        if (path == null)
        {
            return "";
        }
        final int lastSlash = path.lastIndexOf('/');
        if (lastSlash >= 0)
        {
            return path.substring(0, lastSlash + 1);
        }
        return "";
    }

    private static String computeRecordingPath(
        final String playbookPath,
        final Class<?> testClass,
        final Method method,
        final String datasetId,
        final String browserProfile
    )
    {
        return computeRecordingPath(playbookPath, testClass, method, datasetId, browserProfile, null, null, null);
    }

    private static String computeRecordingPath(
        final String playbookPath,
        final Class<?> testClass,
        final Method method,
        final String datasetId,
        final String browserProfile,
        final String recordingMethod,
        final String recordingFileName,
        final String recordingDirectory
    )
    {
        final String recDir = (recordingDirectory != null && !recordingDirectory.trim().isEmpty())
            ? recordingDirectory.trim()
            : AiConfiguration.getInstance().playbookRecordingDirectory();

        if (recordingFileName != null && !recordingFileName.trim().isEmpty())
        {
            String name = recordingFileName.trim();
            if (name.toLowerCase().endsWith(".json"))
            {
                name = name.substring(0, name.length() - 5);
            }

            final StringBuilder sb = new StringBuilder();
            final String defaultProgrammaticDir = "playbooks/integration/programmatic/";
            final String resolvedDefaultDir = (AiPlaybook.PROGRAMMATIC.equalsIgnoreCase(playbookPath)
                || (playbookPath != null && playbookPath.startsWith(defaultProgrammaticDir)))
                ? defaultProgrammaticDir
                : extractParentDir(playbookPath);

            if (name.startsWith("/"))
            {
                sb.append(name);
            }
            else
            {
                final String parentDir = recDir != null
                    ? (recDir.endsWith("/") ? recDir : recDir + "/")
                    : resolvedDefaultDir;
                sb.append(parentDir).append(name);
            }

            if (datasetId != null && !datasetId.isEmpty())
            {
                sb.append("_").append(datasetId);
            }

            if (browserProfile != null && !browserProfile.isEmpty())
            {
                sb.append("_").append(browserProfile);
            }

            sb.append(".json");
            return sb.toString();
        }

        final String defaultProgrammaticDir = "playbooks/integration/programmatic/";
        final String resolvedDefaultDir = (AiPlaybook.PROGRAMMATIC.equalsIgnoreCase(playbookPath)
            || (playbookPath != null && playbookPath.startsWith(defaultProgrammaticDir)))
            ? defaultProgrammaticDir
            : extractParentDir(playbookPath);

        final String parentDir = recDir != null
            ? (recDir.endsWith("/") ? recDir : recDir + "/")
            : resolvedDefaultDir;
        final StringBuilder sb = new StringBuilder();
        sb.append(parentDir);

        if (testClass != null)
        {
            sb.append(testClass.getSimpleName());
        }

        final String targetMethodName;
        if (recordingMethod != null && !recordingMethod.trim().isEmpty())
        {
            targetMethodName = recordingMethod.trim();
        }
        else if (method != null)
        {
            targetMethodName = method.getName();
        }
        else
        {
            targetMethodName = null;
        }

        if (targetMethodName != null && !targetMethodName.isEmpty())
        {
            if (testClass != null)
            {
                sb.append("_");
            }
            sb.append(targetMethodName);
        }

        if (datasetId != null && !datasetId.isEmpty())
        {
            sb.append("_").append(datasetId);
        }

        if (browserProfile != null && !browserProfile.isEmpty())
        {
            sb.append("_").append(browserProfile);
        }

        sb.append(".json");
        return sb.toString();
    }

    private static String computeLegacyRecordingPath(final String playbookPath, final String datasetId)
    {
        if (playbookPath == null)
        {
            return null;
        }
        String path = playbookPath;
        if (datasetId != null && !datasetId.isEmpty())
        {
            if (path.endsWith(".yaml"))
            {
                return path.substring(0, path.length() - 5) + "_" + datasetId + ".json";
            }
            else if (path.endsWith(".yml"))
            {
                return path.substring(0, path.length() - 4) + "_" + datasetId + ".json";
            }
        }
        if (path.endsWith(".yaml"))
        {
            return path.substring(0, path.length() - 5) + ".json";
        }
        else if (path.endsWith(".yml"))
        {
            return path.substring(0, path.length() - 4) + ".json";
        }
        return path + ".json";
    }

    /**
     * Resolves the companion test data file for a test method, checking annotations
     * ({@link AiDataFile}, {@link DataFile}) and falling back to naming conventions.
     *
     * @param testClass the test class
     * @param method the test method
     * @param manager the resource manager
     * @return the resolved data file path, or null if no data file exists
     */
    private static String resolveDataFilePath(
        final Class<?> testClass,
        final Method method,
        final PlaybookResourceManager manager)
    {
        // 1. Check method-level @AiDataFile
        final AiDataFile methodAiDataFile = method != null ? method.getAnnotation(AiDataFile.class) : null;
        if (methodAiDataFile != null && !methodAiDataFile.value().trim().isEmpty())
        {
            return resolveRelativePath(testClass, methodAiDataFile.value().trim());
        }

        // 2. Check class-level @AiDataFile
        final AiDataFile classAiDataFile = testClass != null ? testClass.getAnnotation(AiDataFile.class) : null;
        if (classAiDataFile != null && !classAiDataFile.value().trim().isEmpty())
        {
            return resolveRelativePath(testClass, classAiDataFile.value().trim());
        }

        // 3. Check legacy / standard @DataFile annotations
        if (method != null)
        {
            final DataFile dfMethod = method.getAnnotation(DataFile.class);
            if (dfMethod != null && !dfMethod.value().trim().isEmpty())
            {
                return resolveRelativePath(testClass, dfMethod.value().trim());
            }
            final com.xceptance.neodymium.common.testdata.DataFile legacyDfMethod = method.getAnnotation(com.xceptance.neodymium.common.testdata.DataFile.class);
            if (legacyDfMethod != null && !legacyDfMethod.value().trim().isEmpty())
            {
                return resolveRelativePath(testClass, legacyDfMethod.value().trim());
            }
        }
        if (testClass != null)
        {
            final DataFile dfClass = testClass.getAnnotation(DataFile.class);
            if (dfClass != null && !dfClass.value().trim().isEmpty())
            {
                return resolveRelativePath(testClass, dfClass.value().trim());
            }
            final com.xceptance.neodymium.common.testdata.DataFile legacyDfClass = testClass.getAnnotation(com.xceptance.neodymium.common.testdata.DataFile.class);
            if (legacyDfClass != null && !legacyDfClass.value().trim().isEmpty())
            {
                return resolveRelativePath(testClass, legacyDfClass.value().trim());
            }
        }

        // 4. Convention lookup
        if (testClass != null)
        {
            final String packagePath = testClass.getPackageName().replace('.', '/');
            final String className = testClass.getSimpleName();
            final String[] extensions = {".yaml", ".yml", ".json"};

            // 4a. Method convention: <package>/<ClassName>_<methodName>.<ext>
            if (method != null)
            {
                for (final String ext : extensions)
                {
                    final String methodCandidate = packagePath + "/" + className + "_" + method.getName() + ext;
                    if (resourceExists(methodCandidate, manager))
                    {
                        return methodCandidate;
                    }
                }
            }

            // 4b. Class convention: <package>/<ClassName>.<ext>
            for (final String ext : extensions)
            {
                final String classCandidate = packagePath + "/" + className + ext;
                if (resourceExists(classCandidate, manager))
                {
                    return classCandidate;
                }
            }
        }

        return null;
    }

    private static boolean resourceExists(final String path, final PlaybookResourceManager manager)
    {
        if (path == null || path.isEmpty() || manager == null)
        {
            return false;
        }
        try (final InputStream in = manager.read(path))
        {
            return in != null;
        }
        catch (final Exception ignored)
        {
            return false;
        }
    }

    private static String resolveRelativePath(final Class<?> testClass, final String rawPath)
    {
        if (rawPath.startsWith("/"))
        {
            return rawPath.substring(1);
        }
        final String packagePath = testClass != null ? testClass.getPackageName().replace('.', '/') : "";
        if (!packagePath.isEmpty() && !rawPath.contains("/"))
        {
            return packagePath + "/" + rawPath;
        }
        return rawPath;
    }

    /**
     * Resolves the {@link AiProvider} annotation by inspecting the method, class hierarchy,
     * or enclosing package.
     *
     * @param method the test method, if available
     * @param testClass the test class, if available
     * @return the resolved {@link AiProvider} annotation, or {@code null} if none is found
     */
    private static AiProvider findAiProviderAnnotation(final Method method, final Class<?> testClass)
    {
        if (method != null)
        {
            final AiProvider methodAnn = method.getAnnotation(AiProvider.class);
            if (methodAnn != null)
            {
                return methodAnn;
            }
        }
        if (testClass != null)
        {
            Class<?> current = testClass;
            while (current != null && current != Object.class)
            {
                final AiProvider classAnn = current.getAnnotation(AiProvider.class);
                if (classAnn != null)
                {
                    return classAnn;
                }
                current = current.getSuperclass();
            }
            final Package pkg = testClass.getPackage();
            if (pkg != null)
            {
                final AiProvider pkgAnn = pkg.getAnnotation(AiProvider.class);
                if (pkgAnn != null)
                {
                    return pkgAnn;
                }
            }
        }
        return null;
    }
}
