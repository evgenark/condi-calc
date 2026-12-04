package io.github.evgenark.condicalc.data

import android.content.Context
import androidx.room.withTransaction
import io.github.evgenark.condicalc.data.db.*
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

object Repo {
    private var isInitialized = false

    fun init(context: Context) {
        if (isInitialized) return

        val db = DatabaseProvider.get(context)

        runBlocking {
            if (db.productDao().getAll().isEmpty()) {
                val defaults = listOf(
                    ProductEntity(name = "Мука", unit = "KG", packAmount = 2.0, packPrice = 180.0),
                    ProductEntity(name = "Сахар", unit = "KG", packAmount = 1.0, packPrice = 110.0),
                    ProductEntity(name = "Масло сливочное", unit = "G", packAmount = 180.0, packPrice = 150.0),
                    ProductEntity(name = "Сгущёнка", unit = "G", packAmount = 380.0, packPrice = 95.0),
                    ProductEntity(name = "Яйцо", unit = "PCS", packAmount = 10.0, packPrice = 90.0),
                    ProductEntity(name = "Молоко", unit = "L", packAmount = 1.0, packPrice = 85.0),
                )
                defaults.forEach { db.productDao().insert(it) }
            }
        }

        isInitialized = true
    }

    // --- Продукты ---

    suspend fun getAllProducts(): List<Product> {
        val db = DatabaseProvider.get(ApplicationHolder.context)
        return db.productDao().getAll().map { entityToModel(it) }
    }

    suspend fun getProductById(id: Long): Product? {
        val db = DatabaseProvider.get(ApplicationHolder.context)
        return db.productDao().getById(id)?.let { entityToModel(it) }
    }

    suspend fun saveProduct(product: Product): Long {
        val db = DatabaseProvider.get(ApplicationHolder.context)

        require(product.name.isNotBlank()) {
            "Название продукта не может быть пустым"
        }
        require(product.packAmount.isFinite() && product.packAmount > 0.0) {
            "Количество в упаковке должно быть больше нуля"
        }
        require(product.packPrice.isFinite() && product.packPrice >= 0.0) {
            "Стоимость упаковки не может быть отрицательной"
        }
        require(product.unit in setOf(
            MeasureUnit.KG,
            MeasureUnit.G,
            MeasureUnit.L,
            MeasureUnit.ML,
            MeasureUnit.PCS
        )) {
            "Недопустимая основная единица продукта"
        }

        return db.productDao().insert(modelToEntity(product))
    }

    suspend fun updateProduct(product: Product) {
        val db = DatabaseProvider.get(ApplicationHolder.context)
        val existing = db.productDao().getById(product.id)
            ?: throw IllegalArgumentException("Продукт не найден")

        require(existing.unit == product.unit.name) {
            "Основную единицу продукта менять нельзя"
        }

        require(product.name.isNotBlank()) {
            "Название продукта не может быть пустым"
        }
        require(product.packAmount.isFinite() && product.packAmount > 0.0) {
            "Количество в упаковке должно быть больше нуля"
        }
        require(product.packPrice.isFinite() && product.packPrice >= 0.0) {
            "Стоимость упаковки не может быть отрицательной"
        }

        db.productDao().update(modelToEntity(product))
    }

    suspend fun deleteProduct(id: Long) {
        val db = DatabaseProvider.get(ApplicationHolder.context)

        db.withTransaction {
            db.refDao().deleteByProduct(id)
            db.productDao().deleteById(id)
        }
    }

    suspend fun isProductUsed(productId: Long): Boolean {
        val db = DatabaseProvider.get(ApplicationHolder.context)
        val recipes = db.recipeDao().getAll()
        return recipes.any { recipe ->
            db.itemDao().getByRecipe(recipe.id).any { it.productId == productId }
        }
    }

    suspend fun seedConversionsIfEmpty() {
        val db = DatabaseProvider.get(ApplicationHolder.context)
        if (db.conversionDao().getAll().isNotEmpty()) return

        val names = listOf(
            "грамм",
            "килограмм",
            "литр",
            "миллилитр",
            "стакан",
            "столовая ложка",
            "чайная ложка",
            "штук."
        )

        names.forEach { name ->
            db.conversionDao().insert(
                UnitConversionEntity(name = name, grams = 1.0)
            )
        }
    }

