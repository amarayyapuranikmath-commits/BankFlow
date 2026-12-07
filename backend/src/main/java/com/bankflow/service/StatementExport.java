package com.bankflow.service;

import com.bankflow.dto.Views;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

public final class StatementExport {
    private StatementExport() {}

    public static String csv(Views.Statement statement) {
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("BankFlow", "Account statement", "INR"));
        rows.add(List.of("Organization", statement.organizationName()));
        rows.add(List.of("Generated (UTC)", statement.generatedAt().toString()));
        rows.add(List.of("Account holder", statement.account().holderName()));
        rows.add(List.of("Account number", statement.account().number()));
        rows.add(List.of("Account type", statement.account().type().name()));
        rows.add(List.of("Start date (UTC)", statement.start().toString(), "End date (UTC)", statement.end().toString()));
        rows.add(List.of("Opening balance", statement.openingBalance(), "Total credits", statement.credits(),
            "Total debits", statement.debits(), "Closing balance", statement.closingBalance()));
        rows.add(List.of("Date and time (UTC)", "Reference", "Type", "Description", "Debit", "Credit", "Running balance"));
        for (Views.Entry entry : statement.transactions()) {
            rows.add(List.of(entry.occurredAt().toString(), entry.reference(), entry.type().name(), entry.description(),
                entry.debit(), entry.credit(), entry.balanceAfter()));
        }
        return rows.stream().map(row -> row.stream().map(StatementExport::csvCell).collect(Collectors.joining(",")))
            .collect(Collectors.joining("\r\n", "", "\r\n"));
    }

    private static String csvCell(String value) {
        String trimmed = value.stripLeading();
        if (!value.isEmpty() && "\t\r\n".indexOf(value.charAt(0)) >= 0
                || !trimmed.isEmpty() && "=+-@＝＋－＠".indexOf(trimmed.charAt(0)) >= 0) {
            value = "'" + value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    public static String text(Views.Statement statement) {
        StringBuilder output = new StringBuilder("BankFlow | Account statement (INR)\n");
        output.append("Organization  ").append(plain(statement.organizationName())).append('\n')
            .append("Generated     ").append(statement.generatedAt()).append(" (UTC)\n")
            .append("Account       ").append(statement.account().number()).append(" · ")
            .append(plain(statement.account().holderName())).append(" · ").append(statement.account().type()).append('\n')
            .append("Period (UTC)  ").append(statement.start()).append(" to ").append(statement.end()).append("\n\n")
            .append("Opening       ").append(statement.openingBalance()).append('\n')
            .append("Credits       ").append(statement.credits()).append('\n')
            .append("Debits        ").append(statement.debits()).append('\n')
            .append("Closing       ").append(statement.closingBalance()).append("\n\n");
        output.append(String.format(Locale.ROOT, "%-31s %-16s %16s %16s %16s%n",
            "Date and time (UTC)", "Reference", "Debit", "Credit", "Running balance"));
        for (Views.Entry entry : statement.transactions()) {
            output.append(String.format(Locale.ROOT, "%-31s %-16s %16s %16s %16s%n",
                entry.occurredAt(), entry.reference(), entry.debit(), entry.credit(), entry.balanceAfter()));
            output.append("  ").append(entry.type()).append("  ").append(plain(entry.description())).append('\n');
        }
        return output.toString();
    }

    private static String plain(String value) {
        return value.replaceAll("[\\p{Cntrl}\\p{Zl}\\p{Zp}]", " ");
    }
}
