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
package com.xceptance.aura.test.controller;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.JsonObject;
import com.xceptance.aura.report.entity.TestBatchEntity;
import com.xceptance.aura.report.entity.TestRunEntity;
import com.xceptance.aura.report.repository.TestBatchRepository;
import com.xceptance.aura.report.service.AuraReportDataService;
import com.xceptance.neodymium.ai.console.InteractiveConsoleEngine;
import com.google.gson.Gson;
import com.xceptance.neodymium.aura.AuraFileService;
import com.xceptance.neodymium.aura.AuraInteractiveService;
import com.xceptance.neodymium.aura.AuraQueueService;
import com.xceptance.neodymium.aura.AuraSettingsService;
import com.xceptance.neodymium.aura.dto.BrowserGroupDto;
import com.xceptance.neodymium.aura.dto.BrowserProfileDto;
import com.xceptance.neodymium.aura.dto.DatasetDto;
import com.xceptance.neodymium.aura.dto.DatasetSelection;
import com.xceptance.neodymium.aura.dto.RunRequest;
import com.xceptance.neodymium.aura.dto.YamlFileDto;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.neodymium.ai.config.ExecutionMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * Controller for managing the execution queue, status polling, and running test playbooks and test classes.
 *
 * @author AI-generated: Gemini 3.7 Flash
 * @author Xceptance GmbH 2026
 */
@Controller
@RequestMapping
public class AuraTestQueueController
{
    private static final Logger LOGGER = LoggerFactory.getLogger(AuraTestQueueController.class);
    private static final Gson GSON = new Gson();

    private final AuraQueueService queueService;

    private final AuraFileService fileService;

    private final AuraInteractiveService interactiveService;

    private final TestBatchRepository batchRepository;

    private final AuraReportDataService reportDataService;

    private final AuraSettingsService settingsService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private final List<DatasetSelection> selectedQueue = Collections.synchronizedList(new ArrayList<>());

    private final Set<String> globalBrowserProfiles = Collections.synchronizedSet(new LinkedHashSet<>());

    private boolean headless = true;

    private boolean video = false;

    private boolean videoOnlyOnFailure = true;

    private String executionMode = ExecutionMode.AUTO.name();

    private boolean interactive = false;

    private final Map<String, List<String>> runTags = Collections.synchronizedMap(new LinkedHashMap<>());

    public AuraTestQueueController(final AuraQueueService queueService, final AuraFileService fileService,
        final AuraInteractiveService interactiveService)
    {
        this(queueService, fileService, interactiveService, null, null, null);
    }

    public AuraTestQueueController(final AuraQueueService queueService, final AuraFileService fileService,
        final AuraInteractiveService interactiveService, final TestBatchRepository batchRepository,
        final AuraReportDataService reportDataService)
    {
        this(queueService, fileService, interactiveService, batchRepository, reportDataService, null);
    }

    @Autowired
    public AuraTestQueueController(final AuraQueueService queueService, final AuraFileService fileService,
        final AuraInteractiveService interactiveService, final TestBatchRepository batchRepository,
        final AuraReportDataService reportDataService,
        @Autowired(required = false) final AuraSettingsService settingsService)
    {
        this.queueService = queueService;
        this.fileService = fileService;
        this.interactiveService = interactiveService;
        this.batchRepository = batchRepository;
        this.reportDataService = reportDataService;
        this.settingsService = settingsService != null ? settingsService : new AuraSettingsService();

        final List<BrowserProfileDto> available = getAvailableBrowserProfiles();
        if (!available.isEmpty())
        {
            boolean added = false;
            // 1. Prefer available Chrome profile
            for (final BrowserProfileDto p : available)
            {
                if (p.available && ("chrome".equalsIgnoreCase(p.browser) || p.id.toLowerCase().contains("chrome")))
                {
                    globalBrowserProfiles.add(p.id);
                    added = true;
                    break;
                }
            }
            // 2. If no Chrome profile available, pick first available profile
            if (!added)
            {
                for (final BrowserProfileDto p : available)
                {
                    if (p.available)
                    {
                        globalBrowserProfiles.add(p.id);
                        added = true;
                        break;
                    }
                }
            }
            // 3. Fallback only if no profile is available
            if (!added)
            {
                globalBrowserProfiles.add(available.get(0).id);
            }
        }
        else
        {
            globalBrowserProfiles.add("Chrome_1024x768");
        }
    }

    private void populateQueueModel(final Model model)
    {
        model.addAttribute("queue", selectedQueue);
        model.addAttribute("running", queueService.isRunningQueue());
        model.addAttribute("headless", headless);
        model.addAttribute("video", video);
        model.addAttribute("videoOnlyOnFailure", videoOnlyOnFailure);
        model.addAttribute("interactive", interactive);
        model.addAttribute("executionMode", executionMode);
        model.addAttribute("selectedBrowser", "chrome");
        model.addAttribute("globalBrowserProfiles", globalBrowserProfiles);
        model.addAttribute("availableBrowserProfiles", getAvailableBrowserProfiles());
        model.addAttribute("browserGroups", getGroupedBrowserProfiles(globalBrowserProfiles));
        model.addAttribute("totalRuns", getTotalExecutionRuns());
        model.addAttribute("queueController", this);
        final String activeEditingFile = fileService != null ? fileService.getActiveEditingFile() : null;
        model.addAttribute("activeEditingFile", activeEditingFile);
        model.addAttribute("activeEditingFileExecutable", isActiveEditingFileExecutable(activeEditingFile, null));
        model.addAttribute("runTags", runTags);
        if (settingsService != null)
        {
            model.addAttribute("hasApiKey", settingsService.hasConfiguredApiKey());
            model.addAttribute("apiKeyWarningIgnored", settingsService.isApiKeyWarningIgnored());
            model.addAttribute("projectId", settingsService.getProjectId());
        }
    }

    public Map<String, List<String>> getRunTags()
    {
        return runTags;
    }

    private Map<String, String> extractParams(final HttpServletRequest request)
    {
        final Map<String, String> result = new HashMap<>();
        if (request == null)
        {
            return result;
        }
        final Enumeration<String> paramNames = request.getParameterNames();
        while (paramNames.hasMoreElements())
        {
            final String name = paramNames.nextElement();
            final String val = request.getParameter(name);
            if (val != null)
            {
                result.put(name, val);
            }
            if (name != null && (name.startsWith("{") || name.contains("\"file\"")))
            {
                try
                {
                    final String cleanName = name.replace("\\\"", "\"").replace("&quot;", "\"");
                    if (cleanName.startsWith("{") && cleanName.endsWith("}"))
                    {
                        final Map<?, ?> map = objectMapper.readValue(cleanName, Map.class);
                        for (final Map.Entry<?, ?> entry : map.entrySet())
                        {
                            if (entry.getKey() != null && entry.getValue() != null && !result.containsKey(String.valueOf(entry.getKey())))
                            {
                                result.put(String.valueOf(entry.getKey()), String.valueOf(entry.getValue()));
                            }
                        }
                    }
                }
                catch (final Exception e)
                {
                    // ignore
                }
            }
        }
        if (!result.containsKey("file") && request.getQueryString() != null)
        {
            for (final String pair : request.getQueryString().split("&"))
            {
                final String[] kv = pair.split("=", 2);
                if (kv.length == 2)
                {
                    final String k = java.net.URLDecoder.decode(kv[0], StandardCharsets.UTF_8);
                    final String v = java.net.URLDecoder.decode(kv[1], StandardCharsets.UTF_8);
                    if (!result.containsKey(k))
                    {
                        result.put(k, v);
                    }
                }
            }
        }
        if (!result.containsKey("file"))
        {
            try
            {
                final byte[] bytes = request.getInputStream().readAllBytes();
                if (bytes.length > 0)
                {
                    final String body = new String(bytes, StandardCharsets.UTF_8);
                    final String cleanBody = body.trim().replace("\\\"", "\"").replace("&quot;", "\"");
                    if (cleanBody.startsWith("{") && cleanBody.endsWith("}"))
                    {
                        final Map<?, ?> map = objectMapper.readValue(cleanBody, Map.class);
                        for (final Map.Entry<?, ?> entry : map.entrySet())
                        {
                            if (entry.getKey() != null && entry.getValue() != null && !result.containsKey(String.valueOf(entry.getKey())))
                            {
                                result.put(String.valueOf(entry.getKey()), String.valueOf(entry.getValue()));
                            }
                        }
                    }
                }
            }
            catch (final Exception e)
            {
                // ignore
            }
        }
        if (result.containsKey("path") && !result.containsKey("file"))
        {
            result.put("file", result.get("path"));
        }
        return result;
    }

    public final List<DatasetSelection> getSelectedQueue()
    {
        return this.selectedQueue;
    }

    public Set<String> getSelectedQueueKeys()
    {
        final Set<String> keys = new HashSet<>();
        synchronized (selectedQueue)
        {
            for (final DatasetSelection sel : selectedQueue)
            {
                if (sel.file != null && sel.id != null)
                {
                    keys.add(sel.file + "::" + sel.id);
                }
            }
        }
        return keys;
    }

    private static boolean isRunnable(final YamlFileDto dto)
    {
        return dto != null && !dto.hasError && dto.executable;
    }

    private boolean isFileKnownNonExecutable(final String file, final List<YamlFileDto> allFiles)
    {
        if (file == null || file.isBlank())
        {
            return false;
        }
        if (file.trim().toLowerCase(Locale.ROOT).endsWith(".steps"))
        {
            return true;
        }
        if (allFiles != null)
        {
            for (final YamlFileDto f : allFiles)
            {
                if (f != null && file.equals(f.file))
                {
                    return !isRunnable(f);
                }
            }
        }
        return fileService != null && fileService.getNonExecutableReason(file) != null;
    }

