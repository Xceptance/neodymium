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
package org.neodymium.ai.config;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.client.ReasoningEffort;
import org.neodymium.ai.client.ResponseSchema;
import org.neodymium.ai.model.SessionData;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.util.Neodymium;

/**
 * Unit tests for {@link AiConfiguration}.
 * Validates property resolution, environment variable camelCase mapping, and instance caching.
 *
 * @author AI-generated: Gemini 3.6 Flash
 * @author Xceptance GmbH 2026
 */
public class AiConfigurationTest
{
    @BeforeEach
    @AfterEach
    public void resetConfig()
    {
        ExecutionContext.setActiveContext(null);
        Neodymium.clearThreadContext();
        AiConfiguration.resetInstance();
        System.clearProperty("neodymium.ai.executionMode");
        System.clearProperty("neodymium.ai.timeoutSeconds");
        System.clearProperty("neodymium.ai.execution.mode");
        System.clearProperty("neodymium.ai.timeout.seconds");
        System.clearProperty("neodymium.ai.visualRca.enabled");
        System.clearProperty("neodymium.ai.interactive");
        System.clearProperty("neodymium.managerActive");
        System.clearProperty("neodymium.ai.consoleExecutionLogs.directory");
        System.clearProperty("neodymium.ai.consoleExecutionLogs.captureGlobalLog");
        System.clearProperty("neodymium.ai.consoleLog.directory");
        System.clearProperty("neodymium.ai.storageRuns.directory");
        System.clearProperty("aura.report.storage.runs.base-dir");
        System.clearProperty("neodymium.ai.report.disk.directory");
        System.clearProperty("neodymium.ai.reportDirectory");
        System.clearProperty("neodymium.ai.replay.delayScale");
        System.clearProperty("neodymium.ai.replay.useRecordedDelays");
        System.clearProperty("neodymium.ai.ssim.minScore");
        System.clearProperty(AiConfiguration.PROP_COORDINATE_SSIM_MIN_SCORE);
        System.clearProperty("neodymium.ai.visual.threshold");
        System.clearProperty("neodymium.ai.visual.minScore");
        System.clearProperty("neodymium.ai.reasoningEffort");
        System.clearProperty("neodymium.ai.thinkingLevel");
        System.clearProperty("neodymium.ai.execution.reasoningEffort");
        System.clearProperty("neodymium.ai.execution.thinkingLevel");
        System.clearProperty("neodymium.ai.linter.reasoningEffort");
        System.clearProperty("neodymium.ai.linter.thinkingLevel");
        System.clearProperty("neodymium.ai.replay.captureScreenshots");
        System.clearProperty("neodymium.ai.maxOutputTokens");
        System.clearProperty("neodymium.ai.linter.maxOutputTokens");
        System.clearProperty("neodymium.ai.judge.maxOutputTokens");
        System.clearProperty("neodymium.ai.assertion.maxOutputTokens");
        System.clearProperty("neodymium.ai.verification.maxOutputTokens");
        System.clearProperty("neodymium.ai.actions.maxOutputTokens");
        System.clearProperty("neodymium.ai.action.maxOutputTokens");
        System.clearProperty("neodymium.ai.text.maxOutputTokens");
        System.clearProperty("neodymium.ai.execution.maxOutputTokens");
        System.clearProperty("neodymium.ai.step.maxTokens");
        System.clearProperty("neodymium.ai.step.maxTurns");
        System.clearProperty("neodymium.ai.communicationLog.enabled");
        System.clearProperty("neodymium.ai.communicationLog");
        System.clearProperty("neodymium.ai.communication.log");
        System.clearProperty("neodymium.ai.staticCustomSecret");
        System.clearProperty("neodymium.ai.customHeader");
        System.clearProperty("neodymium.ai.reentrantKey");
    }

    @Test
    public void testIsInteractiveAndIsManagerActiveDefaultsAndOverrides()
    {
        System.setProperty("neodymium.ai.interactive", "false");
        System.setProperty("neodymium.managerActive", "false");

        final AiConfiguration falseConfig = new AiConfiguration(key -> null);
        assertFalse(falseConfig.isInteractive(), "Interactive mode should be false when set to false.");
        assertFalse(falseConfig.isManagerActive(), "Manager active should be false when set to false.");

        System.setProperty("neodymium.ai.interactive", "true");
        System.setProperty("neodymium.managerActive", "true");

        final AiConfiguration trueConfig = new AiConfiguration(key -> null);
        assertTrue(trueConfig.isInteractive(), "Interactive mode should resolve true when property is set to true outside CI.");
        assertTrue(trueConfig.isManagerActive(), "Manager active should resolve true when property is set to true.");
    }

    @Test
    public void testIsCiEnvironmentDetectsStandardCiVariables()
    {
        assertTrue(new AiConfiguration(Map.of("CI", "true")::get).isCiEnvironment(),
            "CI=true should be detected as CI environment.");
        assertTrue(new AiConfiguration(Map.of("GITHUB_ACTIONS", "true")::get).isCiEnvironment(),
            "GITHUB_ACTIONS=true should be detected as CI environment.");
        assertTrue(new AiConfiguration(Map.of("GITLAB_CI", "true")::get).isCiEnvironment(),
            "GITLAB_CI=true should be detected as CI environment.");
        assertTrue(new AiConfiguration(Map.of("JENKINS_URL", "https://jenkins.example.com/")::get).isCiEnvironment(),
            "JENKINS_URL should be detected as CI environment.");
    }

    @Test
    public void testIsCiEnvironmentIgnoresUnsetBlankAndFalsyValues()
    {
        assertFalse(new AiConfiguration(key -> null).isCiEnvironment(),
            "No CI variables should not be detected as CI.");
        assertFalse(new AiConfiguration(Map.of("CI", "   ")::get).isCiEnvironment(),
            "Blank CI variable should not be detected as CI.");
        assertFalse(new AiConfiguration(Map.of("CI", "false")::get).isCiEnvironment(),
            "CI=false should not be detected as CI.");
        assertFalse(new AiConfiguration(Map.of("CI", "0")::get).isCiEnvironment(),
            "CI=0 should not be detected as CI.");
        assertFalse(new AiConfiguration(Map.of("GITLAB_CI", "no", "GITHUB_ACTIONS", "off")::get).isCiEnvironment(),
            "Falsy CI variables should not be detected as CI.");
    }