    // --- Рецепты ---

    suspend fun createRecipe(name: String): Long {
        val db = DatabaseProvider.get(ApplicationHolder.context)
        return db.recipeDao().insert(RecipeEntity(name = name, createdAt = System.currentTimeMillis()))
    }

    suspend fun getAllRecipes(): List<Recipe> {
        val db = DatabaseProvider.get(ApplicationHolder.context)
        val recipeEntities = db.recipeDao().getAll()
        return recipeEntities.map { entity ->
            val items = getRecipeIngredients(entity.id)
            Recipe(id = entity.id, name = entity.name, createdAt = entity.createdAt, ingredients = items.toMutableList())
        }
    }

    suspend fun getRecipeById(id: Long): Recipe? {
        val db = DatabaseProvider.get(ApplicationHolder.context)
        val entity = db.recipeDao().getById(id) ?: return null
        return Recipe(
            id = entity.id,
            name = entity.name,
            createdAt = entity.createdAt,
            ingredients = getRecipeIngredients(entity.id).toMutableList()
        )
    }

    suspend fun addIngredientToRecipe(recipeId: Long, product: Product, amount: Double) {
        val db = DatabaseProvider.get(ApplicationHolder.context)
        db.itemDao().insert(
            RecipeItemEntity(
                recipeId = recipeId,
                productId = product.id,
                amount = amount
            )
        )
    }

    suspend fun getRecipeIngredients(recipeId: Long): List<Ingredient> {
        val db = DatabaseProvider.get(ApplicationHolder.context)
        val items = db.itemDao().getByRecipe(recipeId)
        if (items.isEmpty()) return emptyList()

        val productsById = db.productDao().getAll().associateBy { it.id }
        val conversions = db.conversionDao().getAll()

        val refsByPair = db.refDao().getAll()
            .associate { (it.productId to it.conversionId) to it.quantity }

        return items.mapNotNull { item ->
            val entity = productsById[item.productId] ?: return@mapNotNull null
            val product = entityToModel(entity)

            val ingredient = Ingredient(
                product = product,
                amount = item.amount,
                measure = item.measure
            )

            if (item.measure.isEmpty()) {
                ingredient.grams = when (product.unit) {
                    MeasureUnit.G,
                    MeasureUnit.KG ->
                        item.amount * if (product.unit == MeasureUnit.KG) 1000.0 else 1.0

                    MeasureUnit.L,
                    MeasureUnit.ML ->
                        item.amount * if (product.unit == MeasureUnit.L) 1000.0 else 1.0

                    MeasureUnit.PCS -> item.amount
                    else -> null
                }
            } else {
                val measureName = item.measure.trim()

                val automaticMass = when {
                    product.unit == MeasureUnit.KG &&
                        measureName.lowercase() in setOf(
                            "г", "грамм", "грамма", "граммов"
                        ) -> item.amount

                    product.unit == MeasureUnit.G &&
                        measureName.lowercase() in setOf(
                            "кг", "килограмм", "килограмма", "килограммов"
                        ) -> item.amount * 1000.0

                    else -> null
                }

                val automaticVolume = when {
                    product.unit == MeasureUnit.L &&
                        measureName.lowercase() in setOf(
                            "мл", "миллилитр", "миллилитра", "миллилитров"
                        ) -> item.amount

                    product.unit == MeasureUnit.ML &&
                        measureName.lowercase() in setOf(
                            "л", "литр", "литра", "литров"
                        ) -> item.amount * 1000.0

                    else -> null
                }

                val automaticNames = setOf(
                    "г", "грамм", "грамма", "граммов",
                    "кг", "килограмм", "килограмма", "килограммов",
                    "л", "литр", "литра", "литров",
                    "мл", "миллилитр", "миллилитра", "миллилитров"
                )

                ingredient.grams = when {
                    automaticMass != null -> automaticMass
                    automaticVolume != null -> automaticVolume
                    measureName.lowercase() in automaticNames -> null

                    else -> {
                        val conversion = conversions.firstOrNull {
                            it.name.equals(measureName, ignoreCase = true) &&
                                it.ownerProductId == product.id
                        } ?: conversions.firstOrNull {
                            it.name.equals(measureName, ignoreCase = true) &&
                                it.ownerProductId == null
                        }

                                                val quantity = conversion?.let {
                                                    refsByPair[product.id to it.id]
                                                }

                                                quantity?.let { it * item.amount }
                    }
                }
            }

            ingredient
        }
    }

