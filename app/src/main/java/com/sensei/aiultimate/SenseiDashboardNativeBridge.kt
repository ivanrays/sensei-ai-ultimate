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
}
