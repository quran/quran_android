package com.quran.mobile.feature.sync

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.quran.labs.androidquran.common.ui.core.NightfallPalette
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal val OrbitDesignWidth = 292.dp
internal val OrbitDesignHeight = 188.dp
private val RingDiameter = 154.dp
private val NodeDiameter = 32.dp
private val NodeIconSize = 16.dp
private val SideLabelGap = 12.dp
private val BottomLabelGap = 8.dp
private const val LabelMaxFontScale = 1.2f

private val NodeTint = Color.White.copy(alpha = 0.92f)
private val NodeStroke = Color.White.copy(alpha = 0.5f)
private val RingStops = arrayOf(
  0f to Color.White.copy(alpha = 0f),
  0.25f to Color.White.copy(alpha = 0.05f),
  0.5f to Color.White.copy(alpha = 0.12f),
  0.75f to Color.White.copy(alpha = 0.2f),
  1f to Color.White.copy(alpha = 0.3f)
)

/** The gold mark in a faint ring with the places that sync; scales down as a whole to fit. */
@Composable
internal fun QuranWelcomeOrbit(modifier: Modifier = Modifier) {
  val locale = LocalConfiguration.current.locales[0]
  val labelStyle = orbitLabelStyle()
  val gold = NightfallPalette.Gold
  // nodes keep their places in every locale, like artwork
  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    Layout(
      content = {
        OrbitRing()
        OrbitNode(R.drawable.quran_welcome_phone, NodeTint, NodeStroke)
        OrbitNode(R.drawable.quran_welcome_tablet, NodeTint, NodeStroke)
        OrbitNode(R.drawable.quran_welcome_globe, gold, gold.copy(alpha = 0.5f))
        OrbitLabel(stringResource(R.string.quran_welcome_orbit_phone).uppercase(locale), NodeTint, labelStyle)
        OrbitLabel(stringResource(R.string.quran_welcome_orbit_tablet).uppercase(locale), NodeTint, labelStyle)
        OrbitLabel("QURAN.COM", gold, labelStyle)
      },
      modifier = modifier.clearAndSetSemantics {}
    ) { measurables, constraints ->
      val loose = Constraints()
      val ring = measurables[0].measure(loose)
      val (phone, tablet, website) = measurables.subList(1, 4).map { it.measure(loose) }
      val (phoneLabel, tabletLabel, websiteLabel) = measurables.subList(4, 7).map { it.measure(loose) }

      val radius = ring.width / 2
      val nodeRadius = phone.width / 2
      val sideGap = SideLabelGap.roundToPx()
      val websiteLabelTop = ring.height + nodeRadius + BottomLabelGap.roundToPx()
      val sideReach = radius + nodeRadius + sideGap + max(phoneLabel.width, tabletLabel.width)
      val width = maxOf(OrbitDesignWidth.roundToPx(), 2 * sideReach, websiteLabel.width)
      val height = max(OrbitDesignHeight.roundToPx(), websiteLabelTop + websiteLabel.height)

      val widthScale = if (constraints.hasBoundedWidth) constraints.maxWidth.toFloat() / width else 1f
      val heightScale = if (constraints.hasBoundedHeight) constraints.maxHeight.toFloat() / height else 1f
      val scale = min(1f, min(widthScale, heightScale)).coerceAtLeast(0f)

      layout((width * scale).roundToInt(), (height * scale).roundToInt()) {
        fun Placeable.at(x: Int, y: Int) =
          placeWithLayer((x * scale).roundToInt(), (y * scale).roundToInt()) {
            scaleX = scale
            scaleY = scale
            transformOrigin = TransformOrigin(0f, 0f)
          }

        val centerX = width / 2
        ring.at(centerX - radius, 0)
        phone.at(centerX - radius - nodeRadius, radius - nodeRadius)
        tablet.at(centerX + radius - nodeRadius, radius - nodeRadius)
        website.at(centerX - nodeRadius, 2 * radius - nodeRadius)
        phoneLabel.at(centerX - radius - nodeRadius - sideGap - phoneLabel.width, radius - phoneLabel.height / 2)
        tabletLabel.at(centerX + radius + nodeRadius + sideGap, radius - tabletLabel.height / 2)
        websiteLabel.at(centerX - websiteLabel.width / 2, websiteLabelTop)
      }
    }
  }
}

@Composable
private fun OrbitRing() {
  Box(
    contentAlignment = Alignment.Center,
    modifier = Modifier
      .size(RingDiameter)
      .drawWithCache {
        val stroke = 1.dp.toPx()
        val brush = Brush.verticalGradient(*RingStops, startY = 0f, endY = size.height)
        val nodeRadius = NodeDiameter.toPx() / 2
        // the nodes have no fill, so the ring stops at their edges
        val middle = size.center
        val nodes = Path().apply {
          addOval(Rect(Offset(0f, middle.y), nodeRadius))
          addOval(Rect(Offset(size.width, middle.y), nodeRadius))
          addOval(Rect(Offset(middle.x, size.height), nodeRadius))
        }
        onDrawBehind {
          clipPath(nodes, ClipOp.Difference) {
            drawCircle(brush, radius = size.minDimension / 2 - stroke / 2, style = Stroke(stroke))
          }
        }
      }
  ) {
    Image(
      painter = painterResource(R.drawable.quran_welcome_mark),
      contentDescription = null,
      colorFilter = ColorFilter.tint(NightfallPalette.Gold)
    )
  }
}

@Composable
private fun OrbitNode(@DrawableRes icon: Int, tint: Color, stroke: Color) {
  Box(
    contentAlignment = Alignment.Center,
    modifier = Modifier
      .size(NodeDiameter)
      .border(1.dp, stroke, CircleShape)
  ) {
    Icon(
      painter = painterResource(icon),
      contentDescription = null,
      tint = tint,
      modifier = Modifier.size(NodeIconSize)
    )
  }
}

@Composable
private fun OrbitLabel(text: String, color: Color, style: TextStyle) {
  Text(text = text, color = color, style = style, maxLines = 1, softWrap = false)
}

/** 10sp monospace that grows with the font scale only up to [LabelMaxFontScale]. */
@Composable
private fun orbitLabelStyle(): TextStyle {
  val density = LocalDensity.current
  val scale = min(density.fontScale, LabelMaxFontScale)
  return with(density) {
    val fontSize = (10.dp * scale).toSp()
    TextStyle(
      fontFamily = FontFamily.Monospace,
      fontSize = fontSize,
      lineHeight = fontSize,
      letterSpacing = (1.1.dp * scale).toSp(),
      lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    )
  }
}
