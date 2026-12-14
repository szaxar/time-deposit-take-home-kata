package org.ikigaidigital.domain.balanceupdate;

import org.ikigaidigital.domain.IdRange;

import java.time.LocalDate;

/**
 * One page of a balance update run: the deposits in {@code range} get one month of interest as of {@code asOfDate}.
 */
public record BalanceUpdatePage(long id, long runId, LocalDate asOfDate, IdRange range) {
}
