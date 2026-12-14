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
package com.xceptance.neodymium.ai.console;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.neodymium.ai.config.AiConfiguration;
import org.neodymium.util.Neodymium;
import org.openqa.selenium.Capabilities;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.edge.EdgeOptions;

import com.codeborne.selenide.SelenideConfig;
import com.codeborne.selenide.SelenideDriver;
import com.codeborne.selenide.WebDriverProvider;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/**
 * Unit test suite validating {@link InteractiveConsoleServer} network binding and CORS origin isolation.
 *
 * @author AI-generated: Claude Sonnet 4.5
 * @author Xceptance GmbH 2026
 */
public class InteractiveConsoleServerTest
{
    private String originalBindAddress;

    @BeforeEach
    public void setUp()
    {
        originalBindAddress = System.getProperty("neodymium.ai.console.bindAddress");
        AiConfiguration.resetInstance();
    }

    @AfterEach
    public void tearDown()
    {
        if (originalBindAddress != null)
        {
            System.setProperty("neodymium.ai.console.bindAddress", originalBindAddress);
        }
        else
        {
            System.clearProperty("neodymium.ai.console.bindAddress");
        }
        AiConfiguration.resetInstance();
    }

    @Test
    public void testIsLocalhostOriginAllowsLocalOrigins()
    {
        assertTrue(InteractiveConsoleServer.isLocalhostOrigin("http://localhost"));
        assertTrue(InteractiveConsoleServer.isLocalhostOrigin("http://localhost:8080"));
        assertTrue(InteractiveConsoleServer.isLocalhostOrigin("https://localhost:18090"));
        assertTrue(InteractiveConsoleServer.isLocalhostOrigin("http://127.0.0.1"));
        assertTrue(InteractiveConsoleServer.isLocalhostOrigin("http://127.0.0.1:18090"));
        assertTrue(InteractiveConsoleServer.isLocalhostOrigin("null"));
    }

    @Test
    public void testIsLocalhostOriginRejectsExternalOrigins()
    {
        assertFalse(InteractiveConsoleServer.isLocalhostOrigin("https://evil.com"));
        assertFalse(InteractiveConsoleServer.isLocalhostOrigin("http://evil.com:8080"));
        assertFalse(InteractiveConsoleServer.isLocalhostOrigin("http://localhost.evil.com"));
        assertFalse(InteractiveConsoleServer.isLocalhostOrigin("http://127.0.0.1.attacker.org"));
        assertFalse(InteractiveConsoleServer.isLocalhostOrigin("http://192.168.1.10:8080"));
        assertFalse(InteractiveConsoleServer.isLocalhostOrigin(null));
        assertFalse(InteractiveConsoleServer.isLocalhostOrigin(""));
    }

    @Test
    public void testDefaultBindingIsLoopback() throws IOException
    {
        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("test-bind");
        InteractiveConsoleServer server = null;
        try
        {
            server = new InteractiveConsoleServer(engine);
            final InetSocketAddress address = server.getAddress();
            assertNotNull(address);
            assertTrue(address.getAddress().isLoopbackAddress(), "Server must bind to a loopback address by default");
            assertEquals("127.0.0.1", address.getAddress().getHostAddress());
        }
        finally
        {
            if (server != null)
            {
                server.stop();
            }
        }
    }

    @Test
    public void testInteractiveConsoleJsIntegrityAndNoDuplicateDeclarations() throws IOException
    {
        final String resourcePath = "com/xceptance/neodymium/ai/console/interactive_console.js";
        try (final InputStream in = getClass().getClassLoader().getResourceAsStream(resourcePath))
        {
            assertNotNull(in, "interactive_console.js must be present on the classpath");
            final String jsContent = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertFalse(jsContent.isBlank(), "interactive_console.js must not be blank");

            // Verify dismissInitialLoadingOverlay function definition
            assertTrue(jsContent.contains("function dismissInitialLoadingOverlay()"),
                "dismissInitialLoadingOverlay helper must be defined");

            // Extract checkActionApprovals function content and assert single declaration of runBtn
            final int funcStart = jsContent.indexOf("function checkActionApprovals()");
            assertTrue(funcStart >= 0, "checkActionApprovals function must exist");
            final int funcEnd = jsContent.indexOf("function renderBlock(", funcStart);
            assertTrue(funcEnd > funcStart, "renderBlock function must follow checkActionApprovals");
            final String funcBody = jsContent.substring(funcStart, funcEnd);

            final int firstDecl = funcBody.indexOf("const runBtn");
            assertTrue(firstDecl >= 0, "runBtn must be declared in checkActionApprovals");
            final int secondDecl = funcBody.indexOf("const runBtn", firstDecl + "const runBtn".length());
            assertEquals(-1, secondDecl, "runBtn must not be redeclared inside checkActionApprovals (would cause SyntaxError)");

            // Assert that checkActionApprovals does not disable button for running steps when paused
            assertFalse(funcBody.contains("s.status === 'running'"),
                "checkActionApprovals must not treat step status 'running' as completed or disable runBtn");
        }
    }

    @Test
    public void testInteractiveConsoleJsApplyStatePreservesFinalPauseToken() throws IOException
    {
        final String resourcePath = "com/xceptance/neodymium/ai/console/interactive_console.js";
        try (final InputStream in = getClass().getClassLoader().getResourceAsStream(resourcePath))
        {
            assertNotNull(in, "interactive_console.js must be present on the classpath");
            final String jsContent = new String(in.readAllBytes(), StandardCharsets.UTF_8);

            // Verify that applyState preserves explicit pauseId on passed/failed and does not wipe unconditionally
            final int applyStart = jsContent.indexOf("function applyState(state)");
            assertTrue(applyStart >= 0, "applyState function must exist");
            final int applyEnd = jsContent.indexOf("function checkActionApprovals()", applyStart);
            assertTrue(applyEnd > applyStart, "checkActionApprovals function must follow applyState");
            final String applyBody = jsContent.substring(applyStart, applyEnd);

            assertTrue(applyBody.contains("if (state.pauseId)"),
                "applyState must check state.pauseId to register currentPauseId");
            assertFalse(applyBody.contains("state.status === 'passed' || state.status === 'failed'"),
                "applyState must not wipe currentPauseId unconditionally on passed or failed statuses");
        }
    }

    @Test
    public void testInteractiveConsoleJsSaveEditDoesNotPrematurelyEnableButtons() throws IOException
    {
        final String resourcePath = "com/xceptance/neodymium/ai/console/interactive_console.js";
        try (final InputStream in = getClass().getClassLoader().getResourceAsStream(resourcePath))
        {
            assertNotNull(in, "interactive_console.js must be present on the classpath");
            final String jsContent = new String(in.readAllBytes(), StandardCharsets.UTF_8);

            final int saveEditStart = jsContent.indexOf("function saveEdit(btnElement)");
            assertTrue(saveEditStart >= 0, "saveEdit function must exist");
            final int saveEditEnd = jsContent.indexOf("function toggleBp(", saveEditStart);
            assertTrue(saveEditEnd > saveEditStart, "toggleBp function must follow saveEdit");
            final String saveEditBody = jsContent.substring(saveEditStart, saveEditEnd);

            final int isTempIndex = saveEditBody.indexOf("if (isTemp)");
            assertTrue(isTempIndex >= 0, "saveEdit must handle isTemp");
            final int cancelEditIndex = saveEditBody.indexOf("cancelEdit", isTempIndex);
            assertTrue(cancelEditIndex > isTempIndex, "saveEdit must contain cancelEdit call");
            final int elseIndex = saveEditBody.indexOf("} else {", cancelEditIndex);
            assertTrue(elseIndex > cancelEditIndex, "saveEdit must contain outer else branch for isTemp");
            final String isTempBranch = saveEditBody.substring(isTempIndex, elseIndex);

            assertFalse(isTempBranch.contains("setButtonsEnabled(true)"),
                "saveEdit must not prematurely enable buttons when ADD action is dispatched");
            assertTrue(isTempBranch.contains("selectedStepIndexForDetails = null"),
                "saveEdit must reset selectedStepIndexForDetails on new step addition");
        }
    }

