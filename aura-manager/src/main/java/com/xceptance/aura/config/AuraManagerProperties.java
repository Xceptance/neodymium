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
package com.xceptance.aura.config;

import java.nio.file.Path;
import java.nio.file.Paths;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Centralized configuration properties separating Aura Manager runtime data storage ({@code aura.home})
 * from the target test project workspace ({@code aura.workspace.root}).
 * <p>
 * Supports both new canonical properties ({@code aura.storage.*}, {@code aura.workspace.*}) and
 * legacy report/chat storage properties ({@code aura.report.storage.*}, {@code aura.chat.history-dir})
 * for full backward compatibility.
 * </p>
 *
 * @author AI-generated: Gemini 4 Neon
 * @author Xceptance GmbH 2026
 */
@Component
@ConfigurationProperties(prefix = "aura")
public class AuraManagerProperties
{
    private String home = ".";
    private Storage storage = new Storage();
    private Workspace workspace = new Workspace();
    private Report report = new Report();
    private Chat chat = new Chat();

    public String getHome()
    {
        return home;
    }

    public void setHome(final String home)
    {
        this.home = home;
    }

    public Storage getStorage()
    {
        return storage;
    }

    public void setStorage(final Storage storage)
    {
        this.storage = storage != null ? storage : new Storage();
    }

    public Workspace getWorkspace()
    {
        return workspace;
    }

    public void setWorkspace(final Workspace workspace)
    {
        this.workspace = workspace != null ? workspace : new Workspace();
    }

    public Report getReport()
    {
        return report;
    }

    public void setReport(final Report report)
    {
        this.report = report != null ? report : new Report();
    }

    public Chat getChat()
    {
        return chat;
    }

    public void setChat(final Chat chat)
    {
        this.chat = chat != null ? chat : new Chat();
    }

    /**
     * Resolves the manager data root directory ({@code aura.home}).
     *
     * @return normalized path to the manager data home directory
     */
    public Path resolveHomeDir()
    {
        final String effective = (home != null && !home.isBlank()) ? expandLeadingTilde(home.trim()) : ".";
        return Paths.get(effective).normalize();
    }

    /**
     * Resolves the run JSON storage directory.
     * Precedence: {@code aura.storage.runs-dir} -> {@code aura.report.storage.runs.base-dir} -> {@code <aura.home>/storage/runs}.
     *
     * @return normalized path to the runs directory
     */
    public Path resolveRunsDir()
    {
        final String explicit = firstNonBlank(
            storage != null ? storage.getRunsDir() : null,
            (report != null && report.getStorage() != null && report.getStorage().getRuns() != null)
                ? report.getStorage().getRuns().getBaseDir()
                : null
        );
        return resolveAgainstBase(resolveHomeDir(), explicit, "storage/runs");
    }

    /**
     * Resolves the local attachments storage directory.
     * Precedence: {@code aura.storage.attachments-dir} -> {@code aura.report.storage.attachments.local.base-dir} -> {@code <aura.home>/storage/attachments}.
     *
     * @return normalized path to the local attachments directory
     */
    public Path resolveAttachmentsDir()
    {
        final String explicit = firstNonBlank(
            storage != null ? storage.getAttachmentsDir() : null,
            (report != null && report.getStorage() != null && report.getStorage().getAttachments() != null
                && report.getStorage().getAttachments().getLocal() != null)
                ? report.getStorage().getAttachments().getLocal().getBaseDir()
                : null
        );
        return resolveAgainstBase(resolveHomeDir(), explicit, "storage/attachments");
    }

    /**
     * Resolves the report dashboard settings JSON file path.
     * Precedence: {@code aura.storage.settings-file} -> {@code aura.report.storage.settings.file} -> {@code <aura.home>/storage/report-settings.json}.
     *
     * @return normalized path to the report settings file
     */
    public Path resolveSettingsFile()
    {
        final String explicit = firstNonBlank(
            storage != null ? storage.getSettingsFile() : null,
            (report != null && report.getStorage() != null && report.getStorage().getSettings() != null)
                ? report.getStorage().getSettings().getFile()
                : null
        );
        return resolveAgainstBase(resolveHomeDir(), explicit, "storage/report-settings.json");
    }

    /**
     * Resolves the chat history directory.
     * Precedence: {@code aura.storage.chat-history-dir} -> {@code aura.chat.history-dir} -> {@code <aura.home>/chat-history}.
     *
     * @return normalized path to the chat history directory
     */
    public Path resolveChatHistoryDir()
    {
        final String explicit = firstNonBlank(
            storage != null ? storage.getChatHistoryDir() : null,
            chat != null ? chat.getHistoryDir() : null
        );
        return resolveAgainstBase(resolveHomeDir(), explicit, "chat-history");
    }

