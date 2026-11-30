package com.example.edmotor.online

import androidx.room.Dao
import androidx.room.ColumnInfo
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

data class OnlineUser(val id: Long, val username: String, val displayName: String, val role: String)

data class OnlineMessage(val text: String, val isError: Boolean)

internal data class OnlineBusinessEvent(
    val id: Long,
    val kind: String,
    val targetId: Long,
    val clientName: String?,
    val createdAtMillis: Long
)
data class OnlineRatingError(val productId: Long, val text: String)
data class OnlineOdometerResult(val vehicleId: Long, val error: String? = null)
data class OnlineBaselineSaveResult(val vehicleId: Long, val service: String, val error: String? = null)
data class OnlineDirectMaintenanceResult(val requestId: String, val error: String? = null)

enum class OnlineResource { CATALOG, ORDERS, VEHICLES, APPOINTMENTS, MAINTENANCE, MAINTENANCE_BASELINES, RATINGS }

enum class OnlineSessionResolution { RESTORING, UNAVAILABLE, RESOLVED }

data class OnlineSyncStatus(val loaded: Boolean = false, val failures: Int = 0) {
    val retrying: Boolean get() = failures == 1
    val unavailable: Boolean get() = failures >= 2
    val waitingForFirstData: Boolean get() = !loaded && !unavailable

    internal fun result(success: Boolean) =
        if (success) OnlineSyncStatus(loaded = true) else copy(failures = (failures + 1).coerceAtMost(2))
}

data class OnlineState(
    val user: OnlineUser? = null,
    val busy: Boolean = false,
    val message: OnlineMessage? = null,
    val configurationError: String? = null,
    val sync: Map<OnlineResource, OnlineSyncStatus> = emptyMap(),
    val products: List<OnlineProduct> = emptyList(),
    val cart: Map<Long, Int> = emptyMap(),
    val favoriteProductIds: Set<Long> = emptySet(),
    val pendingOrder: PendingOnlineOrder? = null,
    val checkoutReceiptId: Long? = null,
    val orders: List<OnlineOrder> = emptyList(),
    val eligibleRatings: List<OnlineRatingItem> = emptyList(),
    val ratingError: OnlineRatingError? = null,
    val vehicles: List<OnlineVehicle> = emptyList(),
    val odometerResult: OnlineOdometerResult? = null,
    val appointments: List<OnlineAppointment> = emptyList(),
    val maintenance: List<OnlineMaintenance> = emptyList(),
    val maintenanceBaselines: List<OnlineVehicleBaseline> = emptyList(),
    val baselineSaveResult: OnlineBaselineSaveResult? = null,
    val directMaintenanceResult: OnlineDirectMaintenanceResult? = null,
    val sessionResolution: OnlineSessionResolution = OnlineSessionResolution.RESOLVED
) {
    internal val hasReferenceCatalog: Boolean get() = (products.firstOrNull()?.id ?: 0L) < 0L

    fun syncStatus(resource: OnlineResource): OnlineSyncStatus = sync[resource] ?: OnlineSyncStatus()

    internal fun checkoutItems(selection: Map<Long, Int>, expectedRequestId: String?): Map<Long, Int> {
        if (pendingOrder?.requestId != expectedRequestId) {
            throw OnlineInputError("El estado de tu envío cambió. Revisa el carrito y Mis pedidos.")
        }
        if (pendingOrder == null && cart != selection) {
            throw OnlineInputError("Tu carrito cambió. Revísalo antes de confirmar la compra.")
        }
        return pendingOrder?.items ?: selection
    }
}

data class OnlineProduct(
    val id: Long,
    val version: Long,
    val name: String,
    val description: String,
    val category: String,
    val priceCop: Long,
    val promotionPriceCop: Long?,
    val stock: Int,
    val imagePath: String?,
    val averageRating: Double? = null,
    val ratingCount: Long = 0,
    val supplierPageUrl: String? = null,
    val supplierPhotoUrl: String? = null
) {
    internal val displayPhotoUrl: String? get() = imagePath ?: supplierPhotoUrl
}

data class OnlineRatingItem(
    val productId: Long,
    val productName: String,
    val imagePath: String?,
    val deliveredAtMillis: Long,
    val myRating: Int?
)

internal data class OnlineRatingResult(
    val productId: Long,
    val myRating: Int,
    val averageRating: Double?,
    val ratingCount: Long
)

