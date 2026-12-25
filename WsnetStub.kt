package com.wsnet.lib

// Placeholder: the Windscribe core is not in the public source.
private fun none(): Nothing = throw UnsatisfiedLinkError("wsnet is not included")

class WSNetCancelableCallback { fun cancel() {} }

class WSNetAdvancedParameters {
    val isLogApiResponce: Boolean get() = false
    fun setLogApiResponce(v: Boolean) {}
    fun setSuppressBridgeApiTokenRequest(v: Boolean) {}
    fun setAPIExtraTLSPadding(v: Boolean) {}
}

class WSNetDnsResolver { fun setDnsServers(v: Array<String>) {} }

class WSNetServerAPI {
    fun interface Function1 { fun call(code: Int, json: String) }
    fun setIgnoreSslErrors(v: Boolean) {}
    fun resetFailover() {}
    fun session(vararg a: Any?): WSNetCancelableCallback = none()
    fun getServers(vararg a: Any?): WSNetCancelableCallback = none()
    fun getLocations(vararg a: Any?): WSNetCancelableCallback = none()
    fun portMap(vararg a: Any?): WSNetCancelableCallback = none()
    fun authTokenLogin(vararg a: Any?): WSNetCancelableCallback = none()
    fun login(vararg a: Any?): WSNetCancelableCallback = none()
    fun deleteSession(vararg a: Any?): WSNetCancelableCallback = none()
    fun confirmEmail(vararg a: Any?): WSNetCancelableCallback = none()
    fun addEmail(vararg a: Any?): WSNetCancelableCallback = none()
    fun wgConfigsInit(vararg a: Any?): WSNetCancelableCallback = none()
    fun serverCredentials(vararg a: Any?): WSNetCancelableCallback = none()
    fun serverConfigs(vararg a: Any?): WSNetCancelableCallback = none()
}

class WSNet {
    fun serverAPI() = WSNetServerAPI()
    fun advancedParameters() = WSNetAdvancedParameters()
    fun dnsResolver() = WSNetDnsResolver()
    fun setConnectivityState(v: Boolean) {}
    fun setIsConnectedToVpnState(v: Boolean) {}
    fun currentPersistentSettings(): String = ""
    companion object {
        fun initialize(a: Any?, b: Any?, c: Any?, d: Any?, e: Any?, f: Any?, g: Any?,
            h: Any?, i: Any?, log: (String) -> Unit, k: Any?, l: Any?): Boolean = none()
        fun instance(): WSNet = none()
    }
}