    suspend fun saveRecipe(name: String, items: List<Triple<Long, Double, String>>, recipeId: Long = 0L): Long {
        val db = DatabaseProvider.get(ApplicationHolder.context)
        val id: Long = if (recipeId == 0L) {
            // новый рецепт
            db.recipeDao().insert(RecipeEntity(name = name, createdAt = System.currentTimeMillis()))
        } else {
            // редактирование: имя обновляем, дату создания сохраняем, ингредиенты перезаписываем
            val existing = db.recipeDao().getById(recipeId) ?: return 0L
            db.recipeDao().update(RecipeEntity(id = recipeId, name = name, createdAt = existing.createdAt))
            db.itemDao().deleteByRecipe(recipeId)
            recipeId
        }
        items.forEach { (productId, amount, measure) ->
            db.itemDao().insert(
                RecipeItemEntity(
                    recipeId = id,
                    productId = productId,
                    amount = amount,
                    measure = measure
                )
            )
        }
        return id
    }

    suspend fun deleteRecipe(recipeId: Long) {
        val db = DatabaseProvider.get(ApplicationHolder.context)
        db.itemDao().deleteByRecipe(recipeId)
        db.recipeDao().deleteById(recipeId)
    }
    

    // --- Резервное копирование ---

    suspend fun createBackupData(): BackupData {
        val db = DatabaseProvider.get(ApplicationHolder.context)

        val products = db.productDao().getAll().map { product ->
            BackupProduct(
                name = product.name,
                unit = product.unit,
                packAmount = product.packAmount,
                packPrice = product.packPrice
            )
        }

        val archives = db.archiveDao().getAll().map { archive ->
            val items = db.archiveDao().getItems(archive.id).map { item ->
                BackupArchiveItem(
                    productName = item.productName,
                    amount = item.amount,
                    measure = item.measure,
                    unitLabel = item.unitLabel,
                    grams = item.grams,
                    cost = item.cost
                )
            }

            BackupArchive(
                uuid = archive.uuid,
                name = archive.name,
                comment = archive.comment,
                createdAt = archive.createdAt,
                archivedAt = archive.archivedAt,
                totalCost = archive.totalCost,
                items = items
            )
        }

        return BackupData(
            format = "condicalc-backup",
            version = 1,
            createdAt = System.currentTimeMillis(),
            products = products,
            archive = archives
        )
    }

