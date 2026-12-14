package org.ikigaidigital.domain;

import java.util.List;

/**
 * One page of deposits. {@code nextAfterId} is where the next page starts, or null if this is the last page.
 */
public record TimeDepositPage(List<TimeDepositDetails> deposits, Integer nextAfterId) {
}
