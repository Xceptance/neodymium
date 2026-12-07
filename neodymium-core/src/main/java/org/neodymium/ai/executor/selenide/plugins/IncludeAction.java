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
package org.neodymium.ai.executor.selenide.plugins;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import org.neodymium.util.Neodymium;
import org.neodymium.ai.action.Action;
import org.neodymium.ai.model.Playbook;
import org.neodymium.ai.model.PlaybookStep;
import org.neodymium.ai.pipeline.ExecutionContext;
import org.neodymium.ai.pipeline.PipelineStep;
import org.neodymium.ai.pipeline.steps.ExecuteActionsStep;
import org.neodymium.ai.playbook.PlaybookParser;
import org.neodymium.ai.playbook.YamlPlaybookParser;
import org.neodymium.ai.resources.ClasspathResourceManager;
import org.neodymium.ai.resources.PlaybookResourceManager;
import org.neodymium.ai.session.AiSession;

/**
 * Action plugin that implements runtime execution of external playbooks.
 * Resolves recursive inclusions and pushes included steps onto the execution stack.
 *
 * @author AI-generated: Gemini 2.5 Pro
 * @author Xceptance GmbH 2026
 */
public final class IncludeAction implements BrowserActionPlugin
{
    private static final ThreadLocal<List<String>> RUNTIME_INCLUDE_STACK = ThreadLocal.withInitial(ArrayList::new);

    private final ExecutionContext context;

    /**
     * Constructs an IncludeAction with the given execution context.
     *
     * @param context the execution context
     */
    public IncludeAction(final ExecutionContext context)
    {
        this.context = context;
    }

    /**
     * Loads the target playbook, parses its steps, and pushes them onto the execution context.
     *
     * @param action the include action
     * @throws Exception if execution fails
     */
    @Override
    public void execute(final Action action) throws Exception
    {
        if (action == null || this.context == null)
        {
            return;
        }

        final String pathTemp = action.getTarget();
        final String rawPath = (pathTemp == null || pathTemp.isBlank()) ? action.getValue() : pathTemp;
        if (rawPath == null || rawPath.isBlank())
        {
            throw new IllegalArgumentException("INCLUDE action target path is null or empty");
        }

        final Object ctxManager = this.context.getTransientData().get(ExecutionContext.KEY_RESOURCE_MANAGER);
        final PlaybookResourceManager manager = (ctxManager instanceof final PlaybookResourceManager rm)
            ? rm
            : new ClasspathResourceManager();
        final List<String> stack = RUNTIME_INCLUDE_STACK.get();
        final String resolvedPath = resolveIncludePath(rawPath, manager, stack);

        if (stack.contains(resolvedPath) || stack.contains(rawPath))
        {
            final StringBuilder sb = new StringBuilder();
            for (final String s : stack)
            {
                sb.append(s).append(" -> ");
            }
            sb.append(resolvedPath);
            throw new IOException("Circular dynamic inclusion detected: " + sb.toString());
        }

        stack.add(resolvedPath);
        try
        {
            final AiSession session = (AiSession) this.context.getTransientData().get(ExecutionContext.KEY_SESSION);
            if (session == null)
            {
                throw new IllegalStateException("IncludeAction requires an AiSession in the execution context transient data");
            }

            final PlaybookParser parser = new YamlPlaybookParser();
            final Playbook playbook = parser.parse(resolvedPath, manager);
            final List<PlaybookStep> playbookSteps = playbook.getSteps();

            final PlaybookStep currentStep = (PlaybookStep) this.context.getTransientData().get(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP);
            if (currentStep != null && playbookSteps != null)
            {
                final String normalizedResolved = resolvedPath.replace('\\', '/');
                final int lastSlash = normalizedResolved.lastIndexOf('/');
                final String resolvedFileName = lastSlash >= 0 ? normalizedResolved.substring(lastSlash + 1) : normalizedResolved;
                for (final PlaybookStep subStep : playbookSteps)
                {
                    subStep.setParent(currentStep);
                    populateMissingSourceMetadata(subStep, normalizedResolved, resolvedFileName);
                    if (!currentStep.getSubSteps().contains(subStep))
                    {
                        currentStep.getSubSteps().add(subStep);
                    }
                }
            }

            // Push steps onto the stack in reverse order so they execute in the correct order (LIFO)
            for (int i = playbookSteps.size() - 1; i >= 0; i--)
            {
                final PlaybookStep subStep = playbookSteps.get(i);
                if (currentStep != null && subStep.getParent() == null)
                {
                    subStep.setParent(currentStep);
                }
                final PipelineStep pipelineStep = ExecuteActionsStep.mapPlaybookStepToPipelineStep(subStep, session, this.context);
                this.context.pushStep(pipelineStep);
            }
        }
        finally
        {
            stack.remove(stack.size() - 1);
        }
    }

