package com.quran.mobile.feature.sync

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.quran.labs.androidquran.common.ui.core.NightfallPalette
import com.quran.labs.androidquran.common.ui.core.QuranTheme

private val SideMargin = 44.dp
private const val SideMarginMaxShare = 0.115f
private const val LargeFontScale = 1.5f
private val EdgeMargin = 16.dp
private val DefaultPadding = 16.dp
private val BlockSpacing = 42.dp
private val ActionSpacing = 22.dp
private val BenefitSpacing = 22.dp
private val BenefitTextSpacing = 3.dp
private val ContentMaxWidth = 440.dp
private val CompactHeight = 480.dp
// the sign-in button's width at the default text size, with a little room
private val SideBySideMinTextWidth = 260.dp
private val NotNowHeight = 32.dp
private val NotNowTouchHeight = 48.dp

// the orbit and gaps shrink across these heights so a 360x640dp phone with 3-button navigation shows
// through Not Now unscrolled; anything shorter, or larger text, scrolls
private val TighteningStart = 560.dp
private val TighteningEnd = 760.dp
private const val SmallestTightening = 0.4f

private val BenefitTint = Color.White.copy(alpha = 0.92f)
private val BenefitDetailColor = Color.White.copy(alpha = 0.5f)
private val CaptionColor = Color.White.copy(alpha = 0.58f)
private val CaptionLinkColor = NightfallPalette.Gold.copy(alpha = 0.95f)

private val EvenLeading = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
private val TitleStyle = TextStyle(fontSize = 30.sp, lineHeight = 46.sp, lineHeightStyle = EvenLeading)
private val BenefitTitleStyle =
  TextStyle(fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Medium, lineHeightStyle = EvenLeading)
private val BenefitDetailStyle = TextStyle(fontSize = 14.sp, lineHeight = 22.sp, lineHeightStyle = EvenLeading)
private val CaptionStyle =
  TextStyle(fontSize = 12.sp, lineHeight = 20.sp, fontWeight = FontWeight.Light, lineHeightStyle = EvenLeading)
private val NotNowStyle = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium)

private const val BenefitIconId = "icon"

/**
 * Invites signing in with Quran ID on the reveals' night sky. It looks the same in light and dark
 * themes; in short landscape windows the orbit sits beside the column.
 */
@Composable
fun QuranWelcomeScreen(
  onSignIn: () -> Unit,
  onNotNow: () -> Unit,
  modifier: Modifier = Modifier,
  signInEnabled: Boolean = true
) {
  QuranTheme(useDarkTheme = true) {
    BoxWithConstraints(
      modifier
        .fillMaxSize()
        .background(
          Brush.verticalGradient(
            listOf(NightfallPalette.NightTop, NightfallPalette.NightMiddle, NightfallPalette.NightBottom)
          )
        )
    ) {
      val insets = WindowInsets.safeDrawing.asPaddingValues()
      val layoutDirection = LocalLayoutDirection.current
      val sideColumnWidth = min(
        (maxWidth - insets.calculateStartPadding(layoutDirection) - insets.calculateEndPadding(layoutDirection)) / 2,
        ContentMaxWidth
      )
      // narrow or large-text windows stack, so the sign-in label never wraps word by word
      val sideBySide = maxWidth > maxHeight && maxHeight < CompactHeight &&
        sideColumnWidth - DefaultPadding * 2 >= SideBySideMinTextWidth * LocalDensity.current.fontScale
      if (sideBySide) {
        SideBySide(sideColumnWidth, insets, signInEnabled, onSignIn, onNotNow)
      } else {
        Stacked(maxWidth, maxHeight, insets, signInEnabled, onSignIn, onNotNow)
      }
    }
  }
}

