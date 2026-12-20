package com.example.kalorihesaplaycs

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.kalorihesaplaycs.databinding.ItemHistoryMealBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class HistoryMealAdapter(
    private val scope: CoroutineScope,
    private val onPhotoClick: (Meal) -> Unit
) : ListAdapter<Meal, HistoryMealAdapter.HistoryViewHolder>(MealDiffCallback) {

    inner class HistoryViewHolder(val binding: ItemHistoryMealBinding) :
        RecyclerView.ViewHolder(binding.root) {
        var boundMealId: String? = null
        var loadJob: Job? = null
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): HistoryViewHolder {
        val binding = ItemHistoryMealBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return HistoryViewHolder(binding)
    }

    override fun onBindViewHolder(holder: HistoryViewHolder, position: Int) {
        val meal = getItem(position)
        holder.loadJob?.cancel()
        holder.loadJob = null
        holder.boundMealId = meal.id

        holder.binding.tvMealName.text = meal.name
        holder.binding.tvMealType.text = meal.mealType
        holder.binding.tvMealCalories.text = "${meal.calories} kcal"

        if (!meal.hasPhoto) {
            hidePhoto(holder)
            return
        }

        holder.binding.cardPhotoThumb.visibility = View.VISIBLE
        holder.binding.tvPhotoHint.visibility = View.VISIBLE
        holder.binding.cardPhotoThumb.setOnClickListener {
            onPhotoClick(meal)
        }

        val cached = MealPhotoHelper.getCachedThumbnail(meal.id)
        if (cached != null) {
            holder.binding.ivMealPhoto.setImageBitmap(cached)
            return
        }

        holder.binding.ivMealPhoto.setImageDrawable(null)
        val appContext = holder.itemView.context.applicationContext
        holder.loadJob = scope.launch {
            val bitmap = MealPhotoHelper.loadThumbnail(appContext, meal, maxSizePx = 256)
            if (holder.boundMealId != meal.id) return@launch
            if (bitmap != null) {
                holder.binding.ivMealPhoto.setImageBitmap(bitmap)
            } else {
                hidePhoto(holder)
            }
        }
    }

    override fun onViewRecycled(holder: HistoryViewHolder) {
        super.onViewRecycled(holder)
        holder.loadJob?.cancel()
        holder.loadJob = null
        holder.boundMealId = null
        holder.binding.ivMealPhoto.setImageDrawable(null)
    }

    private fun hidePhoto(holder: HistoryViewHolder) {
        holder.binding.cardPhotoThumb.visibility = View.GONE
        holder.binding.tvPhotoHint.visibility = View.GONE
        holder.binding.ivMealPhoto.setImageDrawable(null)
        holder.binding.cardPhotoThumb.setOnClickListener(null)
    }

    fun updateList(newMeals: List<Meal>) {
        submitList(newMeals)
    }

    private object MealDiffCallback : DiffUtil.ItemCallback<Meal>() {
        override fun areItemsTheSame(oldItem: Meal, newItem: Meal): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: Meal, newItem: Meal): Boolean =
            oldItem == newItem
    }
}
