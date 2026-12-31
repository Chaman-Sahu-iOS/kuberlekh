package com.chamansahu.kuberlekh.core.ios

import com.chamansahu.kuberlekh.core.app.UiCore
import com.chamansahu.kuberlekh.core.split.SplitSync
import platform.Foundation.NSData

/** Split sync for the iPhone app: pairing and the update file as NSData (Swift's Data), same as Android. */
object IosSplit {
    /** A new pairing code to show (nothing kept until [enterPairCode]). */
    fun newPairCode(ui: UiCore, crypto: NativeBackupCrypto): String = ui.split.newPairCode(Adapter(crypto))

    /** Keeps a pairing code (shown here and scanned, or scanned/typed from the friend): "" or the problem. */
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
