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

/**
 * Compile-time JPQL query fragments and sentinel definitions shared across
 * {@link TestRunRepository} filtered read and count queries.
 *
 * @author AI-generated: Neon
 * @author Xceptance GmbH 2026
 */
final class TestRunRepositoryQueries
{
    /**
     * Lowercase placeholder batch/suite names excluded when resolving effective batch names.
     * Kept in sync with {@link AuraReportDataService#isRealBatch(String)}.
     */
    static final String SENTINEL_BATCH_NAMES = "('', 'default', 'unknown', 'queue', 'suite', 'all', 'n/a')";

    private static final String TAG_DERIVED_BATCH_PREFIX =
        "      LOWER(TRIM(COALESCE(r.batchName, ''))) IN " + SENTINEL_BATCH_NAMES + "\n"
        + "      AND EXISTS (\n"
        + "        SELECT t.runId FROM TestRunTagEntity t\n"
        + "        WHERE t.runId = r.id\n"
        + "          AND LOWER(TRIM(t.tagKey)) IN ('suite', 'batch')\n"
        + "          AND LOWER(TRIM(COALESCE(t.tagValue, ''))) NOT IN " + SENTINEL_BATCH_NAMES + "\n"
        + "          AND LOWER(t.tagValue) LIKE ";

    private static final String TAG_DERIVED_BATCH_SUFFIX = " ESCAPE '!'\n      )\n";

    /**
     * Shared JPQL {@code WHERE} clause for {@link TestRunRepository#findFilteredActiveRuns}
     * and {@link TestRunRepository#countFilteredActiveRuns}.
     */
    static final String FILTERED_ACTIVE_RUNS_WHERE =
        "WHERE r.isDeleted = false\n"
        + "  AND (:statusPattern IS NULL OR LOWER(COALESCE(r.status, '')) LIKE :statusPattern ESCAPE '!')\n"
        + "  AND (\n"
        + "    :batchPattern IS NULL\n"
        + "    OR LOWER(COALESCE(r.batchName, '')) LIKE :batchPattern ESCAPE '!'\n"
        + "    OR (\n"
        + TAG_DERIVED_BATCH_PREFIX + ":batchPattern" + TAG_DERIVED_BATCH_SUFFIX
        + "    )\n"
        + "  )\n"
        + "  AND (\n"
        + "    :searchPattern IS NULL\n"
        + "    OR LOWER(COALESCE(r.id, '')) LIKE :searchPattern ESCAPE '!'\n"
        + "    OR LOWER(COALESCE(r.batchName, '')) LIKE :searchPattern ESCAPE '!'\n"
        + "    OR LOWER(COALESCE(r.environment, '')) LIKE :searchPattern ESCAPE '!'\n"
        + "    OR LOWER(COALESCE(r.browsersCsv, '')) LIKE :searchPattern ESCAPE '!'\n"
        + "    OR LOWER(COALESCE(r.localesCsv, '')) LIKE :searchPattern ESCAPE '!'\n"
        + "    OR LOWER(COALESCE(r.areasCsv, '')) LIKE :searchPattern ESCAPE '!'\n"
        + "    OR LOWER(COALESCE(r.runComment, '')) LIKE :searchPattern ESCAPE '!'\n"
        + "    OR (\n"
        + TAG_DERIVED_BATCH_PREFIX + ":searchPattern" + TAG_DERIVED_BATCH_SUFFIX
        + "    )\n"
        + "  )";

    private TestRunRepositoryQueries()
    {
    }
}