data class OnlineProductDraft(
    val name: String,
    val description: String,
    val category: String,
    val priceCop: Long,
    val promotionPriceCop: Long? = null,
    val stock: Int,
    val imagePath: String? = null
)

data class OnlineOrder(
    val id: Long,
    val status: String,
    val clientName: String,
    val totalCop: Long,
    val createdAtMillis: Long,
    val items: List<OnlineOrderItem>,
    val paymentMethod: String? = null,
    val inventoryUpdates: List<OnlineProduct>? = null
)

data class OnlineOrderItem(val productId: Long, val productName: String, val quantity: Int, val unitPriceCop: Long)

data class OnlineVehicle(
    val id: Long,
    val clientId: Long,
    val clientName: String,
    val brand: String,
    val model: String,
    val year: Int,
    val plate: String,
    val odometerKm: Int? = null,
    val odometerUpdatedAtMillis: Long? = null
)

data class OnlineAppointment(
    val id: Long,
    val version: Long,
    val vehicleId: Long,
    val clientId: Long,
    val clientName: String,
    val vehicleBrand: String,
    val vehicleModel: String,
    val vehicleYear: Int,
    val vehiclePlate: String,
    val serviceType: String,
    val scheduledAtMillis: Long,
    val status: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val finishedAtMillis: Long?,
    val contactPhone: String? = null,
    val alternateContactPhone: String? = null
)

data class OnlineMaintenance(
    val id: Long,
    val appointmentId: Long?,
    val vehicleId: Long,
    val summary: String,
    val mileageKm: Int?,
    val createdAtMillis: Long,
    val nextOilChangeKm: Int? = null,
    val nextTimingBeltChangeKm: Int? = null,
    val serviceType: String? = null,
    val performedAtMillis: Long? = null,
    val laborCostCop: Long = 0,
    val deductInventory: Boolean = false,
    val parts: List<OnlineMaintenancePart>? = null,
    val partsCostCop: Long = 0,
    val totalCostCop: Long = 0
)

data class OnlineMaintenancePart(val productId: Long?, val name: String, val quantity: Int, val unitPriceCop: Long)

data class OnlineVehicleBaseline(
    val vehicleId: Long,
    val service: String,
    val lastMileageKm: Int,
    val nextMileageKm: Int,
    val updatedAtMillis: Long
)

internal class OnlineCredentials(val username: String, val password: String)
internal class OnlineRegistration(val username: String, val displayName: String, val password: String)
internal class OnlineAuthResponse(val token: String, val user: OnlineUser)
internal data class OnlineProductWrite(
    val name: String,
    val description: String,
    val category: String,
    val priceCop: Long,
    val promotionPriceCop: Long?,
    val stock: Int,
    val imagePath: String?,
    val version: Long?
)

internal data class OnlineImageUpload(val imagePath: String)
internal data class OnlineOrderWrite(val requestId: String, val items: List<OnlineOrderLine>)
internal data class OnlineCheckoutWrite(val requestId: String, val items: List<OnlineOrderLine>, val expectedTotalCop: Long)
internal data class OnlineOrderLine(val productId: Long, val quantity: Int)
internal data class OnlineOrderDecision(val status: String)
internal data class OnlineRatingWrite(val stars: Int)
internal data class OnlineVehicleWrite(val brand: String, val model: String, val year: Int, val plate: String)
internal data class OnlineOdometerWrite(val odometerKm: Int)
internal data class OnlineBaselineWrite(val currentMileageKm: Int, val lastMileageKm: Int, val nextMileageKm: Int)
internal data class OnlineBaselineResponse(val vehicle: OnlineVehicle, val baseline: OnlineVehicleBaseline)
internal data class OnlineAppointmentWrite(
    val requestId: String,
    val vehicleId: Long,
    val scheduledAtMillis: Long,
    val serviceType: String,
    val contactPhone: String?,
    val alternateContactPhone: String?
)

internal data class OnlineAppointmentChange(val version: Long, val action: String, val scheduledAtMillis: Long?)
internal data class OnlineMaintenanceWrite(
    val summary: String,
    val mileageKm: Int?,
    val nextOilChangeKm: Int?,
    val nextTimingBeltChangeKm: Int?,
    val laborCostCop: Long,
    val deductInventory: Boolean,
    val parts: List<OnlineMaintenancePartWrite>
)

