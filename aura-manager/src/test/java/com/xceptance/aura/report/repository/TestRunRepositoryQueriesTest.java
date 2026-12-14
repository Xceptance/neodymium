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
package com.xceptance.aura.report.repository;

import com.xceptance.aura.report.service.AuraReportDataService;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Unit tests verifying consistency between JPQL constants in {@link TestRunRepositoryQueries}
 * and Java sentinel rules in {@link AuraReportDataService}.
 *
 * @author AI-generated: Neon
 * @author Xceptance GmbH 2026
 */
public final class TestRunRepositoryQueriesTest
{
    private static final Pattern QUOTED_LITERAL_PATTERN = Pattern.compile("'([^']*)'");

    @Test
    public void testSentinelBatchNamesMatchIsRealBatch()
    {
        final List<String> sentinels = new ArrayList<>();
        final Matcher matcher = QUOTED_LITERAL_PATTERN.matcher(TestRunRepositoryQueries.SENTINEL_BATCH_NAMES);
        while (matcher.find())
        {
            sentinels.add(matcher.group(1));
        }

        Assertions.assertEquals(List.of("", "default", "unknown", "queue", "suite", "all", "n/a"), sentinels);
        for (final String sentinel : sentinels)
        {
            Assertions.assertFalse(AuraReportDataService.isRealBatch(sentinel),
                "Expected sentinel '" + sentinel + "' to be rejected by AuraReportDataService.isRealBatch");
        }
        Assertions.assertTrue(TestRunRepositoryQueries.FILTERED_ACTIVE_RUNS_WHERE.contains(
            "IN ('', 'default', 'unknown', 'queue', 'suite', 'all', 'n/a')"));
    }
}
