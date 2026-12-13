/**
 * File Name: StorageException.java
 * Description: The exception thrown when the database cannot be read or written.
 */

package modelrouter.storage;

/**
 * The database could not be read or written.
 * It is an unchecked exception on purpose. Ledger and PolicyStore declare no exception, because
 * a store in memory cannot fail, and the code that calls them could not repair a broken
 * database anyway. So the failure travels up until it reaches code that can report it.
 */
public final class StorageException extends RuntimeException {

    /**
     * Create an exception.
     *
     * @param message what could not be done
     * @param cause the exception of the database driver or of the file system
     */
    public StorageException(String message, Throwable cause) {
        super(message, cause);
    }

}



