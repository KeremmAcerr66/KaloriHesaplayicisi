package com.example.kalorihesaplaycs

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.kalorihesaplaycs.databinding.ItemMealBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class MealAdapter(
    private val scope: CoroutineScope,
    private val onDeleteClick: (Meal) -> Unit,
    private val onPhotoClick: (Meal) -> Unit
) : ListAdapter<Meal, MealAdapter.MealViewHolder>(MealDiffCallback) {

    inner class MealViewHolder(val binding: ItemMealBinding) :
        RecyclerView.ViewHolder(binding.root) {
        var boundMealId: String? = null
        var loadJob: Job? = null
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MealViewHolder {
        val binding = ItemMealBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return MealViewHolder(binding)
    }

    override fun onBindViewHolder(holder: MealViewHolder, position: Int) {
        val meal = getItem(position)
        holder.loadJob?.cancel()
        holder.loadJob = null
        holder.boundMealId = meal.id

        holder.binding.tvMealName.text = meal.name
        holder.binding.tvMealType.text = meal.mealType
        holder.binding.tvMealCalories.text = "${meal.calories} kcal"

        holder.binding.btnDeleteMeal.setOnClickListener {
            onDeleteClick(meal)
        }

        if (!meal.hasPhoto) {
            showDefaultIcon(holder, meal)
            return
        }

        val cached = MealPhotoHelper.getCachedThumbnail(meal.id)
        if (cached != null) {
            showPhoto(holder, meal, cached)
            return
        }

        showDefaultIcon(holder, meal)
        val appContext = holder.itemView.context.applicationContext
        holder.loadJob = scope.launch {
            val bitmap = MealPhotoHelper.loadThumbnail(appContext, meal, maxSizePx = 256)
            if (holder.boundMealId != meal.id) return@launch
            if (bitmap != null) {
                showPhoto(holder, meal, bitmap)
            } else {
                showDefaultIcon(holder, meal)
            }
        }
    }

    override fun onViewRecycled(holder: MealViewHolder) {
        super.onViewRecycled(holder)
        holder.loadJob?.cancel()
        holder.loadJob = null
        holder.boundMealId = null
        holder.binding.ivMealPhoto.setImageDrawable(null)
    }

    private fun showPhoto(holder: MealViewHolder, meal: Meal, bitmap: android.graphics.Bitmap) {
        holder.binding.ivMealDefaultIcon.visibility = View.GONE
        holder.binding.ivMealPhoto.visibility = View.VISIBLE
        holder.binding.ivMealPhoto.setImageBitmap(bitmap)
        holder.binding.tvMealType.text = "${meal.mealType} • Fotoğrafı gör"
        holder.binding.cardMealIcon.isClickable = true
        holder.binding.cardMealIcon.setOnClickListener {
            onPhotoClick(meal)
        }
    }

    private fun showDefaultIcon(holder: MealViewHolder, meal: Meal) {
        holder.binding.ivMealPhoto.visibility = View.GONE
        holder.binding.ivMealPhoto.setImageDrawable(null)
        holder.binding.ivMealDefaultIcon.visibility = View.VISIBLE
        holder.binding.tvMealType.text = meal.mealType
        holder.binding.cardMealIcon.setOnClickListener(null)
        holder.binding.cardMealIcon.isClickable = false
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
