-- A student's AI-first coding activity, kept apart from Parsons tasks and task_submissions.
--
-- An attempt is one run of that activity for one account. Specification text is not
-- overwritten: each save inserts the next version and leaves the earlier rows in place.
-- Later phases (prediction, generation, understanding, verification, improvement) are
-- not stored here. Code generation, when it exists, is Python only, so an attempt has
-- no language column — there is no choice to record.
--
-- The student is coding_activity_attempts.user_id, taken from the authenticated session.
-- The request body never supplies it.

CREATE TABLE IF NOT EXISTS public.coding_activity_attempts (
    id         uuid NOT NULL DEFAULT gen_random_uuid(),
    user_id    uuid NOT NULL,
    created_at timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT coding_activity_attempts_pkey PRIMARY KEY (id),
    CONSTRAINT coding_activity_attempts_user_id_fkey
        FOREIGN KEY (user_id) REFERENCES public.users (user_id) ON DELETE CASCADE
);

-- "Which attempt is this student on?" is the latest one they touched.
CREATE INDEX IF NOT EXISTS idx_coding_activity_attempts_user_updated
    ON public.coding_activity_attempts (user_id, updated_at DESC);

CREATE TABLE IF NOT EXISTS public.coding_activity_specifications (
    id                  uuid NOT NULL DEFAULT gen_random_uuid(),
    attempt_id          uuid NOT NULL,
    version             integer NOT NULL,
    problem_description text NOT NULL,
    input_description   text NOT NULL,
    expected_output     text NOT NULL,
    constraints         text,
    examples            jsonb NOT NULL,
    created_at          timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT coding_activity_specifications_pkey PRIMARY KEY (id),
    CONSTRAINT coding_activity_specifications_attempt_id_fkey
        FOREIGN KEY (attempt_id) REFERENCES public.coding_activity_attempts (id) ON DELETE CASCADE,
    CONSTRAINT coding_activity_specifications_attempt_version
        UNIQUE (attempt_id, version),
    CONSTRAINT coding_activity_specifications_version_positive
        CHECK (version >= 1),
    CONSTRAINT coding_activity_specifications_problem_not_blank
        CHECK (length(btrim(problem_description)) > 0),
    CONSTRAINT coding_activity_specifications_input_not_blank
        CHECK (length(btrim(input_description)) > 0),
    CONSTRAINT coding_activity_specifications_output_not_blank
        CHECK (length(btrim(expected_output)) > 0),
    CONSTRAINT coding_activity_specifications_examples_present
        CHECK (
            jsonb_typeof(examples) = 'array'
            AND jsonb_array_length(examples) >= 1
        )
);

-- (attempt_id, version) is already unique, which is the lookup for the newest version.
