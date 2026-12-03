package com.brendan.taverndeck

import android.app.Application
import com.brendan.taverndeck.data.CardRepository

class TavernDeckApplication : Application() {
    lateinit var repository: CardRepository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = CardRepository(applicationContext)
    }
}