    private boolean isActiveEditingFileExecutable(final String activeFile, final List<YamlFileDto> cachedFiles)
    {
        if (activeFile == null || activeFile.isBlank())
        {
            return true;
        }
        final List<YamlFileDto> allFiles = cachedFiles != null
                ? cachedFiles
                : (fileService != null ? fileService.getYamlFilesList() : Collections.emptyList());
        return !isFileKnownNonExecutable(activeFile, allFiles);
    }

    private List<DatasetSelection> filterExecutableSelections(final List<DatasetSelection> selections, final List<YamlFileDto> allFiles)
    {
        if (selections == null || selections.isEmpty())
        {
            return new ArrayList<>();
        }
        final List<DatasetSelection> executableSelections = new ArrayList<>();
        for (final DatasetSelection sel : selections)
        {
            if (sel != null && sel.file != null && !sel.file.isBlank() && !isFileKnownNonExecutable(sel.file, allFiles))
            {
                executableSelections.add(sel);
            }
        }
        return executableSelections;
    }

    public Set<String> getFullySelectedFileKeys(final List<YamlFileDto> files)
    {
        final Set<String> fullFiles = new HashSet<>();
        final Set<String> keys = getSelectedQueueKeys();
        if (files != null)
        {
            for (final YamlFileDto f : files)
            {
                if (!isRunnable(f) || f.file == null)
                {
                    continue;
                }
                boolean hasWholeFileSelection = false;
                synchronized (selectedQueue)
                {
                    for (final DatasetSelection sel : selectedQueue)
                    {
                        if (f.file.equals(sel.file) && (sel.id == null || sel.id.isBlank()))
                        {
                            hasWholeFileSelection = true;
                            break;
                        }
                    }
                }
                if (hasWholeFileSelection)
                {
                    fullFiles.add(f.file);
                    continue;
                }

                if (f.datasets != null && !f.datasets.isEmpty())
                {
                    boolean all = true;
                    for (final DatasetDto d : f.datasets)
                    {
                        if (!keys.contains(f.file + "::" + d.id))
                        {
                            all = false;
                            break;
                        }
                    }
                    if (all)
                    {
                        fullFiles.add(f.file);
                    }
                }
                else
                {
                    synchronized (selectedQueue)
                    {
                        for (final DatasetSelection sel : selectedQueue)
                        {
                            if (f.file.equals(sel.file))
                            {
                                fullFiles.add(f.file);
                                break;
                            }
                        }
                    }
                }
            }
        }
        return fullFiles;
    }

    public Set<String> getPartiallySelectedFileKeys(final List<YamlFileDto> files)
    {
        final Set<String> partialFiles = new HashSet<>();
        final Set<String> keys = getSelectedQueueKeys();
        if (files != null)
        {
            for (final YamlFileDto f : files)
            {
                if (!isRunnable(f) || f.file == null)
                {
                    continue;
                }
                boolean hasWholeFileSelection = false;
                synchronized (selectedQueue)
                {
                    for (final DatasetSelection sel : selectedQueue)
                    {
                        if (f.file.equals(sel.file) && (sel.id == null || sel.id.isBlank()))
                        {
                            hasWholeFileSelection = true;
                            break;
                        }
                    }
                }
                if (hasWholeFileSelection)
                {
                    continue;
                }

                if (f.datasets != null && !f.datasets.isEmpty())
                {
                    int selectedCount = 0;
                    for (final DatasetDto d : f.datasets)
                    {
                        if (keys.contains(f.file + "::" + d.id))
                        {
                            selectedCount++;
                        }
                    }
                    if (selectedCount > 0 && selectedCount < f.datasets.size())
                    {
                        partialFiles.add(f.file);
                    }
                }
            }
        }
        return partialFiles;
    }

    public Map<String, String> getFolderSelectionStates()
    {
        return getFolderSelectionStates(fileService.getYamlFilesList());
    }

    public Map<String, String> getFolderSelectionStates(final List<YamlFileDto> allFiles)
    {
        final Map<String, String> states = new HashMap<>();
        if (allFiles == null || allFiles.isEmpty())
        {
            return states;
        }

        final Map<String, Integer> folderTotalDatasets = new HashMap<>();
        final Map<String, Integer> folderSelectedDatasets = new HashMap<>();
        final Set<String> queueKeys = getSelectedQueueKeys();

        for (final YamlFileDto f : allFiles)
        {
            if (!isRunnable(f) || f.file == null)
            {
                continue;
            }

            final String[] parts = f.file.split("/");
            if (parts.length <= 1)
            {
                continue;
            }

            boolean hasWholeFileSelection = false;
            synchronized (selectedQueue)
            {
                for (final DatasetSelection sel : selectedQueue)
                {
                    if (f.file.equals(sel.file) && (sel.id == null || sel.id.isBlank()))
                    {
                        hasWholeFileSelection = true;
                        break;
                    }
                }
            }

            final int fileDatasets = (f.datasets != null && !f.datasets.isEmpty()) ? f.datasets.size() : 1;
            int fileSelected = 0;
            if (hasWholeFileSelection)
            {
                fileSelected = fileDatasets;
            }
            else if (f.datasets != null && !f.datasets.isEmpty())
            {
                for (final DatasetDto d : f.datasets)
                {
                    if (queueKeys.contains(f.file + "::" + d.id))
                    {
                        fileSelected++;
                    }
                }
            }
            else
            {
                synchronized (selectedQueue)
                {
                    for (final DatasetSelection item : selectedQueue)
                    {
                        if (f.file.equals(item.file))
                        {
                            fileSelected++;
                            break;
                        }
                    }
                }
            }

            String currentPath = "";
            for (int i = 0; i < parts.length - 1; i++)
            {
                currentPath = currentPath.isEmpty() ? parts[i] : (currentPath + "/" + parts[i]);
                folderTotalDatasets.put(currentPath, folderTotalDatasets.getOrDefault(currentPath, 0) + fileDatasets);
                folderSelectedDatasets.put(currentPath, folderSelectedDatasets.getOrDefault(currentPath, 0) + fileSelected);
            }
        }

        for (final Map.Entry<String, Integer> entry : folderTotalDatasets.entrySet())
        {
            final String folder = entry.getKey();
            final int total = entry.getValue();
            final int selected = folderSelectedDatasets.getOrDefault(folder, 0);

            if (selected == 0)
            {
                states.put(folder, "unchecked");
            }
            else if (selected >= total)
            {
                states.put(folder, "checked");
            }
            else
            {
                states.put(folder, "indeterminate");
            }
        }

        return states;
    }

    public String getFolderSelectionStatesJson()
    {
        return GSON.toJson(getFolderSelectionStates());
    }

    public Map<String, Integer> getFolderTotalDatasets()
    {
        return getFolderTotalDatasets(fileService.getYamlFilesList());
    }

    public Map<String, Integer> getFolderTotalDatasets(final List<YamlFileDto> allFiles)
    {
        final Map<String, Integer> folderTotalDatasets = new HashMap<>();
        if (allFiles == null || allFiles.isEmpty())
        {
            return folderTotalDatasets;
        }

        for (final YamlFileDto f : allFiles)
        {
            if (!isRunnable(f) || f.file == null)
            {
                continue;
            }

            final String[] parts = f.file.split("/");
            if (parts.length <= 1)
            {
                continue;
            }

            final int fileDatasets = (f.datasets != null && !f.datasets.isEmpty()) ? f.datasets.size() : 1;
            String currentPath = "";
            for (int i = 0; i < parts.length - 1; i++)
            {
                currentPath = currentPath.isEmpty() ? parts[i] : (currentPath + "/" + parts[i]);
                folderTotalDatasets.put(currentPath, folderTotalDatasets.getOrDefault(currentPath, 0) + fileDatasets);
            }
        }
        return folderTotalDatasets;
    }

    public String getFolderTotalDatasetsJson()
    {
        return GSON.toJson(getFolderTotalDatasets());
    }

    private void setFolderStatesTrigger(final HttpServletResponse response)
    {
        setFolderStatesTrigger(response, fileService.getYamlFilesList());
    }

    private void setFolderStatesTrigger(final HttpServletResponse response, final List<YamlFileDto> allFiles)
    {
        if (response != null)
        {
            final Map<String, Object> triggerMap = new HashMap<>();
            triggerMap.put("folderStatesUpdated", getFolderSelectionStates(allFiles));
            triggerMap.put("folderTotalsUpdated", getFolderTotalDatasets(allFiles));
            response.setHeader("HX-Trigger", GSON.toJson(triggerMap));
        }
    }

    public final Set<String> getGlobalBrowserProfiles()
    {
        return this.globalBrowserProfiles;
    }

    public final void setGlobalBrowserProfiles(final Collection<String> profiles)
    {
        final Set<String> availableIds = new HashSet<>();
        for (final BrowserProfileDto p : getAvailableBrowserProfiles())
        {
            if (p.available)
            {
                availableIds.add(p.id);
            }
        }
        synchronized (this.globalBrowserProfiles)
        {
            this.globalBrowserProfiles.clear();
            if (profiles != null)
            {
                for (final String prof : profiles)
                {
                    if (availableIds.contains(prof))
                    {
                        this.globalBrowserProfiles.add(prof);
                    }
                }
            }
        }
    }

    public final int getTotalExecutionRuns()
    {
        int total = 0;
        final int globalCount = Math.max(1, globalBrowserProfiles.size());
        synchronized (selectedQueue)
        {
            for (final DatasetSelection sel : selectedQueue)
            {
                if (sel.browserProfiles != null && !sel.browserProfiles.isEmpty())
                {
                    total += sel.browserProfiles.size();
                }
                else
                {
                    total += globalCount;
                }
            }
        }
        return total;
    }

    public List<BrowserProfileDto> getAvailableBrowserProfiles()
    {
        return queueService.getAvailableBrowserProfiles();
    }

