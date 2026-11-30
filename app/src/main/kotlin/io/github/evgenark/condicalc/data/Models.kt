package io.github.evgenark.condicalc.data

enum class MeasureUnit(val label: String, val isMass: Boolean) {
    KG("кг", true),
    G("г", true),
    L("л", false),
    ML("мл", false),
    PCS("шт", false),
    TSP("ч.л", false),
    TBSP("ст.л", false),
    CUP("стакан", false);

    val isVolume: Boolean
        get() = this == L || this == ML
}

data class Product(
    var name: String,
    var unit: MeasureUnit = MeasureUnit.G,
    var packAmount: Double = 1.0,
    var packPrice: Double = 0.0,
    val id: Long = 0L
) {
    // Стоимость одной основной единицы продукта.
    val pricePerUnit: Double
        get() = if (packAmount > 0.0 && packAmount.isFinite()) {
            packPrice / packAmount
        } else {
            0.0
        }

    val pricePerStd: Double
        get() = when (unit) {
            MeasureUnit.G, MeasureUnit.ML -> pricePerUnit * 1000.0
            else -> pricePerUnit
        }

    val stdUnitLabel: String
        get() = when (unit) {
            MeasureUnit.G, MeasureUnit.KG -> "кг"
            MeasureUnit.ML, MeasureUnit.L -> "л"
            else -> unit.label
        }
}

data class Ingredient(
    val product: Product,
    var amount: Double,
    var measure: String = "",
) {
    /**
     * Количество после пересчёта дополнительной меры:
     * G  — граммы,
     * KG — граммы,
     * L  — миллилитры,
     * ML — миллилитры,
     * PCS — штуки.
     *
     * null означает, что пересчёт неизвестен.
     */
    var grams: Double? = null

    val cost: Double?
        get() {
            if (measure.isEmpty()) {
                return amount * product.pricePerUnit
            }

            val converted = grams ?: return null

            if (!converted.isFinite() || converted <= 0.0) {
                return null
            }

            return when (product.unit) {
                MeasureUnit.G,
                MeasureUnit.ML -> converted * product.pricePerUnit

                MeasureUnit.KG,
                MeasureUnit.L -> converted / 1000.0 * product.pricePerUnit

                MeasureUnit.PCS -> converted * product.pricePerUnit

                // Старые нестандартные основные единицы
                // пока не поддерживают пересчёт дополнительных мер.
                MeasureUnit.TSP,
                MeasureUnit.TBSP,
                MeasureUnit.CUP -> null
            }
        }
}

data class Recipe(
    val id: Long = 0L,
    val name: String,
    val createdAt: Long = 0,
    val ingredients: MutableList<Ingredient>,
) {
    val totalCost: Double?
        get() {
            if (ingredients.any { it.cost == null }) return null
            return ingredients.sumOf { it.cost!! }
        }
}

data class MissingIngredient(
    val name: String,
    val amount: Double,
    val measure: String,
)
