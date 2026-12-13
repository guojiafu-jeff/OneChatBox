/**
 * File Name: DatabaseLedger.java
 * Description: A ledger that keeps its entries in a table of the database.
 */

package modelrouter.storage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import modelrouter.core.Money;
import modelrouter.wallet.Ledger;
import modelrouter.wallet.LedgerEntry;

/**
 * A ledger that keeps its entries in the table ledger_entry.
 * They are still there after the program has been stopped and started again.
 * Repository pattern: a second concrete implementation of the Repository, next to InMemoryLedger.
 * The wallet cannot tell which of the two it is talking to.
 */
public final class DatabaseLedger implements Ledger {

    // One row is one entry. The id is given by the database and grows with every new row, so
    // sorting by it gives the order in which the entries were saved.
    private static final String CREATE_TABLE = """
            CREATE TABLE IF NOT EXISTS ledger_entry (
                id              INTEGER PRIMARY KEY,
                time_millis     INTEGER NOT NULL,
                user_id         TEXT    NOT NULL,
                type            TEXT    NOT NULL,
                amount_micros   INTEGER NOT NULL,
                request_id      TEXT,
                model_id        TEXT,
                provider_id     TEXT
            )""";
    // With this index the database finds the rows of one user without reading everyone's rows.
    private static final String CREATE_INDEX =
            "CREATE INDEX IF NOT EXISTS ledger_entry_by_user ON ledger_entry (user_id)";
    private static final String INSERT = """
            INSERT INTO ledger_entry
                (time_millis, user_id, type, amount_micros, request_id, model_id, provider_id)
            VALUES (?, ?, ?, ?, ?, ?, ?)""";
    private static final String SELECT_BY_USER = """
            SELECT time_millis, user_id, type, amount_micros, request_id, model_id, provider_id
            FROM ledger_entry
            WHERE user_id = ?
            ORDER BY id""";

    private final Database database;

    /**
     * Create the ledger. The table and its index are created if the database is new.
     *
     * @param database the database to keep the entries in
     * @throws IllegalArgumentException if the database is missing
     * @throws StorageException if the database cannot be opened or the table cannot be created
     */
    public DatabaseLedger(Database database) {
        if (database == null) {
            throw new IllegalArgumentException("a database is required");
        }
        this.database = database;
        database.run(CREATE_TABLE);
        database.run(CREATE_INDEX);
    }

    /**
     * Keep one more entry, as a new row. When this method returns, the row is in the file.
     *
     * @param entry the entry to keep
     * @throws StorageException if the row cannot be written
     */
    @Override
    public void save(LedgerEntry entry) {
        try (Connection connection = database.connect();
             PreparedStatement insert = connection.prepareStatement(INSERT)) {
            insert.setLong(1, entry.timeMillis());
            insert.setString(2, entry.userId());
            insert.setString(3, entry.type().name());
            insert.setLong(4, entry.amount().micros());
            insert.setString(5, entry.requestId());
            insert.setString(6, entry.modelId());
            insert.setString(7, entry.providerId());
            insert.executeUpdate();
        } catch (SQLException e) {
            throw new StorageException("cannot save a ledger entry of " + entry.userId(), e);
        }
    }

    /**
     * Find every entry of one user.
     *
     * @param userId the user to look for
     * @return the user's entries, oldest first; the list cannot be modified
     * @throws StorageException if the rows cannot be read
     */
    @Override
    public List<LedgerEntry> entriesOf(String userId) {
        List<LedgerEntry> entries = new ArrayList<>();
        try (Connection connection = database.connect();
             PreparedStatement select = connection.prepareStatement(SELECT_BY_USER)) {
            select.setString(1, userId);
            try (ResultSet rows = select.executeQuery()) {
                while (rows.next()) {
                    entries.add(entryIn(rows));
                }
            }
        } catch (SQLException e) {
            throw new StorageException("cannot read the ledger entries of " + userId, e);
        }
        return List.copyOf(entries);
    }

    /**
     * Turn the row the result set is standing on into an entry.
     *
     * @param row the result set, standing on a row
     * @return the entry of that row
     * @throws SQLException if a column cannot be read
     */
    private static LedgerEntry entryIn(ResultSet row) throws SQLException {
        return new LedgerEntry(
                row.getLong("time_millis"),
                row.getString("user_id"),
                LedgerEntry.Type.valueOf(row.getString("type")),
                new Money(row.getLong("amount_micros")),
                row.getString("request_id"),
                row.getString("model_id"),
                row.getString("provider_id"));
    }

}