    suspend fun importBackupData(data: BackupData): BackupImportResult {
        // Повторная проверка перед импортом.
        BackupValidator.validate(data)

        val db = DatabaseProvider.get(ApplicationHolder.context)

        // Сначала создаём резервную копию текущих данных.
        val currentBackup = createBackupData()
        val backupJson = BackupJson.encode(currentBackup)

        val backupFileName = withContext(Dispatchers.IO) {
            val backupDir = File(
                ApplicationHolder.context.filesDir,
                "backups"
            )

            if (!backupDir.exists() && !backupDir.mkdirs()) {
                throw IllegalStateException(
                    "Не удалось создать папку резервных копий"
                )
            }

            var fileName = "condicalc-before-import-${System.currentTimeMillis()}.json"
            var backupFile = File(backupDir, fileName)
            var counter = 2

            while (backupFile.exists()) {
                fileName = "condicalc-before-import-${System.currentTimeMillis()}-$counter.json"
                backupFile = File(backupDir, fileName)
                counter++
            }

            backupFile.writeText(backupJson, Charsets.UTF_8)
            fileName
        }

        var updatedProducts = 0
        var addedProducts = 0
        var addedArchives = 0
        var skippedArchives = 0

        // Импортируем всё одной транзакцией.
        db.withTransaction {
            val productDao = db.productDao()
            val archiveDao = db.archiveDao()

            val currentProducts = productDao.getAll().toMutableList()

            for (incoming in data.products) {
                val normalizedName = incoming.name.trim().lowercase()

                val sameNameProducts = currentProducts.filter {
                    it.name.trim().lowercase() == normalizedName
                }

                // Ищем продукт с таким же названием и единицей измерения.
                val matchingProduct = sameNameProducts.firstOrNull {
                    it.unit == incoming.unit
                }

                if (matchingProduct != null) {
                    // Обновляем только количество и цену.
                    // ID, единица измерения и индивидуальные меры сохраняются.
                    val updatedProduct = matchingProduct.copy(
                        packAmount = incoming.packAmount,
                        packPrice = incoming.packPrice
                    )

                    productDao.update(updatedProduct)

                    val index = currentProducts.indexOfFirst {
                        it.id == matchingProduct.id
                    }

                    if (index >= 0) {
                        currentProducts[index] = updatedProduct
                    }

                    updatedProducts++
                } else {
                    // Если название свободно — используем его.
                    // Если занято другим типом единицы — добавляем суффикс.
                    val baseName = incoming.name.trim()

                    val finalName = if (sameNameProducts.isEmpty()) {
                        baseName
                    } else {
                        var candidate = "${baseName}_new"
                        var suffix = 2

                        while (currentProducts.any {
                                it.name.trim().equals(candidate, ignoreCase = true)
                            }
                        ) {
                            candidate = "${baseName}_new$suffix"
                            suffix++
                        }

                        candidate
                    }

                    val newProduct = ProductEntity(
                        name = finalName,
                        unit = incoming.unit,
                        packAmount = incoming.packAmount,
                        packPrice = incoming.packPrice
                    )

                    val newId = productDao.insert(newProduct)

                    currentProducts.add(
                        newProduct.copy(id = newId)
                    )

                    addedProducts++
                }
            }

            // Импортируем архивы, которых ещё нет по UUID.
            for (incoming in data.archive) {
                if (archiveDao.getByUuid(incoming.uuid) != null) {
                    skippedArchives++
                    continue
                }

                val archiveId = archiveDao.insert(
                    ArchivedRecipeEntity(
                        name = incoming.name,
                        comment = incoming.comment,
                        createdAt = incoming.createdAt,
                        archivedAt = incoming.archivedAt,
                        totalCost = incoming.totalCost,
                        uuid = incoming.uuid
                    )
                )

                val items = incoming.items.map { item ->
                    ArchivedItemEntity(
                        archiveId = archiveId,
                        productName = item.productName,
                        amount = item.amount,
                        measure = item.measure,
                        unitLabel = item.unitLabel,
                        grams = item.grams,
                        cost = item.cost
                    )
                }

                archiveDao.insertAll(items)
                addedArchives++
            }
        }

        return BackupImportResult(
            updatedProducts = updatedProducts,
            addedProducts = addedProducts,
            addedArchives = addedArchives,
            skippedArchives = skippedArchives,
            backupFileName = backupFileName
        )
    }

    // --- Архив ---

    suspend fun archiveRecipe(recipeId: Long, comment: String): Long? {
        val db = DatabaseProvider.get(ApplicationHolder.context)

        return db.withTransaction {
            val recipe = db.recipeDao().getById(recipeId)
                ?: return@withTransaction null

            val ingredients = getRecipeIngredients(recipeId)
            if (ingredients.isEmpty()) return@withTransaction null

            val costs = ingredients.map { it.cost }

            // Не создаём архив, если стоимость хотя бы одной строки неизвестна.
            if (costs.any { it == null }) return@withTransaction null

            val knownCosts = costs.map { it!! }
            val totalCost = knownCosts.sum()

            val archiveId = db.archiveDao().insert(
                ArchivedRecipeEntity(
                    name = recipe.name,
                    comment = comment.trim(),
                    createdAt = recipe.createdAt,
                    archivedAt = System.currentTimeMillis(),
                    totalCost = totalCost
                )
            )

            db.archiveDao().insertAll(
                ingredients.mapIndexed { index, ing ->
                    ArchivedItemEntity(
                        archiveId = archiveId,
                        productName = ing.product.name,
                        amount = ing.amount,
                        measure = ing.measure,
                        unitLabel = ing.product.unit.label,
                        grams = ing.grams,
                        cost = knownCosts[index]
                    )
                }
            )

            archiveId
        }
    }