    public List<BrowserGroupDto> getGroupedBrowserProfiles(final Set<String> activeProfiles)
    {
        final List<BrowserProfileDto> all = getAvailableBrowserProfiles();
        final Map<String, BrowserGroupDto> groupMap = new LinkedHashMap<>();
        groupMap.put("chrome", new BrowserGroupDto("chrome", "Google Chrome"));
        groupMap.put("firefox", new BrowserGroupDto("firefox", "Mozilla Firefox"));
        groupMap.put("safari", new BrowserGroupDto("safari", "Apple Safari"));
        groupMap.put("edge", new BrowserGroupDto("edge", "Microsoft Edge"));
        groupMap.put("mobile", new BrowserGroupDto("mobile", "Mobile Devices"));
        groupMap.put("other", new BrowserGroupDto("other", "Other Profiles"));

        for (final BrowserProfileDto p : all)
        {
            final String key = groupMap.containsKey(p.browser) ? p.browser : "other";
            final BrowserGroupDto group = groupMap.get(key);
            group.profiles.add(p);
            if (activeProfiles != null && activeProfiles.contains(p.id))
            {
                group.selectedCount++;
            }
        }

        final List<BrowserGroupDto> result = new ArrayList<>();
        for (final BrowserGroupDto g : groupMap.values())
        {
            if (!g.profiles.isEmpty())
            {
                result.add(g);
            }
        }
        return result;
    }

    public List<String> getBrowserTypesForProfiles(final List<String> profileIds)
    {
        final List<BrowserProfileDto> all = getAvailableBrowserProfiles();
        final Set<String> targetIds = new HashSet<>(profileIds != null && !profileIds.isEmpty() ? profileIds : globalBrowserProfiles);
        final Set<String> types = new LinkedHashSet<>();

        for (final BrowserProfileDto p : all)
        {
            if (targetIds.contains(p.id))
            {
                types.add(p.browser);
            }
        }
        return types.isEmpty() ? List.of("chrome") : new ArrayList<>(types);
    }

    public boolean isHeadless()
    {
        return this.headless;
    }

    public boolean isVideo()
    {
        return this.video;
    }

    public boolean isVideoOnlyOnFailure()
    {
        return this.videoOnlyOnFailure;
    }

    public String getExecutionMode()
    {
        return this.executionMode;
    }

    public boolean isInteractive()
    {
        return this.interactive;
    }

    public boolean isRunning()
    {
        return queueService.isRunningQueue();
    }

    public String getCurrentRunId()
    {
        return queueService.getCurrentRunId();
    }

    public int getGlobalTestsRun()
    {
        return queueService.getGlobalTestsRun();
    }

    public int getGlobalPassed()
    {
        return queueService.getGlobalPassed();
    }

    public int getGlobalFailed()
    {
        return queueService.getGlobalFailed();
    }

    public int getGlobalSkipped()
    {
        return queueService.getGlobalSkipped();
    }

    public long getRunStartTimeMs()
    {
        return queueService.getRunStartTimeMs();
    }

    public long getLastRunDurationMs()
    {
        return queueService.getLastRunDurationMs();
    }

    public static String formatDuration(final long durationMs)
    {
        if (durationMs <= 0)
        {
            return "0s";
        }
        final long totalSeconds = durationMs / 1000;
        if (totalSeconds < 1)
        {
            return durationMs + "ms";
        }
        final long seconds = totalSeconds % 60;
        final long minutes = (totalSeconds / 60) % 60;
        final long hours = totalSeconds / 3600;
        if (hours > 0)
        {
            return hours + "h " + minutes + "m " + seconds + "s";
        }
        if (minutes > 0)
        {
            return minutes + "m " + seconds + "s";
        }
        return seconds + "s";
    }

    @PostMapping("/api/queue/toggle")
    public String toggleQueue(final HttpServletRequest request, final HttpServletResponse response, final Model model)
    {
        final Map<String, String> params = extractParams(request);
        final String file = params.get("file");
        final String idParam = params.get("id");
        final String id = idParam != null ? idParam : "";

        if (file != null && !file.isBlank())
        {
            final List<YamlFileDto> files = fileService != null ? fileService.getYamlFilesList() : Collections.emptyList();
            YamlFileDto targetDto = null;
            if (files != null)
            {
                for (final YamlFileDto f : files)
                {
                    if (f != null && file.equals(f.file))
                    {
                        targetDto = f;
                        break;
                    }
                }
            }
            if ((targetDto != null && !isRunnable(targetDto)) || isFileKnownNonExecutable(file, files))
            {
                synchronized (selectedQueue)
                {
                    selectedQueue.removeIf(item -> file.equals(item.file));
                }
                setFolderStatesTrigger(response, files);
                populateQueueModel(model);
                return "fragments/queue :: queueListContainerContent";
            }
            if (id.isBlank())
            {
                final List<DatasetDto> datasets = targetDto != null ? targetDto.datasets : null;
                if (datasets != null && !datasets.isEmpty())
                {
                    return toggleAllQueue(request, response, model);
                }
            }

            synchronized (selectedQueue)
            {
                boolean removed = false;
                for (int i = 0; i < selectedQueue.size(); i++)
                {
                    final DatasetSelection item = selectedQueue.get(i);
                    final String itemId = (item.id != null) ? item.id : "";
                    if (file.equals(item.file) && id.equals(itemId))
                    {
                        selectedQueue.remove(i);
                        removed = true;
                        break;
                    }
                }
                if (!removed)
                {
                    final DatasetSelection sel = new DatasetSelection();
                    sel.file = file;
                    sel.id = id;
                    selectedQueue.add(sel);
                }
            }
        }

        setFolderStatesTrigger(response);
        populateQueueModel(model);
        return "fragments/queue :: queueListContainerContent";
    }

    public String toggleQueue(final HttpServletRequest request, final Model model)
    {
        return toggleQueue(request, null, model);
    }

    @PostMapping("/api/queue/toggleAll")
    public String toggleAllQueue(final HttpServletRequest request, final HttpServletResponse response, final Model model)
    {
        final Map<String, String> params = extractParams(request);
        final String file = params.get("file");

        if (file != null && !file.isBlank())
        {
            final String targetFile = file;
            final List<YamlFileDto> files = fileService != null ? fileService.getYamlFilesList() : Collections.emptyList();
            List<DatasetDto> datasets = null;
            YamlFileDto matchedDto = null;
            if (files != null)
            {
                for (final YamlFileDto f : files)
                {
                    if (f != null && targetFile.equals(f.file))
                    {
                        matchedDto = f;
                        datasets = f.datasets;
                        break;
                    }
                }
            }
            if ((matchedDto != null && !isRunnable(matchedDto)) || isFileKnownNonExecutable(targetFile, files))
            {
                synchronized (selectedQueue)
                {
                    selectedQueue.removeIf(item -> targetFile.equals(item.file));
                }
                setFolderStatesTrigger(response, files);
                populateQueueModel(model);
                return "fragments/queue :: queueListContainerContent";
            }

            if (datasets != null && !datasets.isEmpty())
            {
                synchronized (selectedQueue)
                {
                    int count = 0;
                    for (final DatasetDto d : datasets)
                    {
                        for (final DatasetSelection item : selectedQueue)
                        {
                            if (targetFile.equals(item.file) && d.id.equals(item.id))
                            {
                                count++;
                                break;
                            }
                        }
                    }
                    final boolean shouldAdd = (count < datasets.size());

                    if (shouldAdd)
                    {
                        for (final DatasetDto d : datasets)
                        {
                            boolean found = false;
                            for (final DatasetSelection item : selectedQueue)
                            {
                                if (targetFile.equals(item.file) && d.id.equals(item.id))
                                {
                                    found = true;
                                    break;
                                }
                            }
                            if (!found)
                            {
                                final DatasetSelection sel = new DatasetSelection();
                                sel.file = targetFile;
                                sel.id = d.id;
                                selectedQueue.add(sel);
                            }
                        }
                    }
                    else
                    {
                        selectedQueue.removeIf(item -> targetFile.equals(item.file));
                    }
                }
            }
            else
            {
                synchronized (selectedQueue)
                {
                    boolean found = false;
                    for (final DatasetSelection item : selectedQueue)
                    {
                        if (targetFile.equals(item.file))
                        {
                            found = true;
                            break;
                        }
                    }
                    final boolean shouldAdd = !found;

                    if (shouldAdd)
                    {
                        boolean inQueue = false;
                        for (final DatasetSelection item : selectedQueue)
                        {
                            if (targetFile.equals(item.file))
                            {
                                inQueue = true;
                                break;
                            }
                        }
                        if (!inQueue)
                        {
                            final DatasetSelection sel = new DatasetSelection();
                            sel.file = targetFile;
                            sel.id = "";
                            selectedQueue.add(sel);
                        }
                    }
                    else
                    {
                        selectedQueue.removeIf(item -> targetFile.equals(item.file));
                    }
                }
            }
        }

        setFolderStatesTrigger(response);
        populateQueueModel(model);
        return "fragments/queue :: queueListContainerContent";
    }

    public String toggleAllQueue(final HttpServletRequest request, final Model model)
    {
        return toggleAllQueue(request, null, model);
    }

