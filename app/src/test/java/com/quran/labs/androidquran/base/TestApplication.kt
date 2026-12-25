package com.quran.labs.androidquran.base

import com.quran.labs.androidquran.QuranApplication
import com.quran.labs.androidquran.di.component.application.ApplicationComponent
import com.quran.labs.androidquran.util.QuranSettings
import dev.zacsweers.metro.createGraphFactory

class TestApplication : QuranApplication() {

  override fun initializeInjector(): ApplicationComponent {
    // an earlier test may have left its settings behind
    QuranSettings.setInstance(null)
    return createGraphFactory<ApplicationComponent.Factory>()
      .generate(this)
  }

  override fun setupTimber() {
  }

  override fun initializeWorkManager() {
  }
}
