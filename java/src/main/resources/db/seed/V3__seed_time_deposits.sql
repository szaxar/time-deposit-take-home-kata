-- Demo data, kept apart from the schema so tests can run Flyway without it.
-- Covers every plan type plus an unknown one. V3: Flyway numbers db/migration and db/seed as one sequence, and this
-- runs after the schema (V1) and the balance update queue (V2).
--
-- What an update does depends on the date it runs for; as of December 2026:

INSERT INTO "timeDeposits" ("id", "planType", "openedDate", "lastInterestAppliedDate", "balance")
VALUES (1, 'basic', DATE '2024-01-01', NULL, 1000.00),     -- earns 1% / 12: basic has no age limit
       (2, 'student', DATE '2024-06-01', NULL, 2500.00),   -- earns nothing: past the 365-day student limit
       (3, 'premium', DATE '2023-03-15', NULL, 10000.00),  -- earns 5% / 12
       (4, 'basic', DATE '2025-11-20', NULL, 750.50),      -- earns 1% / 12
       (5, 'gold', DATE '2024-01-01', NULL, 3000.00);      -- never earns: unknown plan

-- Withdrawals are returned by the API but do not change the balance, as in the original calculator.
INSERT INTO "withdrawals" ("id", "timeDepositId", "amount", "date")
VALUES (1, 1, 100.00, DATE '2024-03-01'),
       (2, 3, 500.00, DATE '2023-09-10'),
       (3, 3, 250.00, DATE '2024-02-05');
