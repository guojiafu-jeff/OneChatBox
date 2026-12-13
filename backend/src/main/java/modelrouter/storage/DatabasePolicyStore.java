/**
 * File Name: DatabasePolicyStore.java
 * Description: A policy store that keeps the spending rules in a table of the database.
 */

package modelrouter.storage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Optional;
import modelrouter.core.Money;
import modelrouter.wallet.BudgetPolicy;
import modelrouter.wallet.PolicyStore;

/**
 * A policy store that keeps the rules in the table budget_policy, one row for each user who
 * has changed them. They are still there after the program has been stopped and started again.
 * Repository pattern: a second concrete implementation of the Repository, next to
 * InMemoryPolicyStore.
 */
public final class DatabasePolicyStore implements PolicyStore {

    // The user id is the primary key: the table can never hold two rows for one user.
    private static final String CREATE_TABLE = """
            CREATE TABLE IF NOT EXISTS budget_policy (
                user_id               TEXT    NOT NULL PRIMARY KEY,
                confirm_above_micros  INTEGER NOT NULL,
                spending_limit_micros INTEGER NOT NULL,
                limit_window_millis   INTEGER NOT NULL
            )""";
    // OR REPLACE: if the user already has a row, the new row takes its place.
    private static final String INSERT_OR_REPLACE = """
            INSERT OR REPLACE INTO budget_policy
                (user_id, confirm_above_micros, spending_limit_micros, limit_window_millis)
            VALUES (?, ?, ?, ?)""";
    private static final String SELECT_BY_USER = """
            SELECT confirm_above_micros, spending_limit_micros, limit_window_millis
            FROM budget_policy
            WHERE user_id = ?""";

    private final Database database;

    /**
     * Create the store. The table is created if the database is new.
     *
     * @param database the database to keep the rules in
     * @throws IllegalArgumentException if the database is missing
     * @throws StorageException if the database cannot be opened or the table cannot be created
     */
    public DatabasePolicyStore(Database database) {
        if (database == null) {
            throw new IllegalArgumentException("a database is required");
        }
        this.database = database;
        database.run(CREATE_TABLE);
    }

    /**
     * Keep the rules of a user, in place of the ones kept before.
     *
     * @param userId the user the rules belong to
     * @param policy the rules to keep
     * @throws StorageException if the row cannot be written
     */
    @Override
    public void save(String userId, BudgetPolicy policy) {
        try (Connection connection = database.connect();
             PreparedStatement insert = connection.prepareStatement(INSERT_OR_REPLACE)) {
            insert.setString(1, userId);
            insert.setLong(2, policy.confirmAbove().micros());
            insert.setLong(3, policy.spendingLimit().micros());
            insert.setLong(4, policy.limitWindow().toMillis());
            insert.executeUpdate();
        } catch (SQLException e) {
            throw new StorageException("cannot save the spending rules of " + userId, e);
        }
    }

    /**
     * Find the rules of a user.
     *
     * @param userId the user to look for
     * @return the rules that were kept for the user, or nothing if there are none
     * @throws StorageException if the row cannot be read
     */
    @Override
    public Optional<BudgetPolicy> policyOf(String userId) {
        try (Connection connection = database.connect();
             PreparedStatement select = connection.prepareStatement(SELECT_BY_USER)) {
            select.setString(1, userId);
            try (ResultSet rows = select.executeQuery()) {
                if (!rows.next()) {
                    return Optional.empty();
                }
                return Optional.of(new BudgetPolicy(
                        new Money(rows.getLong("confirm_above_micros")),
                        new Money(rows.getLong("spending_limit_micros")),
                        Duration.ofMillis(rows.getLong("limit_window_millis"))));
            }
        } catch (SQLException e) {
            throw new StorageException("cannot read the spending rules of " + userId, e);
        }
    }

}