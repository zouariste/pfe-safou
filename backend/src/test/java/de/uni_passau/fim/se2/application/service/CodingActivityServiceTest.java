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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import de.uni_passau.fim.se2.api.dto.SaveCodingSpecificationRequest;
import de.uni_passau.fim.se2.domain.entities.CodingActivityAttemptDTO;
import de.uni_passau.fim.se2.domain.entities.CodingSpecificationDTO;
import de.uni_passau.fim.se2.domain.exceptions.DomainValidationException;
import de.uni_passau.fim.se2.domain.exceptions.NotFoundException;
import de.uni_passau.fim.se2.domain.interfaces.CodingActivityRepository;

/**
 * Saving a specification, and the checks that have to hold before a row is written.
 *
 * <p>
 * The student id comes only from {@link OwnershipService}. The request type has nowhere to put one, and an attempt
 * owned by someone else is refused before a new version is appended.
 */
class CodingActivityServiceTest {

    private static final UUID STUDENT = UUID.randomUUID();

    private static final UUID OTHER = UUID.randomUUID();

    private InMemoryCodingActivityRepository repository;

    private OwnershipService ownership;

    private CodingActivityService service;

    @BeforeEach
    void setUp() {
        repository = new InMemoryCodingActivityRepository();
        ownership = mock(OwnershipService.class);
        when(ownership.getCurrentUserId()).thenReturn(STUDENT);
        service = new CodingActivityService(repository, ownership);
    }

    @Test
    @DisplayName("a save is stored for the authenticated student, not for an id in the request")
    void savesASpecificationForTheAuthenticatedStudent() {
        UUID attemptId = service.startAttempt().getId();
        assertEquals(STUDENT, repository.findAttempt(attemptId).orElseThrow().getUserId());

        CodingSpecificationDTO saved = service.saveSpecification(
            attemptId, request("  Sum two numbers  ", "Two integers", "Their sum", "   ")
        );

        assertAll(
            () -> assertEquals(1, saved.getVersion()),
            () -> assertEquals(attemptId, saved.getAttemptId()),
            () -> assertEquals("Sum two numbers", saved.getProblemDescription()),
            () -> assertEquals("Two integers", saved.getInputDescription()),
            () -> assertEquals("Their sum", saved.getExpectedOutput()),
            () -> assertNull(saved.getConstraints()),
            () -> assertEquals("2 3", saved.getExamples().get(0).getInput()),
            () -> assertEquals("5", saved.getExamples().get(0).getExpectedOutput())
        );
    }

    @Test
    @DisplayName("a missing problem description is rejected and nothing is stored")
    void missingProblemDescriptionIsRejected() {
        assertRejected(request("  ", "numbers", "their sum", null), "Problem description is required.");
    }

    @Test
    @DisplayName("a missing input description is rejected and nothing is stored")
    void missingInputDescriptionIsRejected() {
        assertRejected(request("Sum", " ", "their sum", null), "Input description is required.");
    }

    @Test
    @DisplayName("a missing expected output is rejected and nothing is stored")
    void missingExpectedOutputIsRejected() {
        assertRejected(request("Sum", "numbers", null, null), "Expected output is required.");
    }

    @Test
    @DisplayName("a specification without examples is rejected")
    void missingExamplesAreRejected() {
        SaveCodingSpecificationRequest body = request("Sum", "numbers", "their sum", null);
        body.setExamples(List.of());
        assertRejected(body, "At least one input/expected-output example is required.");
    }

    @Test
    @DisplayName("an example needs both an input and an expected output")
    void incompleteExampleIsRejected() {
        SaveCodingSpecificationRequest body = request("Sum", "numbers", "their sum", null);
        body.setExamples(List.of(example("2 3", "  ")));
        assertRejected(body, "Each example needs an input and an expected output.");
    }

    @Test
    @DisplayName("a null example is rejected")
    void nullExampleIsRejected() {
        SaveCodingSpecificationRequest body = request("Sum", "numbers", "their sum", null);
        body.setExamples(new ArrayList<>());
        body.getExamples().add(null);
        assertRejected(body, "Each example needs an input and an expected output.");
    }

    @Test
    @DisplayName("an anonymous caller cannot start, save, or read an attempt")
    void unauthenticatedRequestsAreRejected() {
        UUID attemptId = service.startAttempt().getId();
        when(ownership.getCurrentUserId()).thenReturn(null);
        SaveCodingSpecificationRequest body = request("Sum", "numbers", "their sum", null);

        assertAll(
            () -> assertThrows(AccessDeniedException.class, service::startAttempt),
            () -> assertThrows(AccessDeniedException.class, service::currentAttempt),
            () -> assertThrows(AccessDeniedException.class, () -> service.latestSpecification(attemptId)),
            () -> assertThrows(AccessDeniedException.class, () -> service.saveSpecification(attemptId, body))
        );
    }

    @Test
    @DisplayName("another student cannot read or extend the attempt, and the saved version stays")
    void anotherStudentsAttemptIsRefused() {
        UUID attemptId = service.startAttempt().getId();
        service.saveSpecification(attemptId, request("First", "in", "out", null));
        when(ownership.getCurrentUserId()).thenReturn(OTHER);

        assertThrows(
            AccessDeniedException.class,
            () -> service.saveSpecification(attemptId, request("Stolen", "in", "out", null))
        );
        assertThrows(AccessDeniedException.class, () -> service.latestSpecification(attemptId));
        assertTrue(service.currentAttempt().isEmpty());
        assertEquals(1, repository.versionsOf(attemptId).size());
        assertEquals("First", repository.versionsOf(attemptId).get(0).getProblemDescription());
    }

