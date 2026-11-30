package com.quran.mobile.feature.translation.verse

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import com.quran.mobile.feature.translation.R

@Composable
fun AyahReference(sura: Int, ayah: Int, modifier: Modifier = Modifier) {
  val style = LocalTranslationTextStyle.current
  Text(
    text = stringResource(R.string.sura_ayah, sura, ayah),
    modifier = modifier,
    style = TextStyle(color = style.textColor, fontSize = style.ayahTextSize, fontWeight = FontWeight.Bold)
  )
}

@Preview(showBackground = true)
@Composable
private fun AyahReferencePreview() {
  TranslationPreviewTheme {
    AyahReference(sura = 112, ayah = 1)
  }
}
