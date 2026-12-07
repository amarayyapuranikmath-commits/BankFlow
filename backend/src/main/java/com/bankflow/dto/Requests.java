package com.bankflow.dto;

import com.bankflow.enums.AccountStatus;
import com.bankflow.enums.AccountType;
import jakarta.validation.constraints.*;
import java.util.UUID;

public final class Requests {
    private static final String PHONE = "(?=(?:\\D*\\d){7})[+0-9() .-]{7,22}";
    private Requests() {}

    public record AccountCreate(@NotBlank @Size(max = 100) String holderName,
        @NotBlank @Email @Size(max = 150) String email,
        @NotBlank @Pattern(regexp = PHONE) String phone,
        @NotNull AccountType type, @NotBlank String openingDeposit) {}

    public record AccountEdit(@NotBlank @Size(max = 100) String holderName,
        @NotBlank @Email @Size(max = 150) String email,
        @NotBlank @Pattern(regexp = PHONE) String phone) {}

    public record StatusChange(@NotNull AccountStatus status) {}
    public record CloseAccount(boolean withdrawRemaining) {}
    public record Operation(@NotNull UUID accountId, @NotBlank String amount, @Size(max = 250) String description) {}
    public record Transfer(@NotNull UUID sourceId, @NotNull UUID destinationId, @NotBlank String amount,
        @Size(max = 250) String description) {}
    public enum OperationKind { DEPOSIT, WITHDRAW, TRANSFER }
    public record Quote(@NotNull OperationKind kind, @NotNull UUID accountId, UUID destinationId,
        @NotBlank String amount) {}
    public record Interest(@NotNull UUID accountId) {}
    public record Settings(@NotBlank String savingsMinimum, @NotBlank String checkingMinimum,
        @NotBlank String savingsAnnualRate, @NotBlank String transactionLimit,
        @NotBlank @Size(max = 80) String organizationName) {}
}
