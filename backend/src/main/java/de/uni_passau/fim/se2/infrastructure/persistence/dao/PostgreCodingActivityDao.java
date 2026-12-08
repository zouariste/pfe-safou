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
package de.uni_passau.fim.se2.infrastructure.persistence.dao;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.postgresql.util.PGobject;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import de.uni_passau.fim.se2.domain.entities.CodingActivityAttemptDTO;
import de.uni_passau.fim.se2.domain.entities.CodingSpecificationDTO;
import de.uni_passau.fim.se2.domain.entities.CodingSpecificationExample;
import de.uni_passau.fim.se2.domain.exceptions.DomainValidationException;
import de.uni_passau.fim.se2.domain.exceptions.NotFoundException;
import de.uni_passau.fim.se2.domain.interfaces.CodingActivityRepository;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Repository
public class PostgreCodingActivityDao implements CodingActivityRepository {

    private static final String ATTEMPT_COLUMNS = "id, user_id, created_at, updated_at";

    private static final String SPEC_COLUMNS = """
        id, attempt_id, version, problem_description, input_description, expected_output,
        constraints, examples::text AS examples, created_at""";

    private final JdbcTemplate jdbc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private final RowMapper<CodingActivityAttemptDTO> attemptMapper = this::mapAttempt;

    private final RowMapper<CodingSpecificationDTO> specificationMapper = this::mapSpecification;

    public PostgreCodingActivityDao(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public CodingActivityAttemptDTO insertAttempt(UUID userId) {
        if (userId == null) {
            throw new DomainValidationException("A coding activity attempt needs a student.");
        }
        String sql = """
            INSERT INTO coding_activity_attempts (user_id)
            VALUES (?)
            RETURNING id, user_id, created_at, updated_at
            """;
        return one(jdbc.query(sql, attemptMapper, userId), "coding activity attempt");
    }

    @Override
    public Optional<CodingActivityAttemptDTO> findAttempt(UUID attemptId) {
        if (attemptId == null) {
            return Optional.empty();
        }
        String sql = "SELECT " + ATTEMPT_COLUMNS + " FROM coding_activity_attempts WHERE id = ?";
        return jdbc.query(sql, attemptMapper, attemptId).stream().findFirst();
    }

    @Override
    public Optional<CodingActivityAttemptDTO> findLatestAttempt(UUID userId) {
        if (userId == null) {
            return Optional.empty();
        }
        String sql = """
            SELECT id, user_id, created_at, updated_at
            FROM coding_activity_attempts
            WHERE user_id = ?
            ORDER BY updated_at DESC, created_at DESC
            LIMIT 1
            """;
        return jdbc.query(sql, attemptMapper, userId).stream().findFirst();
    }

    @Override
    public CodingSpecificationDTO insertSpecification(CodingSpecificationDTO specification) {
        if (specification == null || specification.getAttemptId() == null) {
            throw new DomainValidationException("A specification needs an attempt.");
        }
        lockAttempt(specification.getAttemptId());

        // version is computed in the statement so two saves cannot both become version 1
        // once the attempt row lock above has ordered them.
        String sql = """
            INSERT INTO coding_activity_specifications (
                attempt_id, version, problem_description, input_description,
                expected_output, constraints, examples
            )
            VALUES (
                ?,
                (SELECT COALESCE(MAX(version), 0) + 1
                   FROM coding_activity_specifications
                  WHERE attempt_id = ?),
                ?, ?, ?, ?, ?
            )
            RETURNING id, attempt_id, version, problem_description, input_description,
                      expected_output, constraints, examples::text AS examples, created_at
            """;
        CodingSpecificationDTO stored = one(
            jdbc.query(
                sql,
                specificationMapper,
                specification.getAttemptId(),
                specification.getAttemptId(),
                specification.getProblemDescription(),
                specification.getInputDescription(),
                specification.getExpectedOutput(),
                specification.getConstraints(),
                toJsonb(specification.getExamples())
            ),
            "coding activity specification"
        );
        jdbc.update(
            "UPDATE coding_activity_attempts SET updated_at = CURRENT_TIMESTAMP WHERE id = ?",
            specification.getAttemptId()
        );
        log.debug("Stored specification version {} for attempt {}", stored.getVersion(), stored.getAttemptId());
        return stored;
    }

    @Override
    public Optional<CodingSpecificationDTO> findLatestSpecification(UUID attemptId) {
        if (attemptId == null) {
            return Optional.empty();
        }
        String sql = "SELECT " + SPEC_COLUMNS
            + " FROM coding_activity_specifications WHERE attempt_id = ? ORDER BY version DESC LIMIT 1";
        return jdbc.query(sql, specificationMapper, attemptId).stream().findFirst();
    }

    /**
     * Serialises saves of the same attempt. The caller must already be inside a transaction, which the service method
     * is.
     *
     * @param attemptId the attempt to lock
     */
    private void lockAttempt(UUID attemptId) {
        try {
            jdbc.queryForObject(
                "SELECT id FROM coding_activity_attempts WHERE id = ? FOR UPDATE",
                UUID.class,
                attemptId
            );
        }
        catch (EmptyResultDataAccessException ex) {
            throw new NotFoundException("Coding activity attempt not found.");
        }
    }

    private CodingActivityAttemptDTO mapAttempt(ResultSet rs, int rowNum) throws SQLException {
        return CodingActivityAttemptDTO.builder()
            .id(rs.getObject("id", UUID.class))
            .userId(rs.getObject("user_id", UUID.class))
            .createdAt(readTime(rs, "created_at"))
            .updatedAt(readTime(rs, "updated_at"))
            .build();
    }

    private CodingSpecificationDTO mapSpecification(ResultSet rs, int rowNum) throws SQLException {
        return CodingSpecificationDTO.builder()
            .id(rs.getObject("id", UUID.class))
            .attemptId(rs.getObject("attempt_id", UUID.class))
            .version(rs.getInt("version"))
            .problemDescription(rs.getString("problem_description"))
            .inputDescription(rs.getString("input_description"))
            .expectedOutput(rs.getString("expected_output"))
            .constraints(rs.getString("constraints"))
            .examples(readExamples(rs.getString("examples")))
            .createdAt(readTime(rs, "created_at"))
            .build();
    }

    private static LocalDateTime readTime(ResultSet rs, String column) throws SQLException {
        return rs.getTimestamp(column) == null ? null : rs.getTimestamp(column).toLocalDateTime();
    }

    private List<CodingSpecificationExample> readExamples(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<CodingSpecificationExample>>() {
            });
        }
        catch (JsonProcessingException ex) {
            throw new IllegalStateException("Stored specification examples could not be read.", ex);
        }
    }

    private PGobject toJsonb(Object value) {
        try {
            PGobject json = new PGobject();
            json.setType("jsonb");
            json.setValue(objectMapper.writeValueAsString(value != null ? value : List.of()));
            return json;
        }
        catch (SQLException | JsonProcessingException ex) {
            throw new DomainValidationException("Could not serialise specification examples.");
        }
    }

    private static <T> T one(List<T> rows, String what) {
        if (rows.isEmpty()) {
            throw new IllegalStateException("Insert returned no " + what + ".");
        }
        return rows.get(0);
    }
}
