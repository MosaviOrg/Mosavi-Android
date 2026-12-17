package io.mosavi.android.contact.adapter.binder

import com.drake.brv.BindingAdapter

/**
 * Binding unit for a single row type: gathers a model's `addType` / `onBind` / `onClick` in one place.
 *
 * Goal: compose different Adapters by "row type" (e.g. share list vs contact list) instead of spreading every mode
 * across one god-adapter with `when(model)`. Each binder is self-contained and reusable by any Adapter.
 */
interface ContactItemBinder {

    /** Registers `addType`. Called inside `setup{}`; [adapter] is the current [BindingAdapter]. */
    fun register(adapter: BindingAdapter)

    /** Whether this binder renders/handles the given [model]. */
    fun handles(model: Any): Boolean

    /** Renders one row. [holder] is BRV's `BindingViewHolder`. */
    fun onBind(holder: BindingAdapter.BindingViewHolder, model: Any)

    /** View IDs to listen for clicks on; none by default. */
    val clickIds: IntArray get() = intArrayOf()

    /**
     * Handles a click; returns true if consumed.
     *
     * @param adapter used for list-level operations such as `notifyItemChanged`.
     * @param holder the clicked ViewHolder (for `modelPosition` / binding).
     * @param viewId the view ID that triggered the click.
     */
    fun onClick(
        adapter: BindingAdapter,
        holder: BindingAdapter.BindingViewHolder,
        viewId: Int,
        model: Any,
    ): Boolean = false
}