    @Test
    public void testInteractiveConsoleJsRunButtonDisabledDuringExecutionAndThinking() throws IOException
    {
        final String resourcePath = "com/xceptance/neodymium/ai/console/interactive_console.js";
        try (final InputStream in = getClass().getClassLoader().getResourceAsStream(resourcePath))
        {
            assertNotNull(in, "interactive_console.js must be present on the classpath");
            final String jsContent = new String(in.readAllBytes(), StandardCharsets.UTF_8);

            // Verify setButtonsEnabled has execution guard based on pause token and running status
            final int setButtonsStart = jsContent.indexOf("function setButtonsEnabled(enabled)");
            assertTrue(setButtonsStart >= 0, "setButtonsEnabled function must exist");
            final int setButtonsEnd = jsContent.indexOf("function syncAutoButton()", setButtonsStart);
            assertTrue(setButtonsEnd > setButtonsStart, "syncAutoButton function must follow setButtonsEnabled");
            final String setButtonsBody = jsContent.substring(setButtonsStart, setButtonsEnd);

            assertTrue(setButtonsBody.contains("const isExecuting = (!currentPauseId) || (currentState && currentState.status === 'running') || isStructuralActionInFlight || isRunActionInFlight;"),
                "setButtonsEnabled must evaluate isExecuting based on pause token, running status, structural action in flight, and run action in flight");
            assertTrue(setButtonsBody.contains("const runDisabled = !enabled || isEditing || isExecuting;"),
                "setButtonsEnabled must compute runDisabled incorporating isExecuting");
            assertTrue(setButtonsBody.contains("runBtn.disabled = runDisabled;"),
                "setButtonsEnabled must assign runDisabled to runBtn.disabled");

            // Verify checkActionApprovals maintains thinking and executing guards
            final int checkStart = jsContent.indexOf("function checkActionApprovals()");
            assertTrue(checkStart >= 0, "checkActionApprovals function must exist");
            final int checkEnd = jsContent.indexOf("function renderBlock(", checkStart);
            assertTrue(checkEnd > checkStart, "renderBlock function must follow checkActionApprovals");
            final String checkBody = jsContent.substring(checkStart, checkEnd);

            assertTrue(checkBody.contains("const isExecuting = !currentPauseId || (currentState && currentState.status === 'running') || isStructuralActionInFlight || isRunActionInFlight || isAutoMode;"),
                "checkActionApprovals must evaluate isExecuting based on pause token, running status, structural action in flight, run action in flight, and auto mode");
            assertTrue(checkBody.contains("const isFailedStep = isErrorMode || (s && (s.status === 'failed' || s.failed));"),
                "checkActionApprovals must identify failed steps");
            assertTrue(checkBody.contains("const isThinking = (!isFailedStep && (s && !s.reasoning && !hasPlannedActions && !isStructuralActionInFlight)) || isTopThinking || isStepThinking;"),
                "checkActionApprovals must evaluate isThinking excluding failed steps so Heal button remains enabled");
            assertTrue(checkBody.contains("if (isThinking || isExecuting || isRunActionInFlight)"),
                "checkActionApprovals must disable runBtn when isThinking, isExecuting, or isRunActionInFlight is true");
            assertTrue(checkBody.contains("runBtn.disabled = false;"),
                "checkActionApprovals must enable runBtn when not thinking and not executing");
        }
    }

    @Test
    public void testRunButtonTargetCardIsolationAndPauseGuard() throws IOException
    {
        final String resourcePath = "com/xceptance/neodymium/ai/console/interactive_console.js";
        try (final InputStream in = getClass().getClassLoader().getResourceAsStream(resourcePath))
        {
            assertNotNull(in, "interactive_console.js must be present on the classpath");
            final String jsContent = new String(in.readAllBytes(), StandardCharsets.UTF_8);

            // Verify applyState immediately calls setButtonsEnabled(false) when executing, but enables when paused
            final int applyStart = jsContent.indexOf("function applyState(state)");
            assertTrue(applyStart >= 0, "applyState function must exist");
            final int applyEnd = jsContent.indexOf("function checkActionApprovals()", applyStart);
            assertTrue(applyEnd > applyStart, "checkActionApprovals function must follow applyState");
            final String applyBody = jsContent.substring(applyStart, applyEnd);

            assertTrue(applyBody.contains("if (!currentPauseId || state.status === 'running' || isRunActionInFlight)"),
                "applyState must guard setButtonsEnabled(false) when no pause token exists, status is running, or run action is in flight");
            assertTrue(applyBody.contains("setButtonsEnabled(true);"),
                "applyState must call setButtonsEnabled(true) when paused");
            assertTrue(applyBody.contains("checkActionApprovals();"),
                "applyState must invoke checkActionApprovals when paused");

            // Verify checkActionApprovals does not fall back to selected-details unless explicitly paused
            final int checkStart = jsContent.indexOf("function checkActionApprovals()");
            final int checkEnd = jsContent.indexOf("function renderBlock(", checkStart);
            final String checkBody = jsContent.substring(checkStart, checkEnd);

            assertTrue(checkBody.contains("const targetCard = activeCard || (currentPauseId ? document.querySelector('.step-card.selected-details') : null);"),
                "checkActionApprovals must only fall back to selected-details if currentPauseId is truthy");
            assertTrue(checkBody.contains("if (s && (s.status === 'passed' || s.status === 'skipped' || s.status === 'healed' || s.status === 'aborted'))"),
                "checkActionApprovals must keep runBtn disabled for finished steps");
        }
    }

    @Test
    public void testToolbarButtonsIndependentOfRunExecutionState() throws IOException
    {
        final String resourcePath = "com/xceptance/neodymium/ai/console/interactive_console.js";
        try (final InputStream in = getClass().getClassLoader().getResourceAsStream(resourcePath))
        {
            assertNotNull(in, "interactive_console.js must be present on the classpath");
            final String jsContent = new String(in.readAllBytes(), StandardCharsets.UTF_8);

            final int setButtonsStart = jsContent.indexOf("function setButtonsEnabled(enabled)");
            assertTrue(setButtonsStart >= 0, "setButtonsEnabled function must exist");
            final int setButtonsEnd = jsContent.indexOf("function syncAutoButton()", setButtonsStart);
            final String setButtonsBody = jsContent.substring(setButtonsStart, setButtonsEnd);

            // Verify toolbar buttons Skip, Auto, and Cancel remain enabled independently of the executing state
            assertTrue(setButtonsBody.contains("if (skipBtn) { skipBtn.disabled = isEditing;"),
                "skipBtn must remain enabled during execution and thinking unless inline editing is active");
            assertTrue(setButtonsBody.contains("if (autoBtn) { autoBtn.disabled = isEditing;"),
                "autoBtn must remain enabled during execution and thinking unless inline editing is active");
            assertTrue(setButtonsBody.contains("if (btnCancel) { btnCancel.disabled = isEditing;"),
                "btnCancel must remain enabled during execution and thinking unless inline editing is active");

            // Verify queued skip support when no pause token exists
            assertTrue(jsContent.contains("let pendingSkipAfterSync = false;"),
                "interactive_console.js must track pendingSkipAfterSync flag");
            assertTrue(jsContent.contains("pendingSkipAfterSync = true;"),
                "sendAction must arm pendingSkipAfterSync when currentPauseId is null");
            assertTrue(jsContent.contains("sendAction('SKIP');"),
                "pause handler and applyState must dispatch sendAction('SKIP') upon receiving a pause token if skip was armed");
        }
    }

