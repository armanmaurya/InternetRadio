package com.armanmaurya.internetradio.core.media

import okhttp3.Protocol

/**
 * How to talk to stations. HTTP/2 brings nothing for one long answer, and some servers offer it
 * only to refuse it afterwards.
 */
val STREAM_PROTOCOLS = listOf(Protocol.HTTP_1_1)
