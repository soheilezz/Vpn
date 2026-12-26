package com.najishab.aether.core

// JNI surface of libaethertun.so, from najishab/Aether (AGPL-3.0).
// The package and names must not change: the native library looks them up.
object TProxyService {
    @Volatile
    var available: Boolean = false
        private set

    init {
        available = runCatching { System.loadLibrary("aethertun") }.isSuccess
    }

    @JvmStatic external fun TProxyStartService(configPath: String, fd: Int): Boolean
    @JvmStatic external fun TProxyStopService()
    @JvmStatic external fun TProxyGetStats(): LongArray?
}
