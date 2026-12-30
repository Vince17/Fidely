package com.vincentb.fidely.ui

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import com.vincentb.fidely.R
import com.vincentb.fidely.data.BalanceUnit
import com.vincentb.fidely.data.TemporaryType

/** Textes d'une carte qui réunit plusieurs codes : des billets, ou des chèques quand chacun vaut un montant. */
enum class TicketWords(
    @StringRes val defaultName: Int,
    @StringRes val position: Int,
    @StringRes val previous: Int,
    @StringRes val next: Int,
    @StringRes val used: Int,
    @StringRes val title: Int,
    @StringRes val add: Int,
    @StringRes val scanTitle: Int,
    @StringRes val added: Int,
    @StringRes val known: Int,
    @StringRes val label: Int,
    @StringRes val groupHint: Int,
    @StringRes val groupNone: Int,
    @StringRes val expiryAll: Int,
    @StringRes val expiryMixed: Int,
    @StringRes val deleteMessage: Int,
    @StringRes val groupMessage: Int,
    @PluralsRes val count: Int,
    @PluralsRes val left: Int,
    @PluralsRes val sameStoreMessage: Int
) {
    TICKET(
        defaultName = R.string.ticket_default_name,
        position = R.string.ticket_position,
        previous = R.string.ticket_previous,
        next = R.string.ticket_next,
        used = R.string.ticket_used,
        title = R.string.tickets_title,
        add = R.string.add_tickets,
        scanTitle = R.string.scan_tickets_title,
        added = R.string.ticket_added,
        known = R.string.ticket_known,
        label = R.string.ticket_label,
        groupHint = R.string.group_hint,
        groupNone = R.string.group_none,
        expiryAll = R.string.expiry_all_label,
        expiryMixed = R.string.expiry_mixed,
        deleteMessage = R.string.delete_message_tickets,
        groupMessage = R.string.group_message,
        count = R.plurals.count_tickets,
        left = R.plurals.tickets_left,
        sameStoreMessage = R.plurals.same_store_message
    ),
    VOUCHER(
        defaultName = R.string.voucher_default_name,
        position = R.string.voucher_position,
        previous = R.string.voucher_previous,
        next = R.string.voucher_next,
        used = R.string.voucher_used,
        title = R.string.vouchers_title,
        add = R.string.add_vouchers,
        scanTitle = R.string.scan_vouchers_title,
        added = R.string.voucher_added,
        known = R.string.voucher_known,
        label = R.string.voucher_label,
        groupHint = R.string.voucher_group_hint,
        groupNone = R.string.voucher_group_none,
        expiryAll = R.string.voucher_expiry_all_label,
        expiryMixed = R.string.voucher_expiry_mixed,
        deleteMessage = R.string.delete_message_vouchers,
        groupMessage = R.string.voucher_group_message,
        count = R.plurals.count_vouchers,
        left = R.plurals.vouchers_left,
        sameStoreMessage = R.plurals.same_store_message_vouchers
    )
}

val TemporaryType?.ticketWords: TicketWords
    get() = if (this?.unit == BalanceUnit.AMOUNT) TicketWords.VOUCHER else TicketWords.TICKET
