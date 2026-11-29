package com.pulseboard.analytics.data

import com.pulseboard.analytics.data.api.ApiClient

/** Small indirection so AppContainer stays readable. */
object ApiClientHolder {
    fun create(session: SessionStore, baseUrlProvider: () -> String): ApiClient =
        ApiClient(session, baseUrlProvider)
}
