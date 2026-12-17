package io.mosavi.android.base.manager

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Shares selection state for a "channel member edit session" across pages.
 *
 * ChannelMemberEditActivity and ChannelMemberSearchActivity in its embedded mode share a single
 * `selectedItems` through this manager; a toggle on either page syncs to the other.
 *
 * Selected items are stored as [SelectedMember] (pubkey + avatar), so the selected-avatar bar at the bottom renders correctly even when
 * the current page has no data for that member (e.g. a member found on the Search page still shows after returning to Edit, even if Edit never loaded that pubkey).
 *
 * Lifecycle:
 * - The Edit entry calls [begin] to start a new session (resetting any leftover state);
 * - Either Edit or Search calls [toggle] / [setSelected] to sync selection;
 * - [end] clears it after a successful submit or when Edit exits, so the next entry has no stale data.
 *
 * Not persisted: state is lost when the process is killed, and re-entering starts a fresh session.
 */
object ChannelMemberSelectionManager {

    data class SelectedMember(
        val pubkey: String,
        val name: String,
        val avatar: String?,
    )

    data class Session(
        val channelId: String,
        val action: String,
        val selectedItems: Map<String, SelectedMember>,
        /**
         * Set of pubkeys preselected by the system (locked).
         *
         * Purpose: some actions need "members who already have this role" checked by default and non-editable (e.g. existing admins in ADD_ADMIN mode).
         * On submit, the caller should take `selectedItems.keys - preselectedPubkeys`
         * as the actual "newly selected by the user" set. The UI uses this field to decide which items render as disabled.
         */
        val preselectedPubkeys: Set<String> = emptySet(),
        /**
         * Single-select mode (e.g. picking the recipient for TRANSFER_OWNER): selecting a new item via [toggle] / [setSelected] replaces the existing one,
         * so at most one is selected at any time. Defaults to false (multi-select, e.g. removing members / adding admins).
         */
        val singleSelect: Boolean = false,
        /**
         * Upper limit on "total selected" in multi-select mode (including preselected items, i.e. the size of [selectedItems]); null means unlimited.
         *
         * Purpose: in ADD_ADMIN mode, "existing admins (preselected) + newly selected" must not exceed `channelAdminMaxCount`.
         * Since preselected items are counted in [selectedItems], this limit is equivalent to `selectedItems.size <= maxSelectable`.
         * Only restricts "new selections"; doesn't affect unselecting or loading existing items via [markPreselected] (even if already at / over the limit).
         */
        val maxSelectable: Int? = null,
        /**
         * Upper limit on "newly selected" in multi-select mode (**excluding preselected items**, i.e. the size of `selectedItems.keys - preselectedPubkeys`);
         * null means unlimited.
         *
         * Purpose: for a single batch operation (remove members / block / unblock / add admins), the user's new selections must not exceed
         * `channelSelectMemberMaxCount`. Independent of [maxSelectable] (total count); reaching either limit blocks new selections.
         */
        val maxNewSelectable: Int? = null,
    ) {
        val pubkeys: List<String>
            get() = selectedItems.keys.toList()

        val displays: List<SelectedMember>
            get() = selectedItems.values.toList()
    }

    private val _session = MutableStateFlow<Session?>(null)
    val session: StateFlow<Session?> = _session.asStateFlow()

    /**
     * Starts a new selection session; resets selected items. Repeated calls with the same channelId/action also clear the selection.
     *
     * @param maxSelectable upper limit on total selected in multi-select mode (including preselected), null for unlimited. See [Session.maxSelectable].
     * @param maxNewSelectable upper limit on new selections in multi-select mode (excluding preselected), null for unlimited. See [Session.maxNewSelectable].
     */
    fun begin(
        channelId: String,
        action: String,
        singleSelect: Boolean = false,
        maxSelectable: Int? = null,
        maxNewSelectable: Int? = null,
    ) {
        _session.value = Session(
            channelId, action, emptyMap(),
            singleSelect = singleSelect,
            maxSelectable = maxSelectable,
            maxNewSelectable = maxNewSelectable,
        )
    }

    /** Ends the current session and clears state. Called when the Edit Activity finishes or after a successful submit. */
    fun end() {
        _session.value = null
    }

