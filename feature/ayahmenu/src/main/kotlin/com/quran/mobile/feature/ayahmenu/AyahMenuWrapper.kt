package com.quran.mobile.feature.ayahmenu

import android.content.Context
import android.util.AttributeSet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.AbstractComposeView
import app.cash.molecule.RecompositionMode
import app.cash.molecule.launchMolecule
import com.quran.data.di.QuranReadingScope
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.mobile.di.QuranReadingActivityComponentProvider
import com.quran.mobile.feature.ayahmenu.presenter.AyahMenuPresenter
import com.quran.mobile.feature.ayahmenu.state.AyahMenuState
import com.quran.mobile.feature.ayahmenu.ui.AyahMenu
import com.quran.mobile.feature.ayahmenu.ui.AyahMenuLayout
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Inject

@ContributesTo(QuranReadingScope::class)
interface AyahMenuComponent {
  fun inject(view: AyahMenuWrapper)
}

class AyahMenuWrapper @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null,
  defStyleAttr: Int = 0
) : AbstractComposeView(context, attrs, defStyleAttr) {
  @Inject lateinit var presenterFactory: AyahMenuPresenter.Factory
  private var presenter by mutableStateOf<AyahMenuPresenter?>(null)

  fun bind(
    provider: QuranReadingActivityComponentProvider,
    isSharingEnabled: Boolean,
    onAction: (AyahMenuAction) -> Unit
  ) {
    (provider.provideQuranReadingActivityComponent() as AyahMenuComponent).inject(this)
    presenter = presenterFactory.create(isSharingEnabled, onAction)
  }

  @Composable
  override fun Content() {
    val presenter = presenter ?: return
    val states = key(presenter) {
      val scope = rememberCoroutineScope()
      remember { scope.launchMolecule(RecompositionMode.ContextClock) { presenter.present() } }
    }
    val menu = states.collectAsState().value as? AyahMenuState.Visible
    SideEffect { visibility = if (menu == null) INVISIBLE else VISIBLE }
    if (menu != null) {
      QuranTheme {
        AyahMenuLayout(menu.position) { AyahMenu(menu) }
      }
    }
  }
}
