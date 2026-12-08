package pl.plowucha.datacopilot.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Niemutowalny model wyniku zapytania SQL zawierający nazwy kolumn, wiersze oraz czas wykonania.
 */
public record QueryResult(
        List<String> columns,
        List<List<Object>> rows,
        long executionTimeMs
) {
    public QueryResult {
        Objects.requireNonNull(columns, "Lista kolumn nie może być null");
        Objects.requireNonNull(rows, "Lista wierszy nie może być null");
        columns = List.copyOf(columns);

        List<List<Object>> immutableRows = new ArrayList<>(rows.size());
        for (List<Object> row : rows) {
            Objects.requireNonNull(row, "Wiersz wyniku nie może być null");
            immutableRows.add(Collections.unmodifiableList(new ArrayList<>(row)));
        }
        rows = Collections.unmodifiableList(immutableRows);
    }

    public int rowCount() {
        return rows.size();
    }

    public boolean isEmpty() {
        return rows.isEmpty();
    }
}