    @Test
    public void testRunExecutionLatchPreventsTransientEnablement() throws IOException
    {
        final String resourcePath = "com/xceptance/neodymium/ai/console/interactive_console.js";
        try (final InputStream in = getClass().getClassLoader().getResourceAsStream(resourcePath))
        {
            assertNotNull(in, "interactive_console.js must be present on the classpath");
            final String jsContent = new String(in.readAllBytes(), StandardCharsets.UTF_8);

            // Verify declaration of run execution latch variables
            assertTrue(jsContent.contains("let isRunActionInFlight = false;"),
                "interactive_console.js must declare isRunActionInFlight");
            assertTrue(jsContent.contains("let runActionPauseId = null;"),
                "interactive_console.js must declare runActionPauseId");

            // Verify sendAction arms isRunActionInFlight for RUN, HEAL, and SKIP
            final int sendActionStart = jsContent.indexOf("function sendAction(action, extra)");
            assertTrue(sendActionStart >= 0, "sendAction function must exist");
            final int sendActionEnd = jsContent.indexOf("function isStructuralAction(action, extra)", sendActionStart);
            final String sendActionBody = jsContent.substring(sendActionStart, sendActionEnd > 0 ? sendActionEnd : jsContent.length());

            assertTrue(sendActionBody.contains("if (action === 'RUN' || action === 'HEAL' || action === 'SKIP')"),
                "sendAction must identify RUN, HEAL, and SKIP actions to arm latch");
            assertTrue(sendActionBody.contains("isRunActionInFlight = true;"),
                "sendAction must set isRunActionInFlight to true");
            assertTrue(sendActionBody.contains("runActionPauseId = currentPauseId;"),
                "sendAction must record runActionPauseId from currentPauseId");

            // Verify SSE pause listener filters out stale pause token
            final int pauseListenerStart = jsContent.indexOf("eventSource.addEventListener('pause'");
            assertTrue(pauseListenerStart >= 0, "pause SSE listener must exist");
            final int pauseListenerEnd = jsContent.indexOf("function applyState(state)", pauseListenerStart);
            final String pauseListenerBody = jsContent.substring(pauseListenerStart, pauseListenerEnd > 0 ? pauseListenerEnd : jsContent.length());

            assertTrue(pauseListenerBody.contains("if (runActionPauseId && data.pauseId === runActionPauseId)"),
                "pause SSE listener must ignore stale pause tokens matching runActionPauseId");
            assertTrue(pauseListenerBody.contains("if (runActionPauseId && data.pauseId !== runActionPauseId)"),
                "pause SSE listener must release latch only upon receiving a distinct pause token");
        }
    }

    @Test
    public void testStructuralMutationLockAndVisualSyncIndicator() throws IOException
    {
        final String htmlPath = "com/xceptance/neodymium/ai/console/interactive_console.html";
        try (final InputStream in = getClass().getClassLoader().getResourceAsStream(htmlPath))
        {
            assertNotNull(in, "interactive_console.html must be present on the classpath");
            final String htmlContent = new String(in.readAllBytes(), StandardCharsets.UTF_8);

            assertTrue(htmlContent.contains("id=\"timelineSyncIndicator\""),
                "interactive_console.html must declare #timelineSyncIndicator for visual feedback");
            assertTrue(htmlContent.contains("Structuring changes..."),
                "timelineSyncIndicator must communicate structural changes to the user");
        }

        final String cssPath = "com/xceptance/neodymium/ai/console/interactive_console.css";
        try (final InputStream in = getClass().getClassLoader().getResourceAsStream(cssPath))
        {
            assertNotNull(in, "interactive_console.css must be present on the classpath");
            final String cssContent = new String(in.readAllBytes(), StandardCharsets.UTF_8);

            assertTrue(cssContent.contains(".step-add-after-btn:disabled"),
                "interactive_console.css must define disabled styles for .step-add-after-btn");
            assertTrue(cssContent.contains(".steps-block-content.drag-disabled .step-add-after-btn"),
                "interactive_console.css must suppress inline card add button in drag-disabled containers");
            assertTrue(cssContent.contains(".step-card:hover .step-add-after-btn:not(:disabled):not(.disabled)"),
                "interactive_console.css must guard hover visibility against disabled step-add-after-btn");
            assertTrue(cssContent.contains(".step-add-after-btn:not(:disabled):not(.disabled):hover"),
                "interactive_console.css must guard hover background accent against disabled step-add-after-btn");
            assertTrue(cssContent.contains(".step-num-badge input:disabled"),
                "interactive_console.css must define disabled styles for .step-num-badge input");
            assertTrue(cssContent.contains(".steps-block-content.drag-disabled .step-num-badge"),
                "interactive_console.css must suppress pointer events on step-num-badge in drag-disabled containers");
            assertTrue(cssContent.contains(".step-card.selected .step-num-badge.sync-disabled"),
                "interactive_console.css must neutralize active border and cursor on selected step-num-badge when syncing");
        }

        final String jsPath = "com/xceptance/neodymium/ai/console/interactive_console.js";
        try (final InputStream in = getClass().getClassLoader().getResourceAsStream(jsPath))
        {
            assertNotNull(in, "interactive_console.js must be present on the classpath");
            final String jsContent = new String(in.readAllBytes(), StandardCharsets.UTF_8);

            // Verify watchdog safety net
            assertTrue(jsContent.contains("function startStructuralSyncWatchdog()"),
                "interactive_console.js must define startStructuralSyncWatchdog");
            assertTrue(jsContent.contains("function clearStructuralSyncWatchdog()"),
                "interactive_console.js must define clearStructuralSyncWatchdog");

            // Verify setButtonsEnabled structural lock
            final int setButtonsStart = jsContent.indexOf("function setButtonsEnabled(enabled)");
            assertTrue(setButtonsStart >= 0, "setButtonsEnabled function must exist");
            final int setButtonsEnd = jsContent.indexOf("function syncAutoButton()", setButtonsStart);
            final String setButtonsBody = jsContent.substring(setButtonsStart, setButtonsEnd);

            assertTrue(setButtonsBody.contains("const isSyncing = isStructuralActionInFlight;"),
                "setButtonsEnabled must track isSyncing from isStructuralActionInFlight");
            assertTrue(setButtonsBody.contains("syncIndicator.style.display = isSyncing ? 'flex' : 'none';"),
                "setButtonsEnabled must toggle timelineSyncIndicator visibility based on isSyncing");
            assertTrue(setButtonsBody.contains("block.classList.add('drag-disabled');"),
                "setButtonsEnabled must add drag-disabled class to step blocks during sync");
            assertTrue(setButtonsBody.contains("const shouldDisable = !enabled || isEditing || isSyncing;"),
                "add-step buttons must be disabled during sync or editing");
            assertTrue(setButtonsBody.contains("input.disabled = isSyncing || !enabled;"),
                "badge inputs must be disabled during sync or execution");
            assertTrue(setButtonsBody.contains("input.setAttribute('disabled', 'true');"),
                "badge inputs must receive disabled attribute during sync");
            assertTrue(setButtonsBody.contains("input.setAttribute('readonly', 'true');"),
                "badge inputs must receive readonly attribute during sync");
            assertTrue(setButtonsBody.contains("if (isSyncing) input.blur();"),
                "badge inputs must be blurred when syncing begins");
            assertTrue(setButtonsBody.contains("const cardActionBtns = document.querySelectorAll('.step-edit-btn, .step-add-after-btn, .step-rewind-btn, .step-delete-btn');"),
                "setButtonsEnabled must target inline card action buttons including rewind and add");

            // Verify step card inline action button generation disabled during sync
            assertTrue(jsContent.contains("const syncDisabledAttr = isSyncing ? ' disabled=\"true\"' : '';"),
                "interactive_console.js must set disabled attribute for card buttons during sync");
            assertTrue(jsContent.contains("${isSyncing ? 'disabled readonly ' : ''}"),
                "interactive_console.js must render step number input with disabled and readonly attributes during sync");

            // Verify action guards against in-flight structural actions
            assertTrue(jsContent.contains("function restoreFocus() {\n    if (isStructuralActionInFlight) return;"),
                "restoreFocus must not steal focus to badge input while a structural action is in-flight");
            assertTrue(jsContent.contains("if (isStructuralActionInFlight || !currentPauseId) {\n        if (event && event.preventDefault) event.preventDefault();\n        return;\n    }"),
                "handleStepInputInput must guard against typing or debounce timers during structural sync");
            assertTrue(jsContent.contains("function enableEdit(btnElement) {\n    if (isStructuralActionInFlight) return;"),
                "enableEdit must guard against concurrent in-flight structural mutations");
            assertTrue(jsContent.contains("function triggerRewind(event, index) {\n    if (event) event.stopPropagation();\n    if (!currentPauseId || isStructuralActionInFlight) return;"),
                "triggerRewind must guard against in-flight structural mutations");
            assertTrue(jsContent.contains("function openAddStepOverlay(blockName, targetIndex) {\n    if (isStructuralActionInFlight) return;"),
                "openAddStepOverlay must guard against concurrent in-flight structural mutations");
            assertTrue(jsContent.contains("function handleDragStart(event, index, blockName) {\n    if (!currentPauseId || isStructuralActionInFlight || document.querySelector('.step-card.editing')) {"),
                "handleDragStart must prevent dragging while a structural action is in-flight");
            assertTrue(jsContent.contains("function reorderStep(event, stepIndex, direction, blockName) {\n    if (!currentPauseId || isStructuralActionInFlight) return;"),
                "reorderStep must prevent reordering while a structural action is in-flight");
        }
    }

