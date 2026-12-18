package com.quran.mobile.bookmark.di

import android.content.Context
import com.quran.data.di.AppScope
import com.quran.mobile.bookmark.migration.LegacyBookmarkMigrationState
import com.quran.mobile.bookmark.model.BookmarkCollectionsState
import com.quran.mobile.bookmark.model.MobileSyncNotesRepository
import com.quran.mobile.di.qualifier.ApplicationContext
import com.quran.shared.persistence.DriverFactory
import com.quran.shared.persistence.di.PersistenceModule
import com.quran.shared.persistence.repository.bookmark.repository.BookmarksRepository
import com.quran.shared.persistence.repository.collection.repository.CollectionsRepository
import com.quran.shared.persistence.repository.collectionbookmark.repository.CollectionBookmarksRepository
import com.quran.shared.persistence.repository.readingbookmark.repository.ReadingBookmarksRepository
import com.quran.shared.persistence.repository.readingsession.repository.ReadingSessionsRepository
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

@BindingContainer
@ContributesTo(AppScope::class)
class BookmarkDataModule {

  @Provides
  fun provideLegacyBookmarkMigrationState(@ApplicationContext context: Context): LegacyBookmarkMigrationState {
    val database = PersistenceModule.provideMobileSyncDatabase(DriverFactory(context))
    return LegacyBookmarkMigrationState(database.quran)
  }

  @SingleIn(AppScope::class)
  @Provides
  fun provideBookmarksRepository(repositories: MobileSyncRepositoryProvider): BookmarksRepository {
    return repositories.bookmarksRepository
  }

  @SingleIn(AppScope::class)
  @Provides
  fun provideCollectionsRepository(repositories: MobileSyncRepositoryProvider): CollectionsRepository {
    return repositories.collectionsRepository
  }

  @SingleIn(AppScope::class)
  @Provides
  fun provideCollectionBookmarksRepository(
    repositories: MobileSyncRepositoryProvider
  ): CollectionBookmarksRepository {
    return repositories.collectionBookmarksRepository
  }

  @SingleIn(AppScope::class)
  @Provides
  fun provideBookmarkCollectionsState(
    repositories: MobileSyncRepositoryProvider
  ): BookmarkCollectionsState {
    return repositories.bookmarkCollectionsState
  }

  @SingleIn(AppScope::class)
  @Provides
  fun provideNotesRepository(repositories: MobileSyncRepositoryProvider): MobileSyncNotesRepository {
    return repositories.notesRepository
  }

  @SingleIn(AppScope::class)
  @Provides
  fun provideReadingBookmarksRepository(
    repositories: MobileSyncRepositoryProvider
  ): ReadingBookmarksRepository {
    return repositories.readingBookmarksRepository
  }

  @SingleIn(AppScope::class)
  @Provides
  fun provideReadingSessionsRepository(
    repositories: MobileSyncRepositoryProvider
  ): ReadingSessionsRepository {
    return repositories.readingSessionsRepository
  }
}
