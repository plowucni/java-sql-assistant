package pl.plowucha.datacopilot.ai;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lokalny, deterministyczny generator SQL działający bez dostępu do zewnętrznego API LLM.
 * Rozpoznaje najczęstsze intencje analityczne i pytania w języku polskim oraz angielskim.
 */
public class SmartFallbackSqlGenerator implements SqlGeneratorStrategy {

    private static final Pattern TOP_N_PATTERN = Pattern.compile("\\b(?:top|pierwsz\\w*|najlepsz\\w*|ostatni\\w*)\\s+(\\d{1,3})\\b");

    @Override
    public String generateSql(String naturalLanguageQuestion, String schemaDescription) {
        if (naturalLanguageQuestion == null || naturalLanguageQuestion.isBlank()) {
            return "SELECT * FROM klienci ORDER BY id";
        }

        String normalized = normalize(naturalLanguageQuestion);
        int limit = extractLimit(normalized, 5);

        if (containsAny(normalized, "przychod", "obrot", "laczna wartosc", "suma zamowien", "suma sprzedazy", "ile zarobil")) {
            return """
                    SELECT COUNT(*) AS liczba_zamowien,
                           SUM(kwota_calkowita) AS laczny_przychod,
                           ROUND(AVG(kwota_calkowita), 2) AS srednia_wartosc
                    FROM zamowienia
                    WHERE status <> 'ANULOWANE'
                    """.strip();
        }

        if (containsAny(normalized, "kto co zamowil", "szczegoly zamowien", "pelne zamowienia", "zamowienia z klient", "historia zamowien")) {
            return """
                    SELECT z.id AS zamowienie_id,
                           k.imie || ' ' || k.nazwisko AS klient,
                           k.miasto,
                           p.nazwa AS produkt,
                           z.ilosc,
                           z.kwota_calkowita,
                           z.data_zamowienia,
                           z.status
                    FROM zamowienia z
                    JOIN klienci k ON z.klient_id = k.id
                    JOIN produkty p ON z.produkt_id = p.id
                    ORDER BY z.data_zamowienia DESC
                    """.strip();
        }

        if (containsAny(normalized, "najlepsz", "najwiecej wydal", "top klient", "ranking klient")) {
            return """
                    SELECT k.id,
                           k.imie,
                           k.nazwisko,
                           k.miasto,
                           COUNT(z.id) AS liczba_zamowien,
                           COALESCE(SUM(z.kwota_calkowita), 0) AS suma_wydatkow
                    FROM klienci k
                    LEFT JOIN zamowienia z ON k.id = z.klient_id AND z.status <> 'ANULOWANE'
                    GROUP BY k.id, k.imie, k.nazwisko, k.miasto
                    ORDER BY suma_wydatkow DESC
                    LIMIT %d
                    """.formatted(limit).strip();
        }

        if (containsAny(normalized, "najpopularniejsz", "najczesciej zamawian", "bestseller")) {
            return """
                    SELECT p.id,
                           p.nazwa,
                           p.kategoria,
                           COALESCE(SUM(z.ilosc), 0) AS sprzedane_sztuki,
                           COALESCE(SUM(z.kwota_calkowita), 0) AS przychod
                    FROM produkty p
                    LEFT JOIN zamowienia z ON p.id = z.produkt_id AND z.status <> 'ANULOWANE'
                    GROUP BY p.id, p.nazwa, p.kategoria
                    ORDER BY sprzedane_sztuki DESC, przychod DESC
                    LIMIT %d
                    """.formatted(limit).strip();
        }

        if (containsAny(normalized, "najdrozsz", "drogie produkt", "najwyzsza cena")) {
            return "SELECT id, nazwa, kategoria, cena, stan_magazynowy FROM produkty ORDER BY cena DESC LIMIT " + limit;
        }

        if (containsAny(normalized, "najtansz", "tanie produkt")) {
            return "SELECT id, nazwa, kategoria, cena, stan_magazynowy FROM produkty ORDER BY cena ASC LIMIT " + limit;
        }

        if (containsAny(normalized, "wyczerpani", "malo na stanie", "niski stan", "brakuje", "stan magazynowy")) {
            return "SELECT id, nazwa, kategoria, cena, stan_magazynowy FROM produkty WHERE stan_magazynowy < 10 ORDER BY stan_magazynowy ASC";
        }

        if (containsAny(normalized, "srednia cena", "statystyki produkt", "wedlug kategorii", "po kategoriach")) {
            return """
                    SELECT kategoria,
                           COUNT(*) AS liczba_produktow,
                           ROUND(AVG(cena), 2) AS srednia_cena,
                           SUM(stan_magazynowy) AS laczny_stan
                    FROM produkty
                    GROUP BY kategoria
                    ORDER BY liczba_produktow DESC
                    """.strip();
        }

        if (containsAny(normalized, "ile jest klient", "liczba klient", "ilu klient")) {
            return "SELECT COUNT(*) AS liczba_klientow FROM klienci";
        }

        if (containsAny(normalized, "ile jest produkt", "liczba produkt")) {
            return "SELECT COUNT(*) AS liczba_produktow FROM produkty";
        }

        if (containsAny(normalized, "ile jest zamowien", "liczba zamowien", "podsumowanie zamowien", "wedlug statusu")) {
            return "SELECT status, COUNT(*) AS liczba, SUM(kwota_calkowita) AS laczna_kwota FROM zamowienia GROUP BY status ORDER BY liczba DESC";
        }

        String matchedCity = detectCity(normalized);
        if (matchedCity != null) {
            return "SELECT id, imie, nazwisko, email, miasto, data_rejestracji FROM klienci WHERE LOWER(miasto) = '"
                    + matchedCity + "' ORDER BY nazwisko";
        }

        String matchedStatus = detectStatus(normalized);
        if (matchedStatus != null) {
            return """
                    SELECT z.id, k.imie || ' ' || k.nazwisko AS klient, p.nazwa AS produkt,
                           z.ilosc, z.kwota_calkowita, z.data_zamowienia, z.status
                    FROM zamowienia z
                    JOIN klienci k ON z.klient_id = k.id
                    JOIN produkty p ON z.produkt_id = p.id
                    WHERE z.status = '%s'
                    ORDER BY z.data_zamowienia DESC
                    """.formatted(matchedStatus).strip();
        }

        String matchedCategory = detectCategory(normalized);
        if (matchedCategory != null) {
            return "SELECT id, nazwa, kategoria, cena, stan_magazynowy FROM produkty WHERE LOWER(kategoria) = '"
                    + matchedCategory + "' ORDER BY cena DESC";
        }

        if (containsAny(normalized, "klient", "klienci", "uzytkown", "customers")) {
            return "SELECT id, imie, nazwisko, email, miasto, data_rejestracji FROM klienci ORDER BY id";
        }

        if (containsAny(normalized, "produkt", "towar", "asortyment", "katalog", "products")) {
            return "SELECT id, nazwa, kategoria, cena, stan_magazynowy FROM produkty ORDER BY id";
        }

        if (containsAny(normalized, "zamowien", "zakup", "sprzedaz", "orders")) {
            return """
                    SELECT z.id, k.imie || ' ' || k.nazwisko AS klient, p.nazwa AS produkt,
                           z.ilosc, z.kwota_calkowita, z.data_zamowienia, z.status
                    FROM zamowienia z
                    JOIN klienci k ON z.klient_id = k.id
                    JOIN produkty p ON z.produkt_id = p.id
                    ORDER BY z.data_zamowienia DESC
                    """.strip();
        }

        return """
                SELECT z.id AS zamowienie_id,
                       k.imie || ' ' || k.nazwisko AS klient,
                       p.nazwa AS produkt,
                       z.kwota_calkowita,
                       z.status
                FROM zamowienia z
                JOIN klienci k ON z.klient_id = k.id
                JOIN produkty p ON z.produkt_id = p.id
                ORDER BY z.id
                """.strip();
    }

