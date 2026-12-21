package com.sensei.aiultimate

import android.webkit.JavascriptInterface

/** JavaScript interface exposed only to the local dashboard document. */
class SenseiDashboardNativeBridge(
    private val dispatchResult: (String, String) -> Unit
) {
    @JavascriptInterface
    fun commandRobot(command: String, payloadJson: String, requestId: String) {
        RobotCommandRouter.command(command, payloadJson) { result ->
            dispatchResult(requestId, result)
        }
    }

    @JavascriptInterface
    fun commandContent(messageJson: String, requestId: String) {
        RobotCommandRouter.dispatchContentMessage(messageJson) { result ->
            dispatchResult(requestId, result)
        }
    }

    @JavascriptInterface
    fun syncStorageSnapshot(snapshotJson: String) {
        RobotCommandRouter.syncStorageSnapshot(snapshotJson.take(512_000))
    }

    @JavascriptInterface
    fun syncStorage(area: String, key: String, valueJson: String, removed: Boolean) {
        RobotCommandRouter.syncStorage(area.take(16), key.take(256), valueJson.take(256_000), removed)
    }
}