    private JsonObject createStep(final int index, final String instruction, final String status)
    {
        final JsonObject step = new JsonObject();
        step.addProperty("index", index);
        step.addProperty("instruction", instruction);
        step.addProperty("status", status);
        step.addProperty("source", "playbook");
        step.addProperty("includeLevel", 0);
        step.add("actions", new JsonArray());
        return step;
    }

    private JsonObject createSimulationState(final JsonArray before, final JsonArray steps, final JsonArray after)
    {
        final JsonObject state = new JsonObject();
        final JsonObject blocks = new JsonObject();
        blocks.add("before", before);
        blocks.add("steps", steps);
        blocks.add("after", after);
        state.add("blocks", blocks);
        return state;
    }

    @Test
    public void testApplyReorderForwardWithinSameBlock()
    {
        final JsonArray stepsArray = new JsonArray();
        stepsArray.add(createStep(0, "Step A", "pending"));
        stepsArray.add(createStep(1, "Step B", "pending"));
        stepsArray.add(createStep(2, "Step C", "pending"));

        final JsonObject state = createSimulationState(new JsonArray(), stepsArray, new JsonArray());
        final List<JsonObject> allSteps = new ArrayList<>();

        final JsonObject response = new JsonObject();
        response.addProperty("action", "REORDER");
        response.addProperty("fromBlock", "steps");
        response.addProperty("fromIndex", 0);
        response.addProperty("toBlock", "steps");
        response.addProperty("toIndex", 1);

        final int newStepIndex = InteractiveConsoleServer.applyReorder(state, allSteps, response, 0);

        assertEquals(0, newStepIndex);
        assertTrue(state.get("interactivePromptChanged").getAsBoolean());
        assertEquals(3, allSteps.size());

        // Step 0 was moved to index 1 -> new order: Step B, Step A, Step C
        assertEquals("Step B", allSteps.get(0).get("instruction").getAsString());
        assertEquals(0, allSteps.get(0).get("index").getAsInt());

        assertEquals("Step A", allSteps.get(1).get("instruction").getAsString());
        assertEquals(1, allSteps.get(1).get("index").getAsInt());

        assertEquals("Step C", allSteps.get(2).get("instruction").getAsString());
        assertEquals(2, allSteps.get(2).get("index").getAsInt());

        // Now move Step B (now at index 0) to index 2 (end of block)
        final JsonObject response2 = new JsonObject();
        response2.addProperty("action", "REORDER");
        response2.addProperty("fromBlock", "steps");
        response2.addProperty("fromIndex", 0);
        response2.addProperty("toBlock", "steps");
        response2.addProperty("toIndex", 2);

        InteractiveConsoleServer.applyReorder(state, allSteps, response2, 0);

        // New order: Step A, Step C, Step B
        assertEquals("Step A", allSteps.get(0).get("instruction").getAsString());
        assertEquals(0, allSteps.get(0).get("index").getAsInt());

        assertEquals("Step C", allSteps.get(1).get("instruction").getAsString());
        assertEquals(1, allSteps.get(1).get("index").getAsInt());

        assertEquals("Step B", allSteps.get(2).get("instruction").getAsString());
        assertEquals(2, allSteps.get(2).get("index").getAsInt());
    }

    @Test
    public void testApplyReorderBackwardWithinSameBlock()
    {
        final JsonArray stepsArray = new JsonArray();
        stepsArray.add(createStep(0, "Step A", "pending"));
        stepsArray.add(createStep(1, "Step B", "pending"));
        stepsArray.add(createStep(2, "Step C", "pending"));

        final JsonObject state = createSimulationState(new JsonArray(), stepsArray, new JsonArray());
        final List<JsonObject> allSteps = new ArrayList<>();

        // Move Step C (index 2) to index 0
        final JsonObject response = new JsonObject();
        response.addProperty("action", "REORDER");
        response.addProperty("fromBlock", "steps");
        response.addProperty("fromIndex", 2);
        response.addProperty("toBlock", "steps");
        response.addProperty("toIndex", 0);

        InteractiveConsoleServer.applyReorder(state, allSteps, response, 0);

        assertEquals(3, allSteps.size());
        assertEquals("Step C", allSteps.get(0).get("instruction").getAsString());
        assertEquals(0, allSteps.get(0).get("index").getAsInt());

        assertEquals("Step A", allSteps.get(1).get("instruction").getAsString());
        assertEquals(1, allSteps.get(1).get("index").getAsInt());

        assertEquals("Step B", allSteps.get(2).get("instruction").getAsString());
        assertEquals(2, allSteps.get(2).get("index").getAsInt());

        // Move Step B (index 2) to index 1
        final JsonObject response2 = new JsonObject();
        response2.addProperty("action", "REORDER");
        response2.addProperty("fromBlock", "steps");
        response2.addProperty("fromIndex", 2);
        response2.addProperty("toBlock", "steps");
        response2.addProperty("toIndex", 1);

        InteractiveConsoleServer.applyReorder(state, allSteps, response2, 0);

        assertEquals("Step C", allSteps.get(0).get("instruction").getAsString());
        assertEquals("Step B", allSteps.get(1).get("instruction").getAsString());
        assertEquals("Step A", allSteps.get(2).get("instruction").getAsString());
    }

