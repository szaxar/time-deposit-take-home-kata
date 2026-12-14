-- Balance update runs and their pages: the work queue shared by the workers on every instance.

CREATE TABLE "balanceUpdateRuns"
(
    "id"         BIGSERIAL PRIMARY KEY,
    "asOfDate"   DATE        NOT NULL,
    "status"     VARCHAR(20) NOT NULL, -- RUNNING, DONE, FAILED (finished, but at least one page failed)
    "createdAt"  TIMESTAMPTZ NOT NULL DEFAULT now(),
    "finishedAt" TIMESTAMPTZ
);

CREATE TABLE "balanceUpdatePages"
(
    "id"        BIGSERIAL PRIMARY KEY,
    "runId"     BIGINT      NOT NULL REFERENCES "balanceUpdateRuns" ("id"),
    "firstId"   INTEGER     NOT NULL,
    "lastId"    INTEGER     NOT NULL,
    "status"    VARCHAR(20) NOT NULL, -- PENDING, DONE, FAILED
    "attempts"  INTEGER     NOT NULL DEFAULT 0,
    "lastError" TEXT
);

-- Workers look for pending pages on every poll; once a run is done, its pages drop out of this index.
CREATE INDEX "idx_balanceUpdatePages_pending" ON "balanceUpdatePages" ("id") WHERE "status" = 'PENDING';
-- Checking whether a run is complete looks at its pages.
CREATE INDEX "idx_balanceUpdatePages_runId" ON "balanceUpdatePages" ("runId");