    @Override
    public String getStrategyName() {
        return "SmartFallback (lokalny silnik regułowy)";
    }

    private static String normalize(String text) {
        String lower = text.toLowerCase(Locale.ROOT).replace('ł', 'l');
        String decomposed = Normalizer.normalize(lower, Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{InCombiningDiacriticalMarks}+", "");
    }

    private static boolean containsAny(String text, String... keywords) {
        for (String keyword : keywords) {
            if (text.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private static int extractLimit(String normalized, int defaultLimit) {
        Matcher matcher = TOP_N_PATTERN.matcher(normalized);
        if (matcher.find()) {
            int parsed = Integer.parseInt(matcher.group(1));
            return Math.max(1, Math.min(parsed, 100));
        }
        return defaultLimit;
    }

    private static String detectCity(String normalized) {
        if (normalized.contains("warszaw")) return "warszawa";
        if (normalized.contains("krakow")) return "kraków";
        if (normalized.contains("gdansk")) return "gdańsk";
        if (normalized.contains("wroclaw")) return "wrocław";
        if (normalized.contains("poznan")) return "poznań";
        return null;
    }

    private static String detectStatus(String normalized) {
        if (normalized.contains("anulowan")) return "ANULOWANE";
        if (normalized.contains("zrealizowan")) return "ZREALIZOWANE";
        if (normalized.contains("trakcie")) return "W_TRAKCIE";
        if (containsAny(normalized, "nowe zamowien", "nowych zamowien", "status nowe")) return "NOWE";
        return null;
    }

    private static String detectCategory(String normalized) {
        if (normalized.contains("elektronik")) return "elektronika";
        if (normalized.contains("akcesori")) return "akcesoria";
        if (containsAny(normalized, "biur", "mebl")) return "biuro";
        return null;
    }
}
