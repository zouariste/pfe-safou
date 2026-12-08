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
package de.uni_passau.fim.se2.api;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import de.uni_passau.fim.se2.api.dto.SaveCodingSpecificationRequest;
import de.uni_passau.fim.se2.application.service.CodingActivityService;
import de.uni_passau.fim.se2.domain.entities.CodingActivityAttemptDTO;
import de.uni_passau.fim.se2.domain.entities.CodingActivityState;
import de.uni_passau.fim.se2.domain.entities.CodingSpecificationDTO;
import de.uni_passau.fim.se2.domain.exceptions.NotFoundException;
import lombok.RequiredArgsConstructor;

/**
 * Specification phase of the AI-first coding activity. Every path requires a logged-in user; the service takes that
 * user from the security context.
 */
@RestController
@RequestMapping("/api/ai-coding")
@RequiredArgsConstructor
public class AiCodingController {

    private final CodingActivityService codingActivityService;

    /**
     * The caller's current attempt and its newest specification, if they have started one.
     *
     * @return 200 with the attempt, or 404 when this student has none
     */
    @GetMapping("/attempts/current")
    public ResponseEntity<CodingActivityState> currentAttempt() {
        return codingActivityService.currentAttempt()
            .map(ResponseEntity::ok)
            .orElseThrow(() -> new NotFoundException("No coding activity attempt."));
    }

    /**
     * Starts an attempt for the authenticated student.
     *
     * @return 201 with the new attempt id and no specification
     */
    @PostMapping("/attempts")
    public ResponseEntity<CodingActivityState> startAttempt() {
        CodingActivityAttemptDTO attempt = codingActivityService.startAttempt();
        CodingActivityState body = new CodingActivityState(attempt.getId(), null);
        return ResponseEntity.status(HttpStatus.CREATED).body(body);
    }

    /**
     * Stores a new specification version on an attempt the caller owns.
     *
     * @param attemptId the attempt
     * @param request   the specification
     * @return 201 with the stored version
     */
    @PostMapping("/attempts/{attemptId}/specifications")
    public ResponseEntity<CodingSpecificationDTO> saveSpecification(
        @PathVariable UUID attemptId,
        @RequestBody SaveCodingSpecificationRequest request
    ) {
        CodingSpecificationDTO saved = codingActivityService.saveSpecification(attemptId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    /**
     * The newest specification on an attempt the caller owns.
     *
     * @param attemptId the attempt
     * @return 200 with that specification
     */
    @GetMapping("/attempts/{attemptId}/specifications/latest")
    public ResponseEntity<CodingSpecificationDTO> latestSpecification(@PathVariable UUID attemptId) {
        return ResponseEntity.ok(codingActivityService.latestSpecification(attemptId));
    }
}