    @Test
    public void testApplyReorderCrossBlock()
    {
        final JsonArray beforeArray = new JsonArray();
        beforeArray.add(createStep(0, "Setup A", "passed"));

        final JsonArray stepsArray = new JsonArray();
        stepsArray.add(createStep(1, "Action B", "running"));
        stepsArray.add(createStep(2, "Action C", "pending"));

        final JsonArray afterArray = new JsonArray();
        afterArray.add(createStep(3, "Teardown D", "pending"));

        final JsonObject state = createSimulationState(beforeArray, stepsArray, afterArray);
        final List<JsonObject> allSteps = new ArrayList<>();

        // Move Setup A from "before" (index 0) to "steps" at index 1 (between Action B and Action C)
        final JsonObject response = new JsonObject();
        response.addProperty("action", "REORDER");
        response.addProperty("fromBlock", "before");
        response.addProperty("fromIndex", 0);
        response.addProperty("toBlock", "steps");
        response.addProperty("toIndex", 1);

        final int newStepIndex = InteractiveConsoleServer.applyReorder(state, allSteps, response, 1);

        final JsonObject blocks = state.getAsJsonObject("blocks");
        assertEquals(0, blocks.getAsJsonArray("before").size());
        assertEquals(3, blocks.getAsJsonArray("steps").size());
        assertEquals(1, blocks.getAsJsonArray("after").size());
        assertEquals(4, allSteps.size());

        assertEquals("Action B", allSteps.get(0).get("instruction").getAsString());
        assertEquals(0, allSteps.get(0).get("index").getAsInt());

        assertEquals("Setup A", allSteps.get(1).get("instruction").getAsString());
        assertEquals(1, allSteps.get(1).get("index").getAsInt());

        assertEquals("Action C", allSteps.get(2).get("instruction").getAsString());
        assertEquals(2, allSteps.get(2).get("index").getAsInt());

        assertEquals("Teardown D", allSteps.get(3).get("instruction").getAsString());
        assertEquals(3, allSteps.get(3).get("index").getAsInt());

        // Running step was Action B, which is now at index 0
        assertEquals(0, newStepIndex);
    }

    @Test
    public void testApplyReorderBoundaryClamping()
    {
        final JsonArray stepsArray = new JsonArray();
        stepsArray.add(createStep(0, "Step A", "pending"));
        stepsArray.add(createStep(1, "Step B", "pending"));

        final JsonObject state = createSimulationState(new JsonArray(), stepsArray, new JsonArray());
        final List<JsonObject> allSteps = new ArrayList<>();

        // Negative toIndex clamped to 0
        final JsonObject responseNeg = new JsonObject();
        responseNeg.addProperty("action", "REORDER");
        responseNeg.addProperty("fromBlock", "steps");
        responseNeg.addProperty("fromIndex", 1);
        responseNeg.addProperty("toBlock", "steps");
        responseNeg.addProperty("toIndex", -10);

        InteractiveConsoleServer.applyReorder(state, allSteps, responseNeg, 0);

        assertEquals("Step B", allSteps.get(0).get("instruction").getAsString());
        assertEquals("Step A", allSteps.get(1).get("instruction").getAsString());

        // Out-of-bounds excessive toIndex clamped to size
        final JsonObject responseExcess = new JsonObject();
        responseExcess.addProperty("action", "REORDER");
        responseExcess.addProperty("fromBlock", "steps");
        responseExcess.addProperty("fromIndex", 0);
        responseExcess.addProperty("toBlock", "steps");
        responseExcess.addProperty("toIndex", 999);

        InteractiveConsoleServer.applyReorder(state, allSteps, responseExcess, 0);

        assertEquals("Step A", allSteps.get(0).get("instruction").getAsString());
        assertEquals("Step B", allSteps.get(1).get("instruction").getAsString());
    }

    @Test
    public void testApplyReorderTracksRunningStepIndex()
    {
        final JsonArray stepsArray = new JsonArray();
        stepsArray.add(createStep(0, "Step A", "passed"));
        stepsArray.add(createStep(1, "Step B", "running"));
        stepsArray.add(createStep(2, "Step C", "pending"));

        final JsonObject state = createSimulationState(new JsonArray(), stepsArray, new JsonArray());
        final List<JsonObject> allSteps = new ArrayList<>();

        // Move Step A (index 0) to end (index 2) -> running Step B becomes index 0
        final JsonObject response = new JsonObject();
        response.addProperty("action", "REORDER");
        response.addProperty("fromBlock", "steps");
        response.addProperty("fromIndex", 0);
        response.addProperty("toBlock", "steps");
        response.addProperty("toIndex", 2);

        final int newStepIndex = InteractiveConsoleServer.applyReorder(state, allSteps, response, 1);
        assertEquals(0, newStepIndex);
        assertEquals("running", allSteps.get(newStepIndex).get("status").getAsString());
        assertEquals("Step B", allSteps.get(newStepIndex).get("instruction").getAsString());

        // Move running Step B (index 0) to index 2
        final JsonObject response2 = new JsonObject();
        response2.addProperty("action", "REORDER");
        response2.addProperty("fromBlock", "steps");
        response2.addProperty("fromIndex", 0);
        response2.addProperty("toBlock", "steps");
        response2.addProperty("toIndex", 2);

        final int newStepIndex2 = InteractiveConsoleServer.applyReorder(state, allSteps, response2, 0);
        assertEquals(2, newStepIndex2);
        assertEquals("running", allSteps.get(newStepIndex2).get("status").getAsString());
        assertEquals("Step B", allSteps.get(newStepIndex2).get("instruction").getAsString());
    }

    @Test
    public void testInteractiveConsoleDirectSseConnectionAndGuardedStaticLoad() throws IOException
    {
        final String jsPath = "com/xceptance/neodymium/ai/console/interactive_console.js";
        try (final InputStream in = getClass().getClassLoader().getResourceAsStream(jsPath))
        {
            assertNotNull(in, "interactive_console.js must be present on the classpath");
            final String jsContent = new String(in.readAllBytes(), StandardCharsets.UTF_8);

            // Verify DOMContentLoaded connects SSE directly when not in static mode
            assertFalse(jsContent.contains("fetch('/api/console/events', { method: 'HEAD' })"),
                "interactive_console.js must not perform preflight HEAD requests against SSE endpoint");
            assertTrue(jsContent.contains("if (params.has('dataUrl') || params.has('data')) {\n        tryStaticLoad();\n    } else {\n        connectSSE();\n    }"),
                "interactive_console.js must connect SSE directly in live mode");

            // Verify tryStaticLoad guards against silent run_example.json fallback
            assertTrue(jsContent.contains("if (dataUrl === 'run_example.json' || dataUrl === '/run_example.json')"),
                "tryStaticLoad must not silently fallback to run_example.json unless explicitly requested");
        }
    }

