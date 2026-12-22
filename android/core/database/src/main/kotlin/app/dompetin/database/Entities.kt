package app.dompetin.database

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

/**
 * PRD §19.1. The balance is deliberately **not** a column: it is derived from the ledger by the Rust
 * engine (ADR 0006, PRD §19.12). Enums are stored as their names so rows stay readable and migratable.
 */
@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String,
    @ColumnInfo(name = "currency_code") val currencyCode: String,
    @ColumnInfo(name = "currency_scale") val currencyScale: Int,
    @ColumnInfo(name = "opening_balance_minor") val openingBalanceMinor: Long,
    @ColumnInfo(name = "include_in_safe_to_spend") val includeInSafeToSpend: Boolean,
    val archived: Boolean,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** PRD §19.3. */
@Entity(
    tableName = "categories",
    indices = [Index("parent_id")],
)
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val icon: String?,
    @ColumnInfo(name = "semantic_color") val semanticColor: String?,
    @ColumnInfo(name = "parent_id") val parentId: String?,
    @ColumnInfo(name = "transaction_type") val transactionType: String?,
    val archived: Boolean,
)

/**
 * PRD §19.2. `idempotency_key` is unique: it is what makes a retried post a no-op (ADR 0006 #8).
 * Accounts are RESTRICT-protected: an account with history can be archived, never deleted.
 * `receipt_id` / `iou_id` arrive with their tables (M3b / M5) as explicit migrations.
 */
@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(AccountEntity::class, ["id"], ["account_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(AccountEntity::class, ["id"], ["destination_account_id"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(CategoryEntity::class, ["id"], ["category_id"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [
        Index("idempotency_key", unique = true),
        Index("account_id"),
        Index("destination_account_id"),
        Index("category_id"),
        Index("transaction_date"),
        Index("status"),
    ],
)
data class TransactionEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "idempotency_key") val idempotencyKey: String,
    val type: String,
    @ColumnInfo(name = "amount_minor") val amountMinor: Long,
    @ColumnInfo(name = "currency_code") val currencyCode: String,
    @ColumnInfo(name = "currency_scale") val currencyScale: Int,
    @ColumnInfo(name = "account_id") val accountId: String,
    @ColumnInfo(name = "destination_account_id") val destinationAccountId: String?,
    @ColumnInfo(name = "category_id") val categoryId: String?,
    val merchant: String?,
    val description: String?,
    @ColumnInfo(name = "transaction_date") val transactionDate: Long,
    val status: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long?,
    /** v3: the other person for IOU kinds (PRD §19.5); null otherwise. */
    val counterparty: String? = null,
)

/** A name used for income or spending, with what it was the last time (not stored; read from the entries). */
data class LoggedLabel(
    val label: String,
    val type: String,
    @ColumnInfo(name = "category_id") val categoryId: String?,
    @ColumnInfo(name = "account_id") val accountId: String,
    @ColumnInfo(name = "last_logged") val lastLogged: Long,
)

/**
 * v3, PRD §19.7. One row per bill *instance*. A monthly bill's next instance is created when this one is paid,
 * keeping [dayOfMonth] so dates don't drift. Paid = a Posted expense exists ([paidTransactionId]).
 */
@Entity(tableName = "obligations", indices = [Index("due_day"), Index("series_id")])
data class ObligationEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "series_id") val seriesId: String,
    val name: String,
    @ColumnInfo(name = "amount_minor") val amountMinor: Long,
    @ColumnInfo(name = "currency_code") val currencyCode: String,
    @ColumnInfo(name = "currency_scale") val currencyScale: Int,
    /** Local day number (days since 1970-01-01). */
    @ColumnInfo(name = "due_day") val dueDay: Long,
    @ColumnInfo(name = "day_of_month") val dayOfMonth: Int,
    val recurring: Boolean,
    @ColumnInfo(name = "paid_transaction_id") val paidTransactionId: String?,
    val archived: Boolean,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

/** v3, PRD §14: merchant text → category. Matching is decided in Rust. */
@Entity(tableName = "rules")
data class RuleEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "merchant_contains") val merchantContains: String,
    val category: String,
    val enabled: Boolean,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)
