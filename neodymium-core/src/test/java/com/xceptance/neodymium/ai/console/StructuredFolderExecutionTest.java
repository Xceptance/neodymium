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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;

/**
 * Tests for structured run and test class folder generation in InteractiveConsoleEngine.
 *
 * @author AI-generated: Antigravity
 * @author Xceptance GmbH 2026
 */
public class StructuredFolderExecutionTest
{
    @Test
    public void testGetRunFolderIsNotNull()
    {
        final String runFolder = InteractiveConsoleEngine.getRunFolder();
        assertNotNull(runFolder, "Run folder should not be null");
        assertTrue(runFolder.startsWith("run_") || runFolder.startsWith("run-"), "Run folder should start with run_ or run-");
    }

    @Test
    public void testExtractTestClassFolderFromTestFile()
    {
        final JsonObject json = new JsonObject();
        json.addProperty("testFile", "com.xceptance.neodymium.test.examples.WikipediaSearchTest#executeWikipediaSearch");

        final String folder = InteractiveConsoleEngine.extractTestClassFolder(json);
        assertTrue("WikipediaSearchTest".equals(folder), "Extracted test class folder should be WikipediaSearchTest, got: " + folder);
    }

    @Test
    public void testExtractTestClassFolderFromTestName()
    {
        final JsonObject json = new JsonObject();
        json.addProperty("testName", "WikipediaSearchTest · dataset_1");

        final String folder = InteractiveConsoleEngine.extractTestClassFolder(json);
        assertTrue("WikipediaSearchTest".equals(folder), "Extracted test class folder should be WikipediaSearchTest, got: " + folder);
    }

    @Test
    public void testExtractTestClassFolderFromYamlTestPath()
    {
        final JsonObject json = new JsonObject();
        json.addProperty("testName", "tests/posters_negative_login.yaml");

        final String folder = InteractiveConsoleEngine.extractTestClassFolder(json);
        assertTrue("tests_posters_negative_login_yaml_Test".equals(folder),
                "Extracted test class folder should be canonical prefix-free runner class, got: " + folder);
    }

    @Test
    public void testExtractTestClassFolderFromRawYamlString()
    {
        final String folder = InteractiveConsoleEngine.extractTestClassFolder("tests/posters_homepage.yaml");
        assertTrue("tests_posters_homepage_yaml_Test".equals(folder),
                "Extracted test class folder should be canonical prefix-free runner class, got: " + folder);
    }

    @Test
    public void testExtractTestClassFolderFromTestClassAttribute()
    {
        final JsonObject json = new JsonObject();
        json.addProperty("testClass", "Aura_tests_posters_search_yaml_Test");
        json.addProperty("testName", "tests/posters_search.yaml");

        final String folder = InteractiveConsoleEngine.extractTestClassFolder(json);
        assertTrue("Aura_tests_posters_search_yaml_Test".equals(folder),
                "Extracted test class folder should prefer explicit testClass, got: " + folder);
    }

    @Test
    public void testToYamlRunnerClassNameHandlesPrefixesDigitsAndBlanks()
    {
        assertEquals("tests_foo_yml_Test", InteractiveConsoleEngine.toYamlRunnerClassName("/tests/foo.yml"));
        assertEquals("tests_foo_yaml_Test", InteractiveConsoleEngine.toYamlRunnerClassName("./tests/foo.yaml"));
        assertEquals("tests_foo_yml_Test", InteractiveConsoleEngine.toYamlRunnerClassName(".\\tests\\foo.yml"));
        assertEquals("tests_sub_flow_steps_Test", InteractiveConsoleEngine.toYamlRunnerClassName("tests\\sub\\flow.steps"));
        assertEquals("tests_Checkout_YAML_Test", InteractiveConsoleEngine.toYamlRunnerClassName("tests/Checkout.YAML"));
        assertEquals("_123_login_yaml_Test", InteractiveConsoleEngine.toYamlRunnerClassName("123_login.yaml"));
        assertEquals("_smoke_yaml_Test", InteractiveConsoleEngine.toYamlRunnerClassName("_smoke.yaml"));
        assertEquals("smoke_yaml_Test", InteractiveConsoleEngine.toYamlRunnerClassName("smoke.yaml"));
        assertEquals("Yaml_Test", InteractiveConsoleEngine.toYamlRunnerClassName("./"));
        assertEquals("Yaml_Test", InteractiveConsoleEngine.toYamlRunnerClassName("/"));
        assertEquals("Yaml_Test", InteractiveConsoleEngine.toYamlRunnerClassName(""));
        assertEquals("Yaml_Test", InteractiveConsoleEngine.toYamlRunnerClassName("___"));
        assertEquals("Yaml_Test", InteractiveConsoleEngine.toYamlRunnerClassName(null));
    }

    @Test
    public void testExtractTestClassFolderPreservesSpacesInYamlPathsAndStripsSeparators()
    {
        assertEquals("tests_my_test_yaml_Test",
                InteractiveConsoleEngine.extractTestClassFolder("tests/my test.yaml"));
        assertEquals("tests_my_test_yaml_Test",
                InteractiveConsoleEngine.extractTestClassFolder("tests/my test.yaml · dataset 1"));
        assertEquals("tests_my_test_yaml_Test",
                InteractiveConsoleEngine.extractTestClassFolder("tests/my test.yaml :: executeYamlTest"));

        final JsonObject json = new JsonObject();
        json.addProperty("testFile", "./tests/sub/my flow.yml");
        assertEquals("tests_sub_my_flow_yml_Test", InteractiveConsoleEngine.extractTestClassFolder(json));

        assertEquals("tests_my_test_yaml_Test",
                InteractiveConsoleEngine.extractTestClassFolder("tests_my_test_yaml_Test :: executeYamlTest"));
        assertEquals("MyJavaTest",
                InteractiveConsoleEngine.extractTestClassFolder("MyJavaTest extra"));
        assertEquals("tests_foo_yaml_Test",
                InteractiveConsoleEngine.extractTestClassFolder("tests/foo.yaml [Chrome_1920x1080]"));
        assertEquals("tests_my_test_yaml_Test",
                InteractiveConsoleEngine.extractTestClassFolder("tests/my test.yaml [Chrome_1920x1080]"));
        assertEquals("tests_foo_yml_Test",
                InteractiveConsoleEngine.extractTestClassFolder("tests/foo.yml (dataset1)"));
        assertEquals("MyTest",
                InteractiveConsoleEngine.extractTestClassFolder("MyTest\t#method"));
    }
}
