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
package com.xceptance.aura.test.ui;

import static com.codeborne.selenide.Selenide.$;
import static com.codeborne.selenide.Selenide.open;

import com.codeborne.selenide.CollectionCondition;
import com.codeborne.selenide.Condition;
import com.codeborne.selenide.Configuration;
import com.codeborne.selenide.Selenide;
import com.codeborne.selenide.SelenideElement;
import com.xceptance.aura.AuraManagerApplication;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openqa.selenium.Keys;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Browser UI tests verifying the "Set Key" workflow from the missing API key warning modal
 * into the local {@code dev-neodymium.properties} override card in the Settings modal.
 *
 * @author AI-generated: Gemini 4 Neon (High)
 * @author Xceptance GmbH 2026
 */
@Tag("ui")
@Tag("aura-manager")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, classes = AuraManagerApplication.class)
public final class AuraManagerApiKeySettingsUiTest
{
    @TempDir
    private static Path tempConfigDir;

    private static final String INITIAL_AI_PROPERTIES = """
            neodymium.ai.provider = gemini
            # neodymium.ai.apiKey = ${GEMINI_API_KEY}
            neodymium.ai.generate = false
            """;

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void registerConfigDir(final DynamicPropertyRegistry registry)
    {
        registry.add("aura.workspace.config-dir", () -> tempConfigDir.toAbsolutePath().toString());
    }

    @BeforeAll
    public static void setupConfigFixtures() throws IOException
    {
        Files.writeString(tempConfigDir.resolve("ai.properties"), INITIAL_AI_PROPERTIES);
        Files.writeString(tempConfigDir.resolve("browser.properties"), "browserprofile.global.headless = true\n");
    }

    @BeforeEach
    public void setup() throws IOException
    {
        Files.writeString(tempConfigDir.resolve("ai.properties"), INITIAL_AI_PROPERTIES);
        Files.deleteIfExists(tempConfigDir.resolve("dev-neodymium.properties"));

        Configuration.browser = "chrome";
        Configuration.headless = true;
        Configuration.browserSize = "1920x1080";
        Configuration.screenshots = false;
        Configuration.savePageSource = false;
        Configuration.timeout = 8000;
        if (new File("/usr/local/bin/google-chrome").exists())
        {
            Configuration.browserBinary = "/usr/local/bin/google-chrome";
        }
    }

    @AfterEach
    public void teardown()
    {
        Selenide.closeWebDriver();
    }

    private void waitForSetKeyModalReady()
    {
        $("#settingsModal").shouldBe(Condition.visible);
        $("#settingsModal .toast-success-banner").shouldNot(Condition.exist);
        $("#settingsSearchInput").shouldBe(Condition.empty);
        $("#group-dev-neodymium-properties .settings-group-content").shouldBe(Condition.visible);
        $("#devNeoRowsContainer .dev-neo-row .dev-neo-key-input").shouldHave(Condition.value("neodymium.ai.apiKey"));
    }

