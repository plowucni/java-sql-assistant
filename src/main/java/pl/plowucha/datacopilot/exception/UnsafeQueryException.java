package pl.plowucha.datacopilot.exception;

/**
 * Wyjątek rzucany w przypadku wykrycia niebezpiecznego lub niedozwolonego zapytania SQL.
 */
public class UnsafeQueryException extends RuntimeException {

    public UnsafeQueryException(String message) {
        super(message);
    }

    public UnsafeQueryException(String message, Throwable cause) {
        super(message, cause);
    }
}
