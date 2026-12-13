package ani.dantotsu.cloudstream

import ani.dantotsu.okHttpClient
import com.lagradost.cloudstream3.app

/**
 * Prepares the Cloudstream networking singleton for this app.
 *
 * Cloudstream's `app` helper is created by the library, but the official app gives it its OkHttp
 * client at start-up. The plugins call `app.get(...)`, so it must share our client (cookies,
 * DNS, user agent) instead of an empty default one.
 */
object CloudstreamNetwork {

    @Volatile
    private var prepared = false

    fun prepare() {
        if (prepared) return
        synchronized(this) {
            if (prepared) return
            runCatching {
                app.baseClient = okHttpClient
                prepared = true
            }
        }
    }
}
