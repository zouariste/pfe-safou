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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import de.uni_passau.fim.se2.domain.entities.CodingSpecificationDTO;
import de.uni_passau.fim.se2.domain.entities.CodingSpecificationExample;
import de.uni_passau.fim.se2.testsupport.TestDatabase;

/**
 * Specification versions against a real Postgres: a second save adds a row, and the first one is still there.
 */
@DisplayName("coding activity specifications against real Postgres")
class CodingActivityDaoDatabaseTest {

    private static JdbcTemplate jdbc;

    private static PostgreCodingActivityDao dao;

    private static TransactionTemplate transactions;

    private static UUID student;

    @BeforeAll
    static void connect() {
        Assumptions.assumeTrue(
            TestDatabase.isAvailable(),
            "no test database: set SPRING_DATASOURCE_URL or start Docker"
        );
        jdbc = TestDatabase.jdbc();
        dao = new PostgreCodingActivityDao(jdbc);
        student = UUID.randomUUID();
        jdbc.update(
            "INSERT INTO users (user_id, email, first_name, last_name, password_hash,"
                + " role, is_verified, is_active) VALUES (?,?,?,?,?,CAST(? AS user_role),?,?)",
            student,
            "coding-activity-" + student + "@example.invalid",
            "S",
            "S",
            "unused",
            "STUDENT",
            true,
            true
        );

        // The DAO locks the attempt row, which needs a transaction. Spring's template on the
        // test datasource is the same boundary CodingActivityService gets from @Transactional.
        DataSourceTransactionManager manager = new DataSourceTransactionManager(jdbc.getDataSource());
        transactions = new TransactionTemplate(manager);
        transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
    }

    @AfterAll
    static void cleanup() {
        if (jdbc == null || student == null) {
            return;
        }
        jdbc.update("DELETE FROM users WHERE user_id = ?", student);
    }

    @Test
    @DisplayName("two saves keep both versions, and the latest read is the second")
    void versionsAreAppended() {
        UUID attemptId = transactions.execute(status -> dao.insertAttempt(student).getId());

        CodingSpecificationDTO first = transactions.execute(
            status -> dao.insertSpecification(
                specification(
                    attemptId, "First problem", "first in", "first out"
                )
            )
        );
        CodingSpecificationDTO second = transactions.execute(
            status -> dao.insertSpecification(
                specification(
                    attemptId, "Second problem", "second in", "second out"
                )
            )
        );

        Integer stored = jdbc.queryForObject(
            "SELECT COUNT(*) FROM coding_activity_specifications WHERE attempt_id = ?",
            Integer.class,
            attemptId
        );
        CodingSpecificationDTO latest = dao.findLatestSpecification(attemptId).orElseThrow();

        assertEquals(1, first.getVersion());
        assertEquals(2, second.getVersion());
        assertEquals(2, stored);
        assertEquals("Second problem", latest.getProblemDescription());
        assertEquals("second out", latest.getExpectedOutput());
        assertEquals("2", latest.getExamples().get(0).getExpectedOutput());
        assertEquals(
            "First problem",
            jdbc.queryForObject(
                "SELECT problem_description FROM coding_activity_specifications"
                    + " WHERE attempt_id = ? AND version = 1",
                String.class,
                attemptId
            )
        );
        assertTrue(dao.findLatestAttempt(student).isPresent());
        assertEquals(attemptId, dao.findLatestAttempt(student).orElseThrow().getId());
    }

    private static CodingSpecificationDTO specification(
        UUID attemptId, String problem, String input, String output
    ) {
        return CodingSpecificationDTO.builder()
            .attemptId(attemptId)
            .problemDescription(problem)
            .inputDescription(input)
            .expectedOutput(output)
            .examples(List.of(CodingSpecificationExample.builder().input("1").expectedOutput("2").build()))
            .build();
    }
}
