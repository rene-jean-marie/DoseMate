package dev.rjm.dosething

import android.app.Application
import dev.rjm.dosething.data.DoseDatabase
import dev.rjm.dosething.data.DoseRepository
import dev.rjm.dosething.data.ProfileRepository
import dev.rjm.dosething.log.PresetStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class DoseThingApp : Application() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val container: Container by lazy {
        val database = DoseDatabase.build(this)
        Container(
            repository = DoseRepository(
                dao = database.doses(),
                prefs = getSharedPreferences("dosething", MODE_PRIVATE),
            ),
            profiles = ProfileRepository(database.profiles()),
            presets = PresetStore(getSharedPreferences("dosemate_presets", MODE_PRIVATE)),
        )
    }

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            container.profiles.ensureSeeded()
            container.repository.seedFirstRun()
        }
    }

    class Container(
        val repository: DoseRepository,
        val profiles: ProfileRepository,
        val presets: PresetStore,
    )
}
