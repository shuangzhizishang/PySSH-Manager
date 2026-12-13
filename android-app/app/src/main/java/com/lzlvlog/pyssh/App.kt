package com.lzlvlog.pyssh

import android.app.Application
import com.lzlvlog.pyssh.data.AiStore
import com.lzlvlog.pyssh.data.CommandStore
import com.lzlvlog.pyssh.data.CredentialStore
import com.lzlvlog.pyssh.data.ForwardStore
import com.lzlvlog.pyssh.data.HostStore
import com.lzlvlog.pyssh.data.KeyStore

class App : Application() {
    lateinit var hosts: HostStore
        private set
    lateinit var credentials: CredentialStore
        private set
    lateinit var commands: CommandStore
        private set
    lateinit var forwards: ForwardStore
        private set
    lateinit var keys: KeyStore
        private set
    lateinit var ai: AiStore
        private set

    override fun onCreate() {
        super.onCreate()
        hosts = HostStore(this)
        credentials = CredentialStore(this)
        commands = CommandStore(this)
        forwards = ForwardStore(this)
        keys = KeyStore(this)
        ai = AiStore(this)
    }
}
