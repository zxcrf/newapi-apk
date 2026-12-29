package com.newapi.admin.data

import com.newapi.admin.data.auth.AuthState
import com.newapi.admin.data.model.SelfUser

/*
 * A site can be reached under more than one address. What the device keeps per address belongs to the site, so it
 * follows the site when the address changes.
 */

/**
 * [from]'s entry also under [to]. Where [to] has an entry of its own, [merge] decides what remains; the entry that
 * moves is the one in use, so by default it wins.
 */
fun <T> Map<String, T>.withSiteCopied(from: String, to: String, merge: (moving: T, there: T) -> T = { moving, _ -> moving }): Map<String, T> {
    val moving = this[from] ?: return this
    if (from == to) return this
    val there = this[to]
    return this + (to to if (there == null) moving else merge(moving, there))
}

/** Addresses the site was reached under, newest first. A list without [from] belongs to another site and starts over. */
fun addressesAfterMove(known: List<String>, from: String, to: String): List<String> =
    (listOf(to, from) + if (from in known) known else emptyList()).filter { it.isNotBlank() }.distinct().take(MAX_ADDRESSES)

/** The other addresses of the site reached under [current]. */
fun otherAddresses(known: List<String>, current: String): List<String> =
    if (current in known) known.filter { it.isNotBlank() && it != current } else emptyList()

/** Whether [other], as another address reports it, is the account signed in here. Ids repeat across sites, so the name counts too. */
fun sameAccount(signedIn: AuthState, other: SelfUser): Boolean {
    val user = signedIn.user ?: return signedIn.username.isNotBlank() && signedIn.username == other.username
    return user.id == other.id && user.username == other.username
}

private const val MAX_ADDRESSES = 6
