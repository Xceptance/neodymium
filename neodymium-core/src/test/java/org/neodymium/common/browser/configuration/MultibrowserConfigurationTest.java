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
package org.neodymium.common.browser.configuration;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Isolated unit tests for {@link MultibrowserConfiguration} and {@link BrowserConfigurationMapper}
 * covering additive {@code browserprofile.global.arguments} and tri-state {@code containerSafeHeadless}
 * configuration without mutating global JVM system properties.
 *
 * @author AI-generated: Gemini 4 Neon
 * @author Xceptance GmbH 2026
 */
public class MultibrowserConfigurationTest
{
    @Test
    public void testGlobalArgumentsAppendToProfileArgumentsAndPreserveRepeatedNonFlagValues(@TempDir final Path tempDir) throws IOException
    {
        final Properties fileProps = new Properties();
        fileProps.setProperty("browserprofile.global.arguments", " --disable-gpu ; ; --lang=en-US ; ");
        fileProps.setProperty("browserprofile.Chrome_WithArgs.name", "Chrome With Args");
        fileProps.setProperty("browserprofile.Chrome_WithArgs.browser", "chrome");
        fileProps.setProperty("browserprofile.Chrome_WithArgs.arguments", "--lang=en-US; --window-size=1280,720;");
        fileProps.setProperty("browserprofile.Chrome_NoArgs.name", "Chrome No Args");
        fileProps.setProperty("browserprofile.Chrome_NoArgs.browser", "chrome");
        fileProps.setProperty("browserprofile.Firefox_Square.name", "Firefox Square");
        fileProps.setProperty("browserprofile.Firefox_Square.browser", "firefox");
        fileProps.setProperty("browserprofile.Firefox_Square.arguments", "-width; 800; -height; 800");

        final Path configFile = writeProperties(tempDir.resolve("browser-global-args.properties"), fileProps);

        // File-only load with empty isolated system properties
        final MultibrowserConfiguration fileConfig = new MultibrowserConfiguration(configFile.toString(), new Properties());

        final BrowserConfiguration withArgs = fileConfig.getBrowserProfiles().get("Chrome_WithArgs");
        Assertions.assertNotNull(withArgs);
        Assertions.assertEquals(List.of("--lang=en-US", "--window-size=1280,720", "--disable-gpu"),
                                withArgs.getArguments(),
                                "Expected global arguments to append to profile arguments and deduplicate repeated flags");

        final BrowserConfiguration noArgs = fileConfig.getBrowserProfiles().get("Chrome_NoArgs");
        Assertions.assertNotNull(noArgs);
        Assertions.assertEquals(List.of("--disable-gpu", "--lang=en-US"),
                                noArgs.getArguments(),
                                "Expected global arguments to apply to profiles without own arguments");

        final BrowserConfiguration firefoxSquare = fileConfig.getBrowserProfiles().get("Firefox_Square");
        Assertions.assertNotNull(firefoxSquare);
        Assertions.assertEquals(List.of("-width", "800", "-height", "800", "--disable-gpu", "--lang=en-US"),
                                firefoxSquare.getArguments(),
                                "Expected repeated non-flag value tokens in profile arguments to be preserved");

        final BrowserConfiguration defaultProfile = fileConfig.getBrowserProfiles().get(MultibrowserConfiguration.DEFAULT_BROWSER_ID);
        Assertions.assertNotNull(defaultProfile);
        Assertions.assertEquals(List.of("-ignore-certificate-errors", "--disable-gpu", "--lang=en-US"),
                                defaultProfile.getArguments(),
                                "Expected Default profile to retain built-in arguments and append global arguments");

        // Overlay isolated system properties simulating -Dbrowserprofile.global.arguments=...
        final Properties sysProps = new Properties();
        sysProps.setProperty("browserprofile.global.arguments", "--no-sandbox; --disable-dev-shm-usage");
        final MultibrowserConfiguration overriddenConfig = new MultibrowserConfiguration(configFile.toString(), sysProps);

        final BrowserConfiguration overriddenWithArgs = overriddenConfig.getBrowserProfiles().get("Chrome_WithArgs");
        Assertions.assertNotNull(overriddenWithArgs);
        Assertions.assertEquals(List.of("--lang=en-US", "--window-size=1280,720", "--no-sandbox", "--disable-dev-shm-usage"),
                                overriddenWithArgs.getArguments(),
                                "Expected system-property global arguments to append to profile arguments without overwriting them");

        // Multi-token global flag/value pair does not drop the flag and orphan its value
        final Properties pairSysProps = new Properties();
        pairSysProps.setProperty("browserprofile.global.arguments", "-width; 1024");
        final MultibrowserConfiguration pairConfig = new MultibrowserConfiguration(configFile.toString(), pairSysProps);
        final BrowserConfiguration firefoxWithGlobalPair = pairConfig.getBrowserProfiles().get("Firefox_Square");
        Assertions.assertEquals(List.of("-width", "800", "-height", "800", "-width", "1024"),
                                firefoxWithGlobalPair.getArguments(),
                                "Expected multi-token global flag/value pair to stay intact without orphaning value token");
    }

