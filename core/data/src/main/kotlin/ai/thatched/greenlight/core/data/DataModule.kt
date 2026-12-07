package ai.thatched.greenlight.core.data

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import kotlinx.coroutines.Dispatchers
import org.koin.dsl.module

private val Context.settingsDataStore by preferencesDataStore(name = "greenlight_settings")

/** Koin wiring for the data layer; the app provides the Android Context. */
fun dataModule(context: Context) = module {
    single { Room.databaseBuilder(context, GreenlightDatabase::class.java, "greenlight.db").build() }
    single { get<GreenlightDatabase>().assets() }
    single<AssetStore> { RoomAssetStore(get()) }
    single { SettingsStore(context.settingsDataStore) }
    single { GlbLoaderRepository(get(), Dispatchers.IO) }
}