    @PostMapping("/api/queue/toggleFolder")
    public String toggleFolderQueue(final HttpServletRequest request, final HttpServletResponse response, final Model model)
    {
        final Map<String, String> params = extractParams(request);
        final String folder = params.get("folder");
        final String checkedParam = params.get("checked");
        final String query = params.get("q");

        final List<YamlFileDto> allFiles = fileService.getYamlFilesList();

        if (folder != null && !folder.isBlank())
        {
            final String folderPrefix = folder.endsWith("/") ? folder : (folder + "/");
            final List<YamlFileDto> sourceFiles = (query != null && !query.isBlank())
                    ? fileService.getFilteredYamlFilesList(allFiles, query)
                    : allFiles;
            final List<YamlFileDto> matchingFiles = new ArrayList<>();
            if (sourceFiles != null)
            {
                for (final YamlFileDto f : sourceFiles)
                {
                    if (isRunnable(f) && f.file != null && f.file.startsWith(folderPrefix))
                    {
                        matchingFiles.add(f);
                    }
                }
            }

            if (!matchingFiles.isEmpty())
            {
                synchronized (selectedQueue)
                {
                    final boolean shouldAdd;
                    if (checkedParam != null && !checkedParam.isBlank())
                    {
                        shouldAdd = Boolean.parseBoolean(checkedParam);
                    }
                    else
                    {
                        final String lowerQuery = (query != null && !query.isBlank()) ? query.toLowerCase().trim() : null;
                        int totalDatasets = 0;
                        int selectedCount = 0;
                        for (final YamlFileDto f : matchingFiles)
                        {
                            boolean hasWholeFileSelection = false;
                            for (final DatasetSelection item : selectedQueue)
                            {
                                if (f.file.equals(item.file) && (item.id == null || item.id.isBlank()))
                                {
                                    hasWholeFileSelection = true;
                                    break;
                                }
                            }

                            final boolean fileMatchesQuery = (lowerQuery == null)
                                    || (f.file != null && f.file.toLowerCase().contains(lowerQuery));

                            if (f.datasets != null && !f.datasets.isEmpty())
                            {
                                for (final DatasetDto d : f.datasets)
                                {
                                    if (!fileMatchesQuery)
                                    {
                                        final boolean datasetMatches = (d.label != null && d.label.toLowerCase().contains(lowerQuery))
                                                || (d.id != null && d.id.toLowerCase().contains(lowerQuery));
                                        if (!datasetMatches)
                                        {
                                            continue;
                                        }
                                    }
                                    totalDatasets++;
                                    if (hasWholeFileSelection)
                                    {
                                        selectedCount++;
                                    }
                                    else
                                    {
                                        for (final DatasetSelection item : selectedQueue)
                                        {
                                            if (f.file.equals(item.file) && d.id.equals(item.id))
                                            {
                                                selectedCount++;
                                                break;
                                            }
                                        }
                                    }
                                }
                            }
                            else
                            {
                                totalDatasets += 1;
                                if (hasWholeFileSelection)
                                {
                                    selectedCount++;
                                }
                                else
                                {
                                    for (final DatasetSelection item : selectedQueue)
                                    {
                                        if (f.file.equals(item.file))
                                        {
                                            selectedCount++;
                                            break;
                                        }
                                    }
                                }
                            }
                        }
                        shouldAdd = (selectedCount < totalDatasets);
                    }

                    if (shouldAdd)
                    {
                        final String lowerQuery = (query != null && !query.isBlank()) ? query.toLowerCase().trim() : null;
                        for (final YamlFileDto f : matchingFiles)
                        {
                            boolean hasWholeFileSelection = false;
                            for (final DatasetSelection item : selectedQueue)
                            {
                                if (f.file.equals(item.file) && (item.id == null || item.id.isBlank()))
                                {
                                    hasWholeFileSelection = true;
                                    break;
                                }
                            }

                            final boolean fileMatchesQuery = (lowerQuery == null)
                                    || (f.file != null && f.file.toLowerCase().contains(lowerQuery));

                            if (f.datasets != null && !f.datasets.isEmpty())
                            {
                                for (final DatasetDto d : f.datasets)
                                {
                                    if (!fileMatchesQuery)
                                    {
                                        final boolean datasetMatches = (d.label != null && d.label.toLowerCase().contains(lowerQuery))
                                                || (d.id != null && d.id.toLowerCase().contains(lowerQuery));
                                        if (!datasetMatches)
                                        {
                                            continue;
                                        }
                                    }
                                    if (hasWholeFileSelection)
                                    {
                                        continue;
                                    }
                                    boolean found = false;
                                    for (final DatasetSelection item : selectedQueue)
                                    {
                                        if (f.file.equals(item.file) && d.id.equals(item.id))
                                        {
                                            found = true;
                                            break;
                                        }
                                    }
                                    if (!found)
                                    {
                                        final DatasetSelection sel = new DatasetSelection();
                                        sel.file = f.file;
                                        sel.id = d.id;
                                        selectedQueue.add(sel);
                                    }
                                }
                            }
                            else
                            {
                                if (hasWholeFileSelection)
                                {
                                    continue;
                                }
                                boolean found = false;
                                for (final DatasetSelection item : selectedQueue)
                                {
                                    if (f.file.equals(item.file))
                                    {
                                        found = true;
                                        break;
                                    }
                                }
                                if (!found)
                                {
                                    final DatasetSelection sel = new DatasetSelection();
                                    sel.file = f.file;
                                    sel.id = "";
                                    selectedQueue.add(sel);
                                }
                            }
                        }
                    }
                    else
                    {
                        if (query != null && !query.isBlank())
                        {
                            final String lowerQuery = query.toLowerCase().trim();
                            for (final YamlFileDto mf : matchingFiles)
                            {
                                final boolean fileMatchesQuery = (mf.file != null && mf.file.toLowerCase().contains(lowerQuery));
                                if (fileMatchesQuery || mf.datasets == null || mf.datasets.isEmpty())
                                {
                                    selectedQueue.removeIf(item -> mf.file.equals(item.file));
                                }
                                else
                                {
                                    final Set<String> matchedDatasetIds = new HashSet<>();
                                    for (final DatasetDto d : mf.datasets)
                                    {
                                        if ((d.label != null && d.label.toLowerCase().contains(lowerQuery))
                                                || (d.id != null && d.id.toLowerCase().contains(lowerQuery)))
                                        {
                                            matchedDatasetIds.add(d.id);
                                        }
                                    }
                                    selectedQueue.removeIf(item -> mf.file.equals(item.file) && matchedDatasetIds.contains(item.id));
                                }
                            }
                        }
                        else
                        {
                            selectedQueue.removeIf(item -> item.file != null && item.file.startsWith(folderPrefix));
                        }
                    }
                }
            }
        }

        setFolderStatesTrigger(response, allFiles);
        populateQueueModel(model);
        return "fragments/queue :: queueListContainerContent";
    }

    public String toggleFolderQueue(final HttpServletRequest request, final Model model)
    {
        return toggleFolderQueue(request, null, model);
    }

    @PostMapping("/api/queue/move")
    public String moveQueue(final HttpServletRequest request, final Model model)
    {
        final Map<String, String> params = extractParams(request);
        int index = -1;
        if (params.containsKey("index"))
        {
            try
            {
                index = Integer.parseInt(params.get("index"));
            }
            catch (final NumberFormatException e)
            {
                // ignore
            }
        }
        String direction = params.get("direction");
        if (direction == null && params.containsKey("dir"))
        {
            final String dirVal = params.get("dir");
            if ("-1".equals(dirVal) || "up".equalsIgnoreCase(dirVal))
            {
                direction = "up";
            }
            else if ("1".equals(dirVal) || "down".equalsIgnoreCase(dirVal))
            {
                direction = "down";
            }
        }

        if (index >= 0 && direction != null)
        {
            synchronized (selectedQueue)
            {
                if ("up".equalsIgnoreCase(direction) && index > 0 && index < selectedQueue.size())
                {
                    Collections.swap(selectedQueue, index, index - 1);
                }
                else if ("down".equalsIgnoreCase(direction) && index >= 0 && index < selectedQueue.size() - 1)
                {
                    Collections.swap(selectedQueue, index, index + 1);
                }
            }
        }

        populateQueueModel(model);
        return "fragments/queue :: queueListContainerContent";
    }

    @PostMapping("/api/queue/remove")
    public String removeFromQueue(final HttpServletRequest request, final HttpServletResponse response, final Model model)
    {
        final Map<String, String> params = extractParams(request);
        final String file = params.get("file");
        final String id = params.get("id");
        int index = -1;
        if (params.containsKey("index"))
        {
            try
            {
                index = Integer.parseInt(params.get("index"));
            }
            catch (final NumberFormatException e)
            {
                // ignore
            }
        }

        synchronized (selectedQueue)
        {
            if (index >= 0 && index < selectedQueue.size())
            {
                selectedQueue.remove(index);
            }
            else if (file != null && id != null)
            {
                selectedQueue.removeIf(item -> file.equals(item.file) && id.equals(item.id));
            }
        }

        setFolderStatesTrigger(response);
        populateQueueModel(model);
        return "fragments/queue :: queueListContainerContent";
    }

    public String removeFromQueue(final HttpServletRequest request, final Model model)
    {
        return removeFromQueue(request, null, model);
    }

    @PostMapping("/api/queue/clear")
    public String clearQueue(final HttpServletResponse response, final Model model)
    {
        selectedQueue.clear();
        setFolderStatesTrigger(response);
        populateQueueModel(model);
        return "fragments/queue :: queueListContainerContent";
    }

    public String clearQueue(final Model model)
    {
        return clearQueue(null, model);
    }

    @PostMapping(
    {
      "/api/queue/tags/add", "/api/queue/tag/add", "/api/config/tags/add", "/api/config/tag/add"
    })
    public String addQueueTag(
        @RequestParam(name = "key", required = false) final String keyParam,
        @RequestParam(name = "value", required = false) final String valueParam,
        final HttpServletRequest request,
        final Model model)
    {
        final Map<String, String> params = extractParams(request);
        final String rawKey = keyParam != null ? keyParam : params.get("key");
        final String rawValue = valueParam != null ? valueParam : params.get("value");

        if (rawKey != null && !rawKey.isBlank())
        {
            final String cleanKey = rawKey.trim();
            final String cleanVal = rawValue != null ? rawValue.trim() : "";
            if (!cleanVal.isEmpty())
            {
                final String[] parts = cleanVal.contains(",") ? cleanVal.split(",") : new String[] { cleanVal };
                for (final String part : parts)
                {
                    final String val = part.trim();
                    if (!val.isEmpty())
                    {
                        runTags.compute(cleanKey, (k, list) -> {
                            final List<String> targetList = (list != null) ? list : new ArrayList<>();
                            if (!targetList.contains(val))
                            {
                                targetList.add(val);
                            }
                            return targetList;
                        });
                    }
                }
            }
        }

        populateQueueModel(model);
        return "fragments/queue :: queueListContainerContent";
    }

