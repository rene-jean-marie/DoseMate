package dev.rjm.dosething

import android.app.Application
import dev.rjm.dosething.data.DoseDatabase
import dev.rjm.dosething.data.DoseRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class DoseThingApp : Application() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val container: Container by lazy {
        Container(
            repository = DoseRepository(
                dao = DoseDatabase.build(this).doses(),
                prefs = getSharedPreferences("dosething", MODE_PRIVATE),
            ),
        )
    }

    override fun onCreate() {
        super.onCreate()
        scope.launch { container.repository.seedFirstRun() }
    }

    class Container(val repository: DoseRepository)
}
