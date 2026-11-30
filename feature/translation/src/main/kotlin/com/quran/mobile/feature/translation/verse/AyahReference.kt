package com.quran.mobile.feature.translation.verse

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.mobile.feature.translation.R

/** Displays the sura and ayah numbers using the reader's ayah text size. */
@Composable
fun AyahReference(sura: Int, ayah: Int, fontSize: TextUnit, modifier: Modifier = Modifier) {
  Text(
    text = stringResource(R.string.sura_ayah, sura, ayah),
    modifier = modifier,
    color = MaterialTheme.colorScheme.onSurface,
    style = TextStyle(fontSize = fontSize, fontWeight = FontWeight.Bold)
  )
}

@Preview(showBackground = true)
@Composable
private fun AyahReferencePreview() {
  QuranTheme {
    AyahReference(sura = 112, ayah = 1, fontSize = 15.sp)
  }
}