    private String resolveIncludePath(final String path, final PlaybookResourceManager manager, final List<String> stack)
    {
        if (resourceExists(path, manager))
        {
            return path;
        }

        final List<String> candidateParents = new ArrayList<>();

        if (!stack.isEmpty())
        {
            candidateParents.add(stack.get(stack.size() - 1));
        }

        final PlaybookStep currentStep = (PlaybookStep) this.context.getTransientData().get(ExecutionContext.KEY_CURRENT_PLAYBOOK_STEP);
        final Set<PlaybookStep> visitedSteps = Collections.newSetFromMap(new IdentityHashMap<>());
        for (PlaybookStep stepCursor = currentStep; stepCursor != null && visitedSteps.add(stepCursor); stepCursor = stepCursor.getParent())
        {
            if (stepCursor.getSourcePath() != null && !stepCursor.getSourcePath().isBlank())
            {
                candidateParents.add(stepCursor.getSourcePath());
            }
            if (stepCursor.getSourceFile() != null && !stepCursor.getSourceFile().isBlank())
            {
                candidateParents.add(stepCursor.getSourceFile());
            }
        }

        final Object playbookFileObj = this.context.getTransientData().get("playbookFile");
        if (playbookFileObj instanceof String pb && !pb.isBlank())
        {
            candidateParents.add(pb);
        }

        final Object yamlSourceObj = this.context.getTransientData().get("yamlSource");
        if (yamlSourceObj instanceof String ys && !ys.isBlank())
        {
            candidateParents.add(ys);
        }

        if (Neodymium.getData() != null && Neodymium.getData().exists("neodymium.sourceFile"))
        {
            final String sf = Neodymium.getData().asString("neodymium.sourceFile");
            if (sf != null && !sf.isBlank())
            {
                candidateParents.add(sf);
            }
        }

        final String testdataSourceFile = Neodymium.getTestdataSourceFile();
        if (testdataSourceFile != null && !testdataSourceFile.isBlank())
        {
            candidateParents.add(testdataSourceFile);
        }

        for (final String parent : candidateParents)
        {
            if (parent != null && !parent.isBlank())
            {
                final String resolved = manager.resolveInclude(parent, path);
                if (resourceExists(resolved, manager))
                {
                    return resolved;
                }
            }
        }

        return path;
    }

    private static void populateMissingSourceMetadata(final PlaybookStep step, final String resolvedPath, final String resolvedFileName)
    {
        if (step == null)
        {
            return;
        }
        if (step.getSourceFile() == null || step.getSourceFile().isBlank())
        {
            step.setSourceFile(resolvedFileName);
        }
        if (step.getSourcePath() == null || step.getSourcePath().isBlank())
        {
            step.setSourcePath(resolvedPath);
        }
        if (step.hasSubSteps())
        {
            for (final PlaybookStep nested : step.getSubSteps())
            {
                populateMissingSourceMetadata(nested, resolvedPath, resolvedFileName);
            }
        }
    }

    private boolean resourceExists(final String identifier, final PlaybookResourceManager manager)
    {
        if (identifier == null || identifier.isBlank())
        {
            return false;
        }
        try (final InputStream in = manager.read(identifier))
        {
            return in != null;
        }
        catch (final Exception ignored)
        {
            return false;
        }
    }
}
