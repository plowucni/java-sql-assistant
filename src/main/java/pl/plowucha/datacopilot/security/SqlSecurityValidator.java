package pl.plowucha.datacopilot.security;

import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.ExpressionVisitorAdapter;
import net.sf.jsqlparser.expression.Function;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.Statements;
import net.sf.jsqlparser.statement.select.FromItem;
import net.sf.jsqlparser.statement.select.Join;
import net.sf.jsqlparser.statement.select.ParenthesedSelect;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;
import net.sf.jsqlparser.statement.select.SelectItem;
import net.sf.jsqlparser.statement.select.SelectVisitorAdapter;
import net.sf.jsqlparser.statement.select.SetOperationList;
import net.sf.jsqlparser.statement.select.Values;
import net.sf.jsqlparser.statement.select.WithItem;
import pl.plowucha.datacopilot.exception.UnsafeQueryException;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Walidator bezpieczeństwa SQL oparty o parser AST JSqlParser.
 * Przepuszcza wyłącznie pojedyncze zapytania typu SELECT w trybie tylko do odczytu.
 */
public class SqlSecurityValidator {

    private static final Set<String> DANGEROUS_FUNCTIONS = Set.of(
            "CSVWRITE",
            "CSVREAD",
            "FILE_WRITE",
            "FILE_READ",
            "RUNSCRIPT",
            "LINK_SCHEMA",
            "MEMORY_FREE",
            "MEMORY_USED",
            "SYSTEM_COMBINE_BLOB",
            "SYSTEM_COMBINE_CLOB"
    );

    /**
     * Weryfikuje podane zapytanie SQL i rzuca {@link UnsafeQueryException},
     * jeśli nie jest ono pojedynczym, bezpiecznym zapytaniem SELECT.
     *
     * @param sql zapytanie SQL do sprawdzenia
     */
    public void validate(String sql) {
        if (sql == null || sql.isBlank()) {
            throw new UnsafeQueryException("Zapytanie SQL nie może być puste.");
        }

        Statements statements;
        try {
            statements = CCJSqlParserUtil.parseStatements(sql.trim());
        } catch (JSQLParserException e) {
            throw new UnsafeQueryException("Błąd parsowania SQL lub niedozwolona składnia: " + e.getMessage(), e);
        }

        List<Statement> statementList = statements.getStatements();
        if (statementList == null || statementList.size() != 1) {
            int count = statementList == null ? 0 : statementList.size();
            throw new UnsafeQueryException(
                    "Dozwolone jest wyłącznie pojedyncze zapytanie SELECT (wykryto instrukcji: " + count + ")."
            );
        }

        Statement statement = statementList.get(0);
        if (!(statement instanceof Select select)) {
            String typeName = statement == null ? "null" : statement.getClass().getSimpleName();
            throw new UnsafeQueryException(
                    "Niedozwolona operacja SQL (" + typeName + "). Dozwolone jest wyłącznie zapytanie SELECT."
            );
        }

        validateSelect(select);
    }

    private void validateSelect(Select select) {
        if (select.getWithItemsList() != null) {
            for (WithItem withItem : select.getWithItemsList()) {
                if (withItem.getSelect() != null) {
                    validateSelect(withItem.getSelect());
                }
            }
        }

        select.accept(new SelectSafetyVisitor());
    }

    private final class SelectSafetyVisitor extends SelectVisitorAdapter {

        private final ExpressionSafetyVisitor expressionVisitor = new ExpressionSafetyVisitor();

        @Override
        public void visit(PlainSelect plainSelect) {
            if ((plainSelect.getIntoTables() != null && !plainSelect.getIntoTables().isEmpty())
                    || plainSelect.getIntoTempTable() != null) {
                throw new UnsafeQueryException("Zapytania SELECT ... INTO są zablokowane ze względów bezpieczeństwa.");
            }

            if (plainSelect.getForMode() != null || plainSelect.getForUpdateTable() != null) {
                throw new UnsafeQueryException("Klauzule blokujące (FOR UPDATE / FOR SHARE) są zablokowane.");
            }

            if (plainSelect.getSelectItems() != null) {
                for (SelectItem<?> item : plainSelect.getSelectItems()) {
                    Expression expr = item.getExpression();
                    if (expr != null) {
                        expr.accept(expressionVisitor);
                    }
                }
            }

            validateFromItem(plainSelect.getFromItem());

            if (plainSelect.getJoins() != null) {
                for (Join join : plainSelect.getJoins()) {
                    validateFromItem(join.getFromItem());
                    if (join.getOnExpressions() != null) {
                        for (Expression onExpr : join.getOnExpressions()) {
                            onExpr.accept(expressionVisitor);
                        }
                    }
                }
            }

            if (plainSelect.getWhere() != null) {
                plainSelect.getWhere().accept(expressionVisitor);
            }

            if (plainSelect.getHaving() != null) {
                plainSelect.getHaving().accept(expressionVisitor);
            }
        }

        @Override
        public void visit(SetOperationList setOpList) {
            if (setOpList.getSelects() != null) {
                for (Select subSelect : setOpList.getSelects()) {
                    validateSelect(subSelect);
                }
            }
        }

        @Override
        public void visit(ParenthesedSelect parenthesedSelect) {
            if (parenthesedSelect.getSelect() != null) {
                validateSelect(parenthesedSelect.getSelect());
            }
        }

        @Override
        public void visit(Values values) {
            throw new UnsafeQueryException("Samodzielne zapytanie VALUES jest niedozwolone; użyj pojedynczego SELECT.");
        }

        private void validateFromItem(FromItem fromItem) {
            if (fromItem instanceof ParenthesedSelect subSelect) {
                validateSelect(subSelect);
            }
        }
    }

    private final class ExpressionSafetyVisitor extends ExpressionVisitorAdapter {

        @Override
        public void visit(Function function) {
            if (function.getName() != null) {
                String upperName = function.getName().toUpperCase(Locale.ROOT);
                if (DANGEROUS_FUNCTIONS.contains(upperName)) {
                    throw new UnsafeQueryException("Użycie potencjalnie niebezpiecznej funkcji SQL '" + upperName + "' jest zablokowane.");
                }
            }
            super.visit(function);
        }

        @Override
        public void visit(ParenthesedSelect subSelect) {
            validateSelect(subSelect);
        }
    }
}
