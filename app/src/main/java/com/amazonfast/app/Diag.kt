package com.amazonfast.app

import android.content.Context

/** Notes about single steps, for developers. This version throws them away: nothing is written down and nothing is sent. */
@Suppress("UNUSED_PARAMETER")
object Diag {
    fun start(ctx: Context) = Unit
    fun note(line: String) = Unit
}
