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
package com.xceptance.aura.report.service;

import com.xceptance.aura.config.AuraManagerProperties;
import com.xceptance.aura.report.dto.TestClassInfoDto;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Service managing native test data file browsing, reading, saving, and detecting Java test classes inside the configured workspace.
 *
 * @author Xceptance GmbH 2026
 */
@Service
public class NeodymiumAuraFileService
{
    private static final Logger LOG = LoggerFactory.getLogger(NeodymiumAuraFileService.class);

    private final AuraManagerProperties properties;

    public NeodymiumAuraFileService()
    {
        this(new AuraManagerProperties());
    }

    @Autowired
    public NeodymiumAuraFileService(final AuraManagerProperties properties)
    {
        this.properties = properties != null ? properties : new AuraManagerProperties();
    }

    private File getDataRootDir()
    {
        return properties.resolveDataDir().toAbsolutePath().normalize().toFile();
    }

    public List<String> listTestDataFiles()
    {
        final List<String> fileList = new ArrayList<>();
        final File rootDir = getDataRootDir();
        if (rootDir.exists() && rootDir.isDirectory())
        {
            scanDirectory(rootDir, rootDir, fileList);
        }
        return fileList;
    }

    public List<TestClassInfoDto> detectTestClasses()
    {
        final List<TestClassInfoDto> results = new ArrayList<>();
        final File root = properties.resolveJavaTestsDir().toAbsolutePath().normalize().toFile();
        if (root.exists() && root.isDirectory())
        {
            scanJavaTestFiles(root, root, results);
        }

        results.sort(Comparator.comparing(TestClassInfoDto::getSimpleName));
        return results;
    }

    public String readFileContent(final String relativePath)
    {
        final File target = resolvePath(relativePath);
        if (target != null && target.exists() && target.isFile())
        {
            try
            {
                return Files.readString(target.toPath(), StandardCharsets.UTF_8);
            }
            catch (final IOException e)
            {
                LOG.error("Failed to read test data file {}: {}", relativePath, e.getMessage());
            }
        }
        return "";
    }

    public boolean saveFileContent(final String relativePath, final String content)
    {
        final File target = resolvePath(relativePath);
        if (target != null)
        {
            try
            {
                if (!target.getParentFile().exists())
                {
                    target.getParentFile().mkdirs();
                }
                Files.writeString(target.toPath(), content != null ? content : "", StandardCharsets.UTF_8);
                LOG.info("Successfully updated test data file: {}", target.getAbsolutePath());
                return true;
            }
            catch (final IOException e)
            {
                LOG.error("Failed to save test data file {}: {}", relativePath, e.getMessage());
            }
        }
        return false;
    }

    private File resolvePath(final String relativePath)
    {
        if (relativePath == null || relativePath.isBlank())
        {
            return null;
        }
        final String cleanPath = relativePath.startsWith("/") ? relativePath.substring(1) : relativePath;
        final Path basePath = getDataRootDir().toPath().toAbsolutePath().normalize();
        try
        {
            final Path resolved = basePath.resolve(cleanPath).normalize();
            if (!resolved.startsWith(basePath) || resolved.equals(basePath))
            {
                LOG.warn("Rejected path traversal attempt outside data directory: {}", relativePath);
                return null;
            }
            if (Files.exists(resolved, LinkOption.NOFOLLOW_LINKS) && Files.isSymbolicLink(resolved))
            {
                LOG.warn("Rejected symbolic link outside data directory policy: {}", relativePath);
                return null;
            }
            if (Files.exists(basePath))
            {
                final Path realBase = basePath.toRealPath();
                Path check = Files.exists(resolved) ? resolved : resolved.getParent();
                while (check != null && !Files.exists(check, LinkOption.NOFOLLOW_LINKS))
                {
                    if (check.equals(basePath))
                    {
                        break;
                    }
                    check = check.getParent();
                }
                if (check != null)
                {
                    if (Files.isSymbolicLink(check))
                    {
                        LOG.warn("Rejected symbolic link ancestor outside data directory: {}", relativePath);
                        return null;
                    }
                    if (Files.exists(check) && !check.toRealPath().startsWith(realBase))
                    {
                        LOG.warn("Rejected symlink escape outside data directory: {}", relativePath);
                        return null;
                    }
                }
            }
            return resolved.toFile();
        }
        catch (final IOException | InvalidPathException e)
        {
            LOG.warn("Rejected invalid data file path '{}': {}", relativePath, e.getMessage());
            return null;
        }
    }

    private void scanDirectory(final File rootDir, final File dir, final List<String> results)
    {
        final File[] files = dir.listFiles();
        if (files == null)
        {
            return;
        }

        final String rootAbsPath = rootDir.getAbsolutePath();
        for (final File f : files)
        {
            if (f.isDirectory())
            {
                scanDirectory(rootDir, f, results);
            }
            else if (f.getName().endsWith(".yaml") || f.getName().endsWith(".yml") || f.getName().endsWith(".json"))
            {
                final String rel = f.getAbsolutePath().substring(rootAbsPath.length()).replace('\\', '/');
                results.add(rel.startsWith("/") ? rel.substring(1) : rel);
            }
        }
    }

    private void scanJavaTestFiles(final File rootDir, final File currentDir, final List<TestClassInfoDto> results)
    {
        final File[] files = currentDir.listFiles();
        if (files == null) return;

        for (final File f : files)
        {
            if (f.isDirectory())
            {
                scanJavaTestFiles(rootDir, f, results);
            }
            else if (f.getName().endsWith(".java") && (f.getName().endsWith("Test.java") || f.getName().endsWith("Tests.java")))
            {
                final String relPath = f.getAbsolutePath().substring(rootDir.getAbsolutePath().length());
                final String cleanPath = relPath.startsWith("/") ? relPath.substring(1) : relPath;
                final String classPath = cleanPath.replaceAll("\\.java$", "").replace('/', '.');

                final String simpleName = f.getName().replaceAll("\\.java$", "");
                final int lastDot = classPath.lastIndexOf('.');
                final String pkgName = lastDot > 0 ? classPath.substring(0, lastDot) : "default";

                final String category = (pkgName.contains("aura") || pkgName.contains("manager")) ? "AI Manager Tests" :
                                         pkgName.contains("junit5") ? "Neodymium Framework Tests" : "Integration Tests";

                results.add(new TestClassInfoDto(simpleName, classPath, pkgName, category));
            }
        }
    }
}
