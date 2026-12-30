package app.stigler

import android.app.Application
import app.stigler.data.StiglerDatabase
import app.stigler.data.StiglerRepository

class StiglerApp : Application() {
    // Injeção de dependência manual.
    val database: StiglerDatabase by lazy { StiglerDatabase.create(this) }

    val repository: StiglerRepository by lazy {
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "?"
        StiglerRepository(database, appVersion = version)
    }
}
