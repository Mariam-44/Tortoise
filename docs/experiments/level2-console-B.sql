-- CONSOLE B. Set Tx to Manual. Run ONE statement at a time, in step order,
-- switching to console A whenever the steps say so.

-- ===== Experiment 1: the waiting game =====

-- Step 2 (B): try to change the same row. It HANGS until console A commits.
UPDATE events SET total_seats = 800 WHERE id = 1;

-- Step 4 (B): after A's commit, B finishes. Commit and look at the result.
COMMIT;
SELECT total_seats FROM events WHERE id = 1;
COMMIT;

-- ===== Experiment 2: optimistic locking by hand =====

-- Step 7 (B): B also read version 0 earlier, so it tries with 0. Expect 0 rows affected.
UPDATE events SET total_seats = 50, version = version + 1 WHERE id = 1 AND version = 0;
COMMIT;