    /**
     * Resolves the target test project workspace root directory ({@code aura.workspace.root}).
     *
     * @return normalized path to the workspace root directory
     */
    public Path resolveWorkspaceRoot()
    {
        final String effective = (workspace != null && workspace.getRoot() != null && !workspace.getRoot().isBlank())
            ? expandLeadingTilde(workspace.getRoot().trim())
            : ".";
        return Paths.get(effective).normalize();
    }

    /**
     * Resolves the YAML playbook / test resources directory within the workspace.
     * Defaults to {@code <aura.workspace.root>/src/test/resources}.
     *
     * @return normalized path to the test resources directory
     */
    public Path resolveTestsDir()
    {
        final String explicit = workspace != null ? workspace.getTestsDir() : null;
        return resolveAgainstBase(resolveWorkspaceRoot(), explicit, "src/test/resources");
    }

    /**
     * Returns {@code true} if the user explicitly configured a test resources directory or a non-default
     * workspace root (i.e. not {@code "."}).
     *
     * @return {@code true} when strict workspace directory resolution should be used
     */
    public boolean hasExplicitTestsDirConfig()
    {
        if (workspace == null)
        {
            return false;
        }
        if (workspace.getTestsDir() != null && !workspace.getTestsDir().isBlank())
        {
            return true;
        }
        final String root = workspace.getRoot();
        if (root == null || root.isBlank())
        {
            return false;
        }
        final String normalizedRoot = Paths.get(root.trim()).normalize().toString();
        return !normalizedRoot.isEmpty() && !".".equals(normalizedRoot);
    }

    /**
     * Resolves the Java test source directory within the workspace.
     * Defaults to {@code <aura.workspace.root>/src/test/java}.
     *
     * @return normalized path to the Java test directory
     */
    public Path resolveJavaTestsDir()
    {
        final String explicit = workspace != null ? workspace.getJavaTestsDir() : null;
        return resolveAgainstBase(resolveWorkspaceRoot(), explicit, "src/test/java");
    }

    /**
     * Resolves the native test data directory within the workspace.
     * Defaults to {@code <aura.workspace.root>/src/main/resources/com/xceptance/neodymium/aura/data}.
     *
     * @return normalized path to the native test data directory
     */
    public Path resolveDataDir()
    {
        final String explicit = workspace != null ? workspace.getDataDir() : null;
        return resolveAgainstBase(resolveWorkspaceRoot(), explicit, "src/main/resources/com/xceptance/neodymium/aura/data");
    }

    /**
     * Resolves the Neodymium configuration directory within the workspace.
     * Defaults to {@code <aura.workspace.root>/config}.
     *
     * @return normalized path to the configuration directory
     */
    public Path resolveConfigDir()
    {
        final String explicit = workspace != null ? workspace.getConfigDir() : null;
        return resolveAgainstBase(resolveWorkspaceRoot(), explicit, "config");
    }

    /**
     * Returns {@code true} if the user explicitly configured a config directory or a non-default
     * workspace root (i.e. not {@code "."}).
     *
     * @return {@code true} when {@code AiConfiguration} should load from the explicit workspace config directory
     */
    public boolean hasExplicitConfigDirConfig()
    {
        if (workspace == null)
        {
            return false;
        }
        if (workspace.getConfigDir() != null && !workspace.getConfigDir().isBlank())
        {
            return true;
        }
        final String root = workspace.getRoot();
        if (root == null || root.isBlank())
        {
            return false;
        }
        final String normalizedRoot = Paths.get(root.trim()).normalize().toString();
        return !normalizedRoot.isEmpty() && !".".equals(normalizedRoot);
    }

    /**
     * Resolves an explicit override path (resolving relative paths against {@code base} so custom
     * {@code aura.home} or {@code aura.workspace.root} scopes apply consistently) or falls back to
     * {@code base.resolve(defaultRelative)}.
     *
     * @param base base directory used when no explicit override is configured or when {@code explicitPath} is relative
     * @param explicitPath optional explicit path override
     * @param defaultRelative relative subpath under {@code base} when {@code explicitPath} is blank
     * @return normalized resolved path
     */
    private static Path resolveAgainstBase(final Path base, final String explicitPath, final String defaultRelative)
    {
        if (explicitPath != null && !explicitPath.isBlank())
        {
            final Path explicit = Paths.get(expandLeadingTilde(explicitPath.trim()));
            return (explicit.isAbsolute() ? explicit : base.resolve(explicit)).normalize();
        }
        return base.resolve(defaultRelative).normalize();
    }

