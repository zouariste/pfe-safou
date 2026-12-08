/*
 * Copyright (C) 2026 CodeOwl contributors
 *
 * This file is part of CodeOwl.
 *
 * CodeOwl is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at
 * your option) any later version.
 *
 * CodeOwl is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with CodeOwl. If not, see <http://www.gnu.org/licenses/>.
 */
package de.uni_passau.fim.se2.domain.interfaces;

import java.util.Optional;
import java.util.UUID;

import de.uni_passau.fim.se2.domain.entities.CodingActivityAttemptDTO;
import de.uni_passau.fim.se2.domain.entities.CodingSpecificationDTO;

/**
 * Persistence for AI-first coding attempts and their specification versions.
 *
 * <p>
 * Specification rows are append-only. {@link #insertSpecification} assigns the next version and does not update an
 * earlier one.
 */
public interface CodingActivityRepository {

    /**
     * Opens an attempt for the given account.
     *
     * @param userId the authenticated student
     * @return the stored attempt
     */
    CodingActivityAttemptDTO insertAttempt(UUID userId);

    /**
     * @param attemptId the attempt
     * @return the attempt, or empty when no such row exists
     */
    Optional<CodingActivityAttemptDTO> findAttempt(UUID attemptId);

    /**
     * The attempt this student most recently saved a specification on, or the one they started if they have not saved
     * yet. Empty when they have never started one.
     *
     * @param userId the authenticated student
     * @return that attempt, or empty
     */
    Optional<CodingActivityAttemptDTO> findLatestAttempt(UUID userId);

    /**
     * Inserts the next specification version for the attempt and marks the attempt as just updated.
     *
     * <p>
     * {@code specification.version} is ignored. The stored version is one higher than the highest version already on
     * the attempt, starting at 1.
     *
     * @param specification the text to store; its attempt id must already exist
     * @return the row as stored, including its id and version
     */
    CodingSpecificationDTO insertSpecification(CodingSpecificationDTO specification);

    /**
     * @param attemptId the attempt
     * @return the highest version saved for it, or empty when nothing has been saved
     */
    Optional<CodingSpecificationDTO> findLatestSpecification(UUID attemptId);
}
