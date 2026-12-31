package com.chamansahu.kuberlekh.core.ios

import com.chamansahu.kuberlekh.core.app.UiCore
import com.chamansahu.kuberlekh.core.split.SplitSync
import platform.Foundation.NSData

/** Split sync for the iPhone app: pairing and the update file as NSData (Swift's Data), same as Android. */
object IosSplit {
    /** The pairing code to show ("" if the person is gone). */
    fun pairCode(ui: UiCore, personId: String, crypto: NativeBackupCrypto): String = ui.split.pairCode(personId, Adapter(crypto))

    /** "" when paired, else the problem to show. */
    fun enterPairCode(ui: UiCore, personId: String, code: String, crypto: NativeBackupCrypto): String =
        ui.split.enterPairCode(personId, code, Adapter(crypto))

    /** The encrypted update for this friend (empty if not paired). */
    fun exportFile(ui: UiCore, personId: String, nowMillis: Long, crypto: NativeBackupCrypto): NSData =
        ui.split.exportFile(personId, Adapter(crypto), nowMillis).toNSData()

    /** "" when imported (the notice says what changed), else the problem. */
    fun importFile(ui: UiCore, file: NSData, nowMillis: Long, crypto: NativeBackupCrypto): String {
        if (file.length.toLong() > SplitSync.MAX_BYTES) return "This file is too large to be a KuberLekh update."
        return ui.split.importFile(file.toByteArray(), Adapter(crypto), nowMillis)
    }
}
