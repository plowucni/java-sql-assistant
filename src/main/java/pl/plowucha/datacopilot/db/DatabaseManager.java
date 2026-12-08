package pl.plowucha.datacopilot.db;

import pl.plowucha.datacopilot.model.QueryResult;
import pl.plowucha.datacopilot.security.SqlSecurityValidator;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Zarządza połączeniem z bazą H2 in-memory, inicjalizuje schemat i dane testowe
 * oraz bezpiecznie wykonuje zweryfikowane zapytania SELECT.
 */
public class DatabaseManager implements AutoCloseable {

    private static final String DEFAULT_JDBC_URL = "jdbc:h2:mem:datacopilot;DB_CLOSE_DELAY=-1";
    private static final int MAX_ROWS = 1000;
    private static final int QUERY_TIMEOUT_SECONDS = 10;

    private final Connection connection;
    private final SqlSecurityValidator securityValidator;
    private final SchemaExtractor schemaExtractor;

    public DatabaseManager() throws SQLException {
        this(DEFAULT_JDBC_URL, new SqlSecurityValidator(), new SchemaExtractor());
    }

    public DatabaseManager(SqlSecurityValidator securityValidator) throws SQLException {
        this(DEFAULT_JDBC_URL, securityValidator, new SchemaExtractor());
    }

    public DatabaseManager(String jdbcUrl, SqlSecurityValidator securityValidator, SchemaExtractor schemaExtractor)
            throws SQLException {
        this.securityValidator = Objects.requireNonNull(securityValidator, "SqlSecurityValidator nie może być null");
        this.schemaExtractor = Objects.requireNonNull(schemaExtractor, "SchemaExtractor nie może być null");
        this.connection = DriverManager.getConnection(
                Objects.requireNonNull(jdbcUrl, "JDBC URL nie może być null"),
                "sa",
                ""
        );
        initializeDatabase();
    }

    private void initializeDatabase() throws SQLException {
        try (Statement stmt = connection.createStatement()) {
            stmt.execute("DROP TABLE IF EXISTS zamowienia");
            stmt.execute("DROP TABLE IF EXISTS produkty");
            stmt.execute("DROP TABLE IF EXISTS klienci");

            stmt.execute("""
                    CREATE TABLE klienci (
                        id INT PRIMARY KEY AUTO_INCREMENT,
                        imie VARCHAR(100) NOT NULL,
                        nazwisko VARCHAR(100) NOT NULL,
                        email VARCHAR(150) UNIQUE NOT NULL,
                        miasto VARCHAR(100) NOT NULL,
                        data_rejestracji DATE NOT NULL
                    )
                    """);

            stmt.execute("""
                    CREATE TABLE produkty (
                        id INT PRIMARY KEY AUTO_INCREMENT,
                        nazwa VARCHAR(150) NOT NULL,
                        kategoria VARCHAR(100) NOT NULL,
                        cena DECIMAL(10, 2) NOT NULL,
                        stan_magazynowy INT NOT NULL
                    )
                    """);

            stmt.execute("""
                    CREATE TABLE zamowienia (
                        id INT PRIMARY KEY AUTO_INCREMENT,
                        klient_id INT NOT NULL,
                        produkt_id INT NOT NULL,
                        ilosc INT NOT NULL,
                        kwota_calkowita DECIMAL(10, 2) NOT NULL,
                        data_zamowienia DATE NOT NULL,
                        status VARCHAR(50) NOT NULL,
                        CONSTRAINT fk_zamowienia_klient FOREIGN KEY (klient_id) REFERENCES klienci(id),
                        CONSTRAINT fk_zamowienia_produkt FOREIGN KEY (produkt_id) REFERENCES produkty(id)
                    )
                    """);

            seedSampleData(stmt);
        }
    }

