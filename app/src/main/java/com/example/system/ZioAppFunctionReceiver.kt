package com.example.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Local AppFunctions / Shortcut invocation bridge so Android Shortcuts, widgets,
 * or system automation triggers can invoke Z.I.O's registered AppFunctions directly.
 */
class ZioAppFunctionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (intent?.action != ZioAppFunctionRegistry.ACTION_RUN_APP_FUNCTION) return
        val functionId = intent.getStringExtra(ZioAppFunctionRegistry.EXTRA_FUNCTION_ID).orEmpty()
        if (functionId.isBlank()) return
        val paramsJson = intent.getStringExtra(ZioAppFunctionRegistry.EXTRA_PARAMS_JSON)
        ZioAppFunctionRegistry.invokeFromJson(functionId, paramsJson)
    }
}