    @Test
    public void testIsInteractiveForcedFalseInCiEnvironments()
    {
        System.setProperty("neodymium.ai.interactive", "true");

        for (final String ciVar : new String[] { "CI", "GITHUB_ACTIONS", "GITLAB_CI", "JENKINS_URL" })
        {
            final String value = "JENKINS_URL".equals(ciVar) ? "https://jenkins.local/" : "true";
            final AiConfiguration ciConfig = new AiConfiguration(Map.of(ciVar, value)::get);
            assertFalse(ciConfig.isInteractive(),
                "Interactive mode must be forced false when " + ciVar + " is set.");
            // Verify repeated invocations stay false and remain idempotent
            assertFalse(ciConfig.isInteractive(),
                "Repeated isInteractive() calls in CI must remain false.");
        }

        final AiConfiguration nonCiConfig = new AiConfiguration(Map.of("CI", "false")::get);
        assertTrue(nonCiConfig.isInteractive(),
            "Interactive mode should remain enabled when CI=false.");
    }

    @Test
    public void testVisualRcaEnabledDefaultAndOverride()
    {
        System.setProperty("neodymium.ai.visualRca.enabled", "true");
        AiConfiguration.resetInstance();
        assertTrue(AiConfiguration.getInstance().isVisualRcaEnabled(), "Visual RCA should be enabled when system property is set to true.");

        System.setProperty("neodymium.ai.visualRca.enabled", "false");
        AiConfiguration.resetInstance();
        assertFalse(AiConfiguration.getInstance().isVisualRcaEnabled(), "Visual RCA should be disabled when property is set to false.");
    }


    @Test
    public void testGetInstanceCaching()
    {
        final AiConfiguration instance1 = AiConfiguration.getInstance();
        final AiConfiguration instance2 = AiConfiguration.getInstance();
        assertNotNull(instance1, "Instance should not be null.");
        assertSame(instance1, instance2, "getInstance() should return cached singleton instance.");
    }

    @Test
    public void testResetInstance()
    {
        final AiConfiguration instance1 = AiConfiguration.getInstance();
        AiConfiguration.resetInstance();
        final AiConfiguration instance2 = AiConfiguration.getInstance();
        assertNotSame(instance1, instance2, "resetInstance() should invalidate cached instance.");
    }

    @Test
    public void testSystemPropertyCamelCaseResolution()
    {
        System.setProperty("neodymium.ai.executionMode", "LLM_ONLY");
        System.setProperty("neodymium.ai.timeoutSeconds", "45");

        AiConfiguration.resetInstance();
        final AiConfiguration config = AiConfiguration.getInstance();
        assertEquals(ExecutionMode.LLM_ONLY, config.getExecutionMode(), "Execution mode should resolve from System property.");
        assertEquals(45, config.getTimeoutSeconds("execution"), "Timeout seconds should resolve from System property.");
    }

    @Test
    public void testNormalizedEnvKeyResolution()
    {
        System.setProperty("neodymium.ai.execution.mode", "LLM_RECORDING");
        System.setProperty("neodymium.ai.timeout.seconds", "60");

        AiConfiguration.resetInstance();
        final AiConfiguration config = AiConfiguration.getInstance();
        assertEquals(ExecutionMode.LLM_RECORDING, config.getExecutionMode(), "Dot-separated execution mode should resolve to getExecutionMode().");
        assertEquals(60, config.getTimeoutSeconds("execution"), "Dot-separated timeout should resolve to getTimeoutSeconds().");
    }

    @Test
    public void testPlaceholderSubstitution()
    {
        System.setProperty("MY_TEST_SECRET", "super-secret-key-123");
        System.setProperty("neodymium.ai.testProp", "Prefix-${MY_TEST_SECRET}-Suffix");

        AiConfiguration.resetInstance();
        final AiConfiguration config = AiConfiguration.getInstance();
        assertEquals("Prefix-super-secret-key-123-Suffix", config.getProperty("neodymium.ai.testProp", null),
            "Placeholders in property values should be dynamically substituted.");

        System.clearProperty("MY_TEST_SECRET");
        System.clearProperty("neodymium.ai.testProp");
    }

    @Test
    public void testMaxRetriesAtMaxLevel()
    {
        System.clearProperty("neodymium.ai.maxRetriesAtMaxLevel");
        AiConfiguration.resetInstance();

        final AiConfiguration defaultConfig = AiConfiguration.getInstance();
        assertEquals(1, defaultConfig.getMaxRetriesAtMaxLevel(), "Max retries at max level should default to 1.");

        System.setProperty("neodymium.ai.maxRetriesAtMaxLevel", "3");
        AiConfiguration.resetInstance();

        final AiConfiguration customConfig = AiConfiguration.getInstance();
        assertEquals(3, customConfig.getMaxRetriesAtMaxLevel(), "Max retries at max level should resolve custom value.");

        System.clearProperty("neodymium.ai.maxRetriesAtMaxLevel");
    }

