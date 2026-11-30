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
package org.neodymium.ai.integration;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.integration.live.PrelinterRuleMatrixLiveTest;
import org.neodymium.ai.junit.AiDataSet;
import org.neodymium.ai.junit.AiInlinePlaybook;
import org.neodymium.ai.junit.AiLinter;
import org.neodymium.ai.junit.AiMode;
import org.neodymium.ai.junit.AiPlaybook;
import org.yaml.snakeyaml.Yaml;

/**
 * Verifies structural integrity of the split E2E live test classes: complete and disjoint
 * dataset partitioning for split registration suites, {@code @Tag("LiveAPI")} and distinct
 * class-per-directory names across all split classes, and explicit {@code @AiLinter(true)}
 * opt-in on {@link PrelinterRuleMatrixLiveTest}.
 *
 * @author AI-generated: Gemini
 * @author Xceptance GmbH 2026
 */
public class ParallelTestSplitIntegrityTest
{
    private static final String INTEGRATION_PACKAGE = "org.neodymium.ai.integration.";

    private static final List<String> NEW_SPLIT_CLASSES = List.of(
        "verla.demo.AutoTranslateCheckoutJudgeIntegrationTest",
        "verla.demo.AutoTranslateCheckoutOutcomeIntegrationTest",
        "verla.demo.AutoTranslateCheckoutFullIntegrationTest",
        "verla.register.full.RegisterEuropeWestTest",
        "verla.register.full.RegisterNordicsJapanTest",
        "verla.register.basic.RegisterNordicsEastTest",
        "verla.homepage.full.HomepageAllDataSetsTest",
        "verla.homepage.outcome.HomepageAllDataSetsTest",
        "verla.homepage.judge.HomepageAllDataSetsTest",
        "verla.cart.full.CartAllDataSetsTest",
        "verla.cart.basic.CartAllDataSetsTest",
        "verla.cart.judge.CartAllDataSetsTest",
        "verla.search.full.SearchAllDataSetsTest",
        "verla.search.judge.SearchAllDataSetsTest",
        "live.AssertStateAndContentIntegrationTest",
        "live.AssertFailureIntegrationTest",
        "live.OrdinalComponentIntegrationTest"
    );

    private static final List<String> SPLIT_ORIGIN_CLASSES = List.of(
        "verla.demo.AutoTranslateCheckoutIntegrationTest",
        "verla.register.full.RegisterTest",
        "verla.register.basic.RegisterTest",
        "verla.homepage.full.HomepageTest",
        "verla.homepage.outcome.HomepageTest",
        "verla.homepage.judge.HomepageTest",
        "verla.cart.full.CartTest",
        "verla.cart.basic.CartTest",
        "verla.cart.judge.CartTest",
        "verla.search.full.SearchTest",
        "verla.search.judge.SearchTest",
        "live.AssertIntegrationTest",
        "live.OrdinalIntegrationTest"
    );

    /**
     * Verifies that split {@code verla.register.full} and {@code verla.register.basic} classes
     * cover every dataset ID in {@code verla/RegisterTest.yaml} without omissions or duplicates.
     *
     * @throws IOException if reading the YAML playbook fails
     * @throws ClassNotFoundException if any split test class cannot be loaded
     */
    @Test
    public void testRegisterSplitCoversAllYamlDatasetsWithoutOverlapOrOmission() throws IOException, ClassNotFoundException
    {
        final Set<String> expectedDatasetIds = loadRegisterYamlDatasetIds();
        Assertions.assertEquals(9, expectedDatasetIds.size(),
            "Expected 9 dataset entries in verla/RegisterTest.yaml, found: " + expectedDatasetIds);

        final List<Class<?>> fullSplit = List.of(
            loadIntegrationClass("verla.register.full.RegisterTest"),
            loadIntegrationClass("verla.register.full.RegisterEuropeWestTest"),
            loadIntegrationClass("verla.register.full.RegisterNordicsJapanTest")
        );
        verifyRegisterDatasetPartition("verla.register.full", fullSplit, expectedDatasetIds);

        final List<Class<?>> basicSplit = List.of(
            loadIntegrationClass("verla.register.basic.RegisterTest"),
            loadIntegrationClass("verla.register.basic.RegisterNordicsEastTest")
        );
        verifyRegisterDatasetPartition("verla.register.basic", basicSplit, expectedDatasetIds);
    }

    /**
     * Verifies that every split test class retains {@code @Tag("LiveAPI")} and has a distinct
     * simple class name within its effective {@code recordingDirectory}.
     *
     * @throws ClassNotFoundException if any split class cannot be loaded
     */
    @Test
    public void testAllSplitLiveClassesCarryLiveApiTagAndDistinctRecordingNames() throws ClassNotFoundException
    {
        for (final String relativeName : NEW_SPLIT_CLASSES)
        {
            final Class<?> testClass = loadIntegrationClass(relativeName);
            final Set<String> tags = new LinkedHashSet<>();
            for (final Tag tag : testClass.getAnnotationsByType(Tag.class))
            {
                tags.add(tag.value());
            }
            Assertions.assertTrue(tags.contains("LiveAPI"),
                "Split class must retain @Tag(\"LiveAPI\"): " + testClass.getName());
        }

        final Map<String, Set<String>> simpleNamesByRecordingDir = new LinkedHashMap<>();
        final List<String> allSplitGroupClasses = new ArrayList<>(SPLIT_ORIGIN_CLASSES);
        allSplitGroupClasses.addAll(NEW_SPLIT_CLASSES);

        for (final String relativeName : allSplitGroupClasses)
        {
            final Class<?> testClass = loadIntegrationClass(relativeName);
            final AiPlaybook playbook = testClass.getAnnotation(AiPlaybook.class);
            final String recDir = (playbook != null && !playbook.recordingDirectory().isBlank())
                ? playbook.recordingDirectory().trim()
                : "<default>";
            final Set<String> namesInDir = simpleNamesByRecordingDir.computeIfAbsent(recDir, ignored -> new LinkedHashSet<>());
            final boolean added = namesInDir.add(testClass.getSimpleName());
            Assertions.assertTrue(added,
                "Duplicate simple class name '" + testClass.getSimpleName() + "' inside recordingDirectory '" + recDir + "'");
        }
    }

