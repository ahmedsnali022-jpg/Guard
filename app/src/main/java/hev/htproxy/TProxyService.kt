package hev.htproxy

/**
 * The binding hev-socks5-tunnel registers its natives on in JNI_OnLoad: the library looks
 * for exactly this class name (hev/htproxy/TProxyService) and registers these four methods
 * against it. Written in Kotlin, but the names and signatures are the library's, not ours.
 */
object TProxyService {
    init {
        System.loadLibrary("hev-socks5-tunnel")
    }

    @JvmStatic
    external fun TProxyStartService(configPath: String, fd: Int): Boolean

    @JvmStatic
    external fun TProxyStopService(): Boolean

    @JvmStatic
    external fun TProxyIsRunning(): Boolean

    @JvmStatic
    external fun TProxyGetStats(): LongArray
}