    suspend fun getAllArchives(): List<ArchivedRecipeEntity> {
        val db = DatabaseProvider.get(ApplicationHolder.context)
        return db.archiveDao().getAll()
    }

    suspend fun getArchiveById(id: Long): ArchivedRecipeEntity? {
        val db = DatabaseProvider.get(ApplicationHolder.context)
        return db.archiveDao().getById(id)
    }

    suspend fun getArchiveItems(archiveId: Long): List<ArchivedItemEntity> {
        val db = DatabaseProvider.get(ApplicationHolder.context)
        return db.archiveDao().getItems(archiveId)
    }

    suspend fun deleteArchive(id: Long) {
        val db = DatabaseProvider.get(ApplicationHolder.context)
        db.archiveDao().deleteById(id)   // строки удалятся каскадом по внешнему ключу
    }

    // Восстановление снимка: новый рецепт, ингредиенты ищутся по именам.
    // Возвращает id нового рецепта и список ненайденных продуктов (для строк-заглушек в редакторе)
    suspend fun restoreRecipe(archiveId: Long): Pair<Long, List<MissingIngredient>> {
        val db = DatabaseProvider.get(ApplicationHolder.context)
        val archive = db.archiveDao().getById(archiveId) ?: return 0L to emptyList()
        val items = db.archiveDao().getItems(archiveId)
        val productsByName = db.productDao().getAll().associateBy { it.name.lowercase() }

        val restoredId = db.recipeDao().insert(
            RecipeEntity(name = archive.name, createdAt = System.currentTimeMillis())
        )
        val missing = mutableListOf<MissingIngredient>()
        for (item in items) {
            val product = productsByName[item.productName.lowercase()]
            if (product == null) {
                missing.add(MissingIngredient(item.productName, item.amount, item.measure))
                continue
            }
            db.itemDao().insert(
                RecipeItemEntity(
                    recipeId = restoredId,
                    productId = product.id,
                    amount = item.amount,
                    measure = item.measure
                )
            )
        }
        return restoredId to missing
    }

    suspend fun getAllRefs(): List<UnitConversionRefEntity> {
        val db = DatabaseProvider.get(ApplicationHolder.context)
        return db.refDao().getAll()
    }

    suspend fun getRecipeTotal(recipeId: Long): Double? {
        val ingredients = getRecipeIngredients(recipeId)
        if (ingredients.any { it.cost == null }) return null
        return ingredients.sumOf { it.cost!! }
    }

    // --- Конвертации ---

    suspend fun getAllConversions(): List<UnitConversionEntity> {
        val db = DatabaseProvider.get(ApplicationHolder.context)
        return db.conversionDao().getAll()
    }
    
    suspend fun getOrCreateConversion(
        name: String,
        productId: Long
    ): UnitConversionEntity {
        val db = DatabaseProvider.get(ApplicationHolder.context)
        val cleanName = name.trim()

        require(cleanName.isNotBlank()) {
            "Название меры не может быть пустым"
        }

        val defaultNames = setOf(
            "стакан",
            "столовая ложка",
            "чайная ложка"
        )

        return db.withTransaction {
            require(db.productDao().getById(productId) != null) {
                "Продукт не найден"
            }

            val isDefault = cleanName.lowercase() in defaultNames

            val existing = db.conversionDao().getAll().firstOrNull {
                it.name.equals(cleanName, ignoreCase = true) &&
                    if (isDefault) {
                        it.ownerProductId == null
                    } else {
                        it.ownerProductId == productId
                    }
            }

            if (existing != null) {
                existing
            } else {
                val conversion = UnitConversionEntity(
                    name = cleanName,
                    grams = 1.0,
                    ownerProductId = if (isDefault) null else productId
                )

                val id = db.conversionDao().insert(conversion)
                conversion.copy(id = id)
            }
        }
    }

