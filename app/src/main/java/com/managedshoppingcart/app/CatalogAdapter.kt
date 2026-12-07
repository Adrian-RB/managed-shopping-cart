package com.managedshoppingcart.app

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

internal class CatalogAdapter(private val activity: Activity, private val images: CatalogImages) : BaseAdapter() {
    private var products = emptyList<ProductRow>()
    private var online = false
    fun submit(snapshot: CatalogSnapshot, fresh: Boolean) {
        products = snapshot.products
        online = fresh
        notifyDataSetChanged()
    }
    override fun getCount() = products.size
    override fun getItem(position: Int) = products[position]
    override fun getItemId(position: Int) = position.toLong()
    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val item = getItem(position)
        val row = (convertView as? LinearLayout) ?: LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(activity.dp(12),activity.dp(12),activity.dp(12),activity.dp(16))
            addView(ImageView(activity).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(-1,activity.dp(200)))
            addView(TextView(activity).apply { textSize = 26f })
            addView(TextView(activity).apply { textSize = 24f })
        }
        images.bind(row.getChildAt(0) as ImageView,item.image,online)
        (row.getChildAt(1) as TextView).text = item.name
        (row.getChildAt(2) as TextView).text = activity.getString(R.string.catalog_quantity,item.quantity)
        return row
    }
}
