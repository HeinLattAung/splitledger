package com.splitledger.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * The real migrations on a fresh PostgreSQL 17: all four apply, the schema has what the code
 * expects (the context itself only starts if Hibernate validation passes), and the database
 * constraints reject bad data even when application checks are bypassed.
 */
class FlywayMigrationIT extends AbstractPostgresIT {

    private UUID userId;
    private UUID groupId;

    @BeforeEach
    void insertOwnerAndGroup() {
        userId = UUID.randomUUID();
        groupId = UUID.randomUUID();
        jdbc.update("""
                insert into users (id, email, display_name, password_hash, default_currency)
                values (?, ?, 'Owner', 'hash', 'USD')""", userId, "owner-" + userId + "@example.com");
        jdbc.update("insert into expense_groups (id, name, currency, created_by) values (?, 'G', 'USD', ?)",
                groupId, userId);
    }

    @Test
    void allMigrationsAppliedSuccessfullyInOrder() {
        List<Map<String, Object>> history = jdbc.queryForList(
                "select version, success from flyway_schema_history where version is not null order by installed_rank");

        assertThat(history).extracting(row -> row.get("version")).containsExactly("1", "2", "3", "4", "5", "6", "7");
        assertThat(history).allSatisfy(row -> assertThat(row.get("success")).isEqualTo(true));
    }

    @Test
    void expectedTablesExist() {
        List<String> tables = jdbc.queryForList(
                "select table_name from information_schema.tables where table_schema = 'public'", String.class);

        assertThat(tables).contains("users", "expense_groups", "group_members", "expenses",
                "expense_splits", "settlements", "outbox_events", "group_invites", "flyway_schema_history");
    }

    @Test
    void moneyColumnsAreNumeric19Scale4AndPayloadIsJsonb() {
        Map<String, Object> amount = jdbc.queryForMap("""
                select data_type, numeric_precision, numeric_scale from information_schema.columns
                where table_name = 'expenses' and column_name = 'amount'""");
        String payloadType = jdbc.queryForObject("""
                select data_type from information_schema.columns
                where table_name = 'outbox_events' and column_name = 'payload'""", String.class);

        assertThat(amount).containsEntry("data_type", "numeric")
                .containsEntry("numeric_precision", 19).containsEntry("numeric_scale", 4);
        assertThat(payloadType).isEqualTo("jsonb");
    }

    @Test
    void emailsAreUniqueRegardlessOfCase() {
        assertThatThrownBy(() -> jdbc.update("""
                insert into users (email, display_name, password_hash, default_currency)
                values (upper(?), 'Dup', 'hash', 'USD')""", "owner-" + userId + "@example.com"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void currencyMustBeThreeUpperCaseLetters() {
        assertThatThrownBy(() -> jdbc.update(
                "insert into expense_groups (name, currency, created_by) values ('G', 'usd', ?)", userId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void expenseAmountMustBePositiveAndSplitsNonNegative() {
        assertThatThrownBy(() -> jdbc.update("""
                insert into expenses (group_id, paid_by, created_by, description, amount, currency, expense_date)
                values (?, ?, ?, 'x', 0, 'USD', current_date)""", groupId, userId, userId))
                .isInstanceOf(DataIntegrityViolationException.class);

        UUID expenseId = UUID.randomUUID();
        jdbc.update("""
                insert into expenses (id, group_id, paid_by, created_by, description, amount, currency, expense_date)
                values (?, ?, ?, ?, 'x', 10, 'USD', current_date)""", expenseId, groupId, userId, userId);
        assertThatThrownBy(() -> jdbc.update(
                "insert into expense_splits (expense_id, user_id, amount) values (?, ?, -1)", expenseId, userId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void settlementPayerAndPayeeMustDiffer() {
        assertThatThrownBy(() -> jdbc.update("""
                insert into settlements (group_id, payer_id, payee_id, amount, currency, settlement_date, created_by)
                values (?, ?, ?, 5, 'USD', current_date, ?)""", groupId, userId, userId, userId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void outboxStatusIsRestrictedAndDefaultsToPending() {
        assertThatThrownBy(() -> jdbc.update("""
                insert into outbox_events (aggregate_type, aggregate_id, event_type, payload, status)
                values ('EXPENSE', ?, 'EXPENSE_CREATED', '{}', 'BOGUS')""", UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);

        UUID aggregateId = UUID.randomUUID();
        jdbc.update("""
                insert into outbox_events (aggregate_type, aggregate_id, event_type, payload)
                values ('TEST', ?, 'TEST_EVENT', '{}')""", aggregateId);
        Map<String, Object> row = jdbc.queryForMap(
                "select status, retry_count, processed_at from outbox_events where aggregate_id = ?", aggregateId);
        assertThat(row).containsEntry("status", "PENDING").containsEntry("retry_count", 0)
                .containsEntry("processed_at", null);
        jdbc.update("delete from outbox_events where aggregate_id = ?", aggregateId);
    }

    @Test
    void deletingAGroupCascadesToItsChildren() {
        UUID expenseId = UUID.randomUUID();
        jdbc.update("""
                insert into expenses (id, group_id, paid_by, created_by, description, amount, currency, expense_date)
                values (?, ?, ?, ?, 'x', 10, 'USD', current_date)""", expenseId, groupId, userId, userId);
        jdbc.update("insert into expense_splits (expense_id, user_id, amount) values (?, ?, 10)", expenseId, userId);
        jdbc.update("insert into group_members (group_id, user_id, role) values (?, ?, 'OWNER')", groupId, userId);

        jdbc.update("delete from expense_groups where id = ?", groupId);

        assertThat(count("select count(*) from expenses where group_id = ?", groupId)).isZero();
        assertThat(count("select count(*) from expense_splits where expense_id = ?", expenseId)).isZero();
        assertThat(count("select count(*) from group_members where group_id = ?", groupId)).isZero();
    }
}
