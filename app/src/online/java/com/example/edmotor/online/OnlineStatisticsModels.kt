package com.example.edmotor.online

internal data class OnlineStatisticsState(
    val days: Int = 7,
    val data: OnlineStatistics? = null,
    val loading: Boolean = false,
    val error: String? = null
)

internal data class OnlineStatistics(val sales: OnlineSalesStatistics, val inventory: OnlineInventoryStatistics)

internal data class OnlineSalesStatistics(
    val totalCop: String,
    val averageTicketCop: String,
    val orderCount: Long,
    val unitsSold: Long,
    val series: List<OnlineSalesPoint>,
    val topProducts: List<OnlineTopSoldProduct>
)

internal data class OnlineSalesPoint(val label: String, val totalCop: String)

internal data class OnlineTopSoldProduct(
    val productId: Long,
    val name: String,
    val quantity: Long,
    val totalCop: String
)

internal data class OnlineInventoryStatistics(
    val productCount: Int,
    val totalUnits: Long,
    val availableCount: Int,
    val lowStockCount: Int,
    val outOfStockCount: Int,
    val lowStockLimit: Int,
    val items: List<OnlineInventoryStatisticItem>
)

internal data class OnlineInventoryStatisticItem(
    val id: Long,
    val name: String,
    val category: String,
    val stock: Int
)
