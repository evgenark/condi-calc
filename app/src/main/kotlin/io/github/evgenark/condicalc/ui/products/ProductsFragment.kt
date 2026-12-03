package io.github.evgenark.condicalc.ui.products

import android.os.Bundle
import android.view.Menu
import android.view.MenuInflater
import android.view.View
import android.widget.TextView
import androidx.appcompat.widget.SearchView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.github.evgenark.condicalc.R
import io.github.evgenark.condicalc.data.Product
import io.github.evgenark.condicalc.data.Repo
import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.launch

class ProductsFragment : Fragment(R.layout.fragment_products) {

    private var adapter: ProductAdapter? = null
    private var productList: RecyclerView? = null
    private var statusView: TextView? = null

    private val products: MutableList<Product> = mutableListOf()
    private val filteredProducts: MutableList<Product> = mutableListOf()

    private var searchQuery: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setHasOptionsMenu(true)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val list = view.findViewById<RecyclerView>(R.id.productList)

        productList = list
        statusView = view.findViewById(R.id.productStatus)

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

        view.findViewById<View>(R.id.addProductBtn).setOnClickListener {
            ProductEditDialog(requireActivity()).apply {
                onSaved = { loadProducts() }
            }.show(-1L)
        }
    }

    override fun onCreateOptionsMenu(
        menu: Menu,
        inflater: MenuInflater
    ) {
        super.onCreateOptionsMenu(menu, inflater)

        inflater.inflate(R.menu.products_menu, menu)

        val searchItem = menu.findItem(R.id.action_search_products)
        val searchView = searchItem.actionView as SearchView

        searchView.queryHint = "Поиск продуктов"
        searchView.isSubmitButtonEnabled = false

        searchView.setOnQueryTextListener(
            object : SearchView.OnQueryTextListener {

                override fun onQueryTextSubmit(query: String?): Boolean {
                    return true
                }

                override fun onQueryTextChange(newText: String?): Boolean {
                    searchQuery = newText.orEmpty()
                    applyFilter()
                    return true
                }
            }
        )

        searchItem.setOnActionExpandListener(
            object : android.view.MenuItem.OnActionExpandListener {

                override fun onMenuItemActionExpand(
                    item: android.view.MenuItem
                ): Boolean {
                    return true
                }

                override fun onMenuItemActionCollapse(
                    item: android.view.MenuItem
                ): Boolean {
                    searchView.setQuery("", false)
                    searchQuery = ""
                    applyFilter()
                    return true
                }
            }
        )
    }

    private fun showStatus(message: String) {
        productList?.visibility = View.GONE
        statusView?.text = message
        statusView?.visibility = View.VISIBLE
    }

    private fun hideStatus() {
        statusView?.visibility = View.GONE
        productList?.visibility = View.VISIBLE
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

        when {
            filteredProducts.isNotEmpty() -> hideStatus()

            products.isEmpty() -> showStatus(
                "Пока нет продуктов\n\nНажми +, чтобы добавить первый"
            )

            else -> showStatus(
                "Ничего не найдено\n\nПопробуй изменить запрос"
            )
        }
    }

    private fun confirmDelete(p: Product) {
        lifecycleScope.launch {
            val used = Repo.isProductUsed(p.id)

            if (used) {
                com.google.android.material.dialog.MaterialAlertDialogBuilder(
                    requireContext()
                )
                    .setTitle("Удалить «${p.name}»?")
                    .setMessage(
                        "Этот продукт участвует в рецептах. " +
                            "Сначала уберите его из рецептов — " +
                            "после этого продукт можно будет удалить."
                    )
                    .setPositiveButton("Понятно", null)
                    .show()
            } else {
                com.google.android.material.dialog.MaterialAlertDialogBuilder(
                    requireContext()
                )
                    .setTitle("Удалить «${p.name}»?")
                    .setMessage(
                        "Привязки мер этого продукта тоже удалятся."
                    )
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
            showStatus("Загрузка продуктов…")

            try {
                val fresh = Repo.getAllProducts()

                val collator = Collator.getInstance(Locale("ru", "RU")).apply {
                    strength = Collator.PRIMARY
                }

                products.clear()
                products.addAll(fresh.sortedWith { a, b ->
                    collator.compare(a.name, b.name)
                })

                applyFilter()

            } catch (e: Exception) {
                products.clear()
                filteredProducts.clear()
                adapter?.notifyDataSetChanged()

                showStatus("Не удалось загрузить продукты")
            }
        }
    }

    override fun onDestroyView() {
        productList = null
        statusView = null
        adapter = null
        super.onDestroyView()
    }
}
