package pl.plowucha.datacopilot.ai;

/**
 * Strategia generowania zapytań SQL na podstawie pytania w języku naturalnym oraz schematu bazy.
 */
public interface SqlGeneratorStrategy {

    /**
     * Tłumaczy pytanie użytkownika na pojedyncze zapytanie SQL SELECT dla bazy H2.
     *
     * @param naturalLanguageQuestion pytanie użytkownika w języku naturalnym
     * @param schemaDescription       opis schematu bazy danych
     * @return wygenerowane zapytanie SQL
     */
    String generateSql(String naturalLanguageQuestion, String schemaDescription);

    /**
     * Zwraca czytelną nazwę strategii (np. do wyświetlenia w interfejsie CLI).
     */
    default String getStrategyName() {
        return getClass().getSimpleName();
    }
}
