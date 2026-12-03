package io.github.evgenark.condicalc.ui.products

import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.PopupMenu
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import io.github.evgenark.condicalc.R
import io.github.evgenark.condicalc.data.Product

class ProductAdapter(
    private val products: List<Product>,
    private val onEdit: (Long) -> Unit,
    private val onDelete: (Product) -> Unit,
) : RecyclerView.Adapter<ProductAdapter.VH>() {

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val name: TextView = v.findViewById(R.id.productName)
        val price: TextView = v.findViewById(R.id.productPrice)
        val menuButton: ImageButton =
            v.findViewById(R.id.productMenuButton)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = VH(
        LayoutInflater.from(parent.context)
            .inflate(R.layout.item_product, parent, false)
    )

    override fun getItemCount() = products.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val product = products[position]

        holder.name.text = product.name

        holder.price.text = "%.2f ₽/%s".format(
            product.pricePerStd,
            product.stdUnitLabel
        )

        // Нажатие на строку — редактирование.
        holder.itemView.setOnClickListener {
            onEdit(product.id)
        }

        // Три точки — меню действий.
        holder.menuButton.setOnClickListener { anchor ->
            val popup = PopupMenu(
                anchor.context,
                anchor,
                Gravity.END
            )

            popup.menu.add("Удалить").setOnMenuItemClickListener {
                onDelete(product)
                true
            }

            popup.show()
        }

        // Долгое нажатие не используется.
        holder.itemView.setOnLongClickListener(null)
    }
}
