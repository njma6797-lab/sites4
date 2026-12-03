package com.example

import android.app.Application
import com.naba.data.di.NabaContainer

class NabaApplication : Application() {
  lateinit var container: NabaContainer
    private set

  override fun onCreate() {
    super.onCreate()
    container = NabaContainer(this)
  }
}
