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
package com.xceptance.aura.report;

import com.xceptance.aura.AuraManagerApplication;
import com.xceptance.aura.config.AuraGlobalModelAdvice;
import com.xceptance.aura.mcp.tool.AuraAnalyticsToolService;
import com.xceptance.aura.report.entity.TestRunEntity;
import com.xceptance.aura.report.entity.TestRunTagEntity;
import com.xceptance.aura.report.repository.TestRunRepository;
import com.xceptance.aura.report.repository.TestRunTagRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.ui.ConcurrentModel;
import org.springframework.ui.Model;
import org.springframework.web.context.WebApplicationContext;

/**
 * Spring Boot and H2 integration tests verifying bounded SQL run queries, tag hydration limits,
 * and consistent tag-derived batch search behavior for GitLab #149.
 *
 * @author AI-generated: Neon
 * @author Xceptance GmbH 2026
 */
@SpringBootTest(
    classes = {AuraManagerApplication.class, BoundedRunQueriesIntegrationTest.SqlInspectorConfig.class},
    properties = {
        "aura.report.storage.runs.base-dir=target/test-empty-runs-bounded-query",
        "aura.report.storage.attachments.local.base-dir=target/test-empty-attachments-bounded-query/"
    })
public class BoundedRunQueriesIntegrationTest
{
    private static final Pattern FROM_TEST_RUN_PATTERN = Pattern.compile("\\bfrom\\s+test_run\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern BOUNDED_SQL_PATTERN = Pattern.compile("\\b(fetch\\s+first|limit)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern FROM_TEST_RUN_TAG_PATTERN = Pattern.compile("\\bfrom\\s+test_run_tag\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern RUN_ID_IN_CLAUSE_PATTERN = Pattern.compile("\\brun_id\\s+in\\s*\\(([^)]*)\\)", Pattern.CASE_INSENSITIVE);

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private TestRunRepository runRepository;

    @Autowired
    private TestRunTagRepository tagRepository;

    @Autowired
    private AuraGlobalModelAdvice auraGlobalModelAdvice;

    @Autowired
    private AuraAnalyticsToolService analyticsToolService;

    @Autowired
    private SqlCaptureInspector sqlInspector;

    private MockMvc mockMvc;

    /**
     * Test configuration registering a Hibernate {@link StatementInspector} to record executed SQL statements.
     */
    @TestConfiguration
    public static class SqlInspectorConfig
    {
        @Bean
        public SqlCaptureInspector sqlCaptureInspector()
        {
            return new SqlCaptureInspector();
        }

        @Bean
        public HibernatePropertiesCustomizer hibernateStatementInspectorCustomizer(final SqlCaptureInspector inspector)
        {
            return hibernateProperties -> hibernateProperties.put(AvailableSettings.STATEMENT_INSPECTOR, inspector);
        }
    }

    /**
     * Thread-safe Hibernate {@link StatementInspector} capturing executed SQL statements per test assertion.
     */
    public static class SqlCaptureInspector implements StatementInspector
    {
        private static final long serialVersionUID = 1L;
        private final CopyOnWriteArrayList<String> capturedSql = new CopyOnWriteArrayList<>();

        @Override
        public String inspect(final String sql)
        {
            if (sql != null)
            {
                capturedSql.add(sql);
            }
            return sql;
        }

        public void clear()
        {
            capturedSql.clear();
        }

        public List<String> snapshot()
        {
            return new ArrayList<>(capturedSql);
        }
    }

    @BeforeEach
    public void setUp()
    {
        tagRepository.deleteAll();
        runRepository.deleteAll();
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();

        final List<TestRunEntity> runs = new ArrayList<>();
        final List<TestRunTagEntity> tags = new ArrayList<>();
        for (int i = 0; i < 24; i++)
        {
            final String runId = String.format(Locale.ROOT, "run_hist_%02d", i);
            final TestRunEntity run = new TestRunEntity();
            run.setId(runId);
            run.setBatchName("Checkout");
            run.setStatus("COMPLETED");
            run.setEnvironment("staging");
            run.setBrowsersCsv("Chrome");
            run.setLocalesCsv("en_US");
            run.setAreasCsv("Storefront");
            run.setTotalTests(4);
            run.setPassedCount(4);
            run.setIsDeleted(false);
            run.setStartTimeMs(1_700_000_000_000L + (i * 1_000L));
            runs.add(run);
            tags.add(new TestRunTagEntity(runId, "Browser", "Chrome"));
        }

        final TestRunEntity tagDerivedRun = new TestRunEntity();
        tagDerivedRun.setId("run_tag_derived");
        tagDerivedRun.setBatchName("Default");
        tagDerivedRun.setStatus("COMPLETED");
        tagDerivedRun.setEnvironment("staging");
        tagDerivedRun.setBrowsersCsv("Chrome");
        tagDerivedRun.setLocalesCsv("en_US");
        tagDerivedRun.setAreasCsv("Storefront");
        tagDerivedRun.setTotalTests(1);
        tagDerivedRun.setPassedCount(1);
        tagDerivedRun.setIsDeleted(false);
        tagDerivedRun.setStartTimeMs(1_700_000_100_000L);
        runs.add(tagDerivedRun);
        tags.add(new TestRunTagEntity("run_tag_derived", "Suite", "TagDerivedSuite"));

        runRepository.saveAll(runs);
        tagRepository.saveAll(tags);
    }

    @AfterEach
    public void tearDown()
    {
        tagRepository.deleteAll();
        runRepository.deleteAll();
    }

    @Test
    public void testRestApiEndpointDoesNotTriggerUnboundedRunQueriesViaGlobalModelAdvice() throws Exception
    {
        sqlInspector.clear();
        mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/aura-manager/status"))
            .andExpect(MockMvcResultMatchers.status().isOk());

        final List<String> sqls = sqlInspector.snapshot();
        final int unboundedScans = countUnboundedTestRunScans(sqls);
        final int maxTagPlaceholders = maxTestRunTagInPlaceholders(sqls);
        Assertions.assertAll(
            () -> Assertions.assertEquals(0, unboundedScans,
                "Expected 0 unbounded test_run scans on REST status endpoint, got " + unboundedScans),
            () -> Assertions.assertEquals(0, maxTagPlaceholders,
                "Expected 0 test_run_tag IN placeholders on REST status endpoint, got " + maxTagPlaceholders));
    }

    @Test
    public void testHtmxStatusPanelPollDoesNotTriggerUnboundedRunQueries() throws Exception
    {
        sqlInspector.clear();
        mockMvc.perform(MockMvcRequestBuilders.get("/api/status/panel").header("HX-Request", "true"))
            .andExpect(MockMvcResultMatchers.status().isOk());

        final List<String> sqls = sqlInspector.snapshot();
        final int unboundedScans = countUnboundedTestRunScans(sqls);
        final int maxTagPlaceholders = maxTestRunTagInPlaceholders(sqls);
        Assertions.assertAll(
            () -> Assertions.assertEquals(0, unboundedScans,
                "Expected 0 unbounded test_run scans on HTMX status poll, got " + unboundedScans),
            () -> Assertions.assertTrue(maxTagPlaceholders <= 5,
                "Expected test_run_tag IN placeholders <= 5 on HTMX status poll, got " + maxTagPlaceholders));
    }

    @Test
    public void testGlobalModelAdvicePageAttributesBoundRunQueriesAndTagHydration()
    {
        sqlInspector.clear();
        final Model model = new ConcurrentModel();
        auraGlobalModelAdvice.addGlobalAttributes(model);

        final List<String> sqls = sqlInspector.snapshot();
        final int unboundedScans = countUnboundedTestRunScans(sqls);
        final int maxTagPlaceholders = maxTestRunTagInPlaceholders(sqls);
        Assertions.assertAll(
            () -> Assertions.assertEquals(Boolean.TRUE, model.getAttribute("hasRunContext")),
            () -> Assertions.assertEquals("run_tag_derived", model.getAttribute("activeRunId")),
            () -> Assertions.assertEquals(0, unboundedScans,
                "Expected 0 unbounded test_run scans in AuraGlobalModelAdvice, got " + unboundedScans),
            () -> Assertions.assertTrue(maxTagPlaceholders <= 5,
                "Expected test_run_tag IN placeholders <= 5 in AuraGlobalModelAdvice, got " + maxTagPlaceholders));
    }

    @Test
    public void testFilteredListRunsExecutesBoundedSqlAndHydratesOnlyReturnedSlice()
    {
        sqlInspector.clear();
        final Map<String, Object> result = analyticsToolService.listRuns("COMPLETED", null, null, 3);

        final List<String> sqls = sqlInspector.snapshot();
        final int unboundedScans = countUnboundedTestRunScans(sqls);
        final int maxTagPlaceholders = maxTestRunTagInPlaceholders(sqls);
        Assertions.assertAll(
            () -> Assertions.assertEquals(3, result.get("returned")),
            () -> Assertions.assertEquals(25L, ((Number) result.get("totalMatching")).longValue()),
            () -> Assertions.assertEquals(0, unboundedScans,
                "Expected 0 unbounded test_run scans in filtered listRuns(status='COMPLETED'), got " + unboundedScans),
            () -> Assertions.assertTrue(maxTagPlaceholders <= 3,
                "Expected test_run_tag IN placeholders <= 3 for limit=3, got " + maxTagPlaceholders));
    }

    @Test
    public void testFilteredListRunsSearchMatchesTagDerivedSuiteNameConsistentlyWithBatchFilter()
    {
        sqlInspector.clear();
        final Map<String, Object> batchResult = analyticsToolService.listRuns(null, "TagDerivedSuite", null, 5);
        final List<String> batchSqls = sqlInspector.snapshot();

        sqlInspector.clear();
        final Map<String, Object> searchResult = analyticsToolService.listRuns(null, null, "TagDerivedSuite", 5);
        final List<String> searchSqls = sqlInspector.snapshot();

        @SuppressWarnings("unchecked")
        final List<Map<String, Object>> batchRuns = (List<Map<String, Object>>) batchResult.get("runs");
        @SuppressWarnings("unchecked")
        final List<Map<String, Object>> searchRuns = (List<Map<String, Object>>) searchResult.get("runs");

        final int batchUnboundedScans = countUnboundedTestRunScans(batchSqls);
        final int batchMaxTagPlaceholders = maxTestRunTagInPlaceholders(batchSqls);
        final int searchUnboundedScans = countUnboundedTestRunScans(searchSqls);
        final int searchMaxTagPlaceholders = maxTestRunTagInPlaceholders(searchSqls);

        Assertions.assertAll(
            () -> Assertions.assertEquals(1L, ((Number) batchResult.get("totalMatching")).longValue()),
            () -> Assertions.assertEquals(1, batchResult.get("returned")),
            () -> Assertions.assertEquals(1, batchRuns.size()),
            () -> {
                if (!batchRuns.isEmpty())
                {
                    Assertions.assertEquals("run_tag_derived", batchRuns.get(0).get("runId"));
                    Assertions.assertEquals("TagDerivedSuite", batchRuns.get(0).get("batchName"));
                }
            },
            () -> Assertions.assertEquals(1L, ((Number) searchResult.get("totalMatching")).longValue(),
                "search='TagDerivedSuite' should match tag-derived Suite batch consistently with batchName filter"),
            () -> Assertions.assertEquals(1, searchResult.get("returned")),
            () -> Assertions.assertEquals(1, searchRuns.size()),
            () -> {
                if (!searchRuns.isEmpty())
                {
                    Assertions.assertEquals("run_tag_derived", searchRuns.get(0).get("runId"));
                    Assertions.assertEquals("TagDerivedSuite", searchRuns.get(0).get("batchName"));
                }
            },
            () -> Assertions.assertEquals(0, batchUnboundedScans,
                "Expected 0 unbounded test_run scans in batchName filter, got " + batchUnboundedScans),
            () -> Assertions.assertTrue(batchMaxTagPlaceholders <= 5,
                "Expected test_run_tag IN placeholders <= 5 in batchName filter, got " + batchMaxTagPlaceholders),
            () -> Assertions.assertEquals(0, searchUnboundedScans,
                "Expected 0 unbounded test_run scans in search filter, got " + searchUnboundedScans),
            () -> Assertions.assertTrue(searchMaxTagPlaceholders <= 5,
                "Expected test_run_tag IN placeholders <= 5 in search filter, got " + searchMaxTagPlaceholders));
    }

    private static int countUnboundedTestRunScans(final List<String> sqls)
    {
        int count = 0;
        for (final String sql : sqls)
        {
            final String lower = sql.toLowerCase(Locale.ROOT);
            if (FROM_TEST_RUN_PATTERN.matcher(lower).find()
                && lower.contains("order by")
                && lower.contains("start_time_ms desc")
                && !BOUNDED_SQL_PATTERN.matcher(lower).find())
            {
                count++;
            }
        }
        return count;
    }

    private static int maxTestRunTagInPlaceholders(final List<String> sqls)
    {
        int maxPlaceholders = 0;
        for (final String sql : sqls)
        {
            if (FROM_TEST_RUN_TAG_PATTERN.matcher(sql).find())
            {
                final Matcher matcher = RUN_ID_IN_CLAUSE_PATTERN.matcher(sql);
                if (matcher.find())
                {
                    final String inBody = matcher.group(1);
                    int placeholders = 0;
                    for (int i = 0; i < inBody.length(); i++)
                    {
                        if (inBody.charAt(i) == '?')
                        {
                            placeholders++;
                        }
                    }
                    if (placeholders > maxPlaceholders)
                    {
                        maxPlaceholders = placeholders;
                    }
                }
            }
        }
        return maxPlaceholders;
    }
}
