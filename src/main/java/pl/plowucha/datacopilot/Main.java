package pl.plowucha.datacopilot;

import pl.plowucha.datacopilot.ai.LlmSqlGenerator;
import pl.plowucha.datacopilot.ai.SmartFallbackSqlGenerator;
import pl.plowucha.datacopilot.ai.SqlGeneratorStrategy;
import pl.plowucha.datacopilot.db.DatabaseManager;
import pl.plowucha.datacopilot.exception.UnsafeQueryException;
import pl.plowucha.datacopilot.model.QueryResult;
import pl.plowucha.datacopilot.security.SqlSecurityValidator;
import pl.plowucha.datacopilot.ui.ConsoleTableFormatter;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.Scanner;

/**
 * Punkt wejścia aplikacji Java SQL Assistant (Data Copilot) z interaktywną pętlą CLI.
 */
public class Main {

    public static void main(String[] args) {
        SqlSecurityValidator securityValidator = new SqlSecurityValidator();
        ConsoleTableFormatter tableFormatter = new ConsoleTableFormatter();
        LlmSqlGenerator llmGenerator = new LlmSqlGenerator();
        SmartFallbackSqlGenerator fallbackGenerator = new SmartFallbackSqlGenerator();

        SqlGeneratorStrategy activeStrategy = llmGenerator.isConfigured() ? llmGenerator : fallbackGenerator;

        try (DatabaseManager dbManager = new DatabaseManager(securityValidator);
             Scanner scanner = new Scanner(System.in, StandardCharsets.UTF_8)) {

            String schemaDescription = dbManager.extractSchema();
            printWelcomeBanner(activeStrategy);

            while (true) {
                System.out.print("\nDataCopilot> ");
                if (!scanner.hasNextLine()) {
                    break;
                }
                String input = scanner.nextLine().trim();
                if (input.isEmpty()) {
                    continue;
                }

                if (isExitCommand(input)) {
                    System.out.println("Zamykanie Data Copilot. Do zobaczenia!");
                    break;
                }

                if (input.equalsIgnoreCase("/help")) {
                    printHelp();
                    continue;
                }

                if (input.equalsIgnoreCase("/schema")) {
                    System.out.println(schemaDescription);
                    continue;
                }

                if (input.equalsIgnoreCase("/examples")) {
                    printExamples();
                    continue;
                }

                if (input.equalsIgnoreCase("/mode")) {
                    System.out.println("Aktywna strategia: " + activeStrategy.getStrategyName());
                    continue;
                }

                String sqlToExecute;
                if (input.toLowerCase().startsWith("/sql ")) {
                    sqlToExecute = input.substring(5).trim();
                } else {
                    sqlToExecute = generateSqlWithFallback(activeStrategy, fallbackGenerator, input, schemaDescription);
                    System.out.println("[Wygenerowany SQL]: " + sqlToExecute);
                }

                executeAndPrint(dbManager, securityValidator, tableFormatter, sqlToExecute);
            }
        } catch (SQLException e) {
            System.err.println("Błąd krytyczny bazy danych H2: " + e.getMessage());
        }
    }

    private static String generateSqlWithFallback(
            SqlGeneratorStrategy primaryStrategy,
            SqlGeneratorStrategy fallbackStrategy,
            String question,
            String schemaDescription
    ) {
        try {
            return primaryStrategy.generateSql(question, schemaDescription);
        } catch (RuntimeException e) {
            if (primaryStrategy == fallbackStrategy) {
                throw e;
            }
            System.out.println("[Ostrzeżenie LLM]: " + e.getMessage());
            System.out.println("[Info]: Przełączanie na tryb awaryjny: " + fallbackStrategy.getStrategyName());
            return fallbackStrategy.generateSql(question, schemaDescription);
        }
    }

    private static void executeAndPrint(
            DatabaseManager dbManager,
            SqlSecurityValidator securityValidator,
            ConsoleTableFormatter formatter,
            String sql
    ) {
        try {
            securityValidator.validate(sql);
            QueryResult result = dbManager.executeQuery(sql);
            System.out.println(formatter.format(result));
        } catch (UnsafeQueryException e) {
            System.out.println("[BLOKADA BEZPIECZEŃSTWA]: " + e.getMessage());
        } catch (SQLException e) {
            System.out.println("[BŁĄD SQL]: " + e.getMessage());
        }
    }

    private static boolean isExitCommand(String input) {
        String lower = input.toLowerCase();
        return lower.equals("/exit") || lower.equals("exit") || lower.equals("quit");
    }

    private static void printWelcomeBanner(SqlGeneratorStrategy strategy) {
        System.out.println("============================================================");
        System.out.println("       Java SQL Assistant (pl.plowucha.datacopilot)");
        System.out.println("============================================================");
        System.out.println("Baza: H2 in-memory (tabele: KLIENCI, PRODUKTY, ZAMOWIENIA)");
        System.out.println("Bezpieczeństwo: JSqlParser (tylko pojedynczy SELECT)");
        System.out.println("Strategia AI: " + strategy.getStrategyName());
        System.out.println("Wpisz pytanie w języku naturalnym lub /help po listę komend.");
    }

    private static void printHelp() {
        System.out.println("""
                Dostępne komendy:
                  /schema          - wyświetla schemat bazy odczytany z DatabaseMetaData
                  /examples        - pokazuje przykładowe pytania do asystenta
                  /sql <zapytanie> - uruchamia własne zapytanie SQL przez walidator bezpieczeństwa
                  /mode            - wyświetla aktualną strategię generowania SQL
                  /help            - pokazuje tę pomoc
                  /exit            - kończy działanie programu (lub exit / quit)
                """);
    }

    private static void printExamples() {
        System.out.println("""
                Przykładowe pytania:
                  - Pokaż wszystkich klientów z Warszawy
                  - Jakie są najdroższe produkty?
                  - Kto co zamówił?
                  - Jaki jest łączny przychód ze sprzedaży?
                  - Pokaż top 3 najlepszych klientów
                  - Które produkty mają niski stan magazynowy?
                  - Pokaż anulowane zamówienia
                Przykładowy test bezpieczeństwa:
                  - /sql SELECT * FROM klienci; DROP TABLE klienci;
                  - /sql DELETE FROM zamowienia
                """);
    }
}
