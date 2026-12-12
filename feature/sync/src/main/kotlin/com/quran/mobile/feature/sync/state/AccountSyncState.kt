package com.quran.mobile.feature.sync.state

import com.quran.shared.pipeline.SyncRun
import kotlinx.collections.immutable.ImmutableList

internal sealed interface AccountSyncState {
  // Preserve an incoming Review across repeated recreations until we can check the login.
  val reviewSession: Int?

  data class WaitingForSession(override val reviewSession: Int?) : AccountSyncState

  data object SessionEnded : AccountSyncState {
    override val reviewSession: Int? = null
  }

  data class SignedIn(
    val session: Int,
    val profile: AccountProfile,
    val activity: SyncActivityState,
    val heldRows: ImmutableList<HeldItemRowState>,
    val reviewingSignOut: Boolean,
    val recentRuns: ImmutableList<SyncRun>,
    val signOutWarning: SignOutWarning?,
    val isSigningOut: Boolean,
    val signOutError: String?,
    val eventSink: (AccountSyncEvent) -> Unit
  ) : AccountSyncState {
    override val reviewSession: Int? get() = session.takeIf { reviewingSignOut }
    val blockingItemCount: Int get() = heldRows.size

    // Fall back to the warning only until the first live snapshot, which may already be empty.
    val hasHeldItemsToReview: Boolean
      get() = if (activity.hasHeldSnapshot) {
        activity.blockingItems.isNotEmpty()
      } else {
        signOutWarning is SignOutWarning.Unsynced && signOutWarning.toFix > 0
      }
  }
}

internal sealed interface AccountSyncEvent {
  data object SyncNow : AccountSyncEvent

  data object RequestSignOut : AccountSyncEvent

  data object DismissSignOutConfirmation : AccountSyncEvent

  data object ReviewUnsyncedItems : AccountSyncEvent

  data object ConfirmSignOut : AccountSyncEvent

  data object DismissSignOutError : AccountSyncEvent
}
