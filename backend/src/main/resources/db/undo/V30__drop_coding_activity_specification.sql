-- Reverses migration/V30__coding_activity_specification.sql.
-- Specifications go first: they reference attempts.

DROP TABLE IF EXISTS public.coding_activity_specifications;
DROP TABLE IF EXISTS public.coding_activity_attempts;

DELETE FROM flyway_schema_history WHERE version = '30';
