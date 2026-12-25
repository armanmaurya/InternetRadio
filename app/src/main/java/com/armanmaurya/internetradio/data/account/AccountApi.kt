package com.armanmaurya.internetradio.data.account

import androidx.annotation.Keep
import com.google.gson.annotations.SerializedName
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.Header
import retrofit2.http.POST

interface AccountApi {
    @POST("v1/auth/code")
    suspend fun sendCode(@Body request: SendCodeRequest): Response<Unit>

    @POST("v1/auth/verify")
    suspend fun verifyCode(@Body request: VerifyCodeRequest): Response<VerifyCodeResponse>

    /** Takes the token itself, as the saved one is already gone by the time this is sent. */
    @POST("v1/auth/logout")
    suspend fun signOut(@Header("Authorization") authorization: String): Response<Unit>

    @DELETE("v1/me")
    suspend fun deleteAccount(): Response<Unit>

    /** Starts signing in a device that is approved on another one, such as a TV. */
    @POST("v1/auth/device")
    suspend fun startDeviceSignIn(@Body request: DeviceSignInRequest): Response<DeviceSignInResponse>

    /** Answers like [verifyCode] once the sign-in is approved, and with an error code until then. */
    @POST("v1/auth/device/token")
    suspend fun pollDeviceSignIn(@Body request: DeviceTokenRequest): Response<VerifyCodeResponse>
}

@Keep
data class DeviceSignInRequest(@SerializedName("device_name") val deviceName: String)

@Keep
data class DeviceSignInResponse(
    @SerializedName("device_code") val deviceCode: String?,
    @SerializedName("user_code") val userCode: String?,
    @SerializedName("verification_uri") val verificationUri: String?,
    @SerializedName("verification_uri_complete") val verificationUriComplete: String?,
    @SerializedName("expires_in") val expiresIn: Int?,
    @SerializedName("interval") val interval: Int?
)

@Keep
data class DeviceTokenRequest(@SerializedName("device_code") val deviceCode: String)

@Keep
data class SendCodeRequest(@SerializedName("email") val email: String)

@Keep
data class VerifyCodeRequest(
    @SerializedName("email") val email: String,
    @SerializedName("code") val code: String,
    @SerializedName("device_name") val deviceName: String
)

// Gson ignores Kotlin's null safety, so fields that must be there are still checked
@Keep
data class VerifyCodeResponse(
    @SerializedName("token") val token: String?,
    @SerializedName("user") val user: UserDto?
)

@Keep
data class UserDto(
    @SerializedName("id") val id: String?,
    @SerializedName("email") val email: String?
)
