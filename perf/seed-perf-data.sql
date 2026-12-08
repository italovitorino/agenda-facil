-- ============================================================================
-- Estado determinístico do banco para os experimentos de desempenho.
-- Executado antes de CADA experimento, garantindo que A e B partem do mesmo estado.
--
-- 365 dias a partir de :start_date, 8 agendamentos confirmados por dia
-- (2.920 linhas), em horários fixos e sem sobreposição, usando os 3 serviços.
--
-- :start_date é informado pelos scripts run-experiment.* (CURRENT_DATE + 30), que passam
-- a mesma data ao k6 (START_DATE). Como a aplicação usa o relógio real, os dias semeados
-- precisam estar no futuro: datas passadas não têm horários livres e reduziriam a carga.
-- Executado sem a variável, o seed também usa CURRENT_DATE + 30.
-- ============================================================================
\if :{?start_date}
\else
SELECT (CURRENT_DATE + 30)::text AS start_date \gset
\endif

BEGIN;

TRUNCATE TABLE appointments RESTART IDENTITY;

INSERT INTO appointments (service_id, client_name, client_contact, start_at, end_at, status, created_at)
SELECT t.service_id,
       format('Cliente %s-%s', d.n, t.ord),
       format('cliente%s.%s@perf.test', d.n, t.ord),
       (DATE :'start_date' + d.n) + t.start_time,
       (DATE :'start_date' + d.n) + t.start_time + make_interval(mins => s.duration_minutes),
       'CONFIRMED',
       LOCALTIMESTAMP(0)
FROM generate_series(0, 364) AS d(n)
CROSS JOIN (VALUES
    (1, TIME '08:00', 1),   -- 08:00-08:30
    (2, TIME '09:00', 2),   -- 09:00-10:00
    (3, TIME '10:30', 3),   -- 10:30-12:00
    (4, TIME '12:00', 1),   -- 12:00-12:30
    (5, TIME '13:00', 2),   -- 13:00-14:00
    (6, TIME '14:30', 3),   -- 14:30-16:00
    (7, TIME '16:00', 1),   -- 16:00-16:30
    (8, TIME '17:00', 2)    -- 17:00-18:00
) AS t(ord, start_time, service_id)
JOIN services s ON s.id = t.service_id;

COMMIT;

ANALYZE appointments;

SELECT count(*) AS agendamentos_semeados, min(start_at)::date AS primeiro_dia, max(start_at)::date AS ultimo_dia
FROM appointments;