internal data class OnlineDirectMaintenanceWrite(
    val requestId: String,
    val serviceType: String,
    val summary: String,
    val mileageKm: Int?,
    val nextOilChangeKm: Int?,
    val nextTimingBeltChangeKm: Int?,
    val laborCostCop: Long,
    val deductInventory: Boolean,
    val parts: List<OnlineMaintenancePartWrite>
)

internal data class OnlineMaintenancePartWrite(
    val productId: Long?,
    val name: String?,
    val quantity: Int,
    val unitPriceCop: Long?
)

internal fun OnlineMaintenanceBillingDraft.partsForApi() = parts.map { part ->
    if (part.productId == null) {
        OnlineMaintenancePartWrite(null, part.name, part.quantity, part.unitPriceCop)
    } else {
        OnlineMaintenancePartWrite(part.productId, null, part.quantity, part.unitPriceCop)
    }
}

@Entity(tableName = "online_catalog", primaryKeys = ["project", "id"])
internal data class OnlineProductCacheEntity(
    val project: String,
    val id: Long,
    val version: Long,
    val name: String,
    val description: String,
    val category: String,
    val priceCop: Long,
    val promotionPriceCop: Long?,
    val stock: Int,
    val imagePath: String?,
    val averageRating: Double?,
    @ColumnInfo(defaultValue = "0") val ratingCount: Long,
    val supplierPageUrl: String? = null,
    val supplierPhotoUrl: String? = null
) {
    fun toModel() = OnlineProduct(
        id, version, name, description, category, priceCop, promotionPriceCop, stock, imagePath, averageRating, ratingCount,
        supplierPageUrl, supplierPhotoUrl
    )
}

internal fun OnlineProduct.toCache(project: String) = OnlineProductCacheEntity(
    project, id, version, name, description, category, priceCop, promotionPriceCop, stock, imagePath, averageRating, ratingCount,
    supplierPageUrl, supplierPhotoUrl
)

@Entity(tableName = "online_catalog_empty_snapshots")
internal data class OnlineEmptyCatalogSnapshot(@PrimaryKey val project: String)

@Dao
internal abstract class OnlineCatalogDao {
    @Query("SELECT * FROM online_catalog WHERE project = :project ORDER BY id")
    abstract suspend fun read(project: String): List<OnlineProductCacheEntity>

    @Query("DELETE FROM online_catalog WHERE project = :project")
    protected abstract suspend fun clear(project: String)

    @Insert
    protected abstract suspend fun insert(products: List<OnlineProductCacheEntity>)

    @Query("SELECT EXISTS(SELECT 1 FROM online_catalog_empty_snapshots WHERE project = :project)")
    protected abstract suspend fun hasEmptySnapshot(project: String): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun recordEmptySnapshot(snapshot: OnlineEmptyCatalogSnapshot)

    @Transaction
    open suspend fun readSnapshot(project: String): List<OnlineProductCacheEntity>? {
        val rows = read(project)
        return rows.takeIf { it.isNotEmpty() || hasEmptySnapshot(project) }
    }

    @Transaction
    open suspend fun replace(project: String, products: List<OnlineProductCacheEntity>) {
        val ordered = products.sortedBy { it.id }
        if (ordered.isEmpty()) recordEmptySnapshot(OnlineEmptyCatalogSnapshot(project))
        if (ordered == read(project)) return
        clear(project)
        if (ordered.isNotEmpty()) insert(ordered)
    }
}

@Database(entities = [OnlineProductCacheEntity::class, OnlineEmptyCatalogSnapshot::class], version = 4, exportSchema = false)
internal abstract class OnlineCatalogDatabase : RoomDatabase() {
    abstract fun catalog(): OnlineCatalogDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE online_catalog ADD COLUMN averageRating REAL")
                db.execSQL("ALTER TABLE online_catalog ADD COLUMN ratingCount INTEGER NOT NULL DEFAULT 0")
            }
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS online_catalog_empty_snapshots (project TEXT NOT NULL PRIMARY KEY)")
            }
        }
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE online_catalog ADD COLUMN supplierPageUrl TEXT")
                db.execSQL("ALTER TABLE online_catalog ADD COLUMN supplierPhotoUrl TEXT")
            }
        }
    }
}
