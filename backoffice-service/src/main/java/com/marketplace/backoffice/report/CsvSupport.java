package com.marketplace.backoffice.report;

import java.util.List;

final class CsvSupport {

    private CsvSupport() {
    }

    static String csv(List<List<String>> rows) {
        StringBuilder builder = new StringBuilder();
        for (List<String> row : rows) {
            for (int i = 0; i < row.size(); i++) {
                if (i > 0) {
                    builder.append(',');
                }
                builder.append(escape(row.get(i)));
            }
            builder.append('\n');
        }
        return builder.toString();
    }

    static String escape(String value) {
        if (value == null) {
            return "";
        }
        boolean quoted = value.contains(",") || value.contains("\"")
                || value.contains("\n") || value.contains("\r");
        if (!quoted) {
            return value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
