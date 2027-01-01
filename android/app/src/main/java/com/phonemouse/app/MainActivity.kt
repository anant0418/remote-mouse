package com.phonemouse.app

import android.os.Bundle
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

class MainActivity : ComponentActivity() {
    private lateinit var model: AppModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val clear = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(SystemBarStyle.dark(clear), SystemBarStyle.dark(clear))
        model = AppModel(applicationContext)
        model.buzz = { if (model.vibrate) window.decorView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }
        setContent { PhoneMouseApp(model) }
    }

    override fun onStart() { super.onStart(); model.onStart() }
    override fun onStop() { super.onStop(); model.onStop() }
}
