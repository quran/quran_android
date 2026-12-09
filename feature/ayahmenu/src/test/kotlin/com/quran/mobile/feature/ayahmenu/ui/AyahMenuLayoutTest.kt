package com.quran.mobile.feature.ayahmenu.ui

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.selection.SelectionIndicator.SelectedPointPosition
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "mdpi")
class AyahMenuLayoutTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun `only gestures starting inside the menu belong to the overlay`() {
    lateinit var parent: FrameLayout
    val pageEvents = mutableListOf<Int>()
    var clicks = 0
    var bounds = Rect.Zero
    compose.runOnUiThread {
      val activity = compose.activity
      parent = FrameLayout(activity)
      parent.addView(View(activity).apply {
        setOnTouchListener { _, event ->
          pageEvents += event.actionMasked
          true
        }
      })
      parent.addView(ComposeView(activity).apply {
        setContent {
          AyahMenuLayout(SelectedPointPosition(90f, 120f)) {
            Box(
              Modifier.size(120.dp, 32.dp).onGloballyPositioned { bounds = it.boundsInRoot() }
            ) {
              Box(Modifier.size(16.dp).clickable { clicks++ })
            }
          }
        }
      })
      activity.setContentView(parent)
    }

    compose.runOnIdle {
      val x = bounds.left
      val y = bounds.top
      assertThat(bounds.width).isEqualTo(120f)
      parent.gesture(x + 8, y - 1, swipeToY = y + 16)
      assertThat(pageEvents).containsExactly(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP)
        .inOrder()
      assertThat(clicks).isEqualTo(0)
      pageEvents.clear()

      parent.gesture(x + 8, y + 8)
      assertThat(clicks).isEqualTo(1)
      parent.gesture(x + 22, y + 8) // Inside the button's expanded touch target.
      assertThat(clicks).isEqualTo(2)
      parent.gesture(bounds.right - 2, y + 8)
      assertThat(clicks).isEqualTo(2)
      assertThat(pageEvents).isEmpty()
    }
  }

  @Test
  fun `scroll moves the menu from the physical left in RTL without recomposing content`() {
    val position = mutableStateOf(SelectedPointPosition(80f, 120f))
    var compositions = 0
    var bounds = Rect.Zero
    val menu: @Composable () -> Unit = {
      SideEffect { compositions++ }
      Box(Modifier.size(60.dp).onGloballyPositioned { bounds = it.boundsInRoot() })
    }
    compose.setContent {
      CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        AyahMenuLayout(position.value, content = menu)
      }
    }
    val initialCompositions = compose.runOnIdle {
      assertThat(bounds.left).isEqualTo(50f)
      assertThat(bounds.top).isEqualTo(124f)
      position.value = position.value.copy(xScroll = 30f, yScroll = -10f)
      compositions
    }
    compose.runOnIdle {
      assertThat(bounds.left).isEqualTo(80f)
      assertThat(bounds.top).isEqualTo(114f)
      assertThat(compositions).isEqualTo(initialCompositions)
    }
  }

  @Test
  fun `oversized content gets a scrollable viewport within the margins`() {
    val scroll = ScrollState(0)
    var viewport = Rect.Zero
    compose.setContent {
      Box {
        AyahMenuLayout(SelectedPointPosition(100f, 120f), Modifier.size(200.dp)) {
          Box(Modifier.onGloballyPositioned { viewport = it.boundsInRoot() }.verticalScroll(scroll)) {
            Box(Modifier.size(400.dp))
          }
        }
      }
    }
    compose.runOnIdle {
      assertThat(viewport.left).isAtLeast(8f)
      assertThat(viewport.top).isAtLeast(8f)
      assertThat(viewport.right).isAtMost(192f)
      assertThat(viewport.bottom).isAtMost(192f)
      assertThat(viewport.height).isGreaterThan(0f)
      assertThat(scroll.maxValue).isEqualTo(400 - viewport.height.toInt())
    }
  }

  private fun FrameLayout.gesture(x: Float, y: Float, swipeToY: Float = y) {
    val downTime = SystemClock.uptimeMillis()
    val finger = MotionEvent.PointerProperties().apply { toolType = MotionEvent.TOOL_TYPE_FINGER }
    fun dispatch(action: Int, eventY: Float) {
      val coords = MotionEvent.PointerCoords().apply {
        this.x = x
        this.y = eventY
      }
      val event = MotionEvent.obtain(
        downTime, SystemClock.uptimeMillis(), action, 1, arrayOf(finger), arrayOf(coords),
        0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0
      )
      try {
        dispatchTouchEvent(event)
      } finally {
        event.recycle()
      }
    }
    dispatch(MotionEvent.ACTION_DOWN, y)
    if (swipeToY != y) dispatch(MotionEvent.ACTION_MOVE, swipeToY)
    dispatch(MotionEvent.ACTION_UP, swipeToY)
  }
}
