package io.github.evgenark.condicalc.ui.products

import android.os.Build
import android.app.Dialog
import android.content.Context
import android.text.InputType
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.Window
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.evgenark.condicalc.R
import io.github.evgenark.condicalc.data.Product
import io.github.evgenark.condicalc.data.Repo
import io.github.evgenark.condicalc.data.MeasureUnit
import kotlinx.coroutines.launch

class ProductEditDialog(private val activity: FragmentActivity) {

    var onSaved: (() -> Unit)? = null

    private data class ConversionRow(
        val id: Long,
        val input: EditText
    )

    private var product: Product? = null
    private var productId: Long = -1L
    private val convRows = mutableListOf<ConversionRow>()
    private var selectedUnit: MeasureUnit = MeasureUnit.KG

    private lateinit var name: EditText
    private lateinit var amount: EditText
    private lateinit var price: EditText
    private lateinit var convTitle: View
    private lateinit var convContainer: LinearLayout
    private lateinit var amountLayout: TextInputLayout

    private val baseUnits = listOf(
        MeasureUnit.KG,
        MeasureUnit.G,
        MeasureUnit.L,
        MeasureUnit.ML,
        MeasureUnit.PCS
    )

    // Эти единицы доступны автоматически и не являются дополнительными мерами.
    private val reservedMeasureNames = setOf(
        "г", "грамм", "грамма", "граммов",
        "кг", "килограмм", "килограмма", "килограммов",
        "л", "литр", "литра", "литров",
        "мл", "миллилитр", "миллилитра", "миллилитров",
        "шт", "штук", "штук."
    )

