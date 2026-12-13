package com.lzlvlog.pyssh

import android.app.Application
import com.lzlvlog.pyssh.data.CredentialStore
import com.lzlvlog.pyssh.data.HostStore

class App : Application() {
    lateinit var hosts: HostStore
        private set
    lateinit var credentials: CredentialStore
        private set

    override fun onCreate() {
        super.onCreate()
        hosts = HostStore(this)
        credentials = CredentialStore(this)
    }
}
