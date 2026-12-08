package pl.plowucha.datacopilot.db;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Odczytuje metadane schematu bazy danych przy użyciu {@link DatabaseMetaData}
 * i buduje zwięzły opis tabel, kolumn oraz relacji dla generatorów SQL.
 */
public class SchemaExtractor {

    public String extractSchema(Connection connection) throws SQLException {
        if (connection == null || connection.isClosed()) {
            throw new IllegalStateException("Połączenie z bazą danych jest zamknięte lub null.");
        }

        DatabaseMetaData metaData = connection.getMetaData();
        StringBuilder schemaBuilder = new StringBuilder();
        schemaBuilder.append("=== SCHEMAT BAZY DANYCH (H2) ===\n");

        List<String> tables = new ArrayList<>();
        try (ResultSet tablesRs = metaData.getTables(null, "PUBLIC", "%", new String[]{"TABLE"})) {
            while (tablesRs.next()) {
                tables.add(tablesRs.getString("TABLE_NAME"));
            }
        }

        if (tables.isEmpty()) {
            schemaBuilder.append("(brak tabel w schemacie PUBLIC)\n");
            return schemaBuilder.toString();
        }

        for (String tableName : tables) {
            Set<String> primaryKeys = extractPrimaryKeys(metaData, tableName);
            Map<String, String> foreignKeys = extractForeignKeys(metaData, tableName);

            schemaBuilder.append("\nTABELA: ").append(tableName).append('\n');
            try (ResultSet columnsRs = metaData.getColumns(null, "PUBLIC", tableName, "%")) {
                while (columnsRs.next()) {
                    String colName = columnsRs.getString("COLUMN_NAME");
                    String typeName = columnsRs.getString("TYPE_NAME");
                    int size = columnsRs.getInt("COLUMN_SIZE");
                    int nullable = columnsRs.getInt("NULLABLE");

                    schemaBuilder.append("  - ").append(colName)
                            .append(" (").append(typeName);
                    if (size > 0 && isSizedType(typeName)) {
                        schemaBuilder.append('(').append(size).append(')');
                    }
                    if (primaryKeys.contains(colName)) {
                        schemaBuilder.append(", PK");
                    }
                    if (foreignKeys.containsKey(colName)) {
                        schemaBuilder.append(", FK -> ").append(foreignKeys.get(colName));
                    }
                    if (nullable == DatabaseMetaData.columnNoNulls) {
                        schemaBuilder.append(", NOT NULL");
                    }
                    schemaBuilder.append(")\n");
                }
            }
        }

        return schemaBuilder.toString();
    }

    private Set<String> extractPrimaryKeys(DatabaseMetaData metaData, String tableName) throws SQLException {
        Set<String> pks = new LinkedHashSet<>();
        try (ResultSet pkRs = metaData.getPrimaryKeys(null, "PUBLIC", tableName)) {
            while (pkRs.next()) {
                pks.add(pkRs.getString("COLUMN_NAME"));
            }
        }
        return pks;
    }

    private Map<String, String> extractForeignKeys(DatabaseMetaData metaData, String tableName) throws SQLException {
        Map<String, String> fks = new LinkedHashMap<>();
        try (ResultSet fkRs = metaData.getImportedKeys(null, "PUBLIC", tableName)) {
            while (fkRs.next()) {
                String fkColumn = fkRs.getString("FKCOLUMN_NAME");
                String pkTable = fkRs.getString("PKTABLE_NAME");
                String pkColumn = fkRs.getString("PKCOLUMN_NAME");
                fks.put(fkColumn, pkTable + "(" + pkColumn + ")");
            }
        }
        return fks;
    }

    private boolean isSizedType(String typeName) {
        if (typeName == null) {
            return false;
        }
        String upper = typeName.toUpperCase();
        return upper.contains("VARCHAR") || upper.contains("CHAR") || upper.contains("DECIMAL") || upper.contains("NUMERIC");
    }
}
