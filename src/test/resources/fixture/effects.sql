CREATE TABLE public.fixture_effect (operation_id uuid CONSTRAINT fixture_effect_operation_nn NOT NULL PRIMARY KEY);
COMMENT ON TABLE public.fixture_effect IS 'Records one durable test effect per operation.';
COMMENT ON COLUMN public.fixture_effect.operation_id IS 'Identifies the operation across deliveries.';
COMMENT ON CONSTRAINT fixture_effect_operation_nn ON public.fixture_effect IS 'Every effect needs an operation key.';
COMMENT ON CONSTRAINT fixture_effect_pkey ON public.fixture_effect IS 'Prevents duplicate effects.';
COMMENT ON INDEX public.fixture_effect_pkey IS 'Checks the operation key on insert.';
GRANT INSERT, SELECT ON public.fixture_effect TO comms_app;
