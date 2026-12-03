package io.github.evgenark.condicalc.data

object BackupValidator {

    private const val EXPECTED_FORMAT = "condicalc-backup"
    private const val CURRENT_VERSION = 1

    private val allowedUnits = setOf(
        "G", "KG", "L", "ML", "PCS"
    )

    fun validate(data: BackupData) {

        require(data.format == EXPECTED_FORMAT) {
            "Это не файл резервной копии CondiCalc"
        }

        require(data.version == CURRENT_VERSION) {
            "Неподдерживаемая версия резервной копии: ${data.version}"
        }

        require(data.createdAt > 0) {
            "Некорректная дата создания резервной копии"
        }

        validateProducts(data.products)
        validateArchives(data.archive)
    }

    private fun validateProducts(products: List<BackupProduct>) {
        val names = mutableSetOf<String>()

        products.forEachIndexed { index, product ->
            val position = index + 1

            require(product.name.isNotBlank()) {
                "У продукта №$position отсутствует название"
            }

            val normalizedName = product.name.trim().lowercase()

            require(names.add(normalizedName)) {
                "В резервной копии обнаружены повторяющиеся продукты: ${product.name}"
            }

            require(product.unit in allowedUnits) {
                "Недопустимая единица продукта: ${product.unit}"
            }

            require(product.packAmount.isFinite() && product.packAmount > 0.0) {
                "Некорректное количество в упаковке продукта: ${product.name}"
            }

            require(product.packPrice.isFinite() && product.packPrice >= 0.0) {
                "Некорректная стоимость упаковки продукта: ${product.name}"
            }
        }
    }

    private fun validateArchives(archives: List<BackupArchive>) {
        val uuids = mutableSetOf<String>()

        archives.forEachIndexed { index, archive ->
            val position = index + 1

            require(archive.uuid.isNotBlank()) {
                "У архивного снимка №$position отсутствует UUID"
            }

            require(uuids.add(archive.uuid)) {
                "В резервной копии обнаружены повторяющиеся UUID архивов"
            }

            require(archive.name.isNotBlank()) {
                "У архивного снимка №$position отсутствует название"
            }

            require(archive.createdAt >= 0 && archive.archivedAt > 0) {
                "Некорректные даты архивного снимка: ${archive.name}"
            }

            require(archive.totalCost.isFinite() && archive.totalCost >= 0.0) {
                "Некорректная итоговая стоимость архива: ${archive.name}"
            }

            require(archive.items.isNotEmpty()) {
                "Архивный снимок «${archive.name}» не содержит позиций"
            }

            archive.items.forEachIndexed { itemIndex, item ->
                require(item.productName.isNotBlank()) {
                    "В архиве «${archive.name}», позиция №${itemIndex + 1}: отсутствует название продукта"
                }

                require(item.amount.isFinite() && item.amount > 0.0) {
                    "В архиве «${archive.name}», позиция №${itemIndex + 1}: некорректное количество"
                }

                require(item.grams == null || (item.grams.isFinite() && item.grams >= 0.0)) {
                    "В архиве «${archive.name}», позиция №${itemIndex + 1}: некорректное значение grams"
                }

                require(item.cost.isFinite() && item.cost >= 0.0) {
                    "В архиве «${archive.name}», позиция №${itemIndex + 1}: некорректная стоимость"
                }
            }
        }
    }
}
