package com.armanmaurya.internetradio.data.remote.lyrics

/** Temporary failure fetching lyrics; unlike a null result, it says nothing about whether lyrics exist. */
class LyricsFetchException(message: String, cause: Throwable? = null) : Exception(message, cause)
