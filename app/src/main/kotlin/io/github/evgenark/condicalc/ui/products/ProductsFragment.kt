package io.github.evgenark.condicalc.ui.products

import android.os.Bundle
import android.view.View
import android.widget.EditText
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.github.evgenark.condicalc.R
import io.github.evgenark.condicalc.data.Product
import io.github.evgenark.condicalc.data.Repo
import kotlinx.coroutines.launch
import java.text.Collator
import java.util.Locale

class ProductsFragment : Fragment(R.layout.fragment_products) {

    private var adapter: ProductAdapter? = null
    private val products: MutableList<Product> = mutableListOf()
    private val filteredProducts: MutableList<Product> = mutableListOf()

    private var searchQuery: String = ""

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val list = view.findViewById<RecyclerView>(R.id.productList)
        val searchInput = view.findViewById<EditText>(R.id.productSearchInput)

        adapter = ProductAdapter(
            filteredProducts,
            onEdit = { id ->
                ProductEditDialog(requireActivity()).apply {
                    onSaved = { loadProducts() }
                }.show(id)
            },
            onDelete = { p -> confirmDelete(p) }
        )

        list.layoutManager = LinearLayoutManager(requireContext())
        list.adapter = adapter

        searchInput.setText(searchQuery)
        searchInput.doAfterTextChanged { text ->
            searchQuery = text?.toString().orEmpty()
            applyFilter()
        }

        view.findViewById<View>(R.id.addProductBtn).setOnClickListener {
            ProductEditDialog(requireActivity()).apply {
                onSaved = { loadProducts() }
            }.show(-1L)
        }
    }

    private fun applyFilter() {
        val query = searchQuery.trim().lowercase(Locale.getDefault())

        filteredProducts.clear()

        if (query.isEmpty()) {
            filteredProducts.addAll(products)
        } else {
            filteredProducts.addAll(
                products.filter {
                    it.name.lowercase(Locale.getDefault()).contains(query)
                }
            )
        }

        adapter?.notifyDataSetChanged()
    }

    private fun confirmDelete(p: Product) {
        lifecycleScope.launch {
            val used = Repo.isProductUsed(p.id)
            if (used) {
                com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Удалить «${p.name}»?")
                    .setMessage("Этот продукт участвует в рецептах. Сначала уберите его из рецептов — после этого продукт можно будет удалить.")
                    .setPositiveButton("Понятно", null)
                    .show()
            } else {
                com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Удалить «${p.name}»?")
                    .setMessage("Привязки мер этого продукта тоже удалятся.")
                    .setPositiveButton("Удалить") { _, _ ->
                        lifecycleScope.launch {
                            Repo.deleteProduct(p.id)
                            loadProducts()
                        }
                    }
                    .setNegativeButton("Отмена", null)
                    .show()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        loadProducts()
    }

    private fun loadProducts() {
        lifecycleScope.launch {
            val fresh = try {
                Repo.getAllProducts()
            } catch (e: Exception) {
                emptyList<Product>()
            }
            products.clear()

            val collator = Collator.getInstance(Locale("ru", "RU")).apply {
                strength = Collator.PRIMARY
            }

            products.addAll(fresh.sortedWith { a, b ->
                collator.compare(a.name, b.name)
            })

            applyFilter()
        }
    }
}
