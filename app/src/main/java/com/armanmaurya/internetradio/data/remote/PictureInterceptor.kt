package com.armanmaurya.internetradio.data.remote

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * For loading pictures: refuses audio and video. Some stations give their live stream as their logo,
 * and that would download without end, until the app runs out of memory.
 */
class PictureInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        val type = response.body.contentType()
        if (type?.type == "audio" || type?.type == "video" || type?.subtype == "ogg") {
            response.close()
            throw IOException("Not a picture but $type")
        }
        return response
    }
}
