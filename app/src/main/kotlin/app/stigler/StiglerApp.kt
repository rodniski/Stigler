package app.stigler

import android.app.Application
import app.stigler.data.StiglerDatabase

class StiglerApp : Application() {
    // Injeção de dependência manual.
    val database: StiglerDatabase by lazy { StiglerDatabase.create(this) }
}