    fun show(id: Long) {
        productId = id
        product = null

        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val v = LayoutInflater.from(activity)
            .inflate(R.layout.dialog_product_edit, null)

        dialog.setContentView(v)

        name = v.findViewById(R.id.editName)
        amount = v.findViewById(R.id.editPackAmount)
        price = v.findViewById(R.id.editPackPrice)
        convTitle = v.findViewById(R.id.convTitle)
        convContainer = v.findViewById(R.id.convContainer)
        amountLayout = v.findViewById(R.id.amountLayout)

        val hideKeyboard: () -> Unit = {
            val focused = dialog.currentFocus
            if (focused is EditText) {
                focused.clearFocus()
                val imm = activity.getSystemService(
                    Context.INPUT_METHOD_SERVICE
                ) as InputMethodManager
                imm.hideSoftInputFromWindow(focused.windowToken, 0)
            }
        }

        v.setOnClickListener { hideKeyboard() }
        v.findViewById<View>(R.id.productContent)
            .setOnClickListener { hideKeyboard() }

        price.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                hideKeyboard()
                true
            } else {
                false
            }
        }

        dialog.setOnDismissListener {
            onSaved?.invoke()
        }

        if (productId < 0L) {
            // Создание нового продукта.
            selectedUnit = MeasureUnit.KG
            amountLayout.suffixText = selectedUnit.label
            amountLayout.endIconMode = TextInputLayout.END_ICON_CUSTOM

            amountLayout.setEndIconOnClickListener {
                showUnitPicker()
            }

            convTitle.visibility = View.GONE
            convContainer.visibility = View.GONE
        } else {
            // Редактирование существующего продукта.
            amountLayout.endIconMode = TextInputLayout.END_ICON_NONE

            convTitle.visibility = View.VISIBLE
            convContainer.visibility = View.VISIBLE

            activity.lifecycleScope.launch {
                val loaded = Repo.getProductById(productId)
                if (loaded == null) {
                    toast("Продукт не найден")
                    dialog.dismiss()
                    return@launch
                }

                product = loaded
                selectedUnit = loaded.unit

                name.setText(loaded.name)
                amountLayout.suffixText = loaded.unit.label
                amount.setText(formatNum(loaded.packAmount))
                price.setText(formatNum(loaded.packPrice))

                buildConvRows(loaded)
            }
        }

        v.findViewById<Button>(R.id.saveBtn).setOnClickListener {
            save(dialog)
        }

        dialog.window?.apply {
            setLayout(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT
            )
            setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            )
            setBackgroundDrawableResource(android.R.color.transparent)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                setDecorFitsSystemWindows(false)

                decorView.setOnApplyWindowInsetsListener { view, insets ->
                    val bars = insets.getInsets(
                        WindowInsets.Type.systemBars() or
                            WindowInsets.Type.displayCutout()
                    )
                    view.setPadding(
                        bars.left,
                        bars.top,
                        bars.right,
                        bars.bottom
                    )
                    insets
                }
            }
        }

        dialog.show()
    }

    private fun showUnitPicker() {
        val popup = androidx.appcompat.widget.ListPopupWindow(activity)

        popup.setAdapter(
            ArrayAdapter(
                activity,
                android.R.layout.simple_list_item_1,
                baseUnits.map { it.label }
            )
        )

        popup.anchorView = amountLayout
        popup.setOnItemClickListener { _, _, position, _ ->
            selectedUnit = baseUnits[position]
            amountLayout.suffixText = selectedUnit.label
            popup.dismiss()
        }

        popup.show()
    }

    private suspend fun buildConvRows(p: Product) {
        convContainer.removeAllViews()
        convRows.clear()

        val conversions = Repo.getAllConversions()
        val refs = Repo.getRefsForProduct(p.id)
            .associate { it.conversionId to it.quantity }

        // Общие стандартные меры доступны всем продуктам.
        // Пользовательские меры доступны только своему продукту.
        val standardMeasureNames = setOf(
            "стакан",
            "столовая ложка",
            "чайная ложка"
        )

        val additionalConversions = conversions.filter { conversion ->
            val measureName = conversion.name.trim().lowercase()

            if (measureName in reservedMeasureNames) {
                false
            } else if (measureName in standardMeasureNames) {
                conversion.ownerProductId == null
            } else {
                conversion.ownerProductId == p.id
            }
        }

        for (conversion in additionalConversions) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 4, 0, 4)
            }

            val label = TextView(activity).apply {
                text = conversion.name
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
            }

            val input = TextInputEditText(activity).apply {
                inputType = InputType.TYPE_CLASS_NUMBER or
                    InputType.TYPE_NUMBER_FLAG_DECIMAL
                gravity = Gravity.END
                hint = "Количество (${p.unit.label})"
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
            }

            row.addView(label)
            row.addView(input)
            convContainer.addView(row)

            refs[conversion.id]?.let {
                input.setText(formatNum(it))
            }

            convRows.add(
                ConversionRow(
                    id = conversion.id,
                    input = input
                )
            )
        }

        val addButton = Button(activity).apply {
            text = "Добавить меру"
            setOnClickListener {
                showAddMeasureDialog(p)
            }
        }

        convContainer.addView(addButton)
    }

    private fun showAddMeasureDialog(p: Product) {
        val input = EditText(activity).apply {
            hint = "Например, половник"
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }

        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 8, 48, 0)
            addView(input)
        }

        MaterialAlertDialogBuilder(activity)
            .setTitle("Новая дополнительная мера")
            .setMessage(
                "Укажи название меры. Количество для неё задашь в списке."
            )
            .setView(container)
            .setPositiveButton("Добавить") { _, _ ->
                val measureName = input.text.toString().trim()

                if (measureName.isBlank()) {
                    toast("Введите название меры")
                    return@setPositiveButton
                }

                if (measureName.lowercase() in reservedMeasureNames) {
                    toast("Это название зарезервировано для основной или парной единицы")
                    return@setPositiveButton
                }

                activity.lifecycleScope.launch {
                    try {
                        Repo.getOrCreateConversion(measureName, p.id)
                        buildConvRows(p)
                    } catch (e: Exception) {
                        toast(
                            e.message ?: "Не удалось добавить меру"
                        )
                    }
                }
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun parseNumber(value: String): Double? {
        return value.trim()
            .replace(',', '.')
            .toDoubleOrNull()
            ?.takeIf { it.isFinite() }
    }

    private fun save(dialog: Dialog) {
        val nameStr = name.text.toString().trim()

        if (nameStr.isBlank()) {
            toast("Введите название")
            return
        }

        val packAmount = parseNumber(amount.text.toString())
        if (packAmount == null || packAmount <= 0.0) {
            toast("Количество в упаковке должно быть больше нуля")
            return
        }

        val packPrice = parseNumber(price.text.toString())
        if (packPrice == null || packPrice < 0.0) {
            toast("Цена должна быть корректным неотрицательным числом")
            return
        }

        val refs = if (product != null) {
            collectRefs() ?: return
        } else {
            emptyMap()
        }

        activity.lifecycleScope.launch {
            try {
                if (product == null) {
                    val newId = Repo.saveProduct(
                        Product(
                            name = nameStr,
                            unit = selectedUnit,
                            packAmount = packAmount,
                            packPrice = packPrice
                        )
                    )

                    productId = newId

                    val loaded = Repo.getProductById(newId)
                        ?: throw IllegalStateException(
                            "Не удалось загрузить созданный продукт"
                        )

                    product = loaded
                    amountLayout.endIconMode = TextInputLayout.END_ICON_NONE
                    amountLayout.suffixText = loaded.unit.label

                    convTitle.visibility = View.VISIBLE
                    convContainer.visibility = View.VISIBLE

                    buildConvRows(loaded)
                    toast("Продукт создан. Теперь можно настроить дополнительные меры")
                } else {
                    val current = product!!

                    val updated = current.copy(
                        name = nameStr,
                        packAmount = packAmount,
                        packPrice = packPrice
                    )

                    Repo.updateProduct(updated)
                    Repo.saveProductRefs(updated.id, refs)

                    product = updated
                    toast("Сохранено")
                    dialog.dismiss()
                }
            } catch (e: Exception) {
                toast(e.message ?: "Не удалось сохранить продукт")
            }
        }
    }

    private fun collectRefs(): Map<Long, Double>? {
        val values = mutableMapOf<Long, Double>()

        for (row in convRows) {
            val text = row.input.text.toString().trim()

            // Пустое поле означает, что мера не настроена.
            if (text.isEmpty()) continue

            val value = parseNumber(text)

            if (value == null || value <= 0.0) {
                toast("Количество дополнительной меры должно быть больше нуля")
                row.input.requestFocus()
                return null
            }

            values[row.id] = value
        }

        return values
    }

    private fun formatNum(value: Double): String {
        return String.format(java.util.Locale.US, "%.2f", value)
            .removeSuffix(".00")
    }

    private fun toast(message: String) {
        Toast.makeText(
            activity,
            message,
            Toast.LENGTH_SHORT
        ).show()
    }
}
