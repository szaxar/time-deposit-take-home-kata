-- Names are quoted to keep the camelCase required by the brief; unquoted, PostgreSQL would fold them to lower case.
-- Ids are plain integers: nothing in the application creates rows, the seed data supplies them.

CREATE TABLE "timeDeposits"
(
    "id"                      INTEGER PRIMARY KEY,
    "planType"                VARCHAR(50)    NOT NULL,
    "openedDate"              DATE           NOT NULL,
    "lastInterestAppliedDate" DATE,
    "balance"                 NUMERIC(19, 2) NOT NULL
);

CREATE TABLE "withdrawals"
(
    "id"            INTEGER PRIMARY KEY,
    "timeDepositId" INTEGER        NOT NULL REFERENCES "timeDeposits" ("id"),
    "amount"        NUMERIC(19, 2) NOT NULL,
    "date"          DATE           NOT NULL
);

-- PostgreSQL does not index foreign keys automatically; the retrieval endpoint loads withdrawals by deposit.
CREATE INDEX "idx_withdrawals_timeDepositId" ON "withdrawals" ("timeDepositId");