    suspend fun saveConversion(name: String, grams: Double): Long {
        val db = DatabaseProvider.get(ApplicationHolder.context)
        return db.conversionDao().insert(UnitConversionEntity(name = name, grams = grams))
    }

    suspend fun updateConversion(conversion: UnitConversionEntity) {
        val db = DatabaseProvider.get(ApplicationHolder.context)
        db.conversionDao().update(conversion)
    }

    suspend fun deleteConversion(conversion: UnitConversionEntity) {
        val db = DatabaseProvider.get(ApplicationHolder.context)

        val productId = conversion.ownerProductId
            ?: throw IllegalArgumentException(
                "Стандартную меру удалять нельзя"
            )

        db.withTransaction {
            val isUsed = db.conversionDao().isUsedInRecipes(
                productId = productId,
                measureName = conversion.name
            )

            if (isUsed) {
                // Мера используется в рецептах — скрываем её,
                // но сохраняем запись и привязки для расчётов.
                db.conversionDao().update(
                    conversion.copy(isDeleted = true)
                )
            } else {
                // Мера нигде не используется — удаляем полностью.
                db.refDao().deleteByConversion(conversion.id)
                db.conversionDao().delete(conversion)
            }
        }
    }

    suspend fun getRefsForProduct(productId: Long): List<UnitConversionRefEntity> {
        val db = DatabaseProvider.get(ApplicationHolder.context)
        return db.refDao().getByProduct(productId)
    }

    suspend fun saveProductRefs(productId: Long, values: Map<Long, Double>) {
        val db = DatabaseProvider.get(ApplicationHolder.context)

        require(db.productDao().getById(productId) != null) {
            "Продукт не найден"
        }

        require(values.values.all { it.isFinite() && it > 0.0 }) {
            "Значения дополнительных мер должны быть больше нуля"
        }

        db.withTransaction {
            val conversions = db.conversionDao().getAll()
                .associateBy { it.id }

            require(values.keys.all { id ->
                val conversion = conversions[id]
                conversion != null &&
                    !conversion.isDeleted &&
                    (conversion.ownerProductId == null ||
                        conversion.ownerProductId == productId)
            }) {
                "Мера не принадлежит этому продукту или больше не существует"
            }

            // Сохраняем привязки удалённых мер.
            val deletedConversionIds = conversions.values
                .filter {
                    it.ownerProductId == productId && it.isDeleted
                }
                .map { it.id }
                .toSet()

            val preservedRefs = db.refDao()
                .getByProduct(productId)
                .filter { it.conversionId in deletedConversionIds }

            // Удаляем остальные привязки.
            db.refDao().deleteByProduct(productId)

            val refsToSave = preservedRefs + values.map { (conversionId, quantity) ->
                UnitConversionRefEntity(
                    conversionId = conversionId,
                    productId = productId,
                    quantity = quantity
                )
            }

            if (refsToSave.isNotEmpty()) {
                db.refDao().insertAll(refsToSave)
            }
        }
    }

    // --- Хелперы конвертации ---

    private fun entityToModel(e: ProductEntity): Product {
        return Product(
            id = e.id,
            name = e.name,
            unit = MeasureUnit.valueOf(e.unit),
            packAmount = e.packAmount,
            packPrice = e.packPrice
        )
    }

    private fun modelToEntity(p: Product): ProductEntity {
        return ProductEntity(
            id = p.id,
            name = p.name,
            unit = p.unit.name,
            packAmount = p.packAmount,
            packPrice = p.packPrice
        )
    }

    suspend fun isConversionUsedInRecipes(
        productId: Long,
        measureName: String
    ): Boolean {
        val db = DatabaseProvider.get(ApplicationHolder.context)
        return db.conversionDao().isUsedInRecipes(productId, measureName)
    }
}