    @Test
    public void testStepTimeoutSecondsResolution()
    {
        System.clearProperty("neodymium.ai.step.timeoutSeconds");
        System.clearProperty("neodymium.ai.step.timeout.seconds");
        System.clearProperty("neodymium.ai.timeoutSeconds");
        AiConfiguration.resetInstance();

        final AiConfiguration defaultConfig = AiConfiguration.getInstance();
        assertEquals(120, defaultConfig.getStepTimeoutSeconds(), "Step timeout should default to 120 seconds.");

        System.setProperty("neodymium.ai.step.timeoutSeconds", "75");
        AiConfiguration.resetInstance();
        final AiConfiguration customConfig = AiConfiguration.getInstance();
        assertEquals(75, customConfig.getStepTimeoutSeconds(), "Step timeout should resolve custom setting.");

        System.clearProperty("neodymium.ai.step.timeoutSeconds");
        System.setProperty("neodymium.ai.step.timeout.seconds", "95");
        AiConfiguration.resetInstance();
        final AiConfiguration normalizedConfig = AiConfiguration.getInstance();
        assertEquals(95, normalizedConfig.getStepTimeoutSeconds(), "Normalized step timeout should resolve.");

        System.clearProperty("neodymium.ai.step.timeout.seconds");
        AiConfiguration.resetInstance();
    }

    @Test
    public void testConsoleExecutionLogsDirectoryDefaultAndOverride()
    {
        AiConfiguration.resetInstance();
        final AiConfiguration defaultConfig = AiConfiguration.getInstance();
        final String expectedDefault = System.getProperty("allure.results.directory", "target/aura-sandbox/allure-results");
        assertEquals(expectedDefault, defaultConfig.getConsoleExecutionLogsDirectory(),
            "Console execution logs directory should fall back to default path.");

        System.setProperty("neodymium.ai.consoleExecutionLogs.directory", "target/custom-console-logs");
        AiConfiguration.resetInstance();
        final AiConfiguration customConfig = AiConfiguration.getInstance();
        assertEquals("target/custom-console-logs", customConfig.getConsoleExecutionLogsDirectory(),
            "Console execution logs directory should resolve custom configured folder path.");
    }

    @Test
    public void testAuraStorageRunsDirectoryResolution()
    {
        AiConfiguration.resetInstance();
        final AiConfiguration defaultConfig = AiConfiguration.getInstance();
        assertEquals("storage/runs", defaultConfig.getAuraStorageRunsDirectory(),
            "Aura storage runs directory should default to storage/runs.");

        System.setProperty("aura.report.storage.runs.base-dir", "custom/aura-runs");
        AiConfiguration.resetInstance();
        assertEquals("custom/aura-runs", AiConfiguration.getInstance().getAuraStorageRunsDirectory(),
            "Aura storage runs directory should resolve aura.report.storage.runs.base-dir override.");

        System.setProperty("neodymium.ai.storageRuns.directory", "custom/neo-runs");
        AiConfiguration.resetInstance();
        assertEquals("custom/neo-runs", AiConfiguration.getInstance().getAuraStorageRunsDirectory(),
            "Aura storage runs directory should resolve neodymium.ai.storageRuns.directory override with higher priority.");
    }

    @Test
    public void testConsoleExecutionLogsCaptureGlobalLogDefaultAndOverride()
    {
        AiConfiguration.resetInstance();
        assertFalse(AiConfiguration.getInstance().isConsoleExecutionLogsCaptureGlobalLogEnabled(),
            "Global log fallback capture should default to false to prevent per-step disk spam.");

        System.setProperty("neodymium.ai.consoleExecutionLogs.captureGlobalLog", "true");
        AiConfiguration.resetInstance();
        assertTrue(AiConfiguration.getInstance().isConsoleExecutionLogsCaptureGlobalLogEnabled(),
            "Global log fallback capture should return true when explicitly enabled.");
    }

    @Test
    public void testDiskReportDirectoryDefaultAndOverrides()
    {
        AiConfiguration.resetInstance();
        final AiConfiguration defaultConfig = AiConfiguration.getInstance();
        final String expectedDefault = defaultConfig.getProperty("neodymium.ai.report.disk.directory", "target/ai-reports");
        assertEquals(expectedDefault, defaultConfig.getDiskReportDirectory(),
            "Disk report directory should default to configured default path.");

        System.setProperty("neodymium.ai.report.disk.directory", "target/custom-ai-reports");
        AiConfiguration.resetInstance();
        final AiConfiguration customConfig = AiConfiguration.getInstance();
        assertEquals("target/custom-ai-reports", customConfig.getDiskReportDirectory(),
            "Disk report directory should resolve property override.");
    }

    @Test
    public void testReplayDelayScaleAndUseRecordedDelays()
    {
        AiConfiguration.resetInstance();
        final AiConfiguration defaultConfig = AiConfiguration.getInstance();
        assertEquals(0.0, defaultConfig.getReplayDelayScale(), 0.001, "Delay scale should default to 0.0 (disabled).");
        assertFalse(defaultConfig.isUseRecordedDelays(), "isUseRecordedDelays should default to false.");

        System.setProperty("neodymium.ai.replay.delayScale", "0.5");
        AiConfiguration.resetInstance();
        final AiConfiguration scaledConfig = AiConfiguration.getInstance();
        assertEquals(0.5, scaledConfig.getReplayDelayScale(), 0.001, "Delay scale should resolve 0.5.");
        assertTrue(scaledConfig.isUseRecordedDelays(), "isUseRecordedDelays should be true when delayScale > 0.0.");

        System.setProperty("neodymium.ai.replay.delayScale", "0.0");
        System.setProperty("neodymium.ai.replay.useRecordedDelays", "true");
        AiConfiguration.resetInstance();
        final AiConfiguration legacyConfig = AiConfiguration.getInstance();
        assertTrue(legacyConfig.isUseRecordedDelays(), "isUseRecordedDelays should be true when legacy flag is true.");

        System.clearProperty("neodymium.ai.replay.delayScale");
        System.clearProperty("neodymium.ai.replay.useRecordedDelays");
    }

