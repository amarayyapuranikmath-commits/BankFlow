package com.bankflow.model;

import java.math.BigDecimal;
import java.util.UUID;

public record TransferRecord(UUID sourceId, UUID destinationId, BigDecimal amount, String description,
        UUID debitId, UUID creditId) {
    public boolean matches(UUID source, UUID destination, BigDecimal value, String note) {
        return sourceId.equals(source) && destinationId.equals(destination)
            && amount.compareTo(value) == 0 && description.equals(note);
    }
}
