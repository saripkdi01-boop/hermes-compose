package id.sukiapps.hermes.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import id.sukiapps.hermes.data.local.AppDao
import id.sukiapps.hermes.data.local.HermesDao
import id.sukiapps.hermes.data.local.HermesDatabase
import id.sukiapps.hermes.data.local.ToolDao
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext ctx: Context): HermesDatabase =
        Room.databaseBuilder(ctx, HermesDatabase::class.java, HermesDatabase.DB_NAME)
            // 4 -> 5: recreate tabel ke DDL kanonis Room (lihat HermesDatabase).
            // 5 -> 7 (v10): kolom replyToId + replyToExcerpt di messages +
            // 9 tabel fitur baru (goals, feed_items, feed_signals, ideas,
            // artifacts, agent_activity, approvals, reminders, identity_meta).
            // Data user disalin utuh; TANPA destructive migration.
            .addMigrations(
                HermesDatabase.MIGRATION_4_5,
                HermesDatabase.MIGRATION_5_7,
                HermesDatabase.MIGRATION_7_8,
                HermesDatabase.MIGRATION_8_9
            )
            .build()

    @Provides
    fun provideDao(db: HermesDatabase): HermesDao = db.dao()

    @Provides
    fun provideAppDao(db: HermesDatabase): AppDao = db.appDao()

    @Provides
    fun provideToolDao(db: HermesDatabase): ToolDao = db.toolDao()

    // NOTE: AppPrefs dan ChatRepository memakai @Inject constructor,
    // jadi tidak perlu @Provides di sini (akan duplicate binding).
}
