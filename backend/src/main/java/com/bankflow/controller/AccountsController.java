package com.bankflow.controller;

import com.bankflow.dto.Requests;
import com.bankflow.dto.Views;
import com.bankflow.enums.*;
import com.bankflow.exception.BankingException;
import com.bankflow.service.BankingQueries;
import com.bankflow.service.BankingService;
import com.bankflow.service.StatementExport;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/accounts")
public class AccountsController {
    private final BankingService banking;
    private final BankingQueries queries;

    public AccountsController(BankingService banking, BankingQueries queries) {
        this.banking = banking;
        this.queries = queries;
    }

    @GetMapping
    public Views.Page<Views.Account> accounts(@RequestParam(defaultValue = "") String search,
            @RequestParam(required = false) AccountType type, @RequestParam(required = false) AccountStatus status,
            @RequestParam(defaultValue = "newest") String sort, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size) {
        return queries.accounts(search, type, status, sort, page, size);
    }

    @GetMapping("/{id}")
    public Views.Account account(@PathVariable UUID id) {
        return queries.account(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Views.Account create(@Valid @RequestBody Requests.AccountCreate request) {
        return banking.create(request);
    }

    @PutMapping("/{id}")
    public Views.Account edit(@PathVariable UUID id, @Valid @RequestBody Requests.AccountEdit request) {
        return banking.edit(id, request);
    }

    @PatchMapping("/{id}/status")
    public Views.Account status(@PathVariable UUID id, @Valid @RequestBody Requests.StatusChange request) {
        return banking.status(id, request.status());
    }

    @PostMapping("/{id}/close")
    public Views.Closure close(@PathVariable UUID id, @RequestBody Requests.CloseAccount request) {
        return banking.close(id, request.withdrawRemaining());
    }

    @GetMapping("/{id}/transactions")
    public Views.Page<Views.Entry> transactions(@PathVariable UUID id, @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(defaultValue = "") String search, @RequestParam(defaultValue = "newest") String sort,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "15") int size) {
        return queries.transactions(id, type, start, end, search, sort, page, size);
    }

    @GetMapping("/{id}/statement")
    public Views.Statement statement(@PathVariable UUID id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end) {
        return queries.statement(id, start, end);
    }

    @GetMapping("/{id}/statement/export")
    public ResponseEntity<byte[]> export(@PathVariable UUID id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(defaultValue = "csv") String format) {
        Views.Statement statement = queries.statement(id, start, end);
        String content = switch (format) {
            case "csv" -> StatementExport.csv(statement);
            case "txt" -> StatementExport.text(statement);
            default -> throw new BankingException("INVALID_FORMAT", 400, "Choose csv or txt for the statement export.");
        };
        String filename = "BankFlow-" + statement.account().number() + "-" + start + "-" + end + "." + format;
        MediaType media = new MediaType("text", format.equals("csv") ? "csv" : "plain", StandardCharsets.UTF_8);
        return ResponseEntity.ok().contentType(media).cacheControl(CacheControl.noStore())
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
            .body(content.getBytes(StandardCharsets.UTF_8));
    }
}