    /**
     * Whether the current session has hit the "new selection" limit: returns `true` when either the total limit [Session.maxSelectable] (including preselected) or
     * the new-selection limit [Session.maxNewSelectable] (excluding preselected) is reached; callers use this to block new selections.
     */
    private fun isAtSelectionLimit(cur: Session): Boolean {
        if (cur.maxSelectable != null && cur.selectedItems.size >= cur.maxSelectable) {
            return true
        }
        if (cur.maxNewSelectable != null &&
            (cur.selectedItems.keys - cur.preselectedPubkeys).size >= cur.maxNewSelectable
        ) {
            return true
        }
        return false
    }

    /**
     * Toggles selection state.
     *
     * Contract: **the caller must ensure [item.pubkey] isn't in [Session.preselectedPubkeys]**. Preselected items are locked by the system and
     * should render as disabled / not respond to clicks in the UI (see ChannelMemberItem.enabled); toggling a preselected item by mistake
     * desyncs selectedItems and preselectedPubkeys (still marked as locked but no longer selected),
     * which breaks both the disabled rendering and the submit logic "new selection = selected - preselected".
     *
     * @return whether this operation was applied. Returns `false` without changing state only when a new selection would exceed [Session.maxSelectable];
     *   unselecting, single-select replacement and new selections under the limit all return `true`. Callers can show a "limit reached" hint on `false`.
     */
    fun toggle(item: SelectedMember): Boolean {
        val cur = _session.value ?: return false
        val isAdding = item.pubkey !in cur.selectedItems
        if (isAdding && !cur.singleSelect && isAtSelectionLimit(cur)) {
            return false
        }
        val next = when {
            item.pubkey in cur.selectedItems -> cur.selectedItems - item.pubkey
            cur.singleSelect -> mapOf(item.pubkey to item) // Single-select: replace with only this item
            else -> cur.selectedItems + (item.pubkey to item)
        }
        _session.value = cur.copy(selectedItems = next)
        return true
    }

    /**
     * Sets a member's selection state directly.
     *
     * Same contract as [toggle]: **preselected items shouldn't be unselected via this method**. System-preselected + locked members should only
     * enter the session via [markPreselected] and be cleared all at once via [end]; don't call setSelected(item, false) on them in between.
     *
     * @return whether the item is in (or has switched to) the target state. Returns `false` without changing state only when a `selected = true` addition would exceed
     *   [Session.maxSelectable]; everything else (already in target state, unselect, single-select replacement, addition under the limit) returns `true`.
     */
    fun setSelected(item: SelectedMember, selected: Boolean): Boolean {
        val cur = _session.value ?: return false
        val contains = item.pubkey in cur.selectedItems
        if (contains == selected) return true
        if (selected && !cur.singleSelect && isAtSelectionLimit(cur)) {
            return false
        }
        val next = when {
            !selected -> cur.selectedItems - item.pubkey
            cur.singleSelect -> mapOf(item.pubkey to item) // Single-select: replace with only this item
            else -> cur.selectedItems + (item.pubkey to item)
        }
        _session.value = cur.copy(selectedItems = next)
        return true
    }

    fun isSelected(pubkey: String): Boolean =
        _session.value?.selectedItems?.containsKey(pubkey) == true

    /**
     * Marks a batch of members as "preselected + locked".
     *
     * Idempotent: pubkeys already in [Session.preselectedPubkeys] are skipped.
     * Effect:
     * - New preselected items are added to [Session.selectedItems] (shown as selected);
     * - and to [Session.preselectedPubkeys] (the UI renders them as disabled).
     *
     * **Important contract**: members marked as preselected **must not** have their selection changed via [toggle] / [setSelected].
     * The UI must make preselected items non-clickable (e.g. `ChannelMemberItem(enabled = pubkey !in preselectedPubkeys)`),
     * otherwise selectedItems and preselectedPubkeys get out of sync, breaking the submit semantics "new selection = selected - preselected".
     * Preselected items can only be cleared by resetting the whole session via [end].
     */
    fun markPreselected(items: List<SelectedMember>) {
        val cur = _session.value ?: return
        val newOnes = items.filter { it.pubkey !in cur.preselectedPubkeys }
        if (newOnes.isEmpty()) return
        val nextSelected = cur.selectedItems + newOnes.associateBy { it.pubkey }
        val nextPreselected = cur.preselectedPubkeys + newOnes.map { it.pubkey }
        _session.value = cur.copy(
            selectedItems = nextSelected,
            preselectedPubkeys = nextPreselected,
        )
    }
}
