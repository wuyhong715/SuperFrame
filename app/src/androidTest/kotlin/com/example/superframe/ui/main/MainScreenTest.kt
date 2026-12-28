package com.example.superframe.ui.main

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.example.superframe.capture.CaptureState
import org.junit.Rule
import org.junit.Test

class MainScreenTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun idleScreenShowsCaptureControlsAndProductMode() {
        composeTestRule.setContent {
            MainScreen(state = CaptureState(), onStart = {}, onStop = {})
        }
        composeTestRule.onNodeWithText("开始捕获").assertExists()
        composeTestRule.onNodeWithText("目标 2× 超分").assertExists()
        composeTestRule.onNodeWithText("NPU 优先").assertExists()
        composeTestRule.onNodeWithText("增强范围").assertExists()
        composeTestRule.onNodeWithText("超分强度").assertExists()
        composeTestRule.onNodeWithText("超帧强度").assertExists()
    }
}