    /**
     * Verifies that every test method in {@link PrelinterRuleMatrixLiveTest} explicitly enables
     * {@code @AiLinter(true)} so Surefire's default linter opt-out cannot disable linter coverage.
     */
    @Test
    public void testPrelinterMatrixExplicitlyEnablesLinterPerMethod()
    {
        int verifiedMethodCount = 0;
        for (final Method method : PrelinterRuleMatrixLiveTest.class.getDeclaredMethods())
        {
            final boolean isPlaybookTestMethod = method.isAnnotationPresent(AiInlinePlaybook.class)
                || method.isAnnotationPresent(AiPlaybook.class)
                || method.isAnnotationPresent(AiMode.class);
            if (!isPlaybookTestMethod)
            {
                continue;
            }
            verifiedMethodCount++;
            final AiLinter linter = method.getAnnotation(AiLinter.class);
            Assertions.assertNotNull(linter,
                "Prelinter test method must declare @AiLinter(true): " + method.getName());
            final boolean hasTrueVariant = containsTrue(linter.value());
            Assertions.assertTrue(hasTrueVariant,
                "Prelinter test method must enable @AiLinter(true): " + method.getName());
        }
        Assertions.assertTrue(verifiedMethodCount >= 13,
            "Expected at least 13 @AiLinter(true) rule matrix methods on PrelinterRuleMatrixLiveTest, found: " + verifiedMethodCount);
    }

    private static Class<?> loadIntegrationClass(final String relativeName) throws ClassNotFoundException
    {
        return Class.forName(INTEGRATION_PACKAGE + relativeName, false, Thread.currentThread().getContextClassLoader());
    }

    private static boolean containsTrue(final boolean[] values)
    {
        for (final boolean value : values)
        {
            if (value)
            {
                return true;
            }
        }
        return false;
    }

    private static void verifyRegisterDatasetPartition(
        final String suiteName,
        final List<Class<?>> classes,
        final Set<String> expectedDatasetIds)
    {
        final Set<String> seenIds = new LinkedHashSet<>();
        for (final Class<?> testClass : classes)
        {
            final AiDataSet[] filters = testClass.getAnnotationsByType(AiDataSet.class);
            Assertions.assertTrue(filters.length > 0,
                suiteName + " split class missing @AiDataSet filter: " + testClass.getName());

            for (final AiDataSet filter : filters)
            {
                final List<String> values = new ArrayList<>();
                values.addAll(Arrays.asList(filter.value()));
                values.addAll(Arrays.asList(filter.include()));
                Assertions.assertFalse(values.isEmpty(),
                    suiteName + " @AiDataSet on " + testClass.getName() + " must declare dataset IDs");

                for (final String id : values)
                {
                    Assertions.assertTrue(expectedDatasetIds.contains(id),
                        suiteName + " references unknown dataset ID '" + id + "' on " + testClass.getName());
                    Assertions.assertTrue(seenIds.add(id),
                        suiteName + " duplicates dataset ID '" + id + "' across split classes (conflict at " + testClass.getName() + ")");
                }
            }
        }

        Assertions.assertEquals(expectedDatasetIds, seenIds,
            suiteName + " split classes must cover exact dataset union from verla/RegisterTest.yaml");
    }

    private static Set<String> loadRegisterYamlDatasetIds() throws IOException
    {
        final String yamlContent = readRegisterYamlContent();
        final Yaml yaml = new Yaml();
        final Object parsed = yaml.load(yamlContent);
        Assertions.assertInstanceOf(Map.class, parsed, "Expected top-level YAML map in verla/RegisterTest.yaml");

        final Map<?, ?> root = (Map<?, ?>) parsed;
        final Object dataObj = root.get("data");
        Assertions.assertInstanceOf(List.class, dataObj, "Expected 'data' list in verla/RegisterTest.yaml");

        final Set<String> ids = new LinkedHashSet<>();
        for (final Object entryObj : (List<?>) dataObj)
        {
            if (entryObj instanceof final Map<?, ?> entryMap)
            {
                final Object idObj = entryMap.get("testId");
                if (idObj != null)
                {
                    ids.add(String.valueOf(idObj));
                }
            }
        }
        return ids;
    }

    private static String readRegisterYamlContent() throws IOException
    {
        try (final InputStream stream = ParallelTestSplitIntegrityTest.class.getResourceAsStream("/verla/RegisterTest.yaml"))
        {
            if (stream != null)
            {
                return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            }
        }

        final Path fromMonorepoRoot = Path.of("neodymium-e2e-tests/src/test/resources/verla/RegisterTest.yaml");
        if (Files.isRegularFile(fromMonorepoRoot))
        {
            return Files.readString(fromMonorepoRoot, StandardCharsets.UTF_8);
        }

        final Path fromModuleRoot = Path.of("src/test/resources/verla/RegisterTest.yaml");
        if (Files.isRegularFile(fromModuleRoot))
        {
            return Files.readString(fromModuleRoot, StandardCharsets.UTF_8);
        }

        throw new IOException("Could not locate verla/RegisterTest.yaml on classpath or workspace paths");
    }
}