    private static String expandLeadingTilde(final String rawPath)
    {
        if (rawPath == null || !rawPath.startsWith("~"))
        {
            return rawPath;
        }
        final String userHome = System.getProperty("user.home");
        if (userHome == null || userHome.isBlank())
        {
            return rawPath;
        }
        if ("~".equals(rawPath))
        {
            return userHome;
        }
        if (rawPath.startsWith("~/") || rawPath.startsWith("~\\"))
        {
            return Paths.get(userHome, rawPath.substring(2)).toString();
        }
        return rawPath;
    }

    private static String firstNonBlank(final String... values)
    {
        for (final String value : values)
        {
            if (value != null && !value.isBlank())
            {
                return value.trim();
            }
        }
        return null;
    }

    public static class Storage
    {
        private String runsDir;
        private String attachmentsDir;
        private String settingsFile;
        private String chatHistoryDir;

        public String getRunsDir()
        {
            return runsDir;
        }

        public void setRunsDir(final String runsDir)
        {
            this.runsDir = runsDir;
        }

        public String getAttachmentsDir()
        {
            return attachmentsDir;
        }

        public void setAttachmentsDir(final String attachmentsDir)
        {
            this.attachmentsDir = attachmentsDir;
        }

        public String getSettingsFile()
        {
            return settingsFile;
        }

        public void setSettingsFile(final String settingsFile)
        {
            this.settingsFile = settingsFile;
        }

        public String getChatHistoryDir()
        {
            return chatHistoryDir;
        }

        public void setChatHistoryDir(final String chatHistoryDir)
        {
            this.chatHistoryDir = chatHistoryDir;
        }
    }

    public static class Workspace
    {
        private String root = ".";
        private String testsDir;
        private String javaTestsDir;
        private String dataDir;
        private String configDir;

        public String getRoot()
        {
            return root;
        }

        public void setRoot(final String root)
        {
            this.root = root;
        }

        public String getTestsDir()
        {
            return testsDir;
        }

        public void setTestsDir(final String testsDir)
        {
            this.testsDir = testsDir;
        }

        public String getJavaTestsDir()
        {
            return javaTestsDir;
        }

        public void setJavaTestsDir(final String javaTestsDir)
        {
            this.javaTestsDir = javaTestsDir;
        }

        public String getDataDir()
        {
            return dataDir;
        }

        public void setDataDir(final String dataDir)
        {
            this.dataDir = dataDir;
        }

        public String getConfigDir()
        {
            return configDir;
        }

        public void setConfigDir(final String configDir)
        {
            this.configDir = configDir;
        }
    }

    public static class Report
    {
        private ReportStorage storage = new ReportStorage();

        public ReportStorage getStorage()
        {
            return storage;
        }

        public void setStorage(final ReportStorage storage)
        {
            this.storage = storage != null ? storage : new ReportStorage();
        }
    }

    public static class ReportStorage
    {
        private Runs runs = new Runs();
        private Attachments attachments = new Attachments();
        private Settings settings = new Settings();

        public Runs getRuns()
        {
            return runs;
        }

        public void setRuns(final Runs runs)
        {
            this.runs = runs != null ? runs : new Runs();
        }

        public Attachments getAttachments()
        {
            return attachments;
        }

        public void setAttachments(final Attachments attachments)
        {
            this.attachments = attachments != null ? attachments : new Attachments();
        }

        public Settings getSettings()
        {
            return settings;
        }

        public void setSettings(final Settings settings)
        {
            this.settings = settings != null ? settings : new Settings();
        }
    }

    public static class Runs
    {
        private String baseDir;

        public String getBaseDir()
        {
            return baseDir;
        }

        public void setBaseDir(final String baseDir)
        {
            this.baseDir = baseDir;
        }
    }

    public static class Attachments
    {
        private Local local = new Local();

        public Local getLocal()
        {
            return local;
        }

        public void setLocal(final Local local)
        {
            this.local = local != null ? local : new Local();
        }
    }

    public static class Local
    {
        private String baseDir;

        public String getBaseDir()
        {
            return baseDir;
        }

        public void setBaseDir(final String baseDir)
        {
            this.baseDir = baseDir;
        }
    }

    public static class Settings
    {
        private String file;

        public String getFile()
        {
            return file;
        }

        public void setFile(final String file)
        {
            this.file = file;
        }
    }

    public static class Chat
    {
        private String historyDir;

        public String getHistoryDir()
        {
            return historyDir;
        }

        public void setHistoryDir(final String historyDir)
        {
            this.historyDir = historyDir;
        }
    }
}
