package org.ikigaidigital.infrastructure.persistence;

import org.ikigaidigital.domain.IdRange;
import org.ikigaidigital.domain.balanceupdate.BalanceUpdatePage;
import org.ikigaidigital.domain.balanceupdate.BalanceUpdateQueue;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;

import java.time.LocalDate;

@Repository
class R2dbcBalanceUpdateQueue implements BalanceUpdateQueue {

    private static final String INSERT_RUN = """
            INSERT INTO "balanceUpdateRuns" ("asOfDate", "status") VALUES (:asOfDate, 'RUNNING')
            RETURNING "id"
            """;

    // Page boundaries are computed in the database, so no deposit is loaded into the application. Every n-th id starts
    // a page; LEAD looks at the next start id (the outer WHERE runs before it), and a page ends just before that one.
    private static final String INSERT_PAGES = """
            INSERT INTO "balanceUpdatePages" ("runId", "firstId", "lastId", "status")
            SELECT :runId, "id", COALESCE(LEAD("id") OVER (ORDER BY "id") - 1, 2147483647), 'PENDING'
            FROM (SELECT "id", ROW_NUMBER() OVER (ORDER BY "id") AS "position" FROM "timeDeposits") AS "numbered"
            WHERE ("position" - 1) % :pageSize = 0
            """;

    // SKIP LOCKED: a page another worker holds is passed over instead of waited for, so workers never share a page.
    private static final String CLAIM_NEXT_PAGE = """
            SELECT p."id", p."runId", p."firstId", p."lastId", r."asOfDate"
            FROM "balanceUpdatePages" p
            JOIN "balanceUpdateRuns" r ON r."id" = p."runId"
            WHERE p."status" = 'PENDING'
            ORDER BY p."id"
            LIMIT 1
            FOR UPDATE OF p SKIP LOCKED
            """;

    private static final String MARK_DONE = """
            UPDATE "balanceUpdatePages" SET "status" = 'DONE' WHERE "id" = :id
            """;

    private static final String RECORD_FAILURE = """
            UPDATE "balanceUpdatePages"
            SET "attempts"  = "attempts" + 1,
                "lastError" = :error,
                "status"    = CASE WHEN "attempts" + 1 >= :maxAttempts THEN 'FAILED' ELSE 'PENDING' END
            WHERE "id" = :id AND "status" = 'PENDING'
            """;

    // Only the first worker to find no pending page changes the run: the others see it is no longer RUNNING.
    private static final String FINISH_RUN_IF_COMPLETE = """
            UPDATE "balanceUpdateRuns" r
            SET "status"     = CASE WHEN EXISTS (SELECT 1 FROM "balanceUpdatePages"
                                                 WHERE "runId" = r."id" AND "status" = 'FAILED')
                                    THEN 'FAILED' ELSE 'DONE' END,
                "finishedAt" = now()
            WHERE r."id" = :runId
              AND r."status" = 'RUNNING'
              AND NOT EXISTS (SELECT 1 FROM "balanceUpdatePages" WHERE "runId" = r."id" AND "status" = 'PENDING')
            """;

    private final DatabaseClient db;

    R2dbcBalanceUpdateQueue(DatabaseClient db) {
        this.db = db;
    }

    @Override
    public Mono<Long> enqueue(LocalDate asOfDate, int pageSize) {
        return db.sql(INSERT_RUN)
                .bind("asOfDate", asOfDate)
                .map(row -> row.get("id", Long.class))
                .one()
                .flatMap(runId -> db.sql(INSERT_PAGES)
                        .bind("runId", runId)
                        .bind("pageSize", pageSize)
                        .then()
                        .thenReturn(runId));
    }

    @Override
    public Mono<BalanceUpdatePage> claimNextPage() {
        return db.sql(CLAIM_NEXT_PAGE)
                .map(row -> new BalanceUpdatePage(
                        row.get("id", Long.class),
                        row.get("runId", Long.class),
                        row.get("asOfDate", LocalDate.class),
                        new IdRange(row.get("firstId", Integer.class), row.get("lastId", Integer.class))))
                .one();
    }

    @Override
    public Mono<Void> markDone(long pageId) {
        return db.sql(MARK_DONE).bind("id", pageId).then();
    }

    @Override
    public Mono<Void> recordFailure(long pageId, String error, int maxAttempts) {
        return db.sql(RECORD_FAILURE)
                .bind("id", pageId)
                .bind("error", error)
                .bind("maxAttempts", maxAttempts)
                .then();
    }

    @Override
    public Mono<Void> finishRunIfComplete(long runId) {
        return db.sql(FINISH_RUN_IF_COMPLETE).bind("runId", runId).then();
    }
}