    @PostMapping(
    {
      "/api/queue/tags/remove", "/api/queue/tag/remove", "/api/config/tags/remove", "/api/config/tag/remove"
    })
    public String removeQueueTag(
        @RequestParam(name = "key", required = false) final String keyParam,
        @RequestParam(name = "value", required = false) final String valueParam,
        final HttpServletRequest request,
        final Model model)
    {
        final Map<String, String> params = extractParams(request);
        final String rawKey = keyParam != null ? keyParam : params.get("key");
        final String rawValue = valueParam != null ? valueParam : params.get("value");

        if (rawKey != null && !rawKey.isBlank())
        {
            final String cleanKey = rawKey.trim();
            if (rawValue != null && !rawValue.isBlank())
            {
                final String cleanVal = rawValue.trim();
                runTags.computeIfPresent(cleanKey, (k, list) -> {
                    list.remove(cleanVal);
                    return list.isEmpty() ? null : list;
                });
            }
            else
            {
                runTags.remove(cleanKey);
            }
        }

        populateQueueModel(model);
        return "fragments/queue :: queueListContainerContent";
    }

    @PostMapping(
    {
      "/api/queue/tags/clear", "/api/queue/tag/clear", "/api/config/tags/clear", "/api/config/tag/clear"
    })
    public String clearQueueTags(final Model model)
    {
        runTags.clear();
        populateQueueModel(model);
        return "fragments/queue :: queueListContainerContent";
    }

    @GetMapping(
    {
      "/api/config/panel", "/api/config/refresh"
    })
    public String getConfigPanel(final Model model)
    {
        populateQueueModel(model);
        return "fragments/queue :: configPanel";
    }

    @PostMapping("/api/config/toggle")
    public String toggleConfig(final HttpServletRequest request, final Model model)
    {
        final Map<String, String> params = extractParams(request);
        final String key = params.get("key");
        final String modeParam = params.get("mode") != null ? params.get("mode") : params.get("value");

        if (key != null)
        {
            switch (key)
            {
                case "headless" -> headless = !headless;
                case "video" -> video = !video;
                case "videoOnlyOnFailure" -> videoOnlyOnFailure = !videoOnlyOnFailure;
                case "interactive" -> interactive = !interactive;
                case "executionMode", "mode" -> setValidatedExecutionMode(modeParam);
            }
        }
        else if (modeParam != null && !modeParam.isBlank())
        {
            setValidatedExecutionMode(modeParam);
        }

        populateQueueModel(model);
        return "fragments/queue :: configPanel";
    }

    @PostMapping("/api/config/mode")
    public String setConfigMode(final HttpServletRequest request, final Model model)
    {
        final Map<String, String> params = extractParams(request);
        String mode = params.get("mode");
        if (mode == null || mode.isBlank())
        {
            mode = params.get("value");
        }

        setValidatedExecutionMode(mode);
        populateQueueModel(model);
        return "fragments/queue :: configPanel";
    }

    /**
     * Validates and updates the active execution mode against {@link ExecutionMode}.
     *
     * @param rawMode the unvalidated execution mode name
     */
    private void setValidatedExecutionMode(final String rawMode)
    {
        if (rawMode != null && !rawMode.isBlank())
        {
            try
            {
                this.executionMode = ExecutionMode.valueOf(rawMode.trim().toUpperCase()).name();
            }
            catch (final IllegalArgumentException e)
            {
                LOGGER.warn("Unknown execution mode '{}' rejected, keeping current mode '{}'", rawMode, this.executionMode);
            }
        }
    }

    @PostMapping({"/api/config/browser", "/api/config/browser/toggle"})
    public String toggleBrowserProfile(final HttpServletRequest request, final Model model)
    {
        final Map<String, String> params = extractParams(request);
        final String profileParam = params.get("profile");
        final String action = params.get("action");

        if (profileParam != null && !profileParam.isBlank())
        {
            final String profile = profileParam.trim();
            final List<BrowserProfileDto> all = getAvailableBrowserProfiles();
            final BrowserProfileDto target = all.stream().filter(p -> profile.equalsIgnoreCase(p.id)).findFirst().orElse(null);
            if (target == null || !target.available)
            {
                if ("remove".equalsIgnoreCase(action))
                {
                    synchronized (globalBrowserProfiles)
                    {
                        globalBrowserProfiles.remove(profile);
                    }
                }
                populateQueueModel(model);
                return "fragments/queue :: configPanel";
            }

            synchronized (globalBrowserProfiles)
            {
                if ("add".equalsIgnoreCase(action))
                {
                    globalBrowserProfiles.add(profile);
                }
                else if ("remove".equalsIgnoreCase(action))
                {
                    globalBrowserProfiles.remove(profile);
                }
                else
                {
                    if (globalBrowserProfiles.contains(profile))
                    {
                        globalBrowserProfiles.remove(profile);
                    }
                    else
                    {
                        globalBrowserProfiles.add(profile);
                    }
                }
            }
        }

        populateQueueModel(model);
        return "fragments/queue :: configPanel";
    }

    @PostMapping("/api/config/browser/preset")
    public String applyBrowserPreset(@RequestParam(value = "preset", required = false) final String preset, final Model model)
    {
        final List<BrowserProfileDto> all = getAvailableBrowserProfiles();
        synchronized (globalBrowserProfiles)
        {
            globalBrowserProfiles.clear();
            if ("chrome-ff".equalsIgnoreCase(preset))
            {
                for (final BrowserProfileDto p : all)
                {
                    if (p.available && ("chrome".equalsIgnoreCase(p.browser) || "firefox".equalsIgnoreCase(p.browser)))
                    {
                        globalBrowserProfiles.add(p.id);
                    }
                }
            }
            else if ("desktop".equalsIgnoreCase(preset))
            {
                for (final BrowserProfileDto p : all)
                {
                    if (p.available && !"mobile".equalsIgnoreCase(p.browser))
                    {
                        globalBrowserProfiles.add(p.id);
                    }
                }
            }
            else if ("mobile".equalsIgnoreCase(preset))
            {
                for (final BrowserProfileDto p : all)
                {
                    if (p.available && "mobile".equalsIgnoreCase(p.browser))
                    {
                        globalBrowserProfiles.add(p.id);
                    }
                }
            }
            else if ("all".equalsIgnoreCase(preset))
            {
                for (final BrowserProfileDto p : all)
                {
                    if (p.available)
                    {
                        globalBrowserProfiles.add(p.id);
                    }
                }
            }
        }

        populateQueueModel(model);
        return "fragments/queue :: configPanel";
    }

    @PostMapping({"/api/queue/item/browser", "/api/queue/item-browser"})
    public String setItemBrowserProfiles(final HttpServletRequest request, final Model model)
    {
        final Map<String, String> params = extractParams(request);
        int index = -1;
        if (params.containsKey("index"))
        {
            try
            {
                index = Integer.parseInt(params.get("index"));
            }
            catch (final NumberFormatException ignored)
            {
            }
        }

        final String profilesStr = params.get("profiles");
        final List<String> profiles = new ArrayList<>();
        if (profilesStr != null && !profilesStr.isBlank())
        {
            for (final String s : profilesStr.split(","))
            {
                if (!s.trim().isEmpty())
                {
                    profiles.add(s.trim());
                }
            }
        }

        synchronized (selectedQueue)
        {
            if (index >= 0 && index < selectedQueue.size())
            {
                selectedQueue.get(index).browserProfiles = profiles;
            }
        }

        populateQueueModel(model);
        return "fragments/queue :: queueListContainerContent";
    }

    private String renderExecutionStatePanels(final Model model)
    {
        model.addAttribute("running", queueService.isRunningQueue() && !queueService.isManuallyStopped());
        model.addAttribute("total", queueService.getGlobalTestsRun());
        model.addAttribute("passed", queueService.getGlobalPassed());
        model.addAttribute("failed", queueService.getGlobalFailed());
        model.addAttribute("skipped", queueService.getGlobalSkipped());
        model.addAttribute("queue", selectedQueue);
        final String activeEditingFile = fileService != null ? fileService.getActiveEditingFile() : null;
        model.addAttribute("activeEditingFile", activeEditingFile);
        model.addAttribute("activeEditingFileExecutable", isActiveEditingFileExecutable(activeEditingFile, null));

        return "fragments/queue :: runControls";
    }