    @Test
    public void testVisualSsimMinScoreDefaultsAndAliases()
    {
        AiConfiguration.resetInstance();
        final AiConfiguration defaultConfig = AiConfiguration.getInstance();
        assertEquals(0.99, defaultConfig.getVisualSsimMinScore(), 0.001, "SSIM min score should default to 0.99");

        System.setProperty("neodymium.ai.visual.minScore", "0.93");
        AiConfiguration.resetInstance();
        assertEquals(0.93, AiConfiguration.getInstance().getVisualSsimMinScore(), 0.001, "Should resolve visual.minScore");

        System.setProperty("neodymium.ai.visual.threshold", "0.95");
        AiConfiguration.resetInstance();
        assertEquals(0.95, AiConfiguration.getInstance().getVisualSsimMinScore(), 0.001, "visual.threshold should take precedence over visual.minScore");

        System.setProperty("neodymium.ai.ssim.minScore", "0.98");
        AiConfiguration.resetInstance();
        assertEquals(0.98, AiConfiguration.getInstance().getVisualSsimMinScore(), 0.001, "ssim.minScore should take precedence over aliases");
    }

    @Test
    public void testReasoningEffortResolutionAndAliases()
    {
        AiConfiguration.resetInstance();
        final AiConfiguration defaultConfig = AiConfiguration.getInstance();
        assertEquals(ReasoningEffort.LOW, defaultConfig.getReasoningEffort(), "Execution reasoning effort should default to LOW.");
        assertEquals(ReasoningEffort.MEDIUM, defaultConfig.getLinterReasoningEffort(), "Linter reasoning effort should default to MEDIUM.");

        // Global reasoningEffort
        System.setProperty("neodymium.ai.reasoningEffort", "HIGH");
        AiConfiguration.resetInstance();
        final AiConfiguration globalConfig = AiConfiguration.getInstance();
        assertEquals(ReasoningEffort.HIGH, globalConfig.getReasoningEffort(), "Should resolve global reasoningEffort.");
        assertEquals(ReasoningEffort.HIGH, globalConfig.getLinterReasoningEffort(), "Linter should fall back to global reasoningEffort.");

        // Global thinkingLevel alias
        System.clearProperty("neodymium.ai.reasoningEffort");
        System.setProperty("neodymium.ai.thinkingLevel", "MEDIUM");
        AiConfiguration.resetInstance();
        final AiConfiguration aliasConfig = AiConfiguration.getInstance();
        assertEquals(ReasoningEffort.MEDIUM, aliasConfig.getReasoningEffort(), "Should resolve global thinkingLevel alias.");
        assertEquals(ReasoningEffort.MEDIUM, aliasConfig.getLinterReasoningEffort(), "Linter should fall back to global thinkingLevel alias.");

        // Precedence: reasoningEffort over thinkingLevel
        System.setProperty("neodymium.ai.reasoningEffort", "HIGH");
        System.setProperty("neodymium.ai.thinkingLevel", "LOW");
        AiConfiguration.resetInstance();
        final AiConfiguration precConfig = AiConfiguration.getInstance();
        assertEquals(ReasoningEffort.HIGH, precConfig.getReasoningEffort(), "reasoningEffort should take precedence over thinkingLevel.");

        // Role override: execution role over global
        System.setProperty("neodymium.ai.execution.reasoningEffort", "OFF");
        AiConfiguration.resetInstance();
        final AiConfiguration roleConfig = AiConfiguration.getInstance();
        assertEquals(ReasoningEffort.OFF, roleConfig.getReasoningEffort(), "Role-specific execution reasoningEffort should override global.");
        assertEquals(ReasoningEffort.HIGH, roleConfig.getLinterReasoningEffort(), "Linter should still resolve global HIGH.");

        // Role alias: execution.thinkingLevel
        System.clearProperty("neodymium.ai.execution.reasoningEffort");
        System.setProperty("neodymium.ai.execution.thinkingLevel", "MINIMAL");
        AiConfiguration.resetInstance();
        final AiConfiguration roleAliasConfig = AiConfiguration.getInstance();
        assertEquals(ReasoningEffort.OFF, roleAliasConfig.getReasoningEffort(), "MINIMAL alias should map to OFF.");

        // Parse aliases
        assertEquals(ReasoningEffort.OFF, AiConfiguration.parseReasoningEffort("off"));
        assertEquals(ReasoningEffort.OFF, AiConfiguration.parseReasoningEffort("minimal"));
        assertEquals(ReasoningEffort.OFF, AiConfiguration.parseReasoningEffort("NONE"));
        assertEquals(ReasoningEffort.LOW, AiConfiguration.parseReasoningEffort("low"));
        assertEquals(ReasoningEffort.MEDIUM, AiConfiguration.parseReasoningEffort("Medium"));
        assertEquals(ReasoningEffort.HIGH, AiConfiguration.parseReasoningEffort("HIGH"));
        assertNull(AiConfiguration.parseReasoningEffort("invalid-value"));
        assertNull(AiConfiguration.parseReasoningEffort(null));
        assertNull(AiConfiguration.parseReasoningEffort("   "));
    }

    @Test
    public void testGetAllProperties()
    {
        System.setProperty("neodymium.ai.testCustomProp", "activeValue123");
        AiConfiguration.resetInstance();
        final AiConfiguration config = AiConfiguration.getInstance();
        final Map<String, String> all = config.getAllProperties();

        assertNotNull(all, "Properties snapshot should not be null.");
        assertTrue(all.containsKey("neodymium.ai.testCustomProp"), "Should contain testCustomProp.");
        assertEquals("activeValue123", all.get("neodymium.ai.testCustomProp"));

        // Verify unmodifiable
        assertThrows(UnsupportedOperationException.class, () -> all.put("neodymium.ai.illegal", "val"),
                     "Returned map must be unmodifiable.");
        assertThrows(UnsupportedOperationException.class, () -> all.remove("neodymium.ai.testCustomProp"),
                     "Returned map must be unmodifiable.");

        System.clearProperty("neodymium.ai.testCustomProp");
    }

