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
package com.xceptance.neodymium.aura;

import java.nio.file.Path;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Unit tests verifying workspace and runs storage decoupling on {@link AuraQueueService}.
 *
 * @author AI-generated: Gemini 4 Neon
 * @author Xceptance GmbH 2026
 */
public class AuraQueueServiceWorkspaceConfigTest
{
    @TempDir
    Path tempWorkspace;

    @TempDir
    Path tempRunsDir;

    @Test
    public void testWorkspaceRootAndRunsBaseDirResolution()
    {
        final AuraQueueService queueService = new AuraQueueService(new AuraReportingService(), new AuraInteractiveService());
        Assertions.assertNull(queueService.getWorkspaceRoot());
        Assertions.assertNull(queueService.getRunsBaseDir());

        queueService.setWorkspaceRoot(tempWorkspace);
        queueService.setRunsBaseDir(tempRunsDir);

        Assertions.assertEquals(tempWorkspace.toAbsolutePath().normalize(), queueService.getWorkspaceRoot());
        Assertions.assertEquals(tempRunsDir.toAbsolutePath().normalize(), queueService.getRunsBaseDir());

        Assertions.assertEquals(
            tempWorkspace.resolve("src/test/java/com/xceptance/neodymium/aura/sandbox").toAbsolutePath().normalize(),
            queueService.resolveWorkspaceFile("src/test/java/com/xceptance/neodymium/aura/sandbox").toPath()
        );
        Assertions.assertEquals(
            tempRunsDir.toAbsolutePath().normalize(),
            queueService.resolveEffectiveRunsDir().toPath()
        );

        final Path absoluteExternal = tempRunsDir.resolve("custom-abs");
        Assertions.assertEquals(
            absoluteExternal.toAbsolutePath().normalize(),
            queueService.resolveWorkspaceFile(absoluteExternal.toString()).toPath()
        );
    }
}
