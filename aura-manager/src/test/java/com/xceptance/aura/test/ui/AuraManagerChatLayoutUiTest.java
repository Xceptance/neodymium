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

import com.codeborne.selenide.Condition;
import com.codeborne.selenide.Configuration;
import com.codeborne.selenide.Selenide;
import com.xceptance.aura.AuraManagerApplication;
import com.xceptance.aura.chat.dto.ChatMessageDto;
import com.xceptance.aura.chat.dto.ChatSessionDto;
import com.xceptance.aura.chat.service.AuraChatSessionService;
import java.io.File;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * End-to-end browser UI tests verifying AI Assistant Markdown table and code-block containment
 * within {@code .chat-message.message-ai} bubbles and scoped horizontal scrolling inside
 * {@code .chat-table-wrapper}.
 *
 * @author AI-generated: Antigravity
 * @author Xceptance GmbH 2026
 */
@Tag("ui")
@Tag("aura-manager")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, classes = AuraManagerApplication.class)
public final class AuraManagerChatLayoutUiTest
{
    @LocalServerPort
    private int port;

    @Autowired
    private AuraChatSessionService chatSessionService;

    private final List<String> createdSessionIds = new ArrayList<>();

    @BeforeEach
    public final void setup()
    {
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
    public final void teardown()
    {
        Selenide.closeWebDriver();
        if (this.chatSessionService != null)
        {
            for (final String sessionId : this.createdSessionIds)
            {
                this.chatSessionService.deleteSession(sessionId);
            }
        }
        this.createdSessionIds.clear();
    }

    private ChatSessionDto seedChatSession(final String name, final String userPrompt, final String aiMarkdown)
    {
        final ChatSessionDto session = this.chatSessionService.createSession(name);
        this.createdSessionIds.add(session.id);
        this.chatSessionService.addMessage(session.id, new ChatMessageDto("user", userPrompt));
        this.chatSessionService.addMessage(session.id, new ChatMessageDto("ai", aiMarkdown));
        return session;
    }

    private void openChatWithSession(final ChatSessionDto session)
    {
        Selenide.open("http://localhost:" + this.port + "/playbooks");
        Selenide.executeJavaScript(
            "const style = document.createElement('style');"
                + "style.id = 'test-suppress-modals';"
                + "style.innerHTML = '#runFinishedModal, #apiKeyWarningModal { display: none !important; }';"
                + "document.head.appendChild(style);"
        );

        $("#auraChatLauncher").shouldBe(Condition.visible).click();
        $("#auraChatOverlay").shouldBe(Condition.visible);

        final String selectedId = $("#chatSessionSelect").shouldBe(Condition.visible).getValue();
        if (!session.id.equals(selectedId))
        {
            Selenide.executeJavaScript("window.__chatSessionSwapped = false;");
            Selenide.executeJavaScript(
                "const cm = document.getElementById('chatMessages');"
                    + "if (cm) { cm.addEventListener('htmx:afterSettle', () => { window.__chatSessionSwapped = true; }, { once: true }); }"
            );
            $("#chatSessionSelect").selectOptionByValue(session.id);
            Selenide.Wait().withTimeout(Duration.ofSeconds(8))
                .until(driver -> Boolean.TRUE.equals(Selenide.executeJavaScript("return window.__chatSessionSwapped === true;")));
        }

        $(".chat-message.message-ai .text.chat-markdown[data-markdown-rendered='true']").shouldBe(Condition.visible);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> measureLayout(final String wrapperSelector)
    {
        return Selenide.executeJavaScript(
            "const selector = arguments[0];"
                + "const chatMessages = document.getElementById('chatMessages');"
                + "const bubble = chatMessages ? chatMessages.querySelector('.chat-message.message-ai') : null;"
                + "const wrapper = bubble ? bubble.querySelector(selector) : null;"
                + "const table = wrapper ? wrapper.querySelector(':scope > table') : null;"
                + "const pre = bubble ? bubble.querySelector('.text.chat-markdown pre') : null;"
                + "const cmRect = chatMessages ? chatMessages.getBoundingClientRect() : null;"
                + "const bubbleRect = bubble ? bubble.getBoundingClientRect() : null;"
                + "const wrapperRect = wrapper ? wrapper.getBoundingClientRect() : null;"
                + "const tableRect = table ? table.getBoundingClientRect() : null;"
                + "const preRect = pre ? pre.getBoundingClientRect() : null;"
                + "let scrolledLeft = 0;"
                + "if (wrapper) { wrapper.scrollLeft = wrapper.scrollWidth; scrolledLeft = wrapper.scrollLeft; wrapper.scrollLeft = 0; }"
                + "return {"
                + "  hasWrapper: !!wrapper,"
                + "  hasDirectTable: !!table,"
                + "  chatMessagesScrollWidth: chatMessages ? chatMessages.scrollWidth : -1,"
                + "  chatMessagesClientWidth: chatMessages ? chatMessages.clientWidth : -1,"
                + "  chatMessagesRight: cmRect ? cmRect.right : -1,"
                + "  bubbleRight: bubbleRect ? bubbleRect.right : -1,"
                + "  wrapperRight: wrapperRect ? wrapperRect.right : -1,"
                + "  wrapperScrollWidth: wrapper ? wrapper.scrollWidth : -1,"
                + "  wrapperClientWidth: wrapper ? wrapper.clientWidth : -1,"
                + "  wrapperScrolledLeft: scrolledLeft,"
                + "  tableScrollWidth: table ? table.scrollWidth : -1,"
                + "  tableRight: tableRect ? tableRect.right : -1,"
                + "  hasPre: !!pre,"
                + "  preRight: preRect ? preRect.right : -1"
                + "};",
            wrapperSelector
        );
    }

    @Test
    public final void testWideMarkdownTableScrollsInsideWrapperWithoutBreakingChatBubble()
    {
        final String wideMarkdown = String.join(
            "\n",
            "Here is a summary of the available test playbooks in your workspace:",
            "",
            "| Playbook File | Category | Last Status | Notes |",
            "| --- | --- | --- | --- |",
            "| `tests/posters_registration.yaml` | Authentication | PASS | Registers a new storefront account with randomized email address |",
            "| `tests/checkout/posters_guest_checkout_with_coupon.yaml` | Checkout | FAIL | Applies promo code and verifies order confirmation summary |",
            "| `tests/catalog/posters_product_search_and_filter_flow.yaml` | Search | PASS | Verifies category navigation, price filters, and PDP navigation |"
        );

        final ChatSessionDto session = seedChatSession(
            "UI Test Wide Table",
            "List playbooks in a table.",
            wideMarkdown
        );
        openChatWithSession(session);

        final Map<String, Object> metrics = measureLayout(".text.chat-markdown > .chat-table-wrapper");
        Assertions.assertEquals(Boolean.TRUE, metrics.get("hasWrapper"), "Markdown table must be wrapped in .chat-table-wrapper");
        Assertions.assertEquals(Boolean.TRUE, metrics.get("hasDirectTable"), ".chat-table-wrapper must directly contain <table>");

        final double wrapperScrollWidth = ((Number) metrics.get("wrapperScrollWidth")).doubleValue();
        final double wrapperClientWidth = ((Number) metrics.get("wrapperClientWidth")).doubleValue();
        final double wrapperScrolledLeft = ((Number) metrics.get("wrapperScrolledLeft")).doubleValue();
        final double wrapperRight = ((Number) metrics.get("wrapperRight")).doubleValue();
        final double bubbleRight = ((Number) metrics.get("bubbleRight")).doubleValue();
        final double chatMessagesRight = ((Number) metrics.get("chatMessagesRight")).doubleValue();
        final double chatMessagesScrollWidth = ((Number) metrics.get("chatMessagesScrollWidth")).doubleValue();
        final double chatMessagesClientWidth = ((Number) metrics.get("chatMessagesClientWidth")).doubleValue();

        Assertions.assertTrue(wrapperScrollWidth > wrapperClientWidth,
            "Wide table wrapper must scroll horizontally: scrollWidth=" + wrapperScrollWidth + ", clientWidth=" + wrapperClientWidth);
        Assertions.assertTrue(wrapperScrolledLeft > 0,
            "Wide table wrapper scrollLeft must increase when scrolled horizontally: scrollLeft=" + wrapperScrolledLeft);
        Assertions.assertTrue(wrapperRight <= bubbleRight + 1.0,
            "Table wrapper right edge must stay within .chat-message.message-ai bubble: wrapperRight=" + wrapperRight + ", bubbleRight=" + bubbleRight);
        Assertions.assertTrue(bubbleRight <= chatMessagesRight + 1.0,
            "AI message bubble right edge must stay within #chatMessages: bubbleRight=" + bubbleRight + ", chatMessagesRight=" + chatMessagesRight);
        Assertions.assertTrue(chatMessagesScrollWidth <= chatMessagesClientWidth + 1.0,
            "#chatMessages must not overflow horizontally: scrollWidth=" + chatMessagesScrollWidth + ", clientWidth=" + chatMessagesClientWidth);
    }

    @Test
    public final void testNarrowMarkdownTableFitsWithoutUnnecessaryScrollbar()
    {
        final String narrowMarkdown = String.join(
            "\n",
            "| Key | Value |",
            "| --- | --- |",
            "| env | staging |"
        );

        final ChatSessionDto session = seedChatSession(
            "UI Test Narrow Table",
            "Show environment.",
            narrowMarkdown
        );
        openChatWithSession(session);

        final Map<String, Object> metrics = measureLayout(".text.chat-markdown > .chat-table-wrapper");
        Assertions.assertEquals(Boolean.TRUE, metrics.get("hasWrapper"), "Narrow table must also be wrapped in .chat-table-wrapper");
        Assertions.assertEquals(Boolean.TRUE, metrics.get("hasDirectTable"), ".chat-table-wrapper must directly contain <table>");

        final double wrapperScrollWidth = ((Number) metrics.get("wrapperScrollWidth")).doubleValue();
        final double wrapperClientWidth = ((Number) metrics.get("wrapperClientWidth")).doubleValue();
        final double wrapperRight = ((Number) metrics.get("wrapperRight")).doubleValue();
        final double bubbleRight = ((Number) metrics.get("bubbleRight")).doubleValue();
        final double chatMessagesScrollWidth = ((Number) metrics.get("chatMessagesScrollWidth")).doubleValue();
        final double chatMessagesClientWidth = ((Number) metrics.get("chatMessagesClientWidth")).doubleValue();

        Assertions.assertTrue(wrapperScrollWidth <= wrapperClientWidth + 1.0,
            "Narrow table must fit without horizontal scrollbar: scrollWidth=" + wrapperScrollWidth + ", clientWidth=" + wrapperClientWidth);
        Assertions.assertTrue(wrapperRight <= bubbleRight + 1.0,
            "Narrow table wrapper right edge must stay within AI bubble: wrapperRight=" + wrapperRight + ", bubbleRight=" + bubbleRight);
        Assertions.assertTrue(chatMessagesScrollWidth <= chatMessagesClientWidth + 1.0,
            "#chatMessages must not overflow horizontally: scrollWidth=" + chatMessagesScrollWidth + ", clientWidth=" + chatMessagesClientWidth);
    }

    @Test
    public final void testBlockquoteNestedTableAndWideCodeBlockStayContainedWithinBubble()
    {
        final String nestedMarkdown = String.join(
            "\n",
            "> | Playbook Path | Status | Details |",
            "> | --- | --- | --- |",
            "> | `tests/nested/very_long_playbook_file_name_for_overflow_check.yaml` | PASS | Quoted table row inside blockquote |",
            "",
            "```yaml",
            "very_long_unbroken_configuration_key: tests/checkout/posters_guest_checkout_with_coupon_and_extended_verification_flow_identifier.yaml",
            "```"
        );

        final ChatSessionDto session = seedChatSession(
            "UI Test Blockquote Table",
            "Show quoted table and code block.",
            nestedMarkdown
        );
        openChatWithSession(session);

        final Map<String, Object> metrics = measureLayout(".text.chat-markdown blockquote .chat-table-wrapper");
        Assertions.assertEquals(Boolean.TRUE, metrics.get("hasWrapper"), "Blockquote table must be wrapped in .chat-table-wrapper");
        Assertions.assertEquals(Boolean.TRUE, metrics.get("hasDirectTable"), "Blockquote .chat-table-wrapper must directly contain <table>");
        Assertions.assertEquals(Boolean.TRUE, metrics.get("hasPre"), "Code block <pre> must be rendered");

        final double wrapperRight = ((Number) metrics.get("wrapperRight")).doubleValue();
        final double preRight = ((Number) metrics.get("preRight")).doubleValue();
        final double bubbleRight = ((Number) metrics.get("bubbleRight")).doubleValue();
        final double chatMessagesScrollWidth = ((Number) metrics.get("chatMessagesScrollWidth")).doubleValue();
        final double chatMessagesClientWidth = ((Number) metrics.get("chatMessagesClientWidth")).doubleValue();

        Assertions.assertTrue(wrapperRight <= bubbleRight + 1.0,
            "Blockquote table wrapper must stay within AI bubble: wrapperRight=" + wrapperRight + ", bubbleRight=" + bubbleRight);
        Assertions.assertTrue(preRight <= bubbleRight + 1.0,
            "Code block <pre> must stay within AI bubble: preRight=" + preRight + ", bubbleRight=" + bubbleRight);
        Assertions.assertTrue(chatMessagesScrollWidth <= chatMessagesClientWidth + 1.0,
            "#chatMessages must not overflow horizontally: scrollWidth=" + chatMessagesScrollWidth + ", clientWidth=" + chatMessagesClientWidth);
    }
}
