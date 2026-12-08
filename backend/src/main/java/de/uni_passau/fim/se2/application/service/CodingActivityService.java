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
package de.uni_passau.fim.se2.application.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.uni_passau.fim.se2.api.dto.SaveCodingSpecificationRequest;
import de.uni_passau.fim.se2.domain.entities.CodingActivityAttemptDTO;
import de.uni_passau.fim.se2.domain.entities.CodingActivityState;
import de.uni_passau.fim.se2.domain.entities.CodingSpecificationDTO;
import de.uni_passau.fim.se2.domain.entities.CodingSpecificationExample;
import de.uni_passau.fim.se2.domain.exceptions.DomainValidationException;
import de.uni_passau.fim.se2.domain.exceptions.NotFoundException;
import de.uni_passau.fim.se2.domain.interfaces.CodingActivityRepository;
import lombok.RequiredArgsConstructor;

/**
 * Specification phase of the AI-first coding activity.
 *
 * <p>
 * The student is always {@link OwnershipService#getCurrentUserId()}. Nothing in the request is allowed to name a
 * different account, and an attempt can be read or extended only by the account that owns it.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class CodingActivityService {

    static final int MAX_TEXT_LENGTH = 5000;

    static final int MAX_EXAMPLE_LENGTH = 2000;

    static final int MAX_EXAMPLES = 20;

    private final CodingActivityRepository repository;

    private final OwnershipService ownershipService;

    /**
     * The caller's most recent attempt, including its newest specification when one exists.
     *
     * @return empty when this student has not started an attempt
     */
    public Optional<CodingActivityState> currentAttempt() {
        UUID userId = requireUser();
        return repository.findLatestAttempt(userId).map(
            attempt -> new CodingActivityState(
                attempt.getId(),
                repository.findLatestSpecification(attempt.getId()).orElse(null)
            )
        );
    }

    /**
     * Opens a new attempt owned by the authenticated student.
     *
     * @return the attempt, with no specification yet
     */
    public CodingActivityAttemptDTO startAttempt() {
        return repository.insertAttempt(requireUser());
    }

    /**
     * Appends a specification version. Earlier versions of the same attempt stay stored.
     *
     * @param attemptId the student's attempt
     * @param request   the specification text
     * @return the version that was just stored
     */
    public CodingSpecificationDTO saveSpecification(UUID attemptId, SaveCodingSpecificationRequest request) {
        UUID userId = requireUser();
        requireOwnAttempt(attemptId, userId);
        return repository.insertSpecification(toSpecification(attemptId, request));
    }

    /**
     * The newest specification on an attempt the caller owns.
     *
     * @param attemptId the student's attempt
     * @return that specification
     */
    public CodingSpecificationDTO latestSpecification(UUID attemptId) {
        UUID userId = requireUser();
        requireOwnAttempt(attemptId, userId);
        return repository.findLatestSpecification(attemptId)
            .orElseThrow(() -> new NotFoundException("No specification has been saved for this attempt."));
    }

    /**
     * @return the authenticated user's id
     */
    private UUID requireUser() {
        UUID userId = ownershipService.getCurrentUserId();
        if (userId == null) {
            throw new AccessDeniedException("Authentication required.");
        }
        return userId;
    }

    /**
     * @param attemptId the attempt named by the client
     * @param userId    the authenticated student
     */
    private void requireOwnAttempt(UUID attemptId, UUID userId) {
        if (attemptId == null) {
            throw new DomainValidationException("Attempt id is required.");
        }
        CodingActivityAttemptDTO attempt = repository.findAttempt(attemptId)
            .orElseThrow(() -> new NotFoundException("Coding activity attempt not found."));
        if (!userId.equals(attempt.getUserId())) {
            throw new AccessDeniedException("You do not have access to this coding activity attempt.");
        }
    }

    private CodingSpecificationDTO toSpecification(UUID attemptId, SaveCodingSpecificationRequest request) {
        if (request == null) {
            throw new DomainValidationException("Specification is required.");
        }
        return CodingSpecificationDTO.builder()
            .attemptId(attemptId)
            .problemDescription(requireText(request.getProblemDescription(), "Problem description"))
            .inputDescription(requireText(request.getInputDescription(), "Input description"))
            .expectedOutput(requireText(request.getExpectedOutput(), "Expected output"))
            .constraints(optionalText(request.getConstraints(), "Constraints"))
            .examples(requireExamples(request.getExamples()))
            .build();
    }

    private static String requireText(String value, String label) {
        if (value == null || value.isBlank()) {
            throw new DomainValidationException(label + " is required.");
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_TEXT_LENGTH) {
            throw new DomainValidationException(label + " is too long.");
        }
        return trimmed;
    }

    private static String optionalText(String value, String label) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_TEXT_LENGTH) {
            throw new DomainValidationException(label + " is too long.");
        }
        return trimmed;
    }

    private static List<CodingSpecificationExample> requireExamples(
        List<SaveCodingSpecificationRequest.Example> examples
    ) {
        if (examples == null || examples.isEmpty()) {
            throw new DomainValidationException("At least one input/expected-output example is required.");
        }
        if (examples.size() > MAX_EXAMPLES) {
            throw new DomainValidationException("At most " + MAX_EXAMPLES + " examples are allowed.");
        }
        List<CodingSpecificationExample> cleaned = new ArrayList<>();
        for (SaveCodingSpecificationRequest.Example example : examples) {
            cleaned.add(requireExample(example));
        }
        return List.copyOf(cleaned);
    }

    private static CodingSpecificationExample requireExample(SaveCodingSpecificationRequest.Example example) {
        if (example == null || isBlank(example.getInput()) || isBlank(example.getExpectedOutput())) {
            throw new DomainValidationException("Each example needs an input and an expected output.");
        }
        String input = example.getInput().trim();
        String expectedOutput = example.getExpectedOutput().trim();
        if (input.length() > MAX_EXAMPLE_LENGTH || expectedOutput.length() > MAX_EXAMPLE_LENGTH) {
            throw new DomainValidationException("An example is too long.");
        }
        return CodingSpecificationExample.builder().input(input).expectedOutput(expectedOutput).build();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