    @Test
    public void testIsReplayScreenshotCaptureEnabledDefaultsAndOverrides()
    {
        final AiConfiguration config = AiConfiguration.getInstance();

        // 1. Defaults: replay modes must default to false to prevent multi-megabyte routine screenshot overhead
        assertFalse(config.isReplayScreenshotCaptureEnabled(ExecutionMode.REPLAY_STRICT),
            "REPLAY_STRICT should default to false");
        assertFalse(config.isReplayScreenshotCaptureEnabled(ExecutionMode.REPLAY_WITH_HEALING),
            "REPLAY_WITH_HEALING should default to false");

        // 2. Non-replay modes (live / recording) default to true
        assertTrue(config.isReplayScreenshotCaptureEnabled(ExecutionMode.LLM_ONLY),
            "Live LLM_ONLY mode should default to true");
        assertTrue(config.isReplayScreenshotCaptureEnabled(ExecutionMode.FORCE_RECORDING),
            "FORCE_RECORDING mode should default to true");

        // 3. Explicit property override: true
        System.setProperty("neodymium.ai.replay.captureScreenshots", "true");
        AiConfiguration.resetInstance();
        final AiConfiguration configOverrideTrue = AiConfiguration.getInstance();
        assertTrue(configOverrideTrue.isReplayScreenshotCaptureEnabled(ExecutionMode.REPLAY_STRICT),
            "Property override true should enable screenshot capture in REPLAY_STRICT");
        assertTrue(configOverrideTrue.isReplayScreenshotCaptureEnabled(ExecutionMode.REPLAY_WITH_HEALING),
            "Property override true should enable screenshot capture in REPLAY_WITH_HEALING");

        // 4. Explicit property override: false
        System.setProperty("neodymium.ai.replay.captureScreenshots", "false");
        AiConfiguration.resetInstance();
        final AiConfiguration configOverrideFalse = AiConfiguration.getInstance();
        assertFalse(configOverrideFalse.isReplayScreenshotCaptureEnabled(ExecutionMode.REPLAY_STRICT),
            "Property override false should disable screenshot capture in REPLAY_STRICT");
        assertFalse(configOverrideFalse.isReplayScreenshotCaptureEnabled(ExecutionMode.REPLAY_WITH_HEALING),
            "Property override false should disable screenshot capture in REPLAY_WITH_HEALING");
        assertFalse(configOverrideFalse.isReplayScreenshotCaptureEnabled(ExecutionMode.LLM_ONLY),
            "Property override false should disable screenshot capture even in LLM_ONLY");
    }

    @Test
    public void testGetMaxOutputTokensDefaultsAndOverrides()
    {
        AiConfiguration.resetInstance();
        final AiConfiguration defaultConfig = AiConfiguration.getInstance();

        // 1. Schema defaults
        assertEquals(16384, defaultConfig.getMaxOutputTokens(ResponseSchema.LINTER));
        assertEquals(16384, defaultConfig.getMaxOutputTokens(ResponseSchema.ACTIONS));
        assertEquals(16384, defaultConfig.getMaxOutputTokens(ResponseSchema.ASSERTION));
        assertEquals(8192, defaultConfig.getMaxOutputTokens(ResponseSchema.JUDGE));
        assertEquals(8192, defaultConfig.getMaxOutputTokens(ResponseSchema.TEXT));
        assertEquals(8192, defaultConfig.getMaxOutputTokens((ResponseSchema) null));
        assertEquals(4096, defaultConfig.getMaxOutputTokens("customRole", 4096));

        // 2. Global override applies across schemas lacking explicit role overrides
        System.setProperty("neodymium.ai.maxOutputTokens", "24576");
        AiConfiguration.resetInstance();
        final AiConfiguration globalConfig = AiConfiguration.getInstance();
        assertEquals(24576, globalConfig.getMaxOutputTokens(ResponseSchema.LINTER));
        assertEquals(24576, globalConfig.getMaxOutputTokens(ResponseSchema.JUDGE));
        assertEquals(24576, globalConfig.getMaxOutputTokens((ResponseSchema) null));
        assertEquals(24576, globalConfig.getMaxOutputTokens("customRole", 4096));

        // 3. Per-role overrides take precedence over global override (including role aliases)
        System.setProperty("neodymium.ai.linter.maxOutputTokens", "32768");
        System.setProperty("neodymium.ai.judge.maxOutputTokens", "12288");
        System.setProperty("neodymium.ai.verification.maxOutputTokens", "20480");
        System.setProperty("neodymium.ai.action.maxOutputTokens", "28672");
        System.setProperty("neodymium.ai.execution.maxOutputTokens", "16384");
        AiConfiguration.resetInstance();
        final AiConfiguration roleConfig = AiConfiguration.getInstance();

        assertEquals(32768, roleConfig.getMaxOutputTokens(ResponseSchema.LINTER));
        assertEquals(12288, roleConfig.getMaxOutputTokens(ResponseSchema.JUDGE));
        assertEquals(20480, roleConfig.getMaxOutputTokens(ResponseSchema.ASSERTION));
        assertEquals(28672, roleConfig.getMaxOutputTokens(ResponseSchema.ACTIONS));
        assertEquals(16384, roleConfig.getMaxOutputTokens(ResponseSchema.TEXT));
        assertEquals(32768, roleConfig.getMaxOutputTokens("linter", 8192));

        // Primary role key wins over alias when both are specified
        System.setProperty("neodymium.ai.assertion.maxOutputTokens", "40960");
        AiConfiguration.resetInstance();
        assertEquals(40960, AiConfiguration.getInstance().getMaxOutputTokens(ResponseSchema.ASSERTION));

        // 4. Invalid or non-positive values fall back cleanly
        System.setProperty("neodymium.ai.linter.maxOutputTokens", "0");
        System.setProperty("neodymium.ai.maxOutputTokens", "not-a-number");
        AiConfiguration.resetInstance();
        assertEquals(16384, AiConfiguration.getInstance().getMaxOutputTokens(ResponseSchema.LINTER));

        System.setProperty("neodymium.ai.linter.maxOutputTokens", "-500");
        AiConfiguration.resetInstance();
        assertEquals(16384, AiConfiguration.getInstance().getMaxOutputTokens(ResponseSchema.LINTER));
    }

