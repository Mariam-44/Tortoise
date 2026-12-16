-- CONSOLE A. Set Tx to Manual. Run ONE statement at a time, in step order,
-- switching to console B whenever the steps say so.

-- ===== Experiment 1: the waiting game =====

-- Step 1 (A): change the row, but do NOT commit yet.
UPDATE events SET total_seats = 700 WHERE id = 1;

-- Step 2 happens in console B. Watch it hang.

-- Step 3 (A): commit, then look at console B.
COMMIT;

-- ===== Experiment 2: optimistic locking by hand =====

-- Step 5 (A): read the version. It should be 0.
SELECT version FROM events WHERE id = 1;

-- Step 6 (A): save only if the version is still 0. Expect 1 row affected.
UPDATE events SET total_seats = 900, version = version + 1 WHERE id = 1 AND version = 0;
COMMIT;

-- Step 7 happens in console B.

-- ===== Reset, so you can run everything again =====

-- Step 8 (A): put Derby back to its starting values.
UPDATE events SET total_seats = 500, version = 0 WHERE id = 1;
COMMIT;