    @Test
    public void testInteractiveConsoleJsApplyStatePreservesPendingStepPosition() throws IOException
    {
        final String jsPath = "com/xceptance/neodymium/ai/console/interactive_console.js";
        try (final InputStream in = getClass().getClassLoader().getResourceAsStream(jsPath))
        {
            assertNotNull(in, "interactive_console.js must be present on the classpath");
            final String jsContent = new String(in.readAllBytes(), StandardCharsets.UTF_8);

            // Verify applyState preserves pending steps at their target insertion index, never pushing to end
            final int applyStart = jsContent.indexOf("function applyState(state)");
            assertTrue(applyStart >= 0, "applyState function must exist");
            final int applyEnd = jsContent.indexOf("function checkActionApprovals()", applyStart);
            assertTrue(applyEnd > applyStart, "checkActionApprovals function must follow applyState");
            final String applyBody = jsContent.substring(applyStart, applyEnd);

            assertFalse(applyBody.contains("newList.push(pendingStep)"),
                "applyState must not use newList.push(pendingStep) which displaces steps to the end of the test");
            assertTrue(applyBody.contains("newList.splice(insertPos, 0, pendingStep)"),
                "applyState must splice pending steps into their intended relative position");
            assertTrue(applyBody.contains("pendingStep.targetInsertIndex"),
                "applyState must consult targetInsertIndex when reconciling pending steps");
        }
    }

    @Test
    public void testInteractiveConsoleJsAddStepAfterPassesBlockName() throws IOException
    {
        final String jsPath = "com/xceptance/neodymium/ai/console/interactive_console.js";
        try (final InputStream in = getClass().getClassLoader().getResourceAsStream(jsPath))
        {
            assertNotNull(in, "interactive_console.js must be present on the classpath");
            final String jsContent = new String(in.readAllBytes(), StandardCharsets.UTF_8);

            assertTrue(jsContent.contains("onclick=\"addStepAfter(event, ${step.index}, '${blockName}')\""),
                "renderStepCard must pass blockName to addStepAfter to avoid multi-block cross-collisions");
            assertTrue(jsContent.contains("function addStepAfter(event, stepIndex, blockName)"),
                "addStepAfter function signature must accept blockName");
        }
    }

    @Test
    public void testSimulationAddStepRespectsTargetIndex()
    {
        final JsonObject state = new JsonObject();
        final JsonObject blocks = new JsonObject();
        final JsonArray steps = new JsonArray();

        final JsonObject step1 = new JsonObject();
        step1.addProperty("instruction", "Step 1");
        step1.addProperty("status", "passed");
        step1.addProperty("source", "playbook");
        step1.addProperty("includeLevel", 0);
        step1.add("actions", new JsonArray());
        steps.add(step1);

        final JsonObject step2 = new JsonObject();
        step2.addProperty("instruction", "Step 2");
        step2.addProperty("status", "running");
        step2.addProperty("source", "playbook");
        step2.addProperty("includeLevel", 0);
        step2.add("actions", new JsonArray());
        steps.add(step2);

        blocks.add("steps", steps);
        state.add("blocks", blocks);

        final List<JsonObject> allSteps = new ArrayList<>();
        allSteps.add(step1);
        allSteps.add(step2);

        final JsonObject addResponse = new JsonObject();
        addResponse.addProperty("action", "ADD");
        addResponse.addProperty("block", "steps");
        addResponse.addProperty("instruction", "Step 1.5 - Inserted");
        addResponse.addProperty("index", 1);

        final int newStepIndex = InteractiveConsoleServer.applyAddStep(state, allSteps, addResponse, 1);

        final JsonArray updatedSteps = state.getAsJsonObject("blocks").getAsJsonArray("steps");
        assertEquals(3, updatedSteps.size(), "Steps array must have 3 elements after insertion");
        assertEquals("Step 1", updatedSteps.get(0).getAsJsonObject().get("instruction").getAsString());
        assertEquals("Step 1.5 - Inserted", updatedSteps.get(1).getAsJsonObject().get("instruction").getAsString());
        assertEquals("pending", updatedSteps.get(1).getAsJsonObject().get("status").getAsString());
        assertEquals("Step 2", updatedSteps.get(2).getAsJsonObject().get("instruction").getAsString());

        assertEquals(3, allSteps.size(), "Flattened allSteps must contain 3 elements");
        assertEquals(0, allSteps.get(0).get("index").getAsInt());
        assertEquals(1, allSteps.get(1).get("index").getAsInt());
        assertEquals(2, allSteps.get(2).get("index").getAsInt());
        assertEquals(2, newStepIndex, "Active running step index must point to Step 2 at index 2");
    }

    @Test
    public void testInteractiveConsoleJsSaveEditPreservesPendingStatusForNonCurrentSteps() throws IOException
    {
        final String jsPath = "com/xceptance/neodymium/ai/console/interactive_console.js";
        try (final InputStream in = getClass().getClassLoader().getResourceAsStream(jsPath))
        {
            assertNotNull(in, "interactive_console.js must be present on the classpath");
            final String jsContent = new String(in.readAllBytes(), StandardCharsets.UTF_8);

            assertTrue(jsContent.contains("isCurrentStep: false"),
                "saveEdit must send isCurrentStep: false for non-current steps");
            assertTrue(jsContent.contains("if (extra && extra.isCurrentStep !== undefined) {\n            return !extra.isCurrentStep;"),
                "isStructuralAction must consider isCurrentStep in extra payload to preserve pause");
        }
    }

    @Test
    public void testSuggestFixModalReopenAndHealButtonState() throws IOException
    {
        final String jsPath = "com/xceptance/neodymium/ai/console/interactive_console.js";
        try (final InputStream in = getClass().getClassLoader().getResourceAsStream(jsPath))
        {
            assertNotNull(in, "interactive_console.js must be present on the classpath");
            final String jsContent = new String(in.readAllBytes(), StandardCharsets.UTF_8);

            // 1. Verify requestFixSuggestion calls openOverlay('suggestionOverlay') to reset inline display: none
            assertTrue(jsContent.contains("openOverlay('suggestionOverlay');"),
                "requestFixSuggestion must invoke openOverlay('suggestionOverlay') so dismissed dialog can reopen");

            // 2. Verify checkActionApprovals guards failed steps from being classified as thinking
            assertTrue(jsContent.contains("const isFailedStep = isErrorMode || (s && (s.status === 'failed' || s.failed));"),
                "checkActionApprovals must define isFailedStep to avoid disabling Heal button during error pauses");

            // 3. Verify state.fixSuggestion fallback in applyState
            assertTrue(jsContent.contains("if (state && state.fixSuggestion) {"),
                "applyState must check state.fixSuggestion to resolve active loading overlay as fallback");

            // 4. Verify robust fixSuggestion SSE handling
            assertTrue(jsContent.contains("eventSource.addEventListener('fixSuggestion'"),
                "SSE listener for fixSuggestion must be registered");
        }
    }