    @PostMapping(
    {
      "/api/queue/start", "/api/run"
    })
    public String startExecution(final HttpServletRequest request, final Model model)
    {
        final Map<String, String> params = extractParams(request);
        final boolean runCurrent = "true".equalsIgnoreCase(params.get("runCurrent")) || "true".equalsIgnoreCase(request.getParameter("runCurrent"));
        List<YamlFileDto> cachedFiles = null;

        RunRequest req = null;
        if (runCurrent)
        {
            final String paramFile = (params.get("file") != null && !params.get("file").isBlank())
                    ? params.get("file").trim()
                    : (request != null && request.getParameter("file") != null && !request.getParameter("file").isBlank())
                            ? request.getParameter("file").trim()
                            : null;
            final String activeFile = (paramFile != null && !paramFile.isBlank())
                    ? paramFile
                    : (fileService != null ? fileService.getActiveEditingFile() : null);

            if (activeFile != null && !activeFile.isBlank())
            {
                cachedFiles = fileService != null ? fileService.getYamlFilesList() : Collections.emptyList();
                if (isFileKnownNonExecutable(activeFile, cachedFiles))
                {
                    LOGGER.warn("[Aura Server] Refusing to run non-executable YAML file: {}", activeFile);
                    return renderExecutionStatePanels(model);
                }
                req = new RunRequest();
                List<DatasetDto> datasets = null;
                if (cachedFiles != null)
                {
                    for (final YamlFileDto f : cachedFiles)
                    {
                        if (activeFile.equals(f.file))
                        {
                            datasets = f.datasets;
                            break;
                        }
                    }
                }

                if (datasets != null && !datasets.isEmpty())
                {
                    final List<DatasetSelection> selections = new ArrayList<>();
                    for (final DatasetDto d : datasets)
                    {
                        final DatasetSelection sel = new DatasetSelection();
                        sel.file = activeFile;
                        sel.id = d.id;
                        selections.add(sel);
                    }
                    req.datasets = selections;
                }
                else
                {
                    final DatasetSelection sel = new DatasetSelection();
                    sel.file = activeFile;
                    sel.id = null;
                    req.datasets = List.of(sel);
                }
                req.headless = headless;
                req.video = video;
                req.videoOnlyOnFailure = videoOnlyOnFailure;
                req.executionMode = executionMode;
                req.interactive = interactive;
            }
            else
            {
                LOGGER.error("[Aura Server] Run current test failed: No open test file in editor");
                return renderExecutionStatePanels(model);
            }
        }

        if (req == null)
        {
            try
            {
                if (request != null && request.getInputStream() != null)
                {
                    final String body = new String(request.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
                    if (body.startsWith("{"))
                    {
                        req = GSON.fromJson(body, RunRequest.class);
                    }
                }
            }
            catch (Exception ignored)
            {
            }
        }

        if (req == null || req.datasets == null || req.datasets.isEmpty())
        {
            req = new RunRequest();
            req.datasets = new ArrayList<>(selectedQueue);
            req.headless = headless;
            req.video = video;
            req.videoOnlyOnFailure = videoOnlyOnFailure;
            req.executionMode = executionMode;
            req.interactive = interactive;
        }

        if (req.datasets != null && !req.datasets.isEmpty())
        {
            if (cachedFiles == null)
            {
                cachedFiles = fileService != null ? fileService.getYamlFilesList() : Collections.emptyList();
            }
            req.datasets = filterExecutableSelections(req.datasets, cachedFiles);
        }

        if (req.globalBrowserProfiles == null || req.globalBrowserProfiles.isEmpty())
        {
            req.globalBrowserProfiles = new ArrayList<>(globalBrowserProfiles);
        }

        final String paramBatchName = request != null ? request.getParameter("batchName") : null;
        if (req.batchName == null && paramBatchName != null && !paramBatchName.isBlank())
        {
            req.batchName = paramBatchName.trim();
        }

        if (req.tags == null && !runTags.isEmpty())
        {
            req.tags = new LinkedHashMap<>();
            for (final Map.Entry<String, List<String>> entry : runTags.entrySet())
            {
                req.tags.put(entry.getKey(), new ArrayList<>(entry.getValue()));
            }
        }

        if (req.datasets == null || req.datasets.isEmpty())
        {
            LOGGER.error("[Aura Server] Run queue request failed: No datasets in queue");
            return renderExecutionStatePanels(model);
        }

        if (queueService.isRunningQueue())
        {
            LOGGER.error("[Aura Server] Run queue request failed: A queue is already executing");
            return renderExecutionStatePanels(model);
        }

        LOGGER.info("[Aura Server] Spawning test run queue for {} dataset(s) (headless={}, interactive={})",
                    req.datasets.size(), req.headless, req.interactive);

        final int port = request != null && request.getServerPort() > 0 ? request.getServerPort() : 8080;
        queueService.executeQueue(req, port);

        return renderExecutionStatePanels(model);
    }

    @PostMapping(
    {
      "/api/queue/stop", "/api/stop"
    })
    public String stopExecution(final Model model)
    {
        LOGGER.info("[Aura Server] User requested to stop active execution subprocess");
        final String curRunId = queueService.getCurrentRunId();
        queueService.stopProcess();
        final String lastStoppedRunId = queueService.getLastStoppedRunId();
        if (reportDataService != null)
        {
            final Set<String> runsToCancel = new LinkedHashSet<>();
            final Set<String> runsToClearDiskLease = new LinkedHashSet<>();
            if (curRunId != null && !curRunId.isBlank())
            {
                runsToCancel.add(curRunId);
            }
            if (lastStoppedRunId != null && !lastStoppedRunId.isBlank())
            {
                runsToCancel.add(lastStoppedRunId);
            }
            final List<TestRunEntity> allRuns = reportDataService.getAllRuns();
            if (allRuns != null)
            {
                int diskCheckedCount = 0;
                for (final TestRunEntity run : allRuns)
                {
                    if (run != null && run.getId() != null && !run.getId().isBlank())
                    {
                        final boolean isInProgress = "IN_PROGRESS".equalsIgnoreCase(run.getStatus());
                        if (isInProgress)
                        {
                            runsToCancel.add(run.getId());
                        }
                        else if (!"CANCELLED".equalsIgnoreCase(run.getStatus())
                                && !runsToCancel.contains(run.getId())
                                && diskCheckedCount < 5)
                        {
                            diskCheckedCount++;
                            if (reportDataService.isRunCurrentlyActiveOnDisk(run.getId()))
                            {
                                runsToClearDiskLease.add(run.getId());
                            }
                        }
                    }
                }
            }
            for (final String runIdToCancel : runsToCancel)
            {
                reportDataService.cancelRun(runIdToCancel);
            }
            for (final String runIdToClear : runsToClearDiskLease)
            {
                reportDataService.clearRunActiveOnDisk(runIdToClear);
            }
        }
        return renderExecutionStatePanels(model);
    }

    @GetMapping("/api/status")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> getStatusStream(
                                                               @RequestParam(value = "clientId", required = false) final String clientIdParam,
                                                               @RequestParam(value = "lastIndex", required = false, defaultValue = "0") final int lastIndex,
                                                               @RequestParam(value = "lastEventIndex", required = false, defaultValue = "0") final int lastEventIndex)
    {
        final String clientId = (clientIdParam != null && !clientIdParam.isBlank()) ? clientIdParam : "fallback-" + UUID.randomUUID().toString();

        final String curQueueRunId = queueService.getCurrentRunId();
        final String lastStoppedId = queueService.getLastStoppedRunId();
        final String stoppedRunId = (curQueueRunId != null && !curQueueRunId.isBlank()) ? curQueueRunId : lastStoppedId;
        final boolean isQueueRunning = queueService.isRunningQueue() && !queueService.isManuallyStopped();
        String runId = isQueueRunning ? curQueueRunId : null;
        String currentBatch = isQueueRunning ? queueService.getCurrentBatchName() : null;
        boolean running = isQueueRunning;
        int totalTestsRun = queueService.getGlobalTestsRun();
        int passedCount = queueService.getGlobalPassed();
        int failedCount = queueService.getGlobalFailed();
        int skippedCount = queueService.getGlobalSkipped();

        final RunRequest lastReq = queueService.getLastRunRequest();
        Integer scheduledCount = null;
        if (isQueueRunning && lastReq != null && lastReq.datasets != null)
        {
            int totalRuns = 0;
            final int defaultProfileCount = (lastReq.globalBrowserProfiles != null && !lastReq.globalBrowserProfiles.isEmpty())
                    ? lastReq.globalBrowserProfiles.size()
                    : Math.max(1, globalBrowserProfiles.size());
            for (final DatasetSelection sel : lastReq.datasets)
            {
                if (sel != null)
                {
                    final int profileCount = (sel.browserProfiles != null && !sel.browserProfiles.isEmpty())
                            ? sel.browserProfiles.size()
                            : defaultProfileCount;
                    totalRuns += profileCount;
                }
            }
            scheduledCount = totalRuns > 0 ? totalRuns : lastReq.datasets.size();
        }
        if (isQueueRunning && lastReq != null && (currentBatch == null || !AuraReportDataService.isRealBatch(currentBatch)))
        {
            currentBatch = AuraReportDataService.resolveEffectiveBatchNameFromMap(currentBatch, lastReq.tags);
        }

        final List<TestRunEntity> allRuns = reportDataService != null
            ? reportDataService.getAllRuns()
            : Collections.emptyList();

        final String queueRunId = runId;
        TestRunEntity activeEntity = null;
        if (queueRunId != null && !queueRunId.isBlank())
        {
            activeEntity = allRuns.stream().filter(r -> queueRunId.equals(r.getId())).findFirst().orElse(null);
        }
        if (activeEntity == null && reportDataService != null)
        {
            activeEntity = allRuns.stream()
                .filter(r -> "IN_PROGRESS".equalsIgnoreCase(r.getStatus()) && reportDataService.isRunCurrentlyActiveOnDisk(r.getId()))
                .findFirst()
                .orElse(null);
        }
        if (activeEntity == null && reportDataService != null)
        {
            activeEntity = allRuns.stream()
                .limit(5)
                .filter(r -> !"CANCELLED".equalsIgnoreCase(r.getStatus()) && reportDataService.isRunCurrentlyActiveOnDisk(r.getId()))
                .findFirst()
                .orElse(null);
        }
        if (activeEntity == null && isQueueRunning)
        {
            activeEntity = allRuns.stream().filter(r -> "IN_PROGRESS".equalsIgnoreCase(r.getStatus())).findFirst().orElse(null);
        }

        Integer executedCount = totalTestsRun;
        String progressText = "";
        int activeRunningCount = 0;

        if (activeEntity != null)
        {
            if (runId == null || runId.isBlank())
            {
                runId = activeEntity.getId();
            }
            final boolean isCurrentRunStopped = queueService.isManuallyStopped()
                && (stoppedRunId != null && !stoppedRunId.isBlank() && stoppedRunId.equals(activeEntity.getId()));
            running = !isCurrentRunStopped && (isQueueRunning
                || (!"CANCELLED".equalsIgnoreCase(activeEntity.getStatus())
                    && reportDataService != null && reportDataService.isRunCurrentlyActiveOnDisk(activeEntity.getId())));
            if (currentBatch == null || !AuraReportDataService.isRealBatch(currentBatch))
            {
                currentBatch = AuraReportDataService.resolveEffectiveBatchName(activeEntity.getBatchName(), activeEntity.getTags());
                if ((currentBatch == null || !AuraReportDataService.isRealBatch(currentBatch)) && reportDataService != null)
                {
                    currentBatch = AuraReportDataService.resolveEffectiveBatchNameFromMap(activeEntity.getBatchName(), reportDataService.getRunTagsMap(activeEntity.getId()));
                }
            }

            final int runningCount = activeEntity.getRunningCountSafe();
            activeRunningCount = runningCount;
            final int total = activeEntity.getTotalTestsSafe();
            final int entityExecuted = Math.max(0, total - runningCount);
            final int entityPass = (activeEntity.getPassedCount() != null)
                ? activeEntity.getPassedCount()
                : (activeEntity.getPassedCleanCount() + activeEntity.getPassedHealedCountSafe() + activeEntity.getPassedAiCountSafe());
            final int entityFixed = (activeEntity.getSucceededFixedCount() != null)
                ? activeEntity.getSucceededFixedCount()
                : (activeEntity.getFixedCleanCount() + activeEntity.getFixedHealedCountSafe() + activeEntity.getFixedAiCountSafe());
            final int entityPassed = entityPass + entityFixed;
            final int activeFailKnown = activeEntity.getFailedKnownCount() != null ? activeEntity.getFailedKnownCount() : 0;
            final int activeFailUnknown = activeEntity.getFailedUnknownCount() != null ? activeEntity.getFailedUnknownCount() : 0;
            final int entityFailed = activeFailKnown + activeFailUnknown;
            final int entitySkipped = activeEntity.getIgnoredCount() != null ? activeEntity.getIgnoredCount() : 0;

            totalTestsRun = Math.max(totalTestsRun, entityExecuted);
            passedCount = Math.max(passedCount, entityPassed);
            failedCount = Math.max(failedCount, entityFailed);
            skippedCount = Math.max(skippedCount, entitySkipped);
            executedCount = totalTestsRun;

            if (scheduledCount == null && total > 0)
            {
                scheduledCount = total;
            }

            if (running)
            {
                if (scheduledCount != null && scheduledCount > 0)
                {
                    if (runningCount > 0)
                    {
                        progressText = executedCount + " of " + scheduledCount + " tests (" + runningCount + " running)";
                    }
                    else
                    {
                        progressText = executedCount + " of " + scheduledCount + " tests";
                    }
                }
                else if (runningCount > 0)
                {
                    progressText = executedCount + " executed (" + runningCount + " running)";
                }
                else
                {
                    progressText = executedCount + " executed";
                }
            }
            else
            {
                progressText = executedCount + " tests completed";
            }
        }
        else if (running)
        {
            if (scheduledCount != null && scheduledCount > 0)
            {
                progressText = executedCount + " of " + scheduledCount + " tests";
            }
            else
            {
                progressText = executedCount + " executed";
            }
        }
        else if (!allRuns.isEmpty())
        {
            final TestRunEntity latestRun = allRuns.get(0);
            runId = latestRun.getId();
            currentBatch = AuraReportDataService.resolveEffectiveBatchName(latestRun.getBatchName(), latestRun.getTags());
            if ((currentBatch == null || !AuraReportDataService.isRealBatch(currentBatch)) && reportDataService != null)
            {
                currentBatch = AuraReportDataService.resolveEffectiveBatchNameFromMap(latestRun.getBatchName(), reportDataService.getRunTagsMap(latestRun.getId()));
            }
            running = false;
            final int entityTotal = latestRun.getTotalTestsSafe();
            if (entityTotal > 0 || totalTestsRun == 0)
            {
                executedCount = entityTotal;
                scheduledCount = entityTotal;
                totalTestsRun = executedCount;
                final int latestPass = (latestRun.getPassedCount() != null)
                    ? latestRun.getPassedCount()
                    : (latestRun.getPassedCleanCount() + latestRun.getPassedHealedCountSafe() + latestRun.getPassedAiCountSafe());
                final int latestFixed = (latestRun.getSucceededFixedCount() != null)
                    ? latestRun.getSucceededFixedCount()
                    : (latestRun.getFixedCleanCount() + latestRun.getFixedHealedCountSafe() + latestRun.getFixedAiCountSafe());
                passedCount = latestPass + latestFixed;
                final int latestFailKnown = latestRun.getFailedKnownCount() != null ? latestRun.getFailedKnownCount() : 0;
                final int latestFailUnknown = latestRun.getFailedUnknownCount() != null ? latestRun.getFailedUnknownCount() : 0;
                failedCount = latestFailKnown + latestFailUnknown;
                skippedCount = latestRun.getIgnoredCount() != null ? latestRun.getIgnoredCount() : 0;
            }
            progressText = totalTestsRun + " tests completed";
        }

        if (!running && totalTestsRun > 0 && (progressText == null || progressText.isBlank()))
        {
            progressText = totalTestsRun + " tests completed";
        }

        final long durationMs;
        if (running && queueService.getRunStartTimeMs() > 0)
        {
            durationMs = Math.max(0, System.currentTimeMillis() - queueService.getRunStartTimeMs());
        }
        else if (queueService.getLastRunDurationMs() > 0)
        {
            durationMs = queueService.getLastRunDurationMs();
        }
        else if (!allRuns.isEmpty() && allRuns.get(0).getDurationMs() != null && allRuns.get(0).getDurationMs() > 0)
        {
            durationMs = allRuns.get(0).getDurationMs();
        }
        else
        {
            durationMs = 0L;
        }

        final Map<String, Object> statusObj = new HashMap<>();
        statusObj.put("type", "status");
        statusObj.put("sessionId", "aura-test-manager-session");
        statusObj.put("total", totalTestsRun);
        statusObj.put("passed", passedCount);
        statusObj.put("failed", failedCount);
        statusObj.put("skipped", skippedCount);
        statusObj.put("durationMs", durationMs);
        statusObj.put("formattedDuration", formatDuration(durationMs));
        statusObj.put("lastRunDurationMs", queueService.getLastRunDurationMs());
        statusObj.put("runId", runId != null ? runId : "");
        statusObj.put("batchName", (currentBatch != null && AuraReportDataService.isRealBatch(currentBatch)) ? currentBatch.trim() : "");
        statusObj.put("runReportUrl", (runId != null && !runId.isEmpty()) ? "/run-report?runId=" + runId : "");
        statusObj.put("running", running);
        statusObj.put("progressText", progressText);
        statusObj.put("executedCount", executedCount);
        if (scheduledCount != null)
        {
            statusObj.put("scheduledCount", scheduledCount);
        }
        statusObj.put("runningCount", running ? activeRunningCount : 0);
        statusObj.put("activeFile", queueService.getActiveFile());

        String activeTestId = "";
        if (interactiveService != null)
        {
            final InteractiveConsoleEngine engine = interactiveService.getCurrentConsoleEngine();
            if (engine != null)
            {
                final String stateJson = engine.getCurrentStateJson();
                if (stateJson != null)
                {
                    try
                    {
                        final JsonObject stateObj = GSON.fromJson(stateJson, JsonObject.class);
                        if (stateObj != null && stateObj.has("testId"))
                        {
                            activeTestId = stateObj.get("testId").getAsString();
                        }
                    }
                    catch (final Exception e)
                    {
                        // ignore
                    }
                }
            }
        }
        statusObj.put("activeTestId", activeTestId);

        final List<Map<String, String>> datasetsList = new ArrayList<>();
        if (lastReq != null && lastReq.datasets != null)
        {
            for (final DatasetSelection selection : lastReq.datasets)
            {
                final Map<String, String> m = new HashMap<>();
                m.put("file", selection.file);
                m.put("id", selection.id);
                datasetsList.add(m);
            }
        }
        statusObj.put("tests", datasetsList);
        statusObj.put("completedFiles", new ArrayList<>(queueService.getCompletedFiles()));

        final List<String> logs = new ArrayList<>();
        final int currentLogSize;
        synchronized (queueService.getCurrentRunLogs())
        {
            currentLogSize = queueService.getCurrentRunLogs().size();
            for (int i = lastIndex; i < currentLogSize; i++)
            {
                logs.add(queueService.getCurrentRunLogs().get(i));
            }
        }

        final List<Map<String, Object>> events = new ArrayList<>();
        final int currentEventSize;
        synchronized (queueService.getCurrentRunEvents())
        {
            currentEventSize = queueService.getCurrentRunEvents().size();
            for (int i = lastEventIndex; i < currentEventSize; i++)
            {
                events.add(queueService.getCurrentRunEvents().get(i));
            }
        }

        final Map<String, Object> response = new HashMap<>();
        response.put("status", statusObj);
        response.put("logs", logs);
        if (!events.isEmpty())
        {
            response.put("events", events);
            response.put("newEventIndex", currentEventSize);
        }
        if (!logs.isEmpty())
        {
            response.put("newIndex", currentLogSize);
        }

        return ResponseEntity.ok(response);
    }

    @GetMapping("/api/status/panel")
    public String getStatusPanel(final Model model)
    {
        model.addAttribute("running", queueService.isRunningQueue());
        model.addAttribute("total", queueService.getGlobalTestsRun());
        model.addAttribute("passed", queueService.getGlobalPassed());
        model.addAttribute("failed", queueService.getGlobalFailed());
        model.addAttribute("skipped", queueService.getGlobalSkipped());
        model.addAttribute("queue", selectedQueue);
        model.addAttribute("activeEditingFile", fileService.getActiveEditingFile());
        return "fragments/queue :: statsPanelContent";
    }

    @GetMapping("/api/queue/state")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> getQueueState()
    {
        final Map<String, Object> state = new HashMap<>();
        state.put("queue", selectedQueue);
        state.put("executionInProgress", queueService.isRunningQueue());
        state.put("headless", headless);
        state.put("video", video);
        state.put("videoOnlyOnFailure", videoOnlyOnFailure);
        state.put("executionMode", executionMode);
        state.put("selectedBrowser", "chrome");
        return ResponseEntity.ok(state);
    }

    public List<DatasetSelection> getRunQueue()
    {
        return selectedQueue;
    }

    public boolean isExecutionInProgress()
    {
        return queueService.isRunningQueue();
    }

    public String getSelectedBrowser()
    {
        return "chrome";
    }

    public boolean hasPlaybook(final String file, final String datasetId)
    {
        return fileService != null && fileService.hasPlaybook(file, datasetId);
    }

    @GetMapping({"/api/playbook/view", "/fragments/playbook-side-panel"})
    public String renderPlaybookSidePanel(@RequestParam("file") final String file,
                                           @RequestParam(value = "id", required = false) final String datasetId,
                                           final Model model)
    {
        final Map<String, Object> playbookDetails = fileService != null ? fileService.loadPlaybookDetails(file, datasetId) : null;
        model.addAttribute("playbook", playbookDetails);
        model.addAttribute("file", file);
        model.addAttribute("datasetId", datasetId != null ? datasetId : "");
        return "fragments/side-panel-playbook :: playbookSidePanel";
    }

    @PostMapping("/api/playbook/accept-healing")
    public String acceptHealing(@RequestParam("file") final String file,
                                @RequestParam(value = "id", required = false) final String datasetId,
                                @RequestParam(value = "stepIndex", required = false) final Integer stepIndex,
                                @RequestParam(value = "actionIndex", required = false) final Integer actionIndex,
                                final Model model)
    {
        if (fileService != null)
        {
            fileService.acceptPlaybookHealing(file, datasetId, stepIndex, actionIndex);
        }
        return renderPlaybookSidePanel(file, datasetId, model);
    }

    public ResponseEntity<Map<String, Object>> saveQueueAsBatch(
        final String batchName,
        final String environment,
        final String description)
    {
        return saveQueueAsBatch(null, batchName, environment, description);
    }

    @PostMapping("/api/batch/save")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> saveQueueAsBatch(
        final HttpServletRequest request,
        @RequestParam(value = "batchName", required = false) final String batchNameParam,
        @RequestParam(value = "environment", required = false) final String envParam,
        @RequestParam(value = "description", required = false) final String descParam)
    {
        String name = batchNameParam;
        String env = envParam;
        String desc = descParam;

        if ((name == null || name.isBlank()) && request != null)
        {
            try
            {
                final String body = new String(request.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
                if (body.startsWith("{"))
                {
                    final JsonObject obj = GSON.fromJson(body, JsonObject.class);
                    if (obj.has("batchName") && !obj.get("batchName").isJsonNull())
                    {
                        name = obj.get("batchName").getAsString();
                    }
                    else if (obj.has("name") && !obj.get("name").isJsonNull())
                    {
                        name = obj.get("name").getAsString();
                    }
                    if (obj.has("environment") && !obj.get("environment").isJsonNull())
                    {
                        env = obj.get("environment").getAsString();
                    }
                    if (obj.has("description") && !obj.get("description").isJsonNull())
                    {
                        desc = obj.get("description").getAsString();
                    }
                }
            }
            catch (final Exception ignored)
            {
            }
        }

        if (name == null || name.isBlank())
        {
            return ResponseEntity.badRequest().body(Map.of(
                "success", false,
                "status", "error",
                "message", "Batch name is required."
            ));
        }

        final String finalBatchName = name.trim();
        final String finalEnv = (env != null && !env.isBlank()) ? env.trim() : "Default";
        final String finalDesc = (desc != null) ? desc.trim() : "";

        final List<YamlFileDto> allFiles = fileService != null ? fileService.getYamlFilesList() : Collections.emptyList();
        final List<DatasetSelection> queueToSave = filterExecutableSelections(selectedQueue, allFiles);
        if (queueToSave.isEmpty())
        {
            final String activeFile = fileService != null ? fileService.getActiveEditingFile() : null;
            if (activeFile != null && !activeFile.isBlank() && !isFileKnownNonExecutable(activeFile, allFiles))
            {
                final DatasetSelection sel = new DatasetSelection();
                sel.file = activeFile;
                sel.id = null;
                queueToSave.add(sel);
            }
        }

        if (queueToSave.isEmpty())
        {
            return ResponseEntity.badRequest().body(Map.of(
                "success", false,
                "status", "error",
                "message", "Cannot save an empty queue as a batch."
            ));
        }

        final Set<String> containedBrowsers = new LinkedHashSet<>(globalBrowserProfiles);
        for (final DatasetSelection ds : queueToSave)
        {
            if (ds.browserProfiles != null && !ds.browserProfiles.isEmpty())
            {
                containedBrowsers.addAll(ds.browserProfiles);
            }
        }
        final String browsersCsv = !containedBrowsers.isEmpty() ? String.join(", ", containedBrowsers) : "Chrome";
        final String localesCsv = "Default";

        String testsJson = "[]";
        try
        {
            testsJson = objectMapper.writeValueAsString(queueToSave);
        }
        catch (final Exception e)
        {
            LOGGER.error("Failed to serialize batch test queue: {}", e.getMessage());
        }

        if (batchRepository != null)
        {
            final TestBatchEntity existing = batchRepository.findById(finalBatchName).orElse(null);
            final String latestRunId = existing != null ? existing.getLatestRunId() : null;
            final TestBatchEntity batchEntity = new TestBatchEntity(
                finalBatchName,
                finalEnv,
                finalDesc,
                localesCsv,
                browsersCsv,
                latestRunId,
                testsJson
            );
            batchRepository.save(batchEntity);
            LOGGER.info("Saved batch '{}' to database with {} queued test(s)", finalBatchName, queueToSave.size());
        }

        if (reportDataService != null)
        {
            reportDataService.clearCache();
        }

        return ResponseEntity.ok(Map.of(
            "success", true,
            "status", "success",
            "batchName", finalBatchName,
            "testCount", queueToSave.size(),
            "message", "Batch '" + finalBatchName + "' saved successfully."
        ));
    }

    public ResponseEntity<Map<String, Object>> runBatch(final String batchName)
    {
        return runBatch(null, batchName);
    }

    @PostMapping({"/api/batch/run", "/api/batch/execute"})
    @ResponseBody
    public ResponseEntity<Map<String, Object>> runBatch(
        final HttpServletRequest request,
        @RequestParam(value = "batchName", required = false) final String batchNameParam)
    {
        String name = batchNameParam;
        if ((name == null || name.isBlank()) && request != null)
        {
            try
            {
                final String body = new String(request.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
                if (body.startsWith("{"))
                {
                    final JsonObject obj = GSON.fromJson(body, JsonObject.class);
                    if (obj.has("batchName") && !obj.get("batchName").isJsonNull())
                    {
                        name = obj.get("batchName").getAsString();
                    }
                    else if (obj.has("name") && !obj.get("name").isJsonNull())
                    {
                        name = obj.get("name").getAsString();
                    }
                }
            }
            catch (final Exception ignored)
            {
            }
        }

        if (name == null || name.isBlank())
        {
            return ResponseEntity.badRequest().body(Map.of("success", false, "status", "error", "message", "Batch name cannot be empty."));
        }

        final String finalBatchName = name.trim();

        if (queueService.isRunningQueue())
        {
            return ResponseEntity.status(409).body(Map.of("success", false, "status", "error", "message", "A test queue execution is already in progress."));
        }

        List<DatasetSelection> datasets = new ArrayList<>();
        boolean batchFound = false;

        if (batchRepository != null)
        {
            final TestBatchEntity entity = batchRepository.findById(finalBatchName).orElse(null);
            if (entity != null)
            {
                batchFound = true;
                if (entity.getTestsJson() != null && !entity.getTestsJson().isBlank())
                {
                    try
                    {
                        datasets = objectMapper.readValue(entity.getTestsJson(), new TypeReference<List<DatasetSelection>>() {});
                    }
                    catch (final Exception e)
                    {
                        LOGGER.warn("Failed to parse testsJson from database entity for batch '{}': {}", finalBatchName, e.getMessage());
                    }
                }
            }
        }

        if (!batchFound && selectedQueue.isEmpty())
        {
            return ResponseEntity.status(404).body(Map.of(
                "success", false,
                "status", "error",
                "message", "Batch '" + finalBatchName + "' not found."
            ));
        }

        if (datasets.isEmpty() && !selectedQueue.isEmpty())
        {
            datasets = new ArrayList<>(selectedQueue);
        }

        final List<YamlFileDto> allFiles = fileService != null ? fileService.getYamlFilesList() : Collections.emptyList();
        datasets = filterExecutableSelections(datasets, allFiles);

        if (datasets.isEmpty())
        {
            return ResponseEntity.badRequest().body(Map.of(
                "success", false,
                "status", "error",
                "message", "No executable test cases configured for batch '" + finalBatchName + "'. Please populate the queue and save the batch."
            ));
        }

        final RunRequest req = new RunRequest();
        req.datasets = datasets;
        req.batchName = finalBatchName;
        req.headless = headless;
        req.video = video;
        req.videoOnlyOnFailure = videoOnlyOnFailure;
        req.executionMode = executionMode;
        req.interactive = interactive;
        req.globalBrowserProfiles = new ArrayList<>(globalBrowserProfiles);

        final int port = request != null && request.getServerPort() > 0 ? request.getServerPort() : 8080;
        queueService.executeQueue(req, port);

        return ResponseEntity.ok(Map.of(
            "success", true,
            "status", "success",
            "batchName", finalBatchName,
            "testCount", datasets.size(),
            "message", "Started execution for batch '" + finalBatchName + "'."
        ));
    }
}