    private void seedSampleData(Statement stmt) throws SQLException {
        stmt.execute("""
                INSERT INTO klienci (imie, nazwisko, email, miasto, data_rejestracji) VALUES
                ('Anna', 'Kowalska', 'anna.kowalska@example.pl', 'Warszawa', '2025-01-12'),
                ('Piotr', 'Nowak', 'piotr.nowak@example.pl', 'Kraków', '2025-02-04'),
                ('Katarzyna', 'Wiśniewska', 'k.wisniewska@example.pl', 'Gdańsk', '2025-03-19'),
                ('Tomasz', 'Zieliński', 'tomasz.zielinski@example.pl', 'Wrocław', '2025-04-08'),
                ('Magdalena', 'Wójcik', 'm.wojcik@example.pl', 'Warszawa', '2025-05-21'),
                ('Michał', 'Kamiński', 'michal.kaminski@example.pl', 'Poznań', '2025-06-15'),
                ('Agnieszka', 'Lewandowska', 'a.lewandowska@example.pl', 'Kraków', '2025-07-02')
                """);

        stmt.execute("""
                INSERT INTO produkty (nazwa, kategoria, cena, stan_magazynowy) VALUES
                ('Laptop ProBook 15', 'Elektronika', 4299.00, 14),
                ('Monitor UltraWide 34', 'Elektronika', 2199.00, 7),
                ('Klawiatura Mechaniczna RGB', 'Akcesoria', 349.00, 28),
                ('Mysz Bezprzewodowa Ergo', 'Akcesoria', 199.00, 42),
                ('Słuchawki Studio ANC', 'Elektronika', 899.00, 5),
                ('Biurko Regulowane Elektrycznie', 'Biuro', 1650.00, 3),
                ('Fotel Ergonomiczny Comfort', 'Biuro', 1290.00, 9),
                ('Stacja Dokująca USB-C', 'Akcesoria', 449.00, 18)
                """);

        stmt.execute("""
                INSERT INTO zamowienia (klient_id, produkt_id, ilosc, kwota_calkowita, data_zamowienia, status) VALUES
                (1, 1, 1, 4299.00, '2026-01-10', 'ZREALIZOWANE'),
                (1, 3, 2, 698.00, '2026-01-18', 'ZREALIZOWANE'),
                (2, 2, 1, 2199.00, '2026-02-02', 'ZREALIZOWANE'),
                (3, 5, 1, 899.00, '2026-02-14', 'W_TRAKCIE'),
                (4, 6, 1, 1650.00, '2026-03-01', 'ZREALIZOWANE'),
                (5, 1, 2, 8598.00, '2026-03-11', 'ZREALIZOWANE'),
                (5, 4, 3, 597.00, '2026-03-19', 'NOWE'),
                (6, 7, 1, 1290.00, '2026-04-05', 'ANULOWANE'),
                (7, 8, 2, 898.00, '2026-04-12', 'W_TRAKCIE'),
                (2, 4, 1, 199.00, '2026-04-20', 'ZREALIZOWANE'),
                (3, 2, 1, 2199.00, '2026-05-03', 'NOWE')
                """);
    }

    /**
     * Waliduje zapytanie przez {@link SqlSecurityValidator} i wykonuje je w bazie H2.
     */
    public QueryResult executeQuery(String sql) throws SQLException {
        securityValidator.validate(sql);

        long startNanos = System.nanoTime();
        try (Statement stmt = connection.createStatement()) {
            stmt.setMaxRows(MAX_ROWS);
            stmt.setQueryTimeout(QUERY_TIMEOUT_SECONDS);

            try (ResultSet rs = stmt.executeQuery(sql)) {
                ResultSetMetaData metaData = rs.getMetaData();
                int columnCount = metaData.getColumnCount();

                List<String> columns = new ArrayList<>(columnCount);
                for (int i = 1; i <= columnCount; i++) {
                    columns.add(metaData.getColumnLabel(i));
                }

                List<List<Object>> rows = new ArrayList<>();
                while (rs.next()) {
                    List<Object> row = new ArrayList<>(columnCount);
                    for (int i = 1; i <= columnCount; i++) {
                        row.add(rs.getObject(i));
                    }
                    rows.add(row);
                }

                long elapsedMs = Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
                return new QueryResult(columns, rows, elapsedMs);
            }
        }
    }

    public String extractSchema() throws SQLException {
        return schemaExtractor.extractSchema(connection);
    }

    public Connection getConnection() {
        return connection;
    }

    @Override
    public void close() throws SQLException {
        if (connection != null && !connection.isClosed()) {
            connection.close();
        }
    }
}