/** Spare height first opens the gap above the actions a little, then centers the whole column. */
@Composable
private fun Stacked(
  width: Dp,
  height: Dp,
  insets: PaddingValues,
  signInEnabled: Boolean,
  onSignIn: () -> Unit,
  onNotNow: () -> Unit
) {
  val layoutDirection = LocalLayoutDirection.current
  val start = insets.calculateStartPadding(layoutDirection)
  val end = insets.calculateEndPadding(layoutDirection)
  val statusBar = insets.calculateTopPadding()
  val navigationBar = insets.calculateBottomPadding()
  val top = max(statusBar, EdgeMargin)
  val bottom = max(navigationBar, EdgeMargin)

  val availableWidth = width - start - end
  val columnWidth = (availableWidth - sideMargin(availableWidth) * 2).coerceIn(0.dp, ContentMaxWidth)
  // the sign-in button and orbit labels can use the width inside the default padding
  val overhang = ((availableWidth - DefaultPadding * 2 - columnWidth) / 2).coerceAtLeast(0.dp)
  val viewportHeight = (height - top - bottom).coerceAtLeast(0.dp)
  val tightening = tightening(viewportHeight)
  val spacing = BlockSpacing * tightening

  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier = Modifier
      .fillMaxSize()
      // the scroll area stops at the system bars, so scrolling and focus keep content in view
      .padding(top = statusBar, bottom = navigationBar)
      .verticalScroll(rememberScrollState())
      .padding(start = start, top = top - statusBar, end = end, bottom = bottom - navigationBar)
  ) {
    Column(
      verticalArrangement = Arrangement.Center,
      modifier = Modifier
        .width(columnWidth)
        .heightIn(min = viewportHeight)
    ) {
      QuranWelcomeOrbit(
        Modifier
          .overhang(overhang)
          .heightIn(max = OrbitDesignHeight * tightening)
      )
      Spacer(Modifier.height(spacing))
      Title()
      Spacer(Modifier.height(spacing))
      Benefits()
      Spacer(Modifier.height(spacing))
      SpareSpace(max = spacing)
      Actions(
        spacing = ActionSpacing * tightening,
        buttonOverhang = overhang,
        signInEnabled = signInEnabled,
        onSignIn = onSignIn,
        onNotNow = onNotNow
      )
    }
  }
}

@Composable
private fun SideBySide(
  contentWidth: Dp,
  insets: PaddingValues,
  signInEnabled: Boolean,
  onSignIn: () -> Unit,
  onNotNow: () -> Unit
) {
  val layoutDirection = LocalLayoutDirection.current
  val start = insets.calculateStartPadding(layoutDirection)
  val end = insets.calculateEndPadding(layoutDirection)
  val top = insets.calculateTopPadding()
  val bottom = insets.calculateBottomPadding()

  Row(
    Modifier
      .fillMaxSize()
      .padding(start = start, end = end)
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier
        .weight(1f)
        .fillMaxHeight()
        .padding(top = top, bottom = bottom)
        .padding(DefaultPadding)
    ) {
      QuranWelcomeOrbit()
    }
    Column(
      Modifier
        .width(contentWidth)
        .fillMaxHeight()
        .padding(top = top, bottom = bottom)
        .verticalScroll(rememberScrollState())
        .padding(DefaultPadding)
    ) {
      Title()
      Spacer(Modifier.height(BlockSpacing))
      Benefits()
      Spacer(Modifier.height(BlockSpacing))
      Actions(
        spacing = ActionSpacing,
        buttonOverhang = 0.dp,
        signInEnabled = signInEnabled,
        onSignIn = onSignIn,
        onNotNow = onNotNow
      )
    }
  }
}

/** Up to [max] of the height the content leaves free. */
@Composable
private fun ColumnScope.SpareSpace(max: Dp) {
  Spacer(
    Modifier
      .weight(1f, fill = false)
      .heightIn(max = max)
      .fillMaxHeight()
  )
}

@Composable
private fun sideMargin(width: Dp): Dp {
  return if (LocalDensity.current.fontScale >= LargeFontScale) {
    DefaultPadding
  } else {
    min(SideMargin, width * SideMarginMaxShare)
  }
}

/** 1 on tall viewports, down to [SmallestTightening] on the shortest. */
private fun tightening(viewportHeight: Dp): Float {
  val progress = ((viewportHeight - TighteningStart) / (TighteningEnd - TighteningStart)).coerceIn(0f, 1f)
  return SmallestTightening + (1 - SmallestTightening) * progress
}

@Composable
private fun Title() {
  Text(
    text = stringResource(R.string.quran_welcome_title),
    style = TitleStyle,
    color = NightfallPalette.Gold,
    modifier = Modifier
      .fillMaxWidth()
      .semantics { heading() }
  )
}