    @Test
    public void testSetKeyOpensDevNeoRowAndSavesWithoutTouchingAiProperties() throws IOException
    {
        open("http://localhost:" + this.port + "/playbooks");

        // Trigger the missing API key warning modal regardless of host shell env vars
        Selenide.executeJavaScript("window.AURA_HAS_API_KEY = false; showApiKeyWarningModal();");
        $("#apiKeyWarningModal").shouldBe(Condition.visible);

        // Click "Set Key"
        $("#apiKeyWarningSetKeyBtn").shouldBe(Condition.visible).click();

        // Verify Settings modal opens cleanly without forcing a search filter, with dev-neodymium.properties expanded and prefilled
        waitForSetKeyModalReady();
        $("#settingsSearchEmptyState").shouldNotBe(Condition.visible);
        $("#group-dev-neodymium-properties").shouldBe(Condition.visible);
        $("#group-ai-properties").shouldBe(Condition.visible);

        final SelenideElement valInput = $("#devNeoRowsContainer .dev-neo-row .dev-neo-val-input");
        valInput.shouldHave(Condition.attribute("type", "password"));

        final Boolean valIsFocused = Selenide.executeJavaScript(
                "return document.activeElement === document.querySelector('#devNeoRowsContainer .dev-neo-row .dev-neo-val-input');");
        Assertions.assertEquals(Boolean.TRUE, valIsFocused, "API key value input must receive focus after clicking Set Key");

        // Saving without entering a key must NOT create dev-neodymium.properties
        $("#settingsForm button[type='submit']").click();
        $("#settingsModal .toast-success-banner").shouldBe(Condition.visible);
        Assertions.assertFalse(Files.exists(tempConfigDir.resolve("dev-neodymium.properties")),
                "Untouched prefilled API key draft must not create dev-neodymium.properties on save");

        // Re-trigger Set Key, type a temporary value then clear it back to empty, and save -> still no file created
        Selenide.executeJavaScript("closeSettingsModal(); window.AURA_HAS_API_KEY = false; showApiKeyWarningModal();");
        $("#apiKeyWarningSetKeyBtn").shouldBe(Condition.visible).click();
        waitForSetKeyModalReady();

        final SelenideElement clearedValInput = $("#devNeoRowsContainer .dev-neo-row .dev-neo-val-input");
        clearedValInput.sendKeys("abc");
        clearedValInput.sendKeys(Keys.BACK_SPACE, Keys.BACK_SPACE, Keys.BACK_SPACE);
        clearedValInput.shouldBe(Condition.empty);
        $("#settingsForm button[type='submit']").click();
        $("#settingsModal .toast-success-banner").shouldBe(Condition.visible);
        Assertions.assertFalse(Files.exists(tempConfigDir.resolve("dev-neodymium.properties")),
                "Typing and clearing the prefilled API key draft back to empty must not create dev-neodymium.properties on save");

        // Re-trigger Set Key, verify password visibility toggle, enter a value, and save
        Selenide.executeJavaScript("closeSettingsModal(); window.AURA_HAS_API_KEY = false; showApiKeyWarningModal();");
        $("#apiKeyWarningSetKeyBtn").shouldBe(Condition.visible).click();
        waitForSetKeyModalReady();

        final SelenideElement secondValInput = $("#devNeoRowsContainer .dev-neo-row .dev-neo-val-input");
        final SelenideElement toggleBtn = $("#devNeoRowsContainer .dev-neo-row .dev-neo-toggle-password");
        secondValInput.shouldHave(Condition.attribute("type", "password"));
        toggleBtn.shouldBe(Condition.visible).click();
        secondValInput.shouldHave(Condition.attribute("type", "text"));
        toggleBtn.click();
        secondValInput.shouldHave(Condition.attribute("type", "password"));

        secondValInput.setValue("test-local-api-key-98765");

        $("#settingsForm button[type='submit']").click();
        $("#settingsModal .toast-success-banner").shouldBe(Condition.visible);

        final Path devNeoPath = tempConfigDir.resolve("dev-neodymium.properties");
        Assertions.assertTrue(Files.exists(devNeoPath), "Saving a non-empty API key must create dev-neodymium.properties");
        final String devNeoContent = Files.readString(devNeoPath);
        Assertions.assertTrue(devNeoContent.contains("neodymium.ai.apiKey = test-local-api-key-98765"),
                "Saved dev-neodymium.properties must contain the entered API key");
        Assertions.assertEquals(INITIAL_AI_PROPERTIES, Files.readString(tempConfigDir.resolve("ai.properties")),
                "ai.properties must remain completely untouched with commented example");

        // Wait for afterSwap API key status sync
        Selenide.Wait().until(driver -> Boolean.TRUE.equals(
                Selenide.executeJavaScript("return window.AURA_HAS_API_KEY === true;")));

        // Re-trigger Set Key when dev-neodymium.properties already has neodymium.ai.apiKey -> focuses existing row without duplicating
        Selenide.executeJavaScript("closeSettingsModal(); showApiKeyWarningModal();");
        $("#apiKeyWarningSetKeyBtn").shouldBe(Condition.visible).click();
        waitForSetKeyModalReady();
        $("#group-ai-properties").shouldBe(Condition.visible);
        Selenide.$$("#devNeoRowsContainer .dev-neo-row").shouldHave(CollectionCondition.size(2));
        $("#devNeoRowsContainer .dev-neo-row .dev-neo-val-input")
                .shouldHave(Condition.value("test-local-api-key-98765"));
        final Boolean existingValFocused = Selenide.executeJavaScript(
                "return document.activeElement === document.querySelector('#devNeoRowsContainer .dev-neo-row .dev-neo-val-input');");
        Assertions.assertEquals(Boolean.TRUE, existingValFocused,
                "Existing dev-neodymium.properties API key input must receive focus when re-opening Set Key");

        // Verify empty-search feedback across tabs via real keyboard input (onkeyup)
        $("#settingsSearchInput").clear();
        $("#settingsSearchInput").sendKeys("zzzz-no-match-xyz");
        $("#settingsSearchEmptyState").shouldBe(Condition.visible);

        $("#tabBtnBrowser").click();
        $("#settingsSearchEmptyState").shouldBe(Condition.visible);

        $("#settingsSearchEmptyState button").click();
        $("#settingsSearchEmptyState").shouldNotBe(Condition.visible);
        $("#group-browser-0").shouldBe(Condition.visible);
    }
}
