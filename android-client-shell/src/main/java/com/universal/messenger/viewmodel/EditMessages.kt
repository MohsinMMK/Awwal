package com.universal.messenger.viewmodel

import android.content.Context
import com.universal.messenger.R

/**
 * T3-F2 user-visible copy produced inside the ViewModel (which has no Context) for the edit,
 * rewind and regenerate flows. Production resolves `res/values/strings.xml` through
 * [AndroidEditMessages]; [English] mirrors the same resources for JVM unit tests and previews
 * (same pattern as [ConnectionMessages]).
 */
interface EditMessages {
    /** Edit was requested for a message that is not the current last user turn. */
    fun onlyLastMessageEditable(): String

    /** A local undelivered edit found the stored row changed before it could be rewritten. */
    fun undeliveredMessageChanged(): String

    /** Regenerate was requested while the last turn cannot be rewound. */
    fun onlyLatestReplyRegenerable(): String

    /** The latest turn is no longer the one the regenerate confirmation asked about. */
    fun regenerateTurnChanged(): String

    /** A run, cancellation or another rewind is still in progress. */
    fun finishRunBeforeEditing(): String

    /** The agent does not offer rewind (capability missing or the route answered 501). */
    fun rewindUnsupported(): String

    /** The edited row disappeared or no longer belongs to this conversation. */
    fun messageNoLongerEditable(): String

    /** The row has no Hermes message id yet, even after one history sync. */
    fun messageStillSyncing(): String

    /** Hermes answered `409 SESSION_BUSY`. */
    fun hermesBusy(): String

    /** Hermes answered `409 TRANSCRIPT_DIVERGED` / `NOTHING_TO_UNDO`. */
    fun conversationChangedElsewhere(): String

    /** The rewind route was unreachable or answered 5xx; nothing changed. */
    fun hermesUnreachable(): String

    /** Hermes removed the last exchange, but the follow-up send was refused (gate, cooldown, busy). */
    fun rewoundButNotSent(): String

    /** A `prefill` command result (typed `/undo`) arrived without its own text. */
    fun undoPrefillFallback(): String

    object English : EditMessages {
        override fun onlyLastMessageEditable() = "Only your last message can be edited."
        override fun undeliveredMessageChanged() = "This message changed. Review it before sending."
        override fun onlyLatestReplyRegenerable() = "Only the latest Hermes reply can be regenerated."
        override fun regenerateTurnChanged() =
            "The conversation changed. Review the latest reply before regenerating."
        override fun finishRunBeforeEditing() = "Finish or stop the current run before changing the conversation."
        override fun rewindUnsupported() = "This agent can't replace messages. Send it as a new message instead."
        override fun messageNoLongerEditable() = "This message can no longer be edited."
        override fun messageStillSyncing() = "This message is still syncing with Hermes. Try again in a moment."
        override fun hermesBusy() = "Hermes is still working on a reply. Stop it or wait, then try again."
        override fun conversationChangedElsewhere() =
            "This conversation changed on another device. Review the latest messages."
        override fun hermesUnreachable() = "Couldn't reach Hermes. Nothing was changed."
        override fun rewoundButNotSent() =
            "Hermes removed your last message. Your text is in the composer. Send it when ready."
        override fun undoPrefillFallback() = "Hermes moved your last message back to the composer."
    }
}

class AndroidEditMessages(context: Context) : EditMessages {
    private val resources = context.applicationContext.resources

    override fun onlyLastMessageEditable(): String = resources.getString(R.string.edit_error_only_last_message)
    override fun undeliveredMessageChanged(): String = resources.getString(R.string.edit_error_message_changed)
    override fun onlyLatestReplyRegenerable(): String = resources.getString(R.string.regenerate_error_only_latest)
    override fun regenerateTurnChanged(): String = resources.getString(R.string.regenerate_error_turn_changed)
    override fun finishRunBeforeEditing(): String = resources.getString(R.string.edit_error_run_in_progress)
    override fun rewindUnsupported(): String = resources.getString(R.string.edit_error_rewind_unsupported)
    override fun messageNoLongerEditable(): String = resources.getString(R.string.edit_error_no_longer_editable)
    override fun messageStillSyncing(): String = resources.getString(R.string.edit_error_still_syncing)
    override fun hermesBusy(): String = resources.getString(R.string.edit_error_hermes_busy)
    override fun conversationChangedElsewhere(): String =
        resources.getString(R.string.edit_error_conversation_changed)
    override fun hermesUnreachable(): String = resources.getString(R.string.edit_error_hermes_unreachable)
    override fun rewoundButNotSent(): String = resources.getString(R.string.edit_rewound_not_sent)
    override fun undoPrefillFallback(): String = resources.getString(R.string.undo_prefill_fallback)
}