@Composable
private fun Benefits() {
  Column(
    verticalArrangement = Arrangement.spacedBy(BenefitSpacing),
    modifier = Modifier.fillMaxWidth()
  ) {
    Benefit(
      icon = R.drawable.quran_welcome_bookmark,
      title = stringResource(R.string.quran_welcome_every_device_title),
      detail = stringResource(R.string.quran_welcome_every_device_subtitle)
    )
    Benefit(
      icon = R.drawable.quran_welcome_graduation,
      title = stringResource(R.string.quran_welcome_go_deeper_title),
      detail = stringResource(R.string.quran_welcome_go_deeper_subtitle)
    )
  }
}

/** The icon is part of the title's text, so a long title wraps under it. */
@Composable
private fun Benefit(@DrawableRes icon: Int, title: String, detail: String) {
  val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val headline = remember(title, isRtl) {
    buildAnnotatedString {
      // keeps the icon leading whatever script the title starts with
      append(if (isRtl) '‏' else '‎')
      appendInlineContent(BenefitIconId)
      append(' ')
      append(title)
    }
  }
  val inlineContent = mapOf(
    BenefitIconId to InlineTextContent(
      Placeholder(16.sp, 16.sp, PlaceholderVerticalAlign.TextCenter)
    ) {
      Icon(
        painter = painterResource(icon),
        contentDescription = null,
        tint = BenefitTint,
        modifier = Modifier.fillMaxSize()
      )
    }
  )
  Column(
    verticalArrangement = Arrangement.spacedBy(BenefitTextSpacing),
    modifier = Modifier
      .fillMaxWidth()
      .semantics(mergeDescendants = true) {}
  ) {
    Text(
      text = headline,
      inlineContent = inlineContent,
      style = BenefitTitleStyle,
      color = Color.White,
      modifier = Modifier.clearAndSetSemantics { text = AnnotatedString(title) }
    )
    Text(text = detail, style = BenefitDetailStyle, color = BenefitDetailColor)
  }
}

@Composable
private fun Actions(
  spacing: Dp,
  buttonOverhang: Dp,
  signInEnabled: Boolean,
  onSignIn: () -> Unit,
  onNotNow: () -> Unit
) {
  // Not Now lays out at its touch height; the gap above it keeps the design's 32dp rhythm
  val notNowGap = (spacing - (NotNowTouchHeight - NotNowHeight) / 2).coerceAtLeast(0.dp)
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier = Modifier.fillMaxWidth()
  ) {
    QuranIdButton(onClick = onSignIn, enabled = signInEnabled, modifier = Modifier.overhang(buttonOverhang))
    Spacer(Modifier.height(spacing))
    Text(
      text = quranIdCaption(),
      style = CaptionStyle,
      color = CaptionColor,
      modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(notNowGap))
    TextButton(
      onClick = onNotNow,
      contentPadding = PaddingValues(horizontal = 16.dp),
      colors = ButtonDefaults.textButtonColors(contentColor = Color.White)
    ) {
      Text(text = stringResource(R.string.quran_welcome_not_now), style = NotNowStyle)
    }
  }
}

/** "Quran.com" in gold, where the translation keeps it. */
@Composable
private fun quranIdCaption(): AnnotatedString {
  val caption = stringResource(R.string.quran_sync_footnote)
  return remember(caption) {
    buildAnnotatedString {
      append(caption)
      val start = caption.indexOf(QuranCom)
      if (start >= 0) {
        addStyle(SpanStyle(color = CaptionLinkColor), start, start + QuranCom.length)
      }
    }
  }
}

private const val QuranCom = "Quran.com"

/** Lets the content reach [overhang] past each side, centered. */
private fun Modifier.overhang(overhang: Dp): Modifier = layout { measurable, constraints ->
  if (!constraints.hasBoundedWidth) {
    val placeable = measurable.measure(constraints)
    return@layout layout(placeable.width, placeable.height) { placeable.place(0, 0) }
  }
  val extra = overhang.roundToPx() * 2
  val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = constraints.maxWidth + extra))
  layout(constraints.maxWidth, placeable.height) {
    placeable.place((constraints.maxWidth - placeable.width) / 2, 0)
  }
}

@Preview(device = "spec:width=393dp,height=852dp")
@Preview("short phone", device = "spec:width=360dp,height=640dp")
@Preview("landscape", device = "spec:width=852dp,height=393dp")
@Preview("rtl", locale = "ar", device = "spec:width=393dp,height=852dp")
@Composable
private fun QuranWelcomeScreenPreview() {
  QuranWelcomeScreen(onSignIn = {}, onNotNow = {})
}
