package pl.plowucha.datacopilot.ui;

import pl.plowucha.datacopilot.model.QueryResult;

import java.util.ArrayList;
import java.util.List;

/**
 * Formatuje obiekty {@link QueryResult} do czytelnej tabeli tekstowej w konsoli.
 */
public class ConsoleTableFormatter {

    private static final int MAX_COLUMN_WIDTH = 48;

    public String format(QueryResult result) {
        if (result == null) {
            return "(brak wyniku)";
        }

        List<String> columns = result.columns();
        if (columns.isEmpty()) {
            return "(zapytanie nie zwróciło żadnych kolumn)";
        }

        int columnCount = columns.size();
        int[] widths = new int[columnCount];
        for (int i = 0; i < columnCount; i++) {
            widths[i] = Math.min(MAX_COLUMN_WIDTH, columns.get(i).length());
        }

        List<List<String>> formattedRows = new ArrayList<>(result.rowCount());
        for (List<Object> row : result.rows()) {
            List<String> formattedRow = new ArrayList<>(columnCount);
            for (int i = 0; i < columnCount; i++) {
                Object val = i < row.size() ? row.get(i) : null;
                String text = truncate(val == null ? "NULL" : String.valueOf(val));
                formattedRow.add(text);
                widths[i] = Math.max(widths[i], text.length());
            }
            formattedRows.add(formattedRow);
        }

        StringBuilder sb = new StringBuilder();
        String separator = buildSeparator(widths);

        sb.append(separator).append('\n');
        sb.append(buildRow(columns.stream().map(ConsoleTableFormatter::truncate).toList(), widths)).append('\n');
        sb.append(separator).append('\n');

        if (formattedRows.isEmpty()) {
            sb.append("(brak wierszy spełniających kryteria)\n");
        } else {
            for (List<String> row : formattedRows) {
                sb.append(buildRow(row, widths)).append('\n');
            }
            sb.append(separator).append('\n');
        }

        sb.append(String.format("Wynik: %d wiersz(y) | Czas: %d ms", result.rowCount(), result.executionTimeMs()));
        return sb.toString();
    }

    private String buildSeparator(int[] widths) {
        StringBuilder sb = new StringBuilder("+");
        for (int width : widths) {
            sb.append("-".repeat(width + 2)).append('+');
        }
        return sb.toString();
    }

    private String buildRow(List<String> values, int[] widths) {
        StringBuilder sb = new StringBuilder("|");
        for (int i = 0; i < widths.length; i++) {
            String value = i < values.size() ? values.get(i) : "";
            sb.append(' ').append(padRight(value, widths[i])).append(" |");
        }
        return sb.toString();
    }

    private static String padRight(String text, int width) {
        if (text.length() >= width) {
            return text;
        }
        return text + " ".repeat(width - text.length());
    }

    private static String truncate(String text) {
        if (text.length() <= MAX_COLUMN_WIDTH) {
            return text;
        }
        return text.substring(0, MAX_COLUMN_WIDTH - 3) + "...";
    }
}
