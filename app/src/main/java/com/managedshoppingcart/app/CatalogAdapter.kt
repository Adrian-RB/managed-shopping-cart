package com.managedshoppingcart.app

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.content.res.ColorStateList
import android.graphics.Color
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

internal class CatalogAdapter(private val activity: Activity, private val images: CatalogImages, private val change: (ProductRow, Int) -> Unit) : BaseAdapter() {
    private var products = emptyList<ProductRow>()
    private var online = false
    private var editable = false
    fun submit(snapshot: CatalogSnapshot, fresh: Boolean, allowChanges: Boolean = fresh) {
        products = snapshot.products
        online = fresh
        editable = allowChanges
        notifyDataSetChanged()
    }
    override fun getCount() = products.size
    override fun getItem(position: Int) = products[position]
    override fun getItemId(position: Int) = position.toLong()
    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val item = getItem(position)
        val row = (convertView as? LinearLayout) ?: LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(activity.dp(6),activity.dp(8),activity.dp(6),activity.dp(10))
            addView(ImageView(activity).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(-1,activity.dp(200)))
            addView(TextView(activity).apply { textSize = 26f })
            addView(TextView(activity).apply { textSize = 18f })
            addView(TextView(activity).apply { textSize = 30f })
            fun action(label: Int, color: Int) = Button(activity).apply {
                text = activity.getString(label)
                textSize = 24f
                minHeight = activity.dp(120)
                minWidth = 0
                setPadding(activity.dp(4),activity.dp(8),activity.dp(4),activity.dp(8))
                isAllCaps = false
                setTextColor(Color.WHITE)
                backgroundTintList = ColorStateList(
                    arrayOf(intArrayOf(-android.R.attr.state_enabled),intArrayOf()),
                    intArrayOf(Color.DKGRAY,color))
            }
            addView(LinearLayout(activity).apply {
                orientation=LinearLayout.HORIZONTAL
                addView(action(R.string.add_quantity,Color.rgb(0,102,51)),LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=activity.dp(3) })
                addView(action(R.string.remove_quantity,Color.rgb(160,25,25)),LinearLayout.LayoutParams(0,-2,1f).apply { marginStart=activity.dp(3) })
            })
        }
        images.bind(row.getChildAt(0) as ImageView,item.image,online)
        (row.getChildAt(1) as TextView).text = item.name
        val detail = row.getChildAt(2) as TextView
        detail.text = listOf(item.category,item.delivery,item.frequency).filter { it.isNotBlank() }.joinToString(" • ")
        detail.visibility = if (detail.text.isEmpty()) View.GONE else View.VISIBLE
        (row.getChildAt(3) as TextView).text = activity.getString(R.string.catalog_quantity,item.quantity)
        val actions = row.getChildAt(4) as LinearLayout
        val add = actions.getChildAt(0) as Button
        val remove = actions.getChildAt(1) as Button
        add.isEnabled = editable && item.quantity < Int.MAX_VALUE
        remove.isEnabled = editable && item.quantity > 0
        add.contentDescription = activity.getString(R.string.add_product,item.name)
        remove.contentDescription = activity.getString(R.string.remove_product,item.name)
        add.setOnClickListener { change(item,1) }
        remove.setOnClickListener { change(item,-1) }
        return row
    }
}
