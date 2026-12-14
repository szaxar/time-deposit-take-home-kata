package org.ikigaidigital.infrastructure.persistence;

import io.r2dbc.spi.Readable;
import io.r2dbc.spi.Result;
import io.r2dbc.spi.Statement;
import org.ikigaidigital.domain.IdRange;
import org.ikigaidigital.domain.TimeDeposit;
import org.ikigaidigital.domain.TimeDepositDetails;
import org.ikigaidigital.domain.TimeDepositRepository;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

@Repository
class R2dbcTimeDepositRepository implements TimeDepositRepository {

    // The page is chosen on deposits first, then joined with their withdrawals: a LIMIT on the joined rows could cut a
    // deposit's withdrawals in half. Keyset ("id" > :afterId) rather than OFFSET: page 5,000 costs the same as page 1,
    // reading only its own rows through the primary key, where OFFSET would read and skip every earlier row.
    private static final String SELECT_PAGE_WITH_WITHDRAWALS = """
            WITH "page" AS (SELECT "id", "planType", "balance", "openedDate", "lastInterestAppliedDate"
                            FROM "timeDeposits"
                            WHERE "id" > :afterId
                            ORDER BY "id"
                            LIMIT :limit)
            SELECT d."id", d."planType", d."balance", d."openedDate", d."lastInterestAppliedDate",
                   w."id" AS "withdrawalId", w."amount", w."date"
            FROM "page" d
            LEFT JOIN "withdrawals" w ON w."timeDepositId" = d."id"
            ORDER BY d."id", w."id"
            """;

    // PostgreSQL's own placeholders: this statement is built on the connection directly, to send it as one batch.
    private static final String UPDATE_BALANCE = """
            UPDATE "timeDeposits"
            SET "balance" = $1, "lastInterestAppliedDate" = $2
            WHERE "id" = $3
            """;

    private final DatabaseClient db;
    private final TimeDepositEntityRepository entities;

    R2dbcTimeDepositRepository(DatabaseClient db, TimeDepositEntityRepository entities) {
        this.db = db;
        this.entities = entities;
    }

    @Override
    public Flux<TimeDepositDetails> findPageWithWithdrawals(int afterId, int limit) {
        return db.sql(SELECT_PAGE_WITH_WITHDRAWALS)
                .bind("afterId", afterId)
                .bind("limit", limit)
                .map(JoinedRow::from)
                .all()
                .bufferUntilChanged(row -> row.deposit().id())
                .map(R2dbcTimeDepositRepository::toDetails);
    }

    @Override
    public Flux<TimeDeposit> findForUpdate(IdRange range) {
        return entities.findByIdBetweenOrderByIdAsc(range.firstId(), range.lastId())
                .map(TimeDepositEntity::toDomain);
    }

    // Not Spring Data's saveAll: that sends one UPDATE per deposit and rewrites every column. This is one statement
    // with a set of bindings per deposit, sent in one round trip, changing only what the calculator changes.
    @Override
    public Mono<Void> saveBalances(List<TimeDeposit> deposits) {
        if (deposits.isEmpty()) {
            return Mono.empty();
        }
        return db.inConnectionMany(connection -> {
            Statement statement = connection.createStatement(UPDATE_BALANCE);
            for (int i = 0; i < deposits.size(); i++) {
                if (i > 0) {
                    statement.add();
                }
                TimeDeposit deposit = deposits.get(i);
                statement.bind(0, toMoney(deposit.getBalance()));
                if (deposit.getLastInterestAppliedDate() == null) {
                    statement.bindNull(1, LocalDate.class);
                } else {
                    statement.bind(1, deposit.getLastInterestAppliedDate());
                }
                statement.bind(2, deposit.getId());
            }
            return Flux.from(statement.execute()).flatMap(Result::getRowsUpdated);
        }).then();
    }

    private static TimeDepositDetails toDetails(List<JoinedRow> rows) {
        return rows.get(0).deposit().toDetails(
                // A deposit without withdrawals comes back as one row with an empty withdrawal (LEFT JOIN).
                rows.stream().map(JoinedRow::withdrawal).filter(Objects::nonNull).toList());
    }

    // The calculator works in double, so a sum such as 1000.00 + 0.83 may come back as 1000.8299999999999.
    // The column holds cents; rounding to two places stores the value the calculator meant.
    private static BigDecimal toMoney(double balance) {
        return BigDecimal.valueOf(balance).setScale(2, RoundingMode.HALF_UP);
    }

    // One row of the join: a deposit and one of its withdrawals, or no withdrawal if it has none.
    private record JoinedRow(TimeDepositEntity deposit, WithdrawalEntity withdrawal) {

        static JoinedRow from(Readable row) {
            int depositId = row.get("id", Integer.class);
            Integer withdrawalId = row.get("withdrawalId", Integer.class);
            return new JoinedRow(
                    new TimeDepositEntity(
                            depositId,
                            row.get("planType", String.class),
                            row.get("balance", BigDecimal.class),
                            row.get("openedDate", LocalDate.class),
                            row.get("lastInterestAppliedDate", LocalDate.class)),
                    withdrawalId == null ? null : new WithdrawalEntity(
                            withdrawalId,
                            depositId,
                            row.get("amount", BigDecimal.class),
                            row.get("date", LocalDate.class)));
        }
    }
}
