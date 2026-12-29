package com.armanmaurya.internetradio.domain.sync.model

/** Where one library station stands with the account, while sync is on. */
enum class StationSyncStatus {
    /** The account has it exactly as this device does. */
    SYNCED,

    /** Added or changed here and not sent yet, or not answered yet. */
    WAITING,

    /** Changed here and on the account; the user has to choose. */
    CONFLICT,

    /** Refused because the account holds as many stations as it can. */
    ACCOUNT_FULL,

    /** Refused by the server as invalid. */
    REFUSED,

    /** Its ID is from an older version of the app, which the server can't take. */
    OLD_ID
}
