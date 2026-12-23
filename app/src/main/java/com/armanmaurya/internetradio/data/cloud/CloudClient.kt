package com.armanmaurya.internetradio.data.cloud

import androidx.annotation.Keep
import com.armanmaurya.internetradio.domain.cloud.model.CloudError
import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.google.gson.annotations.SerializedName
import com.google.gson.stream.MalformedJsonException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.create
import java.io.IOException

/** How a request to our server ended. */
sealed interface CloudResult<out T> {
    data class Success<T>(val value: T) : CloudResult<T>

    /** The server refused the request for a reason only the feature that sent it understands. */
    data class Rejected(val code: String) : CloudResult<Nothing>
    data class Failed(val error: CloudError) : CloudResult<Nothing>
}

/**
 * Talks to our own server for every cloud feature. A feature declares its routes in a Retrofit
 * interface, gets it from [create], and makes its requests through [call], or [send] when the
 * reply has no content.
 *
 * The login token is only added here, so it never reaches the other servers the app uses.
 */
class CloudClient(
    baseUrl: String,
    okHttpClient: OkHttpClient,
    private val sessionStore: SessionStore
) {
    /** False in builds without a server address; no request may be made then. */
    val isAvailable = baseUrl.isNotBlank()

    @PublishedApi
    internal val retrofit: Retrofit = Retrofit.Builder()
        .baseUrl(baseUrl.ifBlank { "https://unavailable.invalid" })
        .client(
            okHttpClient.newBuilder()
                .cache(null)
                .followRedirects(false)
                .addInterceptor { chain ->
                    val request = chain.request()
                    val token = if (request.header(AUTHORIZATION) != null) null
                    else runBlocking { sessionStore.session.first()?.token }
                    chain.proceed(
                        if (token == null) request
                        else request.newBuilder().header(AUTHORIZATION, bearer(token)).build()
                    )
                }
                .build()
        )
        .addConverterFactory(GsonConverterFactory.create())
        .build()

    inline fun <reified T : Any> create(): T = retrofit.create<T>()

    suspend fun <T : Any> call(request: suspend () -> Response<T>): CloudResult<T> =
        execute(request) { response ->
            response.body()?.let { CloudResult.Success(it) } ?: CloudResult.Failed(CloudError.Server)
        }

    suspend fun send(request: suspend () -> Response<Unit>): CloudResult<Unit> =
        execute(request) { CloudResult.Success(Unit) }

    private suspend fun <T : Any> execute(
        request: suspend () -> Response<T>,
        onSuccess: (Response<T>) -> CloudResult<T>
    ): CloudResult<T> {
        val response = try {
            request()
        } catch (_: MalformedJsonException) {
            // An IOException too, but the server did answer
            return CloudResult.Failed(CloudError.Server)
        } catch (_: IOException) {
            return CloudResult.Failed(CloudError.Offline)
        } catch (_: JsonParseException) {
            return CloudResult.Failed(CloudError.Server)
        }
        if (response.isSuccessful) return onSuccess(response)

        val code = errorCode(response)
        return when {
            code == "unauthenticated" -> {
                response.raw().request.header(AUTHORIZATION)
                    ?.let { sessionStore.expire(it.removePrefix(BEARER)) }
                CloudResult.Failed(CloudError.LoginExpired)
            }
            response.code() == 429 -> CloudResult.Failed(
                CloudError.TooManyRequests(response.headers()["Retry-After"]?.toIntOrNull() ?: DEFAULT_WAIT_SECONDS)
            )
            code == null || response.code() !in 400..499 -> CloudResult.Failed(CloudError.Server)
            else -> CloudResult.Rejected(code)
        }
    }

    private fun errorCode(response: Response<*>): String? = try {
        Gson().fromJson(response.errorBody()?.string(), ErrorDto::class.java)?.error?.code
    } catch (_: IOException) {
        null
    } catch (_: JsonParseException) {
        null
    }

    companion object {
        private const val AUTHORIZATION = "Authorization"
        private const val BEARER = "Bearer "
        private const val DEFAULT_WAIT_SECONDS = 60

        fun bearer(token: String) = BEARER + token
    }
}

@Keep
private data class ErrorDto(@SerializedName("error") val error: Detail?) {
    @Keep
    data class Detail(@SerializedName("code") val code: String?)
}