    @Test
    @DisplayName("the specification that was saved is the one a later read returns")
    void returnsTheSpecificationThatWasSaved() {
        UUID attemptId = service.startAttempt().getId();
        CodingSpecificationDTO saved = service.saveSpecification(
            attemptId, request("Sum two numbers", "Two integers", "Their sum", "Non-negative")
        );

        CodingSpecificationDTO loaded = service.latestSpecification(attemptId);
        CodingSpecificationDTO onTheAttempt = service.currentAttempt().orElseThrow().getSpecification();

        assertEquals(saved.getId(), loaded.getId());
        assertEquals("Non-negative", loaded.getConstraints());
        assertEquals("Sum two numbers", onTheAttempt.getProblemDescription());
        assertEquals(1, onTheAttempt.getExamples().size());
    }

    @Test
    @DisplayName("saving again keeps the previous version and returns the new one")
    void aLaterSaveKeepsTheEarlierVersion() {
        UUID attemptId = service.startAttempt().getId();
        service.saveSpecification(attemptId, request("First", "in", "out", null));
        CodingSpecificationDTO latest = service.saveSpecification(attemptId, request("Second", "in", "out", null));

        List<CodingSpecificationDTO> versions = repository.versionsOf(attemptId);
        assertEquals(2, versions.size());
        assertEquals(1, versions.get(0).getVersion());
        assertEquals("First", versions.get(0).getProblemDescription());
        assertEquals(2, latest.getVersion());
        assertEquals("Second", service.latestSpecification(attemptId).getProblemDescription());
    }

    @Test
    @DisplayName("an unknown attempt is not found, rather than treated as someone else's")
    void unknownAttemptIsNotFound() {
        assertThrows(NotFoundException.class, () -> service.latestSpecification(UUID.randomUUID()));
    }

    private void assertRejected(SaveCodingSpecificationRequest body, String message) {
        UUID attemptId = service.startAttempt().getId();
        DomainValidationException ex = assertThrows(
            DomainValidationException.class, () -> service.saveSpecification(attemptId, body)
        );
        assertEquals(message, ex.getMessage());
        assertTrue(repository.versionsOf(attemptId).isEmpty());
    }

    private static SaveCodingSpecificationRequest request(
        String problem, String input, String output, String constraints
    ) {
        SaveCodingSpecificationRequest body = new SaveCodingSpecificationRequest();
        body.setProblemDescription(problem);
        body.setInputDescription(input);
        body.setExpectedOutput(output);
        body.setConstraints(constraints);
        body.setExamples(List.of(example("2 3", "5")));
        return body;
    }

    private static SaveCodingSpecificationRequest.Example example(String input, String expectedOutput) {
        SaveCodingSpecificationRequest.Example row = new SaveCodingSpecificationRequest.Example();
        row.setInput(input);
        row.setExpectedOutput(expectedOutput);
        return row;
    }

    /**
     * Append-only stand-in for the Postgres DAO: a second save is a new version, and the first row is left as it was.
     */
    private static final class InMemoryCodingActivityRepository implements CodingActivityRepository {

        private final Map<UUID, CodingActivityAttemptDTO> attempts = new HashMap<>();

        private final Map<UUID, List<CodingSpecificationDTO>> specifications = new HashMap<>();

        @Override
        public CodingActivityAttemptDTO insertAttempt(UUID userId) {
            CodingActivityAttemptDTO attempt = CodingActivityAttemptDTO.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
            attempts.put(attempt.getId(), attempt);
            return attempt;
        }

        @Override
        public Optional<CodingActivityAttemptDTO> findAttempt(UUID attemptId) {
            return Optional.ofNullable(attempts.get(attemptId));
        }

        @Override
        public Optional<CodingActivityAttemptDTO> findLatestAttempt(UUID userId) {
            return attempts.values().stream()
                .filter(attempt -> userId.equals(attempt.getUserId()))
                .max(Comparator.comparing(CodingActivityAttemptDTO::getUpdatedAt));
        }

        @Override
        public CodingSpecificationDTO insertSpecification(CodingSpecificationDTO specification) {
            List<CodingSpecificationDTO> versions = specifications.computeIfAbsent(
                specification.getAttemptId(), ignored -> new ArrayList<>()
            );
            int next = versions.stream().mapToInt(CodingSpecificationDTO::getVersion).max().orElse(0) + 1;
            CodingSpecificationDTO stored = CodingSpecificationDTO.builder()
                .id(UUID.randomUUID())
                .attemptId(specification.getAttemptId())
                .version(next)
                .problemDescription(specification.getProblemDescription())
                .inputDescription(specification.getInputDescription())
                .expectedOutput(specification.getExpectedOutput())
                .constraints(specification.getConstraints())
                .examples(List.copyOf(specification.getExamples()))
                .createdAt(LocalDateTime.now())
                .build();
            versions.add(stored);
            attempts.get(specification.getAttemptId()).setUpdatedAt(LocalDateTime.now());
            return stored;
        }

        @Override
        public Optional<CodingSpecificationDTO> findLatestSpecification(UUID attemptId) {
            return versionsOf(attemptId).stream().max(Comparator.comparingInt(CodingSpecificationDTO::getVersion));
        }

        List<CodingSpecificationDTO> versionsOf(UUID attemptId) {
            return List.copyOf(specifications.getOrDefault(attemptId, List.of()));
        }
    }
}
