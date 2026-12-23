package com.armanmaurya.internetradio.core.media

import com.armanmaurya.internetradio.BuildConfig

/**
 * User-Agent sent on all stream requests. Must not contain "Mozilla": Shoutcast v2 servers treat
 * that as a browser and redirect the root URL to an HTML page instead of serving audio.
 */
const val STREAM_USER_AGENT = "InternetRadio/${BuildConfig.VERSION_NAME}"
