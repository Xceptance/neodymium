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

import com.xceptance.aura.report.entity.TestRunEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Spring Data JPA Repository for {@link TestRunEntity}.
 *
 * @author Xceptance GmbH 2026
 */
@Repository
public interface TestRunRepository extends JpaRepository<TestRunEntity, String>
{
    List<TestRunEntity> findByBatchNameAndIsDeletedFalseOrderByStartTimeMsDesc(String batchName);

    List<TestRunEntity> findByIsDeletedFalseOrderByStartTimeMsDesc();

    List<TestRunEntity> findByIsDeletedFalseOrderByStartTimeMsDesc(Pageable pageable);

    List<TestRunEntity> findByStatusIgnoreCaseAndIsDeletedFalseOrderByStartTimeMsDesc(String status, Pageable pageable);

    long countByIsDeletedFalse();

    Optional<TestRunEntity> findByIdAndIsDeletedFalse(String id);

    @Query("SELECT DISTINCT r.browsersCsv FROM TestRunEntity r WHERE r.isDeleted = false AND r.browsersCsv IS NOT NULL AND TRIM(r.browsersCsv) <> ''")
    List<String> findDistinctBrowsersCsvByIsDeletedFalse();

    @Query("SELECT DISTINCT r.localesCsv FROM TestRunEntity r WHERE r.isDeleted = false AND r.localesCsv IS NOT NULL AND TRIM(r.localesCsv) <> ''")
    List<String> findDistinctLocalesCsvByIsDeletedFalse();

    @Query("SELECT DISTINCT r.environment FROM TestRunEntity r WHERE r.isDeleted = false AND r.environment IS NOT NULL AND TRIM(r.environment) <> ''")
    List<String> findDistinctEnvironmentsByIsDeletedFalse();

    @Query("SELECT DISTINCT r.areasCsv FROM TestRunEntity r WHERE r.isDeleted = false AND r.areasCsv IS NOT NULL AND TRIM(r.areasCsv) <> ''")
    List<String> findDistinctAreasCsvByIsDeletedFalse();

    @Query("SELECT DISTINCT r.batchName FROM TestRunEntity r WHERE r.isDeleted = false AND r.batchName IS NOT NULL AND TRIM(r.batchName) <> ''")
    List<String> findDistinctBatchNamesByIsDeletedFalse();

    /**
     * Queries non-deleted test runs filtered by optional SQL LIKE patterns for status, effective batch/suite,
     * and free-text search, ordered newest first and bounded by {@code pageable}.
     *
     * @param statusPattern escaped lowercase LIKE pattern for status, or {@code null}
     * @param batchPattern escaped lowercase LIKE pattern for raw or tag-derived batch/suite, or {@code null}
     * @param searchPattern escaped lowercase LIKE pattern for keyword search, or {@code null}
     * @param pageable pagination slice
     * @return bounded list of matching runs
     */
    @Query("""
        SELECT r FROM TestRunEntity r
        WHERE r.isDeleted = false
          AND (:statusPattern IS NULL OR LOWER(COALESCE(r.status, '')) LIKE :statusPattern ESCAPE '!')
          AND (
            :batchPattern IS NULL
            OR LOWER(COALESCE(r.batchName, '')) LIKE :batchPattern ESCAPE '!'
            OR (
              LOWER(TRIM(COALESCE(r.batchName, ''))) IN ('', 'default', 'unknown', 'queue', 'suite', 'all', 'n/a')
              AND EXISTS (
                SELECT t.runId FROM TestRunTagEntity t
                WHERE t.runId = r.id
                  AND LOWER(TRIM(t.tagKey)) IN ('suite', 'batch')
                  AND LOWER(TRIM(COALESCE(t.tagValue, ''))) NOT IN ('', 'default', 'unknown', 'queue', 'suite', 'all', 'n/a')
                  AND LOWER(t.tagValue) LIKE :batchPattern ESCAPE '!'
              )
            )
          )
          AND (
            :searchPattern IS NULL
            OR LOWER(COALESCE(r.id, '')) LIKE :searchPattern ESCAPE '!'
            OR LOWER(COALESCE(r.batchName, '')) LIKE :searchPattern ESCAPE '!'
            OR LOWER(COALESCE(r.environment, '')) LIKE :searchPattern ESCAPE '!'
            OR LOWER(COALESCE(r.browsersCsv, '')) LIKE :searchPattern ESCAPE '!'
            OR LOWER(COALESCE(r.localesCsv, '')) LIKE :searchPattern ESCAPE '!'
            OR LOWER(COALESCE(r.areasCsv, '')) LIKE :searchPattern ESCAPE '!'
            OR LOWER(COALESCE(r.runComment, '')) LIKE :searchPattern ESCAPE '!'
            OR (
              LOWER(TRIM(COALESCE(r.batchName, ''))) IN ('', 'default', 'unknown', 'queue', 'suite', 'all', 'n/a')
              AND EXISTS (
                SELECT t.runId FROM TestRunTagEntity t
                WHERE t.runId = r.id
                  AND LOWER(TRIM(t.tagKey)) IN ('suite', 'batch')
                  AND LOWER(TRIM(COALESCE(t.tagValue, ''))) NOT IN ('', 'default', 'unknown', 'queue', 'suite', 'all', 'n/a')
                  AND LOWER(t.tagValue) LIKE :searchPattern ESCAPE '!'
              )
            )
          )
        ORDER BY r.startTimeMs DESC
        """)
    List<TestRunEntity> findFilteredActiveRuns(
        @Param("statusPattern") String statusPattern,
        @Param("batchPattern") String batchPattern,
        @Param("searchPattern") String searchPattern,
        Pageable pageable);

