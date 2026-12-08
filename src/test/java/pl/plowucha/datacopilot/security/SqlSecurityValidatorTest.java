package pl.plowucha.datacopilot.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import pl.plowucha.datacopilot.exception.UnsafeQueryException;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SqlSecurityValidatorTest {

    private SqlSecurityValidator validator;

    @BeforeEach
    void setUp() {
        validator = new SqlSecurityValidator();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT * FROM klienci",
            "SELECT imie, nazwisko FROM klienci WHERE miasto = 'Warszawa' ORDER BY nazwisko;",
            "SELECT k.imie, p.nazwa, z.kwota_calkowita FROM zamowienia z JOIN klienci k ON z.klient_id = k.id JOIN produkty p ON z.produkt_id = p.id",
            "SELECT kategoria, COUNT(*) AS ile, AVG(cena) AS srednia FROM produkty GROUP BY kategoria HAVING COUNT(*) > 1",
            "WITH duze_zamowienia AS (SELECT * FROM zamowienia WHERE kwota_calkowita > 1000) SELECT * FROM duze_zamowienia",
            "SELECT nazwa FROM produkty WHERE id IN (SELECT produkt_id FROM zamowienia)",
            "SELECT imie AS nazwa FROM klienci UNION SELECT nazwa FROM produkty"
    })
    @DisplayName("Powinien przepuścić poprawne pojedyncze zapytania SELECT")
    void shouldAllowValidSingleSelectQueries(String sql) {
        assertDoesNotThrow(() -> validator.validate(sql));
    }

    @Test
    @DisplayName("Powinien zablokować null oraz puste zapytanie")
    void shouldRejectNullAndBlankQueries() {
        assertThrows(UnsafeQueryException.class, () -> validator.validate(null));
        assertThrows(UnsafeQueryException.class, () -> validator.validate(""));
        assertThrows(UnsafeQueryException.class, () -> validator.validate("   \n\t  "));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "INSERT INTO klienci (imie, nazwisko, email, miasto, data_rejestracji) VALUES ('Jan', 'Test', 'j@t.pl', 'Łódź', '2026-01-01')",
            "UPDATE produkty SET cena = 0.01 WHERE id = 1",
            "DELETE FROM zamowienia WHERE id = 1",
            "DROP TABLE klienci",
            "ALTER TABLE produkty ADD COLUMN opis VARCHAR(255)",
            "CREATE TABLE haker (id INT)",
            "TRUNCATE TABLE zamowienia",
            "MERGE INTO klienci KEY(id) VALUES (1, 'X', 'Y', 'x@y.pl', 'Radom', '2026-01-01')",
            "CALL SLEEP(1000)",
            "SET TRACE_LEVEL_SYSTEM_OUT 3"
    })
    @DisplayName("Powinien zablokować instrukcje modyfikujące lub administracyjne")
    void shouldBlockNonSelectStatements(String sql) {
        assertThrows(UnsafeQueryException.class, () -> validator.validate(sql));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT * FROM klienci; DROP TABLE klienci;",
            "SELECT 1; DELETE FROM zamowienia;",
            "SELECT * FROM produkty; SELECT * FROM klienci;"
    })
    @DisplayName("Powinien zablokować wiele instrukcji rozdzielonych średnikiem (stacked queries)")
    void shouldBlockMultipleStatements(String sql) {
        UnsafeQueryException ex = assertThrows(UnsafeQueryException.class, () -> validator.validate(sql));
        assertTrue(ex.getMessage().contains("pojedyncze zapytanie SELECT"));
    }

    @Test
    @DisplayName("Powinien zablokować SELECT ... INTO tworzące nową tabelę")
    void shouldBlockSelectInto() {
        assertThrows(UnsafeQueryException.class,
                () -> validator.validate("SELECT * INTO kopia_klientow FROM klienci"));
    }

    @Test
    @DisplayName("Powinien zablokować klauzulę FOR UPDATE")
    void shouldBlockSelectForUpdate() {
        assertThrows(UnsafeQueryException.class,
                () -> validator.validate("SELECT * FROM produkty FOR UPDATE"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT CSVWRITE('dump.csv', 'SELECT * FROM klienci')",
            "SELECT FILE_READ('/etc/passwd')",
            "SELECT * FROM klienci WHERE 1 = 1 AND RUNSCRIPT('evil.sql') IS NOT NULL"
    })
    @DisplayName("Powinien zablokować niebezpieczne funkcje plikowe/systemowe H2")
    void shouldBlockDangerousFunctions(String sql) {
        assertThrows(UnsafeQueryException.class, () -> validator.validate(sql));
    }

    @Test
    @DisplayName("Powinien zablokować niepoprawną składnię SQL")
    void shouldBlockMalformedSql() {
        assertThrows(UnsafeQueryException.class,
                () -> validator.validate("TO NIE JEST POPRAWNY SQL ???"));
    }
}
