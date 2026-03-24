package com.versicode.browsedotlocal

import android.graphics.PorterDuff
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import android.widget.ImageView
import android.widget.Toast
import androidx.core.content.ContextCompat

class ServiceAdapter(
    private val services: List<ServiceData>,
    private val clickListener: (String) -> Unit,
    private val serviceActionListener: (ServiceData) -> Unit
) : RecyclerView.Adapter<ServiceAdapter.ServiceViewHolder>() {

    class ServiceViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val iconImageView: ImageView = itemView.findViewById(R.id.service_favicon_image)
        val nameTextView: TextView = itemView.findViewById(R.id.service_name_text)
        val statusTextView: TextView = itemView.findViewById(R.id.service_status_text)
        val favoriteIcon: ImageView = itemView.findViewById(R.id.add_shortcut_icon)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ServiceViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.list_item_service, parent, false)
        return ServiceViewHolder(view)
    }

    override fun onBindViewHolder(holder: ServiceViewHolder, position: Int) {
        val service = services[position]
        val context = holder.itemView.context

        holder.nameTextView.text = service.instanceName

        if (service.favicon != null) {
            holder.iconImageView.setImageBitmap(service.favicon)
        } else {
            holder.iconImageView.setImageResource(R.drawable.ic_web_placeholder)
        }

        if (service.isResolved) {
            holder.itemView.isClickable = true
            holder.itemView.alpha = 1.0f
        } else {
            holder.itemView.isClickable = false
            holder.itemView.alpha = 0.6f
        }

        if (service.isResolved) {
            val resolvedText = context.getString(
                R.string.status_resolved,
                service.ipAddress,
                service.port
            )
            holder.statusTextView.text = resolvedText
        } else {
            holder.statusTextView.text = context.getString(R.string.status_discovering)
        }

        holder.itemView.setOnClickListener {
            if (service.isResolved && service.fullUrl.isNotEmpty()) {
                clickListener(service.fullUrl)
            } else {
                val message = if (!service.isResolved) {
                    context.getString(R.string.service_not_resolved)
                } else {
                    context.getString(R.string.service_details_incomplete)
                }
                Toast.makeText(holder.itemView.context, message, Toast.LENGTH_SHORT).show()
            }
        }

        holder.favoriteIcon.setImageResource(R.drawable.ic_add_shortcut)

        val colorResId = if (service.isFavorite) {
            R.color.colorFavoriteActive
        } else {
            R.color.colorFavoriteInactive
        }

        val color = ContextCompat.getColor(holder.itemView.context, colorResId)

        holder.favoriteIcon.setColorFilter(color, PorterDuff.Mode.SRC_IN)

        holder.favoriteIcon.setOnClickListener {
            serviceActionListener(service)
        }
    }

    override fun getItemCount(): Int = services.size
}