    @Test
    public void testSessionDataDynamicOverridesPrecedenceAndContextIsolation()
    {
        System.setProperty("neodymium.ai.visualRca.enabled", "true");
        Neodymium.getData().put("neodymium.ai.visualRca.enabled", "true");
        AiConfiguration.resetInstance();

        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("neodymium.ai.visualRca.enabled", false, false);
        sessionData.putDynamic("neodymium.ai.step.maxTokens", 250_000, false);

        ExecutionContext.setActiveContext(new ExecutionContext(sessionData));
        assertFalse(AiConfiguration.getInstance().isVisualRcaEnabled(),
            "SessionData dynamic override false must override Neodymium.getData() and System properties.");
        assertEquals(250_000, AiConfiguration.getInstance().getStepTokenBudget(),
            "SessionData dynamic integer override must resolve in getStepTokenBudget().");

        // Case-insensitive dynamic key lookup
        final SessionData caseInsensitiveSession = new SessionData();
        caseInsensitiveSession.putDynamic("neodymium.ai.visualrca.enabled", false, false);
        ExecutionContext.setActiveContext(new ExecutionContext(caseInsensitiveSession));
        assertFalse(AiConfiguration.getInstance().isVisualRcaEnabled(),
            "Case-insensitive SessionData dynamic key should resolve.");

        // Unbinding ExecutionContext must immediately revert overrides
        ExecutionContext.setActiveContext(null);
        assertTrue(AiConfiguration.getInstance().isVisualRcaEnabled(),
            "Clearing active ExecutionContext must revert to Neodymium.getData()/System properties.");
        assertEquals(100_000, AiConfiguration.getInstance().getStepTokenBudget(),
            "Clearing active ExecutionContext must revert step token budget to default.");
    }

    @Test
    public void testFullSessionDataPrecedenceLadderAndNullFallthrough()
    {
        System.setProperty("neodymium.ai.step.maxTurns", "30");
        AiConfiguration.resetInstance();
        assertEquals(30, AiConfiguration.getInstance().getStepMaxTurns());

        final Map<String, SessionData.DataEntry> staticMap = new HashMap<>();
        staticMap.put("neodymium.ai.step.maxTurns", new SessionData.DataEntry(22, false));
        final SessionData sessionData = new SessionData(staticMap);
        ExecutionContext.setActiveContext(new ExecutionContext(sessionData));

        assertEquals(22, AiConfiguration.getInstance().getStepMaxTurns(),
            "Static SessionData entry must take precedence over System property.");

        Neodymium.getData().put("neodymium.ai.step.maxTurns", "25");
        assertEquals(25, AiConfiguration.getInstance().getStepMaxTurns(),
            "Neodymium.getData() must take precedence over static SessionData entry.");

        sessionData.putDynamic("neodymium.ai.step.maxTurns", 40, false);
        assertEquals(40, AiConfiguration.getInstance().getStepMaxTurns(),
            "Dynamic SessionData override must take precedence over Neodymium.getData().");

        sessionData.putDynamic("neodymium.ai.step.maxTurns", null, false);
        assertEquals(25, AiConfiguration.getInstance().getStepMaxTurns(),
            "Dynamic SessionData entry with null value must fall through to lower tiers.");
    }

    @Test
    public void testVisualSsimMinScoreAndCommunicationLogHonorSessionData()
    {
        System.setProperty("neodymium.ai.ssim.minScore", "0.90");
        AiConfiguration.resetInstance();

        final Map<String, SessionData.DataEntry> staticMap = new HashMap<>();
        staticMap.put("neodymium.ai.ssim.minScore", new SessionData.DataEntry(0.94, false));
        final SessionData sessionData = new SessionData(staticMap);
        ExecutionContext.setActiveContext(new ExecutionContext(sessionData));

        assertEquals(0.94, AiConfiguration.getInstance().getVisualSsimMinScore(), 0.0001,
            "Static SessionData should override System property for SSIM min score.");

        Neodymium.getData().put("neodymium.ai.ssim.minScore", "0.92");
        assertEquals(0.92, AiConfiguration.getInstance().getVisualSsimMinScore(), 0.0001,
            "Neodymium.getData() should override static SessionData for SSIM min score.");

        sessionData.putDynamic("neodymium.ai.ssim.minScore", 0.97, false);
        assertEquals(0.97, AiConfiguration.getInstance().getVisualSsimMinScore(), 0.0001,
            "Dynamic SessionData should override Neodymium.getData() for SSIM min score.");

        System.setProperty("neodymium.ai.communicationLog.enabled", "true");
        sessionData.putDynamic("neodymium.ai.communicationLog", true, false);
        sessionData.putDynamic("neodymium.ai.communicationLog.enabled", false, false);
        assertFalse(AiConfiguration.getInstance().isCommunicationLogEnabled(),
            "Dynamic SessionData .enabled=false must override alias and System property.");

        sessionData.putDynamic("neodymium.ai.communicationLog.enabled", true, false);
        System.setProperty("neodymium.ai.communicationLog.enabled", "false");
        assertTrue(AiConfiguration.getInstance().isCommunicationLogEnabled(),
            "Dynamic SessionData .enabled=true must override System property false.");

        // Full precedence ladder for isCommunicationLogEnabled():
        // SessionData dynamic > Neodymium.getData() > SessionData static > System property
        final Map<String, SessionData.DataEntry> commStaticMap = new HashMap<>();
        commStaticMap.put("neodymium.ai.communicationLog.enabled", new SessionData.DataEntry(true, false));
        final SessionData commSession = new SessionData(commStaticMap);
        ExecutionContext.setActiveContext(new ExecutionContext(commSession));

        System.setProperty("neodymium.ai.communicationLog.enabled", "false");
        assertTrue(AiConfiguration.getInstance().isCommunicationLogEnabled(),
            "Static SessionData must take precedence over System property for communication log.");

        Neodymium.getData().put("neodymium.ai.communicationLog.enabled", "false");
        assertFalse(AiConfiguration.getInstance().isCommunicationLogEnabled(),
            "Neodymium.getData() must take precedence over static SessionData for communication log.");

        commSession.putDynamic("neodymium.ai.communicationLog.enabled", true, false);
        assertTrue(AiConfiguration.getInstance().isCommunicationLogEnabled(),
            "Dynamic SessionData must take precedence over Neodymium.getData() for communication log.");
    }

