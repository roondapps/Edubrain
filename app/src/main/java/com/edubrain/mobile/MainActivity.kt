package com.edubrain.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.edubrain.mobile.ui.EduBrainApp
import com.edubrain.mobile.ui.theme.EduBrainTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            EduBrainTheme {
                EduBrainApp()
            }
        }
    }
}
