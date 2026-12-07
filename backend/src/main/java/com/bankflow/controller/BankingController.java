package com.bankflow.controller;

import com.bankflow.dto.Requests;
import com.bankflow.dto.Views;
import com.bankflow.enums.TransactionType;
import com.bankflow.service.BankingQueries;
import com.bankflow.service.BankingService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class BankingController {
    private final BankingService banking;
    private final BankingQueries queries;

    public BankingController(BankingService banking, BankingQueries queries) {
        this.banking = banking;
        this.queries = queries;
    }

    @GetMapping("/dashboard")
    public Views.Dashboard dashboard(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end) {
        return queries.dashboard(start, end);
    }

    @PostMapping("/operations/quote")
    public Views.Quote quote(@Valid @RequestBody Requests.Quote request) {
        return banking.quote(request);
    }

    @PostMapping("/operations/deposit")
    public Views.Entry deposit(@Valid @RequestBody Requests.Operation request) {
        return banking.operate(request, true);
    }

    @PostMapping("/operations/withdraw")
    public Views.Entry withdraw(@Valid @RequestBody Requests.Operation request) {
        return banking.operate(request, false);
    }

    @PostMapping("/operations/transfer")
    public Views.Receipt transfer(@RequestHeader("Idempotency-Key") String key, @Valid @RequestBody Requests.Transfer request) {
        return banking.transfer(key, request);
    }

    @GetMapping("/transactions")
    public Views.Page<Views.Entry> transactions(@RequestParam(required = false) UUID account,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate start,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(defaultValue = "") String search, @RequestParam(defaultValue = "newest") String sort,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "15") int size) {
        return queries.transactions(account, type, start, end, search, sort, page, size);
    }

    @GetMapping("/transactions/{id}")
    public Views.Entry transaction(@PathVariable UUID id) {
        return queries.transaction(id);
    }

    @PostMapping("/interest/preview")
    public Views.Interest preview(@Valid @RequestBody Requests.Interest request) {
        return banking.previewInterest(request.accountId());
    }

    @PostMapping("/interest/credit")
    public Views.Entry credit(@Valid @RequestBody Requests.Interest request) {
        return banking.creditInterest(request.accountId());
    }

    @GetMapping("/settings")
    public Views.Settings settings() {
        return banking.settings();
    }

    @PutMapping("/settings")
    public Views.Settings settings(@Valid @RequestBody Requests.Settings request) {
        return banking.updateSettings(request);
    }
}