    @Test
    public void testSessionDataSensitivityMaskingAndPlaceholderSafety()
    {
        System.setProperty("neodymium.ai.staticCustomSecret", "sys-fallback");
        AiConfiguration.resetInstance();

        final Map<String, SessionData.DataEntry> staticMap = new HashMap<>();
        staticMap.put("staticSecret", new SessionData.DataEntry("static-secret-val", true));
        staticMap.put("neodymium.ai.staticCustomSecret", new SessionData.DataEntry("sec-static", true));

        final SessionData sessionData = new SessionData(staticMap);
        sessionData.putDynamic("neodymium.ai.customHeader", "s3cr3t-dynamic", true);
        sessionData.putDynamic("NEODYMIUM.AI.upperSecret", "s3cr3t-upper", true);
        sessionData.putDynamic("dynamicSecret", "dyn-secret-val", true);
        sessionData.putDynamic("case_secret_key", "dyn-case-secret", true);
        sessionData.putDynamic("SESSION_NON_SENSITIVE", "public-session-val", false);
        // Null non-sensitive dynamic override must fall through to static sensitivity
        sessionData.putDynamic("neodymium.ai.staticCustomSecret", null, false);
        sessionData.putDynamic("staticSecret", null, false);
        sessionData.putDynamic("neodymium.ai.placeholderTest",
            "hdr=${SESSION_NON_SENSITIVE};dyn=${dynamicSecret};stat=${staticSecret};case=${CASE_SECRET_KEY}", false);

        Neodymium.getData().put("staticSecret", "static-secret-val");
        Neodymium.getData().put("CASE_SECRET_KEY", "neo-case-secret");
        ExecutionContext.setActiveContext(new ExecutionContext(sessionData));

        final AiConfiguration config = AiConfiguration.getInstance();
        assertEquals("s3cr3t-dynamic", config.getProperty("neodymium.ai.customHeader", null),
            "Sensitive dynamic config property should still resolve for runtime callers.");
        assertEquals("hdr=public-session-val;dyn=${dynamicSecret};stat=${staticSecret};case=${CASE_SECRET_KEY}",
            config.getProperty("neodymium.ai.placeholderTest", null),
            "Non-sensitive session placeholders should expand while sensitive entries (including null dynamic fallthrough and case-variants) remain unexpanded.");

        final Map<String, String> all = config.getAllProperties();
        assertEquals("[SENSITIVE_VALUE]", all.get("neodymium.ai.customHeader"),
            "Sensitive dynamic neodymium.ai.* property must be masked in getAllProperties().");
        assertEquals("[SENSITIVE_VALUE]", all.get("NEODYMIUM.AI.upperSecret"),
            "Case-insensitive sensitive dynamic NEODYMIUM.AI.* property must be masked in getAllProperties().");
        assertEquals("[SENSITIVE_VALUE]", all.get("neodymium.ai.staticCustomSecret"),
            "Static sensitive neodymium.ai.* property must stay masked even when a null non-sensitive dynamic override exists.");
        assertFalse(all.values().contains("s3cr3t-dynamic"),
            "Raw sensitive dynamic secret must never appear in getAllProperties().");
        assertFalse(all.values().contains("sec-static"),
            "Raw sensitive static secret must never appear in getAllProperties().");
        assertFalse(all.values().contains("s3cr3t-upper"),
            "Raw uppercase-prefixed sensitive dynamic secret must never appear in getAllProperties().");
    }

    @Test
    public void testSessionDataRecursionGuardTerminatesCleanly()
    {
        final SessionData sessionData = new SessionData();
        final Object reentrantValue = new Object()
        {
            @Override
            public String toString()
            {
                return "value-" + AiConfiguration.getInstance().getProperty("neodymium.ai.reentrantKey", "fallback");
            }
        };
        sessionData.putDynamic("neodymium.ai.reentrantKey", reentrantValue, false);
        ExecutionContext.setActiveContext(new ExecutionContext(sessionData));

        final String resolved = assertDoesNotThrow(
            () -> AiConfiguration.getInstance().getProperty("neodymium.ai.reentrantKey", "default"),
            "Re-entrant SessionData toString() invoking AiConfiguration must not throw StackOverflowError."
        );
        assertEquals("value-fallback", resolved);

        // Verify guard was cleaned up so subsequent calls resolve normally
        assertEquals("value-fallback", AiConfiguration.getInstance().getProperty("neodymium.ai.reentrantKey", "default"));
    }

