package io.github.evgenark.condicalc.ui.recipes

import android.os.Build
import android.os.Bundle
import android.app.Dialog
import android.content.Context
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.EditorInfo
import android.graphics.Rect
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.EditText
import android.widget.Filter
import android.widget.Filter.FilterResults
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import io.github.evgenark.condicalc.R
import io.github.evgenark.condicalc.data.Ingredient
import io.github.evgenark.condicalc.data.Product
import io.github.evgenark.condicalc.data.Repo
import io.github.evgenark.condicalc.data.MeasureUnit
import kotlinx.coroutines.launch

class AddRecipeActivity : AppCompatActivity() {

    private class Row {
        var productId: Long = -1L
        var amountText: String = ""
        var measure: String = ""   // "" — в единицах продукта
        var costLabel: String = ""
        var missingName: String? = null   // не пусто — строка-заглушка «продукт не найден»
    }

    private data class MeasureOption(val label: String, val value: String, val enabled: Boolean = true)

    private val products = mutableListOf<Product>()
    private val conversions = mutableListOf<io.github.evgenark.condicalc.data.db.UnitConversionEntity>()
    private val rows = mutableListOf<Row>()
    private var adapter: IngredientAdapter? = null
    private var refsByPair: Map<Pair<Long, Long>, Double> = emptyMap()
    private lateinit var totalText: TextView
    private lateinit var emptyHint: TextView
    private var editRecipeId = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_add_recipe)
        totalText = findViewById(R.id.totalText)
        emptyHint = findViewById(R.id.emptyHint)
        findViewById<EditText>(R.id.recipeNameInput).setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) { hideKeyboard(); true } else false
        }
        findViewById<View>(android.R.id.content).setOnClickListener { hideKeyboard() }

        editRecipeId = intent.getLongExtra("recipe_id", 0L)
        if (editRecipeId > 0) title = "Редактирование рецепта"

        val list = findViewById<RecyclerView>(R.id.ingredientEditList)
        list.layoutManager = LinearLayoutManager(this)
        adapter = IngredientAdapter()
        list.adapter = adapter

        findViewById<com.google.android.material.floatingactionbutton.FloatingActionButton>(R.id.addIngredientBtn).setOnClickListener {
            rows.add(Row())
            adapter?.notifyItemInserted(rows.size - 1)
            openEditSheet(rows.size - 1)
        }
        findViewById<android.widget.ImageButton>(R.id.menuBtn).setOnClickListener { anchor ->
            showEditMenu(anchor)
        }

        lifecycleScope.launch { loadDictionaries() }
    }

    private fun showEditMenu(anchor: View) {
        val popup = androidx.appcompat.widget.PopupMenu(this, anchor)
        popup.menuInflater.inflate(R.menu.menu_recipe_edit, popup.menu)
        // У нового рецепта удалять нечего
        if (editRecipeId == 0L) popup.menu.removeItem(R.id.action_delete_recipe)
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_save -> { save(); true }
                R.id.action_save_as -> { saveAsCopy(); true }
                R.id.action_archive -> { showArchiveDialog(); true }
                R.id.action_delete_recipe -> { confirmDelete(); true }
                else -> false
            }
        }
        popup.show()
    }

    private fun collectItems(): List<Triple<Long, Double, String>>? {
        val result = mutableListOf<Triple<Long, Double, String>>()

        for ((index, row) in rows.withIndex()) {
            val amountText = row.amountText.trim()
            val hasProduct = row.productId > 0
            val hasAmount = amountText.isNotEmpty()

            // Полностью пустая строка — пользователь мог открыть добавление
            // ингредиента и отменить его.
            if (!hasProduct && !hasAmount && row.missingName == null) {
                continue
            }

            // Продукт из архива не найден.
            if (row.missingName != null) {
                Toast.makeText(
                    this,
                    "Строка ${index + 1}: продукт «${row.missingName}» не найден. Выберите продукт или удалите строку.",
                    Toast.LENGTH_LONG
                ).show()
                return null
            }

            if (!hasProduct) {
                Toast.makeText(
                    this,
                    "Строка ${index + 1}: выберите продукт",
                    Toast.LENGTH_LONG
                ).show()
                return null
            }

            val amount = amountText.replace(',', '.').toDoubleOrNull()

            if (amount == null || !amount.isFinite() || amount <= 0.0) {
                Toast.makeText(
                    this,
                    "Строка ${index + 1}: введите корректное количество больше нуля",
                    Toast.LENGTH_LONG
                ).show()
                return null
            }

            result.add(Triple(row.productId, amount, row.measure))
        }

            if (result.isEmpty()) {
            Toast.makeText(
                this,
                "Добавьте хотя бы один ингредиент",
                Toast.LENGTH_SHORT
            ).show()
            return null
        }

        return result
    }

    private fun saveAsCopy() {
        val name = findViewById<EditText>(R.id.recipeNameInput).text.toString().trim()

        if (name.isEmpty()) {
            Toast.makeText(this, "Введите название рецепта", Toast.LENGTH_SHORT).show()
            return
        }

        val items = collectItems() ?: return

        lifecycleScope.launch {
            Repo.saveRecipe("$name (копия)", items, 0)
            Toast.makeText(
                this@AddRecipeActivity,
                "Копия создана",
                Toast.LENGTH_SHORT
            ).show()
            finish()
        }
    }

    private fun showArchiveDialog() {
        if (editRecipeId == 0L) {
            Toast.makeText(
                this,
                "Сначала сохраните изделие (меню → Сохранить)",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val container = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(48, 8, 48, 0)
        }

        val commentInput = EditText(this).apply {
            hint = "Комментарий (необязательно)"
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_DONE
        }

        container.addView(commentInput)

        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("Сохранить в архив?")
            .setMessage(
                "В снимок попадут цены на текущий момент. " +
                    "Живое изделие останется без изменений. " +
                    "Архивирование невозможно, если стоимость хотя бы одного ингредиента не рассчитана."
            )
            .setView(container)
            .setPositiveButton("Архивировать") { _, _ ->
                lifecycleScope.launch {
                    val archiveId = Repo.archiveRecipe(
                        editRecipeId,
                        commentInput.text.toString()
                    )

                    if (archiveId != null) {
                        Toast.makeText(
                            this@AddRecipeActivity,
                            "Снимок сохранён в архиве",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        Toast.makeText(
                            this@AddRecipeActivity,
                            "Архив не создан: проверьте привязки мер и стоимость ингредиентов",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun confirmDelete() {
        val name = findViewById<EditText>(R.id.recipeNameInput).text.toString().trim()
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("Удалить рецепт?")
            .setMessage("«$name» будет удалён безвозвратно")
            .setPositiveButton("Удалить") { _, _ ->
                lifecycleScope.launch {
                    Repo.deleteRecipe(editRecipeId)
                    finish()
                }
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_UP) {
            val focused = currentFocus
            if (focused is EditText) {
                val rect = Rect()
                focused.getGlobalVisibleRect(rect)
                if (!rect.contains(ev.rawX.toInt(), ev.rawY.toInt())) {
                    focused.clearFocus()
                    val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                    imm.hideSoftInputFromWindow(focused.windowToken, 0)
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private suspend fun loadDictionaries() {
        products.clear()
        products.addAll(Repo.getAllProducts())

        conversions.clear()
        conversions.addAll(Repo.getAllConversions())

        refsByPair = Repo.getAllRefs().associate { (it.productId to it.conversionId) to it.quantity }

        if (editRecipeId > 0) {
            val recipe = Repo.getRecipeById(editRecipeId) ?: return
            findViewById<EditText>(R.id.recipeNameInput).setText(recipe.name)
            rows.clear()
            recipe.ingredients.forEach { ing ->
                rows.add(Row().apply {
                    productId = ing.product.id
                    measure = ing.measure
                    val own = when (ing.product.unit) {
                        MeasureUnit.G -> "грамм"; MeasureUnit.KG -> "килограмм"
                        MeasureUnit.L -> "литр"; MeasureUnit.ML -> "миллилитр"
                        else -> "штук."
                    }
                    if (measure.equals(own, ignoreCase = true)) measure = ""
                    amountText = if (ing.amount % 1.0 == 0.0)
                        ing.amount.toInt().toString()
                    else
                        "%.1f".format(ing.amount)
                })
            }
        }
        // Строки-заглушки для продуктов, не найденных при восстановлении из архива
        val missNames = intent.getStringArrayExtra("missing_names") ?: emptyArray()
        val missAmounts = intent.getDoubleArrayExtra("missing_amounts")
        val missMeasures = intent.getStringArrayExtra("missing_measures")
        missNames.forEachIndexed { i, name ->
            rows.add(Row().apply {
                missingName = name
                measure = missMeasures?.getOrNull(i) ?: ""
                amountText = missAmounts?.getOrNull(i)?.let { a ->
                    if (a % 1.0 == 0.0) a.toLong().toString() else "%.1f".format(a)
                } ?: ""
            })
        }
        refresh()
    }

    private fun refresh() {
        var total = 0.0
        var hasUnknownCost = false

        for (row in rows) {
            row.costLabel = costLabelFor(row)

            val hasContent = row.productId > 0 ||
                row.amountText.isNotBlank() ||
                row.missingName != null

            if (!hasContent) continue

            val cost = costFor(row)
            if (cost == null) {
                hasUnknownCost = true
            } else {
                total += cost
            }
        }

        totalText.text = if (hasUnknownCost) {
            "Итого: стоимость не рассчитана"
        } else {
            "Итого: %.2f ₽".format(total)
        }

        emptyHint.isVisible = rows.isEmpty()
        adapter?.notifyDataSetChanged()
    }

    private var View.isVisible: Boolean
        get() = visibility == View.VISIBLE
        set(value) { visibility = if (value) View.VISIBLE else View.GONE }

    private fun deleteRow(position: Int) {
        if (position == RecyclerView.NO_POSITION || position >= rows.size) return
        rows.removeAt(position)
        adapter?.notifyItemRemoved(position)
        refresh()
    }

    private fun hideKeyboard() {
        val focused = currentFocus
        if (focused is EditText) {
            focused.clearFocus()
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(focused.windowToken, 0)
        }
    }

    private fun openEditSheet(index: Int) {
        val row = rows.getOrNull(index) ?: return
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val v = layoutInflater.inflate(R.layout.dialog_ingredient_edit, null)
        dialog.setContentView(v)
        val hideKeyboard: () -> Unit = {
            val focused = dialog.currentFocus
            if (focused is EditText) {
                focused.clearFocus()
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                imm.hideSoftInputFromWindow(focused.windowToken, 0)
            }
        }
        v.setOnClickListener { hideKeyboard() }
        v.findViewById<View>(R.id.sheetContent).setOnClickListener { hideKeyboard() }
        dialog.window?.apply {
            setLayout(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            setBackgroundDrawableResource(android.R.color.transparent)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                setDecorFitsSystemWindows(false)

                decorView.setOnApplyWindowInsetsListener { view, insets ->
                    val bars = insets.getInsets(
                        WindowInsets.Type.systemBars() or
                            WindowInsets.Type.displayCutout()
                    )
                    val ime = insets.getInsets(WindowInsets.Type.ime())

                    view.setPadding(
                        bars.left,
                        bars.top,
                        bars.right,
                        maxOf(bars.bottom, ime.bottom)
                    )

                    insets
                }
            }
        }

        val productInput = v.findViewById<AutoCompleteTextView>(R.id.sheetProductInput)
        val amountInput = v.findViewById<EditText>(R.id.sheetAmountInput)
        val measureInput = v.findViewById<AutoCompleteTextView>(R.id.sheetMeasureInput)

        val productAdapter = ProductAdapter()
        productInput.setAdapter(productAdapter)
        productAdapter.setData(products)
        productInput.threshold = 1
        productInput.setOnClickListener { productInput.showDropDown() }

        val measureAdapter = MeasureAdapter()
        measureInput.setAdapter(measureAdapter)
        measureInput.threshold = 1
        measureInput.setOnClickListener { measureInput.showDropDown() }

        productInput.setText(productOf(row)?.name ?: row.missingName ?: "", false)

        fun bindMeasure() {
            measureAdapter.submitOptions(measureOptionsFor(row))
            measureInput.setText(labelForMeasure(row), false)
        }
        bindMeasure()
        amountInput.setText(row.amountText)

        productInput.setOnItemClickListener { _, _, pos, _ ->
            val product = productAdapter.shown.getOrNull(pos) ?: return@setOnItemClickListener
            if (row.productId == product.id) return@setOnItemClickListener
            row.productId = product.id
            row.missingName = null
            if (measureOptionsFor(row).none { it.value == row.measure && it.enabled }) {
                row.measure = ""
            }
            bindMeasure()
            adapter?.notifyItemChanged(index)
        }

        measureInput.setOnItemClickListener { _, _, pos, _ ->
            val option = measureAdapter.options.getOrNull(pos) ?: return@setOnItemClickListener
            if (!option.enabled) {
                Toast.makeText(this, "Привязки настраиваются в разделе «Настройки»", Toast.LENGTH_SHORT).show()
                measureInput.setText(labelForMeasure(row), false)
                return@setOnItemClickListener
            }
            row.measure = option.value
            measureInput.setText(labelForMeasure(row), false)
            adapter?.notifyItemChanged(index)
        }

        v.findViewById<MaterialButton>(R.id.sheetSaveBtn).setOnClickListener {
            val amount = amountInput.text.toString().replace(',', '.').toDoubleOrNull()
            when {
                row.productId <= 0 ->
                    Toast.makeText(this, "Выберите продукт", Toast.LENGTH_SHORT).show()
                amount == null || amount <= 0 ->
                    Toast.makeText(this, "Введите количество", Toast.LENGTH_SHORT).show()
                else -> {
                    row.amountText = amountInput.text.toString().trim()
                    dialog.dismiss()
                    refresh()
                }
            }
        }

        v.findViewById<EditText>(R.id.sheetAmountInput).setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) { hideKeyboard(); true } else false
        }

        dialog.show()
    }

    private fun save() {
        val name = findViewById<EditText>(R.id.recipeNameInput).text.toString().trim()

        if (name.isEmpty()) {
            Toast.makeText(this, "Введите название рецепта", Toast.LENGTH_SHORT).show()
            return
        }

        if (products.isEmpty()) {
            Toast.makeText(this, "Сначала добавьте продукты", Toast.LENGTH_SHORT).show()
            return
        }

        val items = collectItems() ?: return

        lifecycleScope.launch {
            Repo.saveRecipe(name, items, editRecipeId)
            finish()
        }
    }

    private fun isPiece(p: Product) = when (p.unit) {
        MeasureUnit.G, MeasureUnit.KG, MeasureUnit.L, MeasureUnit.ML -> false
        else -> true
    }

    private fun unitLabel(p: Product) = when (p.unit) {
        MeasureUnit.G -> "г"
        MeasureUnit.KG -> "кг"
        MeasureUnit.L -> "л"
        MeasureUnit.ML -> "мл"
        else -> "шт"
    }

    private fun productOf(row: Row): Product? = products.firstOrNull { it.id == row.productId }

    private fun measureOptionsFor(row: Row): List<MeasureOption> {
        val product = productOf(row)
            ?: return listOf(MeasureOption("—", ""))

        val ownName = when (product.unit) {
            MeasureUnit.G -> "грамм"
            MeasureUnit.KG -> "килограмм"
            MeasureUnit.L -> "литр"
            MeasureUnit.ML -> "миллилитр"
            else -> "штук."
        }

        val options = mutableListOf(
            MeasureOption(ownName, "")
        )

        // Парная единица доступна автоматически.
        val pairedName = when (product.unit) {
            MeasureUnit.KG -> "грамм"
            MeasureUnit.G -> "килограмм"
            MeasureUnit.L -> "миллилитр"
            MeasureUnit.ML -> "литр"
            else -> null
        }

        if (pairedName != null) {
            options.add(MeasureOption(pairedName, pairedName))
        }

        val standardNames = setOf(
            "стакан",
            "столовая ложка",
            "чайная ложка"
        )

        conversions.forEach { conv ->
            if(conv.isDeleted) return@forEach

            val name = conv.name.trim()
            val normalizedName = name.lowercase()

            // Основные и парные единицы уже обработаны отдельно.
            if (normalizedName in setOf(
                    "г", "грамм", "грамма", "граммов",
                    "кг", "килограмм", "килограмма", "килограммов",
                    "л", "литр", "литра", "литров",
                    "мл", "миллилитр", "миллилитра", "миллилитров",
                    "шт", "штук", "штук."
                )
            ) return@forEach

            val isStandard = normalizedName in standardNames
            val belongsToProduct = conv.ownerProductId == product.id
            val isGlobalStandard = isStandard && conv.ownerProductId == null

            // Пользовательские меры доступны только владельцу.
            if (!belongsToProduct && !isGlobalStandard) {
                return@forEach
            }

            // Дополнительная мера доступна только при наличии привязки.
            if (!refsByPair.containsKey(product.id to conv.id)) {
                return@forEach
            }

            options.add(MeasureOption(name, name))
        }

        return options
    }

    private fun costFor(row: Row): Double? {
        val product = productOf(row) ?: return null
        val amount = row.amountText.replace(',', '.').toDoubleOrNull()
            ?: return null

        if (!amount.isFinite() || amount <= 0.0) return null

        val ing = Ingredient(
            product = product,
            amount = amount,
            measure = row.measure
        )

        if (row.measure.isNotEmpty()) {
            val measureName = row.measure.trim()

            // Автоматическая конвертация парных основных единиц.
            val pairedFactor = when {
                product.unit == MeasureUnit.KG &&
                    measureName.equals("грамм", ignoreCase = true) -> 1.0

                product.unit == MeasureUnit.G &&
                    measureName.equals("килограмм", ignoreCase = true) -> 1000.0

                product.unit == MeasureUnit.L &&
                    measureName.equals("миллилитр", ignoreCase = true) -> 1.0

                product.unit == MeasureUnit.ML &&
                    measureName.equals("литр", ignoreCase = true) -> 1000.0

                else -> null
            }

            if (pairedFactor != null) {
                ing.grams = amount * pairedFactor
            } else {
                // Сначала ищем меру, принадлежащую продукту.
                // Если её нет, ищем общую стандартную меру.
                val conversion = conversions.firstOrNull {
                    it.name.equals(measureName, ignoreCase = true) &&
                        it.ownerProductId == product.id
                } ?: conversions.firstOrNull {
                    it.name.equals(measureName, ignoreCase = true) &&
                        it.ownerProductId == null &&
                        measureName.lowercase() in setOf(
                            "стакан",
                            "столовая ложка",
                            "чайная ложка"
                        )
                } ?: return null

                val perMeasure = refsByPair[product.id to conversion.id]
                    ?: return null

                ing.grams = amount * perMeasure
            }
        }

        return ing.cost
    }

    private fun costLabelFor(row: Row): String {
        if (row.productId <= 0) return ""
        if (row.amountText.replace(',', '.').toDoubleOrNull() ?: 0.0 <= 0) return ""
        val cost = costFor(row)
        return if (cost != null) "%.2f ₽".format(cost) else "нужна привязка"
    }

    private fun labelForMeasure(row: Row): String {
        val product = productOf(row)
        return if (row.measure.isEmpty())
            product?.let { unitLabel(it) } ?: "—"
        else row.measure
    }


    private fun shortMeasureLabel(name: String): String = when (name.lowercase()) {
        "грамм" -> "г"
        "килограмм" -> "кг"
        "литр" -> "л"
        "миллилитр" -> "мл"
        "стакан" -> "ст."
        "столовая ложка" -> "ст.л."
        "чайная ложка" -> "ч.л."
        "штук." -> "шт"
        else -> name
    }

    private fun shortLabelForMeasure(row: Row): String {
        val product = productOf(row)
        return if (row.measure.isEmpty())
            product?.let { unitLabel(it) } ?: "—"
        else shortMeasureLabel(row.measure)
    }

    private inner class IngredientAdapter : RecyclerView.Adapter<IngredientAdapter.VH>() {

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val name: TextView = v.findViewById(R.id.ingredientName)
            val details: TextView = v.findViewById(R.id.ingredientDetails)
            val cost: TextView = v.findViewById(R.id.ingredientCost)
            val delete: View = v.findViewById(R.id.deleteButton)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = VH(
            LayoutInflater.from(parent.context)
                .inflate(R.layout.item_ingredient, parent, false)
        )

        override fun getItemCount() = rows.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val row = rows[position]
            val product = productOf(row)

            holder.name.text = row.missingName?.let { "⚠ «$it» не найден" }
                ?: (product?.name ?: "Выберите продукт")
            val amount = row.amountText.replace(',', '.').toDoubleOrNull()
            val amountStr = when {
                amount == null -> "—"
                amount % 1.0 == 0.0 -> amount.toLong().toString()
                else -> amount.toString()
            }
            holder.details.text = "$amountStr ${shortLabelForMeasure(row)}"
            holder.cost.text = row.costLabel

            holder.itemView.setOnClickListener { openEditSheet(holder.bindingAdapterPosition) }
            holder.delete.setOnClickListener { deleteRow(holder.bindingAdapterPosition) }
        }
    }

    // Адаптер продуктов с поиском: регистронезависимо, по подстроке в любом месте имени
    private inner class ProductAdapter :
        ArrayAdapter<String>(this@AddRecipeActivity, android.R.layout.simple_list_item_1) {

        var all: List<Product> = emptyList()
        var shown: List<Product> = emptyList()

        fun setData(list: List<Product>) {
            all = list
            shown = list
            notifyDataSetChanged()
        }

        override fun getCount() = shown.size
        override fun getItem(position: Int) = shown[position].name

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val v = convertView ?: LayoutInflater.from(context)
                .inflate(android.R.layout.simple_list_item_1, parent, false)
            (v as TextView).text = shown[position].name
            return v
        }

        override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup) =
            getView(position, convertView, parent)

        override fun getFilter(): Filter = object : Filter() {
            override fun performFiltering(constraint: CharSequence?): FilterResults {
                val q = (constraint?.toString() ?: "").trim().lowercase()
                val list = if (q.isEmpty()) all else all.filter { it.name.lowercase().contains(q) }
                return FilterResults().apply { values = list; count = list.size }
            }
            @Suppress("UNCHECKED_CAST")
            override fun publishResults(constraint: CharSequence?, results: FilterResults?) {
                shown = (results?.values as? List<Product>) ?: emptyList()
                notifyDataSetChanged()
            }
        }
    }

    // Адаптер мер: список под конкретную строку, без фильтрации
    private inner class MeasureAdapter :
        ArrayAdapter<String>(this@AddRecipeActivity, android.R.layout.simple_list_item_1) {

        var options: List<MeasureOption> = emptyList()

        fun submitOptions(list: List<MeasureOption>) {
            options = list
            notifyDataSetChanged()
        }

        override fun getCount() = options.size
        override fun getItem(position: Int) = options[position].label

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val v = convertView ?: LayoutInflater.from(context)
                .inflate(android.R.layout.simple_list_item_1, parent, false)
            val tv = v as TextView
            tv.text = options[position].label
            tv.alpha = if (options[position].enabled) 1f else 0.4f
            return v
        }

        override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup) =
            getView(position, convertView, parent)

        override fun getFilter(): Filter = object : Filter() {
            override fun performFiltering(constraint: CharSequence?) =
                FilterResults().apply { values = options; count = options.size }
            override fun publishResults(constraint: CharSequence?, results: FilterResults?) {
                notifyDataSetChanged()
            }
        }
    }
}