    @Test
    public void testSuggestFixModalMarkupAndCssStyling() throws IOException
    {
        // 1. Verify HTML modal markup uses CSS classes instead of hardcoded dark rgba styles
        final String htmlPath = "com/xceptance/neodymium/ai/console/interactive_console.html";
        try (final InputStream in = getClass().getClassLoader().getResourceAsStream(htmlPath))
        {
            assertNotNull(in, "interactive_console.html must be present on the classpath");
            final String htmlContent = new String(in.readAllBytes(), StandardCharsets.UTF_8);

            final int modalStart = htmlContent.indexOf("id=\"suggestionOverlay\"");
            assertTrue(modalStart >= 0, "suggestionOverlay must exist in HTML");
            final String modalSection = htmlContent.substring(modalStart);

            assertTrue(modalSection.contains("class=\"suggestion-original-box\""),
                "Original instruction display must use suggestion-original-box CSS class");
            assertTrue(modalSection.contains("class=\"suggestion-textarea\""),
                "Suggested fix textarea must use suggestion-textarea CSS class");
            assertFalse(modalSection.contains("rgba(0,0,0,0.3)"),
                "Hardcoded dark transparent background rgba(0,0,0,0.3) must not be present in suggestion modal");
            assertFalse(modalSection.contains("rgba(0,0,0,0.4)"),
                "Hardcoded dark transparent background rgba(0,0,0,0.4) must not be present in suggestion modal");
        }

        // 2. Verify CSS defines rules using surface hover and text colors for dark and light mode contrast
        final String cssPath = "com/xceptance/neodymium/ai/console/interactive_console.css";
        try (final InputStream in = getClass().getClassLoader().getResourceAsStream(cssPath))
        {
            assertNotNull(in, "interactive_console.css must be present on the classpath");
            final String cssContent = new String(in.readAllBytes(), StandardCharsets.UTF_8);

            assertTrue(cssContent.contains(".suggestion-original-box"),
                ".suggestion-original-box class must be defined in interactive_console.css");
            assertTrue(cssContent.contains(".suggestion-textarea"),
                ".suggestion-textarea class must be defined in interactive_console.css");
        }

        // 3. Verify interactive_console.js passes block, blockIndex, flatIndex, and instruction
        final String jsPath = "com/xceptance/neodymium/ai/console/interactive_console.js";
        try (final InputStream in = getClass().getClassLoader().getResourceAsStream(jsPath))
        {
            assertNotNull(in, "interactive_console.js must be present on the classpath");
            final String jsContent = new String(in.readAllBytes(), StandardCharsets.UTF_8);

            assertTrue(jsContent.contains("blockIndex: foundBlockIndex"),
                "requestFixSuggestion must pass blockIndex in payload");
            assertTrue(jsContent.contains("flatIndex: flatIdx"),
                "requestFixSuggestion must pass flatIndex in payload");
            assertTrue(jsContent.contains("instruction: stepInstruction"),
                "requestFixSuggestion must pass instruction in payload");
        }
    }

    @Test
    public void testCreateConsoleConfigMapsMicrosoftEdgeToEdgeWithAppFlag()
    {
        final String url = "http://localhost:18090";
        final SelenideConfig edgeConfig = InteractiveConsoleServer.createConsoleConfig("MicrosoftEdge", url);
        assertEquals("edge", edgeConfig.browser(), "MicrosoftEdge must be mapped to Selenide's 'edge' browser name");
        assertFalse(edgeConfig.headless(), "Console browser must never run headless");

        final Object edgeCapsObj = edgeConfig.browserCapabilities().asMap().get(EdgeOptions.CAPABILITY);
        assertNotNull(edgeCapsObj, "Edge console capabilities must define ms:edgeOptions");
        assertTrue(edgeCapsObj instanceof Map<?, ?>, "ms:edgeOptions capability must be a Map");
        final Object edgeArgs = ((Map<?, ?>) edgeCapsObj).get("args");
        assertTrue(edgeArgs instanceof List<?>, "ms:edgeOptions must define args list");
        assertTrue(((List<?>) edgeArgs).contains("--app=" + url), "Edge console args must include --app=" + url);

        final SelenideConfig chromeConfig = InteractiveConsoleServer.createConsoleConfig("chrome", url);
        assertEquals("chrome", chromeConfig.browser());
        final Object chromeCapsObj = chromeConfig.browserCapabilities().asMap().get(ChromeOptions.CAPABILITY);
        assertTrue(chromeCapsObj instanceof Map<?, ?>, "goog:chromeOptions capability must be a Map");
        final Object chromeArgs = ((Map<?, ?>) chromeCapsObj).get("args");
        assertTrue(chromeArgs instanceof List<?> && ((List<?>) chromeArgs).contains("--app=" + url),
            "Chrome console args must include --app=" + url);

        final SelenideConfig defaultConfig = InteractiveConsoleServer.createConsoleConfig(null, url);
        assertEquals("chrome", defaultConfig.browser(), "Null browser name must default to chrome");
    }

    @Test
    public void testCreateConsoleConfigIsolatesGlobalHoldBrowserOpenAndRemote()
    {
        final String origHoldBrowserOpen = System.getProperty("selenide.holdBrowserOpen");
        final String origRemote = System.getProperty("selenide.remote");
        final String origProxyEnabled = System.getProperty("selenide.proxyEnabled");
        try
        {
            System.setProperty("selenide.holdBrowserOpen", "true");
            System.setProperty("selenide.remote", "http://grid.invalid:4444/wd/hub");
            System.setProperty("selenide.proxyEnabled", "true");

            final SelenideConfig config = InteractiveConsoleServer.createConsoleConfig("chrome", "http://localhost:18090");
            assertFalse(config.holdBrowserOpen(), "Console driver must ignore global selenide.holdBrowserOpen=true");
            assertNull(config.remote(), "Console driver must ignore global selenide.remote");
            assertFalse(config.proxyEnabled(), "Console driver must ignore global selenide.proxyEnabled=true");
        }
        finally
        {
            restoreSystemProperty("selenide.holdBrowserOpen", origHoldBrowserOpen);
            restoreSystemProperty("selenide.remote", origRemote);
            restoreSystemProperty("selenide.proxyEnabled", origProxyEnabled);
        }
    }

    @Test
    public void testStopQuitsConsoleDriverEvenWhenHoldBrowserOpenIsEnabled() throws IOException
    {
        final String origHoldBrowserOpen = System.getProperty("selenide.holdBrowserOpen");
        final String origBrowser = Neodymium.getBrowserName();
        MockWebDriverProvider.reset();

        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("test-hold-open");
        final InteractiveConsoleServer server = new InteractiveConsoleServer(engine);
        try
        {
            System.setProperty("selenide.holdBrowserOpen", "true");
            Neodymium.setBrowserName(MockWebDriverProvider.class.getName());

            server.openBrowser();
            assertTrue(MockWebDriverProvider.wasCreated(), "openBrowser() must instantiate console WebDriver");
            assertEquals(server.getLocalUrl(), MockWebDriverProvider.getOpenedUrl(),
                "openBrowser() must navigate console WebDriver to server local URL");

            server.stop();
            assertTrue(MockWebDriverProvider.wasQuitCalled(),
                "stop() must quit the console WebDriver even when selenide.holdBrowserOpen=true");
        }
        finally
        {
            server.stop();
            restoreSystemProperty("selenide.holdBrowserOpen", origHoldBrowserOpen);
            Neodymium.setBrowserName(origBrowser);
            Neodymium.clearThreadContext();
            MockWebDriverProvider.reset();
        }
    }

    @Test
    public void testStopForceQuitsDriverEvenIfInjectedWithHoldBrowserOpenTrue() throws Exception
    {
        MockWebDriverProvider.reset();
        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("test-force-quit");
        final InteractiveConsoleServer server = new InteractiveConsoleServer(engine);
        try
        {
            final SelenideConfig holdConfig = new SelenideConfig()
                .browser(MockWebDriverProvider.class.getName())
                .holdBrowserOpen(true);
            final SelenideDriver injectedDriver = new SelenideDriver(holdConfig);
            injectedDriver.open(server.getLocalUrl());
            assertTrue(MockWebDriverProvider.wasCreated());

            final Field consoleDriverField = InteractiveConsoleServer.class.getDeclaredField("consoleDriver");
            consoleDriverField.setAccessible(true);
            @SuppressWarnings("unchecked")
            final AtomicReference<SelenideDriver> consoleDriverRef = (AtomicReference<SelenideDriver>) consoleDriverField.get(server);
            consoleDriverRef.set(injectedDriver);

            server.stop();
            assertTrue(MockWebDriverProvider.wasQuitCalled(),
                "stop() must force-quit consoleDriver even if its config had holdBrowserOpen=true");
        }
        finally
        {
            server.stop();
            MockWebDriverProvider.reset();
        }
    }

