package com.bankflow.controller;

import com.bankflow.exception.AccountNotFoundException;
import com.bankflow.exception.ApiExceptionHandler;
import com.bankflow.service.BankingQueries;
import com.bankflow.service.BankingService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class BankingControllerTests {
    private final BankingService service = mock(BankingService.class);
    private final BankingQueries queries = mock(BankingQueries.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(
        new BankingController(service, queries), new AccountsController(service, queries))
        .setControllerAdvice(new ApiExceptionHandler()).build();

    @Test
    void rejectsInvalidJsonAndReportsFieldErrors() throws Exception {
        mvc.perform(post("/api/operations/deposit").contentType(MediaType.APPLICATION_JSON).content("{"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mvc.perform(post("/api/operations/deposit").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.accountId").exists())
            .andExpect(jsonPath("$.fields.amount").exists());
        verifyNoInteractions(service);
    }

    @Test
    void missingAccountReturnsReadableError() throws Exception {
        when(queries.account(any(UUID.class))).thenThrow(new AccountNotFoundException("The selected account was not found."));
        mvc.perform(get("/api/accounts/" + UUID.randomUUID())).andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND")).andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void accountCreationRejectsMalformedContactData() throws Exception {
        mvc.perform(post("/api/accounts").contentType(MediaType.APPLICATION_JSON).content("""
            {"holderName":" ","email":"invalid","phone":"letters","type":"SAVINGS","openingDeposit":"500"}
            """)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.fields.holderName").exists())
            .andExpect(jsonPath("$.fields.email").exists()).andExpect(jsonPath("$.fields.phone").exists());
        verifyNoInteractions(service);
    }

    @Test
    void transferRequiresPersistentKeyHeader() throws Exception {
        mvc.perform(post("/api/operations/transfer").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        verifyNoInteractions(service);
    }
}