    /**
     * Counts non-deleted test runs matching optional SQL LIKE patterns for status, effective batch/suite,
     * and free-text search.
     *
     * @param statusPattern escaped lowercase LIKE pattern for status, or {@code null}
     * @param batchPattern escaped lowercase LIKE pattern for raw or tag-derived batch/suite, or {@code null}
     * @param searchPattern escaped lowercase LIKE pattern for keyword search, or {@code null}
     * @return total count of matching runs
     */
    @Query("""
        SELECT COUNT(r) FROM TestRunEntity r
        WHERE r.isDeleted = false
          AND (:statusPattern IS NULL OR LOWER(COALESCE(r.status, '')) LIKE :statusPattern ESCAPE '!')
          AND (
            :batchPattern IS NULL
            OR LOWER(COALESCE(r.batchName, '')) LIKE :batchPattern ESCAPE '!'
            OR (
              LOWER(TRIM(COALESCE(r.batchName, ''))) IN ('', 'default', 'unknown', 'queue', 'suite', 'all', 'n/a')
              AND EXISTS (
                SELECT t.runId FROM TestRunTagEntity t
                WHERE t.runId = r.id
                  AND LOWER(TRIM(t.tagKey)) IN ('suite', 'batch')
                  AND LOWER(TRIM(COALESCE(t.tagValue, ''))) NOT IN ('', 'default', 'unknown', 'queue', 'suite', 'all', 'n/a')
                  AND LOWER(t.tagValue) LIKE :batchPattern ESCAPE '!'
              )
            )
          )
          AND (
            :searchPattern IS NULL
            OR LOWER(COALESCE(r.id, '')) LIKE :searchPattern ESCAPE '!'
            OR LOWER(COALESCE(r.batchName, '')) LIKE :searchPattern ESCAPE '!'
            OR LOWER(COALESCE(r.environment, '')) LIKE :searchPattern ESCAPE '!'
            OR LOWER(COALESCE(r.browsersCsv, '')) LIKE :searchPattern ESCAPE '!'
            OR LOWER(COALESCE(r.localesCsv, '')) LIKE :searchPattern ESCAPE '!'
            OR LOWER(COALESCE(r.areasCsv, '')) LIKE :searchPattern ESCAPE '!'
            OR LOWER(COALESCE(r.runComment, '')) LIKE :searchPattern ESCAPE '!'
            OR (
              LOWER(TRIM(COALESCE(r.batchName, ''))) IN ('', 'default', 'unknown', 'queue', 'suite', 'all', 'n/a')
              AND EXISTS (
                SELECT t.runId FROM TestRunTagEntity t
                WHERE t.runId = r.id
                  AND LOWER(TRIM(t.tagKey)) IN ('suite', 'batch')
                  AND LOWER(TRIM(COALESCE(t.tagValue, ''))) NOT IN ('', 'default', 'unknown', 'queue', 'suite', 'all', 'n/a')
                  AND LOWER(t.tagValue) LIKE :searchPattern ESCAPE '!'
              )
            )
          )
        """)
    long countFilteredActiveRuns(
        @Param("statusPattern") String statusPattern,
        @Param("batchPattern") String batchPattern,
        @Param("searchPattern") String searchPattern);
}