    @Test
    public void testCoordinateSsimMinScoreDefaultsAndOverridePrecedence()
    {
        final AiConfiguration defaultConfig = AiConfiguration.getInstance();
        assertEquals(0.90, defaultConfig.getCoordinateSsimMinScore(true), 0.0001,
            "Verified strong DOM identity coordinate threshold should default to 0.90.");
        assertEquals(0.95, defaultConfig.getCoordinateSsimMinScore(false), 0.0001,
            "Textless/graphic/unverified coordinate threshold should default to 0.95.");

        System.setProperty(AiConfiguration.PROP_COORDINATE_SSIM_MIN_SCORE, "0.97");
        AiConfiguration.resetInstance();
        assertEquals(0.97, AiConfiguration.getInstance().getCoordinateSsimMinScore(true), 0.0001);
        assertEquals(0.97, AiConfiguration.getInstance().getCoordinateSsimMinScore(false), 0.0001);

        final Map<String, SessionData.DataEntry> staticMap = new HashMap<>();
        staticMap.put(AiConfiguration.PROP_COORDINATE_SSIM_MIN_SCORE, new SessionData.DataEntry(0.88, false));
        final SessionData sessionData = new SessionData(staticMap);
        ExecutionContext.setActiveContext(new ExecutionContext(sessionData));
        assertEquals(0.88, AiConfiguration.getInstance().getCoordinateSsimMinScore(true), 0.0001,
            "Static SessionData should override System property for coordinate SSIM min score.");
        assertEquals(0.88, AiConfiguration.getInstance().getCoordinateSsimMinScore(false), 0.0001);

        Neodymium.getData().put(AiConfiguration.PROP_COORDINATE_SSIM_MIN_SCORE, "0.92");
        assertEquals(0.92, AiConfiguration.getInstance().getCoordinateSsimMinScore(true), 0.0001,
            "Neodymium.getData() should override static SessionData for coordinate SSIM min score.");
        assertEquals(0.92, AiConfiguration.getInstance().getCoordinateSsimMinScore(false), 0.0001);

        sessionData.putDynamic(AiConfiguration.PROP_COORDINATE_SSIM_MIN_SCORE, 0.96, false);
        assertEquals(0.96, AiConfiguration.getInstance().getCoordinateSsimMinScore(true), 0.0001,
            "Dynamic SessionData should override Neodymium.getData() for coordinate SSIM min score.");
        assertEquals(0.96, AiConfiguration.getInstance().getCoordinateSsimMinScore(false), 0.0001);

        sessionData.putDynamic(AiConfiguration.PROP_COORDINATE_SSIM_MIN_SCORE, "0.0", false);
        assertEquals(0.0, AiConfiguration.getInstance().getCoordinateSsimMinScore(false), 0.0001,
            "Lower boundary 0.0 must be accepted.");

        sessionData.putDynamic(AiConfiguration.PROP_COORDINATE_SSIM_MIN_SCORE, "1.0", false);
        assertEquals(1.0, AiConfiguration.getInstance().getCoordinateSsimMinScore(true), 0.0001,
            "Upper boundary 1.0 must be accepted.");
    }

    @Test
    public void testCoordinateSsimMinScoreInvalidAndOutOfRangeValuesFallBackToContextDefaults()
    {
        final String[] invalidValues = {"-0.1", "1.5", "NaN", "Infinity", "not-a-number", "   "};
        for (final String invalid : invalidValues)
        {
            System.setProperty(AiConfiguration.PROP_COORDINATE_SSIM_MIN_SCORE, invalid);
            AiConfiguration.resetInstance();
            assertEquals(0.90, AiConfiguration.getInstance().getCoordinateSsimMinScore(true), 0.0001,
                "Invalid value '" + invalid + "' should fall back to 0.90 when strong DOM identity is verified.");
            assertEquals(0.95, AiConfiguration.getInstance().getCoordinateSsimMinScore(false), 0.0001,
                "Invalid value '" + invalid + "' should fall back to 0.95 when strong DOM identity is unverified.");
        }
    }

    @Test
    public void testIsVisualRcaEnabledModeAwareDefaultsAndOverrides()
    {
        System.clearProperty("neodymium.ai.visualRca.enabled");
        AiConfiguration.resetInstance();
        final AiConfiguration defaultConfig = AiConfiguration.getInstance();

        assertFalse(defaultConfig.isVisualRcaEnabled(ExecutionMode.REPLAY_STRICT),
            "Visual RCA must default to false in REPLAY_STRICT mode.");
        assertTrue(defaultConfig.isVisualRcaEnabled(ExecutionMode.REPLAY_WITH_HEALING),
            "Visual RCA must default to true in REPLAY_WITH_HEALING mode.");
        assertTrue(defaultConfig.isVisualRcaEnabled(ExecutionMode.LLM_ONLY),
            "Visual RCA must default to true in LLM_ONLY mode.");
        assertTrue(defaultConfig.isVisualRcaEnabled(ExecutionMode.FORCE_RECORDING),
            "Visual RCA must default to true in FORCE_RECORDING mode.");
        assertTrue(defaultConfig.isVisualRcaEnabled(ExecutionMode.AUTO),
            "Visual RCA must default to true in AUTO mode.");
        assertTrue(defaultConfig.isVisualRcaEnabled(null),
            "Visual RCA must default to true when execution mode is null.");

        System.setProperty("neodymium.ai.visualRca.enabled", "true");
        AiConfiguration.resetInstance();
        final AiConfiguration optInConfig = AiConfiguration.getInstance();
        assertTrue(optInConfig.isVisualRcaEnabled(ExecutionMode.REPLAY_STRICT),
            "Explicit neodymium.ai.visualRca.enabled=true must enable Visual RCA in REPLAY_STRICT.");
        assertTrue(optInConfig.isVisualRcaEnabled(ExecutionMode.LLM_ONLY));

        System.setProperty("neodymium.ai.visualRca.enabled", "false");
        AiConfiguration.resetInstance();
        final AiConfiguration optOutConfig = AiConfiguration.getInstance();
        assertFalse(optOutConfig.isVisualRcaEnabled(ExecutionMode.REPLAY_STRICT));
        assertFalse(optOutConfig.isVisualRcaEnabled(ExecutionMode.LLM_ONLY));
        assertFalse(optOutConfig.isVisualRcaEnabled(ExecutionMode.REPLAY_WITH_HEALING));

        System.clearProperty("neodymium.ai.visualRca.enabled");
        AiConfiguration.resetInstance();

        final SessionData sessionData = new SessionData();
        sessionData.putDynamic("neodymium.ai.visualRca.enabled", true, false);
        ExecutionContext.setActiveContext(new ExecutionContext(sessionData));
        assertTrue(AiConfiguration.getInstance().isVisualRcaEnabled(ExecutionMode.REPLAY_STRICT),
            "Dynamic SessionData override true must opt in Visual RCA for REPLAY_STRICT.");

        ExecutionContext.setActiveContext(null);
        assertFalse(AiConfiguration.getInstance().isVisualRcaEnabled(ExecutionMode.REPLAY_STRICT),
            "Clearing active ExecutionContext must revert REPLAY_STRICT Visual RCA to false.");
    }
}

