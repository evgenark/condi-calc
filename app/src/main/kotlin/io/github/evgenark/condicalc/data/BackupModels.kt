package io.github.evgenark.condicalc.data

/**
 * Корневая структура файла резервной копии.
 */
data class BackupData(
    val format: String,
    val version: Int,
    val createdAt: Long,
    val products: List<BackupProduct>,
    val archive: List<BackupArchive>
)

/**
 * Продукт.
 * Экспортируем только основные данные, без пользовательских мер.
 */
data class BackupProduct(
    val name: String,
    val unit: String,
    val packAmount: Double,
    val packPrice: Double
)

/**
 * Архивный снимок.
 */
data class BackupArchive(
    val uuid: String,
    val name: String,
    val comment: String,
    val createdAt: Long,
    val archivedAt: Long,
    val totalCost: Double,
    val items: List<BackupArchiveItem>
)

/**
 * Позиция архивного снимка.
 */
data class BackupArchiveItem(
    val productName: String,
    val amount: Double,
    val measure: String,
    val unitLabel: String,
    val grams: Double?,
    val cost: Double
)

data class BackupImportResult(
    val updatedProducts: Int,
    val addedProducts: Int,
    val addedArchives: Int,
    val skippedArchives: Int,
    val backupFileName: String
)