    @Test
    public void testStopConcurrentlyQuitsConsoleDriverExactlyOnce() throws Exception
    {
        final String origBrowser = Neodymium.getBrowserName();
        MockWebDriverProvider.reset();

        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("test-concurrent-stop");
        final InteractiveConsoleServer server = new InteractiveConsoleServer(engine);
        try
        {
            Neodymium.setBrowserName(MockWebDriverProvider.class.getName());
            server.openBrowser();
            assertTrue(MockWebDriverProvider.wasCreated(), "openBrowser() must instantiate console WebDriver");

            final CountDownLatch ready = new CountDownLatch(2);
            final CountDownLatch start = new CountDownLatch(1);
            final Runnable stopTask = () -> {
                ready.countDown();
                try
                {
                    start.await(5, TimeUnit.SECONDS);
                }
                catch (final InterruptedException e)
                {
                    Thread.currentThread().interrupt();
                }
                server.stop();
            };

            final Thread t1 = new Thread(stopTask, "ConsoleStop-1");
            final Thread t2 = new Thread(stopTask, "ConsoleStop-2");
            t1.start();
            t2.start();
            assertTrue(ready.await(5, TimeUnit.SECONDS), "Both stop threads must be ready");
            start.countDown();
            t1.join(5000);
            t2.join(5000);

            assertEquals(1, MockWebDriverProvider.getQuitCount(),
                "Concurrent stop() calls must quit the console WebDriver exactly once");
        }
        finally
        {
            server.stop();
            Neodymium.setBrowserName(origBrowser);
            Neodymium.clearThreadContext();
            MockWebDriverProvider.reset();
        }
    }

    @Test
    public void testOpenBrowserViaSelenideQuitsPartiallyStartedDriverOnNavigationFailure() throws Exception
    {
        final String origBrowser = Neodymium.getBrowserName();
        MockWebDriverProvider.reset();
        MockWebDriverProvider.setFailOnNavigate(true);

        final InteractiveConsoleEngine engine = new InteractiveConsoleEngine("test-partial-open-failure");
        final InteractiveConsoleServer server = new InteractiveConsoleServer(engine);
        try
        {
            Neodymium.setBrowserName(MockWebDriverProvider.class.getName());

            final boolean opened = server.openBrowserViaSelenide(server.getLocalUrl());
            assertFalse(opened, "openBrowserViaSelenide() must return false when navigation throws");
            assertTrue(MockWebDriverProvider.wasCreated(), "WebDriver must have been started before navigation failed");
            assertEquals(1, MockWebDriverProvider.getQuitCount(),
                "Partially started console WebDriver must be quit when open(url) fails");

            final Field consoleDriverField = InteractiveConsoleServer.class.getDeclaredField("consoleDriver");
            consoleDriverField.setAccessible(true);
            @SuppressWarnings("unchecked")
            final AtomicReference<SelenideDriver> consoleDriverRef = (AtomicReference<SelenideDriver>) consoleDriverField.get(server);
            assertNull(consoleDriverRef.get(), "consoleDriver reference must remain null after failed open");
        }
        finally
        {
            server.stop();
            Neodymium.setBrowserName(origBrowser);
            Neodymium.clearThreadContext();
            MockWebDriverProvider.reset();
        }
    }

    private static void restoreSystemProperty(final String key, final String originalValue)
    {
        if (originalValue != null)
        {
            System.setProperty(key, originalValue);
        }
        else
        {
            System.clearProperty(key);
        }
    }

    /**
     * Zero-browser {@link WebDriverProvider} stub used to exercise Selenide's {@code LazyDriver}
     * and {@code CloseDriverCommand} paths without spawning external browser processes.
     */
    public static final class MockWebDriverProvider implements WebDriverProvider
    {
        private static final AtomicBoolean CREATED = new AtomicBoolean(false);
        private static final AtomicInteger QUIT_COUNT = new AtomicInteger(0);
        private static final AtomicBoolean FAIL_ON_NAVIGATE = new AtomicBoolean(false);
        private static final AtomicReference<String> OPENED_URL = new AtomicReference<>(null);

        public static void reset()
        {
            CREATED.set(false);
            QUIT_COUNT.set(0);
            FAIL_ON_NAVIGATE.set(false);
            OPENED_URL.set(null);
        }

        public static void setFailOnNavigate(final boolean fail)
        {
            FAIL_ON_NAVIGATE.set(fail);
        }

        public static boolean wasCreated()
        {
            return CREATED.get();
        }

        public static boolean wasQuitCalled()
        {
            return QUIT_COUNT.get() > 0;
        }

        public static int getQuitCount()
        {
            return QUIT_COUNT.get();
        }

        public static String getOpenedUrl()
        {
            return OPENED_URL.get();
        }

        @Override
        public WebDriver createDriver(final Capabilities capabilities)
        {
            CREATED.set(true);
            final WebDriver.Navigation navigation = (WebDriver.Navigation) Proxy.newProxyInstance(
                WebDriver.Navigation.class.getClassLoader(),
                new Class<?>[] { WebDriver.Navigation.class },
                (p, m, args) -> {
                    if ("to".equals(m.getName()) && args != null && args.length == 1)
                    {
                        if (FAIL_ON_NAVIGATE.get())
                        {
                            throw new RuntimeException("Simulated navigation failure");
                        }
                        if (args[0] instanceof String s)
                        {
                            OPENED_URL.set(s);
                        }
                        else if (args[0] instanceof URL u)
                        {
                            OPENED_URL.set(u.toString());
                        }
                    }
                    return null;
                });

            final WebDriver.Window window = (WebDriver.Window) Proxy.newProxyInstance(
                WebDriver.Window.class.getClassLoader(),
                new Class<?>[] { WebDriver.Window.class },
                (p, m, args) -> null);

            final WebDriver.Timeouts timeouts = (WebDriver.Timeouts) Proxy.newProxyInstance(
                WebDriver.Timeouts.class.getClassLoader(),
                new Class<?>[] { WebDriver.Timeouts.class },
                (p, m, args) -> p);

            final WebDriver.Options options = (WebDriver.Options) Proxy.newProxyInstance(
                WebDriver.Options.class.getClassLoader(),
                new Class<?>[] { WebDriver.Options.class },
                (p, m, args) -> switch (m.getName())
                {
                    case "window" -> window;
                    case "timeouts" -> timeouts;
                    default -> null;
                });

            return (WebDriver) Proxy.newProxyInstance(
                WebDriver.class.getClassLoader(),
                new Class<?>[] { WebDriver.class },
                (proxy, m, args) -> switch (m.getName())
                {
                    case "equals" -> args != null && args.length == 1 && proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "MockConsoleWebDriver@" + Integer.toHexString(System.identityHashCode(proxy));
                    case "navigate" -> navigation;
                    case "manage" -> options;
                    case "get" -> {
                        if (FAIL_ON_NAVIGATE.get())
                        {
                            throw new RuntimeException("Simulated navigation failure");
                        }
                        if (args != null && args.length == 1 && args[0] instanceof String s)
                        {
                            OPENED_URL.set(s);
                        }
                        yield null;
                    }
                    case "getCurrentUrl" -> OPENED_URL.get();
                    case "getWindowHandle" -> "mock-window-1";
                    case "getWindowHandles" -> Collections.singleton("mock-window-1");
                    case "quit" -> {
                        QUIT_COUNT.incrementAndGet();
                        yield null;
                    }
                    case "close" -> null;
                    default -> null;
                });
        }
    }
}
