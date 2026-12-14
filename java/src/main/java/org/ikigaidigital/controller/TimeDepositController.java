package org.ikigaidigital.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.ikigaidigital.domain.RetrieveTimeDepositsUseCase;
import org.ikigaidigital.domain.balanceupdate.UpdateBalancesUseCase;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/time-deposits")
class TimeDepositController {

    // Bounds every response: at most this many deposits, with their withdrawals, per request.
    static final int MAX_LIMIT = 1000;

    private final RetrieveTimeDepositsUseCase retrieveTimeDeposits;
    private final UpdateBalancesUseCase updateBalances;
    private final Clock clock;

    TimeDepositController(RetrieveTimeDepositsUseCase retrieveTimeDeposits,
                          UpdateBalancesUseCase updateBalances,
                          Clock clock) {
        this.retrieveTimeDeposits = retrieveTimeDeposits;
        this.updateBalances = updateBalances;
        this.clock = clock;
    }

    // Paged, so every request is short and bounded: with millions of deposits, one response holding them all would keep
    // a database connection busy for minutes, competing with the balance update for the same connection pool.
    // The body stays a plain JSON array; the next page is linked in a header (RFC 8288), as GitHub's API does.
    @Operation(summary = "Retrieve all time deposits with their withdrawals, a page at a time",
            description = "Returns up to `limit` deposits ordered by id. While more follow, the `Link` header holds the "
                    + "URL of the next page; follow it until the header is absent to retrieve every deposit.")
    @ApiResponse(responseCode = "200", headers = @Header(name = HttpHeaders.LINK,
            description = "`<...?afterId=..&limit=..>; rel=\"next\"` while more deposits follow"))
    @GetMapping
    Mono<ResponseEntity<List<TimeDepositResponse>>> getAll(
            @Parameter(description = "Return deposits with an id greater than this; omit for the first page")
            @RequestParam(required = false) Integer afterId,
            @Parameter(description = "Deposits per page, 1 to " + MAX_LIMIT)
            @RequestParam(defaultValue = "" + MAX_LIMIT) int limit,
            ServerHttpRequest request) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "limit must be between 1 and " + MAX_LIMIT);
        }
        // Integer.MIN_VALUE: before the first deposit, whatever its id.
        return retrieveTimeDeposits.retrievePage(afterId != null ? afterId : Integer.MIN_VALUE, limit)
                .map(page -> {
                    ResponseEntity.BodyBuilder response = ResponseEntity.ok();
                    if (page.nextAfterId() != null) {
                        response.header(HttpHeaders.LINK, nextPageLink(request, page.nextAfterId(), limit));
                    }
                    return response.body(page.deposits().stream().map(TimeDepositResponse::from).toList());
                });
    }

    // Relative to this request, so it stays right behind a proxy or load balancer that rewrites the host.
    private static String nextPageLink(ServerHttpRequest request, int afterId, int limit) {
        String uri = UriComponentsBuilder.fromPath(request.getPath().value())
                .queryParam("afterId", afterId)
                .queryParam("limit", limit)
                .toUriString();
        return "<" + uri + ">; rel=\"next\"";
    }

    // POST rather than PUT: each call applies another month of interest, so the operation is not idempotent.
    // 202: the update can take hours, so it runs in the background on every instance; the request only records it.
    @Operation(summary = "Start applying one month of interest to all time deposits",
            description = "Returns once the update is recorded; the balances change in the background.")
    @PostMapping("/balance-updates")
    @ResponseStatus(HttpStatus.ACCEPTED)
    Mono<Void> updateBalances(
            @Parameter(description = "As-of date (ISO yyyy-MM-dd); defaults to today (UTC)")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return updateBalances.updateBalances(date != null ? date : LocalDate.now(clock));
    }
}