    @Test
    public void testGlobalAndProfileContainerSafeHeadlessTriStateParsing(@TempDir final Path tempDir) throws IOException
    {
        final Properties fileProps = new Properties();
        fileProps.setProperty(MultibrowserConfiguration.BROWSER_GLOBAL_CONTAINER_SAFE_HEADLESS, "");
        fileProps.setProperty("browserprofile.Chrome_Test.name", "Chrome Test");
        fileProps.setProperty("browserprofile.Chrome_Test.browser", "chrome");

        final Path configFile = writeProperties(tempDir.resolve("browser-container-safe.properties"), fileProps);

        // Unset -> null and not explicitly configured
        final MultibrowserConfiguration unsetConfig = new MultibrowserConfiguration(configFile.toString(), new Properties());
        final BrowserConfiguration unsetProfile = unsetConfig.getBrowserProfiles().get("Chrome_Test");
        Assertions.assertNull(unsetProfile.getContainerSafeHeadless());
        Assertions.assertFalse(unsetProfile.isContainerSafeHeadlessConfigured());

        // Global true -> Boolean.TRUE and configured
        final Properties globalTrueProps = new Properties();
        globalTrueProps.setProperty(MultibrowserConfiguration.BROWSER_GLOBAL_CONTAINER_SAFE_HEADLESS, "true");
        final MultibrowserConfiguration globalTrueConfig = new MultibrowserConfiguration(configFile.toString(), globalTrueProps);
        final BrowserConfiguration globalTrueProfile = globalTrueConfig.getBrowserProfiles().get("Chrome_Test");
        Assertions.assertEquals(Boolean.TRUE, globalTrueProfile.getContainerSafeHeadless());
        Assertions.assertTrue(globalTrueProfile.isContainerSafeHeadlessConfigured());

        // Per-profile false overrides global true
        final Properties profileFalseProps = new Properties();
        profileFalseProps.setProperty(MultibrowserConfiguration.BROWSER_GLOBAL_CONTAINER_SAFE_HEADLESS, "true");
        profileFalseProps.setProperty("browserprofile.Chrome_Test.containerSafeHeadless", "false");
        final MultibrowserConfiguration profileFalseConfig = new MultibrowserConfiguration(configFile.toString(), profileFalseProps);
        final BrowserConfiguration profileFalse = profileFalseConfig.getBrowserProfiles().get("Chrome_Test");
        Assertions.assertEquals(Boolean.FALSE, profileFalse.getContainerSafeHeadless());
        Assertions.assertTrue(profileFalse.isContainerSafeHeadlessConfigured());

        // Per-profile 'auto' resets to null (auto-detect) while remaining explicitly configured
        final Properties profileAutoProps = new Properties();
        profileAutoProps.setProperty(MultibrowserConfiguration.BROWSER_GLOBAL_CONTAINER_SAFE_HEADLESS, "true");
        profileAutoProps.setProperty("browserprofile.Chrome_Test.containerSafeHeadless", "auto");
        final MultibrowserConfiguration profileAutoConfig = new MultibrowserConfiguration(configFile.toString(), profileAutoProps);
        final BrowserConfiguration profileAuto = profileAutoConfig.getBrowserProfiles().get("Chrome_Test");
        Assertions.assertNull(profileAuto.getContainerSafeHeadless());
        Assertions.assertTrue(profileAuto.isContainerSafeHeadlessConfigured());

        // Unrecognized value falls back to null (auto-detect) instead of silently coercing to FALSE
        final Properties invalidProps = new Properties();
        invalidProps.setProperty("browserprofile.Chrome_Test.containerSafeHeadless", "invalid-value");
        final MultibrowserConfiguration invalidConfig = new MultibrowserConfiguration(configFile.toString(), invalidProps);
        final BrowserConfiguration invalidProfile = invalidConfig.getBrowserProfiles().get("Chrome_Test");
        Assertions.assertNull(invalidProfile.getContainerSafeHeadless());
        Assertions.assertTrue(invalidProfile.isContainerSafeHeadlessConfigured());
    }

    private static Path writeProperties(final Path file, final Properties properties) throws IOException
    {
        try (final OutputStream out = Files.newOutputStream(file))
        {
            properties.store(out, "Test browser configuration");
        }
        return file;
    }
}
