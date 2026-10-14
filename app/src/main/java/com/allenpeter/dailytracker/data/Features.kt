package com.allenpeter.dailytracker.data

/** Switches for features that need a Google Play review before they can ship. */
object Features {
    /**
     * Reading bank SMS automatically needs READ_SMS / RECEIVE_SMS, which Google Play allows only
     * after an "SMS-based money management" declaration is approved. Off for the first release:
     * bank SMS are added by pasting them into the assistant or Share → Add to Daysum, which need no
     * permission. To turn it on later: set this to true AND put the two SMS permissions and the
     * SmsReceiver back in AndroidManifest.xml (see PUBLISHING.md).
     */
    const val AUTO_SMS = false
}
