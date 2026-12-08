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
package de.uni_passau.fim.se2.api.dto;

import java.util.List;

import lombok.Data;

/**
 * Body of a specification save. There is no user id: the attempt's owner is the authenticated student.
 */
@Data
public class SaveCodingSpecificationRequest {

    private String problemDescription;

    private String inputDescription;

    private String expectedOutput;

    /** Optional. Blank is stored as "no constraints". */
    private String constraints;

    private List<Example> examples;

    /** One input/expected-output pair. Both sides are required. */
    @Data
    public static class Example {

        private String input;

        private String expectedOutput;
    }
}
