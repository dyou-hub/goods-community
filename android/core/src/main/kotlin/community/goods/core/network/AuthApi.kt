package community.goods.core.network

import community.goods.core.domain.Account
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST

internal data class Credentials(val username: String, val password: String)
internal data class AuthSession(val user: Account, val token: String)

internal interface AuthApi {
    @GET("/health")
    suspend fun health(): retrofit2.Response<Unit>

    @POST("auth/register")
    suspend fun register(@Body credentials: Credentials): AuthSession

    @POST("auth/login")
    suspend fun login(@Body credentials: Credentials): AuthSession

    @GET("auth/me")
    suspend fun me(@Header("Authorization") authorization: String): Account

    @POST("auth/logout")
    suspend fun logout(@Header("Authorization") authorization: String): retrofit2.Response<Unit>

    companion object {
        fun create(baseUrl: String): AuthApi = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(OkHttpClient.Builder().callTimeout(8, TimeUnit.SECONDS).build())
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(AuthApi::class.java)
    }
}
