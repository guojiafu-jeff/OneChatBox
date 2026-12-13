/**
 * File Name: Database.java
 * Description: One SQLite database file: where it is and how to open a connection to it.
 */

package modelrouter.storage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * One SQLite database, kept in a single file.
 * It knows where the file is and opens connections to it. The stores of this package get their
 * connections here, so none of them has to know where the database is.
 * This class uses only JDBC, the database interfaces that come with Java. Which database
 * answers is decided by the start of the url ("jdbc:sqlite:") and by the driver that Maven
 * puts next to the program.
 */
public final class Database {

    private static final String URL_PREFIX = "jdbc:sqlite:";

    private final String url;

    /**
     * Point to a database file. The folder of the file is created if it does not exist yet.
     * SQLite creates the file itself, the first time a connection is opened.
     *
     * @param file the database file, for example data/modelrouter.db
     * @throws IllegalArgumentException if the file is missing or is not inside a folder
     * @throws StorageException if the folder cannot be created
     */
    public Database(Path file) {
        if (file == null) {
            throw new IllegalArgumentException("a file is required");
        }
        Path absolute = file.toAbsolutePath();
        // Only the root of the disk has no folder around it, and that cannot be a database file.
        Path folder = absolute.getParent();
        if (folder == null) {
            throw new IllegalArgumentException(file + " is not a file inside a folder");
        }
        try {
            Files.createDirectories(folder);
        } catch (IOException e) {
            throw new StorageException("cannot create the folder " + folder, e);
        }
        this.url = URL_PREFIX + absolute;
    }

    /**
     * Open a connection to the database. The caller has to close it.
     *
     * @return a new connection
     * @throws SQLException if the file cannot be opened
     */
    Connection connect() throws SQLException {
        return DriverManager.getConnection(url);
    }

    /**
     * Run one statement that has no values to fill in and gives no rows back, for example CREATE TABLE.
     *
     * @param sql the statement
     * @throws StorageException if the database cannot run it
     */
    void run(String sql) {
        try (Connection connection = connect(); Statement statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        } catch (SQLException e) {
            throw new StorageException("the database cannot run: " + sql, e);
        }
    }

}










