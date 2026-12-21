package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class LedgerRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    // --- TASKS ---

    fun observeTasks(userId: String): Flow<List<TaskItem>> = flow {
        val path = "users/$userId/tasks"
        emitAll(
            db.collection("users").document(userId).collection("tasks")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(TaskItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(
                            compareBy<TaskItem> { it.completed }
                                .thenBy { if (it.dueAtMillis > 0L) it.dueAtMillis else Long.MAX_VALUE }
                                .thenByDescending { it.priorityEnum.rank }
                        )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val logErr = firestoreError ?: (error as? Exception)
                    if (logErr != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(logErr, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveTask(task: TaskItem): Result<String> {
        val isCreate = task.id.isBlank()
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tasks"
        return try {
            val uid = requireUserId()
            val title = task.title.trim().take(140)
            require(title.isNotEmpty()) { "Task title is required." }
            val notes = task.notes.trim().take(600)
            val category = task.category.trim().ifBlank { "Work" }.take(40)
            val priority = TaskPriority.fromRaw(task.priority).name
            val status = TaskStatus.fromRaw(task.status).name
            val dueMillis = task.dueAtMillis.coerceIn(0L, 4_102_444_800_000L)
            val reminderMins = task.reminderMinutesBefore.coerceIn(0L, 10_080L)

            val collection = db.collection("users").document(uid).collection("tasks")
            val docRef = if (isCreate) collection.document() else collection.document(task.id)
            docPath = docRef.path

            if (isCreate) {
                val payload = mapOf(
                    "userId" to uid,
                    "title" to title,
                    "notes" to notes,
                    "priority" to priority,
                    "status" to status,
                    "dueAtMillis" to dueMillis,
                    "reminderMinutesBefore" to reminderMins,
                    "reminderEnabled" to task.reminderEnabled,
                    "category" to category,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null }
                docRef.set(payload).await()
            } else {
                docRef.update(
                    mapOf(
                        "title" to title,
                        "notes" to notes,
                        "priority" to priority,
                        "status" to status,
                        "dueAtMillis" to dueMillis,
                        "reminderMinutesBefore" to reminderMins,
                        "reminderEnabled" to task.reminderEnabled,
                        "category" to category,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (isCreate) OperationType.CREATE else OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleTaskDone(taskId: String, done: Boolean): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tasks/$taskId"
        return try {
            val uid = requireUserId()
            require(taskId.isNotBlank()) { "Task ID required." }
            val docRef = db.collection("users").document(uid).collection("tasks").document(taskId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "status" to if (done) TaskStatus.DONE.name else TaskStatus.OPEN.name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun snoozeTask(taskId: String, newDueAtMillis: Long): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tasks/$taskId"
        return try {
            val uid = requireUserId()
            require(taskId.isNotBlank()) { "Task ID required." }
            val docRef = db.collection("users").document(uid).collection("tasks").document(taskId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "dueAtMillis" to newDueAtMillis.coerceIn(1L, 4_102_444_800_000L),
                    "reminderEnabled" to true,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteTask(taskId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tasks/$taskId"
        return try {
            val uid = requireUserId()
            require(taskId.isNotBlank()) { "Task ID required." }
            val docRef = db.collection("users").document(uid).collection("tasks").document(taskId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // --- EXPENSES ---

    fun observeExpenses(userId: String): Flow<List<ExpenseItem>> = flow {
        val path = "users/$userId/expenses"
        emitAll(
            db.collection("users").document(userId).collection("expenses")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(ExpenseItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.spentAtMillis }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val logErr = firestoreError ?: (error as? Exception)
                    if (logErr != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(logErr, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveExpense(expense: ExpenseItem): Result<String> {
        val isCreate = expense.id.isBlank()
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/expenses"
        return try {
            val uid = requireUserId()
            val merchant = expense.merchant.trim().take(100)
            require(merchant.isNotEmpty()) { "Merchant name is required." }
            require(expense.amount.isFinite() && expense.amount > 0.0 && expense.amount <= 1_000_000.0) {
                "Amount must be between 0.01 and 1,000,000."
            }
            val currency = expense.currency.trim().uppercase().ifBlank { "USD" }.take(6)
            require(currency.length >= 3) { "Currency code must be at least 3 letters." }
            val category = ExpenseCategory.fromRaw(expense.category).label
            val method = PaymentMethod.fromRaw(expense.paymentMethod).name
            val source = ExpenseSource.fromRaw(expense.source).name
            val notes = expense.notes.trim().take(500)
            val spentAt = expense.spentAtMillis.let { if (it > 0L) it else System.currentTimeMillis() }
                .coerceIn(1L, 4_102_444_800_000L)
            val locationName = expense.locationName.trim().take(180)
            val receiptSummary = expense.receiptSummary.trim().take(500)
            val cardLast4 = expense.cardLast4.trim().take(8)
            val validLat = expense.latitude?.takeIf { it in -90.0..90.0 }
            val validLng = expense.longitude?.takeIf { it in -180.0..180.0 }

            val collection = db.collection("users").document(uid).collection("expenses")
            val docRef = if (isCreate) collection.document() else collection.document(expense.id)
            docPath = docRef.path

            val baseFields = mutableMapOf<String, Any?>(
                "merchant" to merchant,
                "amount" to expense.amount,
                "currency" to currency,
                "category" to category,
                "paymentMethod" to method,
                "source" to source,
                "notes" to notes,
                "spentAtMillis" to spentAt,
                "locationName" to locationName,
                "receiptSummary" to receiptSummary,
                "cardLast4" to cardLast4,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (validLat != null && validLng != null) {
                baseFields["latitude"] = validLat
                baseFields["longitude"] = validLng
            }

            if (isCreate) {
                baseFields["userId"] = uid
                baseFields["createdAt"] = FieldValue.serverTimestamp()
                @Suppress("UNCHECKED_CAST")
                val filtered = baseFields.filterValues { it != null } as Map<String, Any>
                docRef.set(filtered).await()
            } else {
                @Suppress("UNCHECKED_CAST")
                val filtered = baseFields.filterValues { it != null } as Map<String, Any>
                docRef.update(filtered).await()
            }
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (isCreate) OperationType.CREATE else OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteExpense(expenseId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/expenses/$expenseId"
        return try {
            val uid = requireUserId()
            require(expenseId.isNotBlank()) { "Expense ID required." }
            val docRef = db.collection("users").document(uid).collection("expenses").document(expenseId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // --- BUDGETS ---

    fun observeBudgets(userId: String): Flow<List<BudgetLimit>> = flow {
        val path = "users/$userId/budgets"
        emitAll(
            db.collection("users").document(userId).collection("budgets")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(BudgetLimit::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val logErr = firestoreError ?: (error as? Exception)
                    if (logErr != null && auth.currentUser?.uid == userId) {
                        handleFirestoreError(logErr, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun upsertBudget(category: ExpenseCategory, monthlyLimit: Double): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/budgets/${category.label}"
        return try {
            val uid = requireUserId()
            require(monthlyLimit.isFinite() && monthlyLimit > 0.0 && monthlyLimit <= 1_000_000.0) {
                "Budget limit must be positive."
            }
            val docRef = db.collection("users").document(uid).collection("budgets").document(category.label)
            docPath = docRef.path
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "monthlyLimit" to monthlyLimit,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "category" to category.label,
                        "monthlyLimit" to monthlyLimit,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }
}
