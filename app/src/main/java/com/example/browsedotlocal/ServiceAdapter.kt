package com.example.browsedotlocal

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import android.widget.ImageView

// The Adapter takes the list of ServiceData and a lambda function to handle clicks
class ServiceAdapter(
    private val services: List<ServiceData>,
    private val clickListener: (String) -> Unit // The click listener accepts the resolved URL (String)
) : RecyclerView.Adapter<ServiceAdapter.ServiceViewHolder>() {

    // 1. ViewHolder: Holds the view references (like findViewById)
    inner class ServiceViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val iconImageView: ImageView = itemView.findViewById(R.id.service_favicon_image)
        val nameTextView: TextView = itemView.findViewById(R.id.service_name_text)
        val statusTextView: TextView = itemView.findViewById(R.id.service_status_text)
    }

    // 2. onCreateViewHolder: Inflates the list item XML layout
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ServiceViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.list_item_service, parent, false)
        return ServiceViewHolder(view)
    }

    // 3. onBindViewHolder: Populates the views with data and sets the click listener
    override fun onBindViewHolder(holder: ServiceViewHolder, position: Int) {
        val service = services[position]
        val context = holder.itemView.context

        // Populate TextViews with data
        holder.nameTextView.text = service.instanceName

        if (service.favicon != null) {
            holder.iconImageView.setImageBitmap(service.favicon)
        } else {
            // Use placeholder while waiting for resolve/download
            holder.iconImageView.setImageResource(R.drawable.ic_web_placeholder)
        }

        // Show status based on whether the service has been resolved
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

        // Set the click listener on the whole item view
        holder.itemView.setOnClickListener {
            if (service.isResolved && service.fullUrl.isNotEmpty()) {
                // When tapped, call the lambda function with the final URL
                clickListener(service.fullUrl)
            } else {
                // Optional: Show a message if the service isn't fully resolved yet
                // For a first app, you can skip showing a message or implement a simple Toast.
            }
        }
    }

    // 4. getItemCount: Tells the RecyclerView how many items are in the list
    override fun getItemCount(): Int = services.size

    // Simple function to notify the RecyclerView when the underlying data changes
    fun updateServices(newServices: List<ServiceData>) {
        // Simple update: clear, add all, and notify. For advanced apps, use DiffUtil.
        (this.services as MutableList).clear()
        this.services.addAll(newServices)
        notifyDataSetChanged()
    }
}