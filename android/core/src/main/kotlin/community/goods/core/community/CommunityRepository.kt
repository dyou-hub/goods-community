package community.goods.core.community

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Base64
import com.google.gson.FieldNamingPolicy
import com.google.gson.GsonBuilder
import community.goods.core.data.SessionStore
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import kotlin.math.roundToInt

class CommunityRepository(context: Context, baseUrl: String, host: String) {
    private val app = context.applicationContext
    private val sessions = SessionStore(app)
    private val endpoint = URI(baseUrl)
    private val server = URI(endpoint.scheme, null, host, endpoint.port, endpoint.path, null, null).toString()
    private val api = Retrofit.Builder()
        .baseUrl(server)
        .client(OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).addInterceptor { chain ->
            val token = sessions.read() ?: throw IOException("Session unavailable")
            chain.proceed(chain.request().newBuilder().header("Authorization", "Bearer $token").build())
        }.build())
        .addConverterFactory(GsonConverterFactory.create(
            GsonBuilder().setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES).create()
        ))
        .build().create(CommunityApi::class.java)

    suspend fun home(query: String, tag: String, sort: String) = api.home(query, tag, sort)

    suspend fun cabinet(owner: String) = api.cabinet(owner)
    suspend fun cabinetCover(uri: Uri): Boolean {
        val response = api.cabinetCover(AvatarInput(photo(uri)))
        if (response.code() == 404) return false
        check(response)
        return true
    }
    suspend fun editCabinet(body: CabinetEdit) = api.editCabinet(body)
    suspend fun addGoods(body: GoodsInput) = api.addGoods(body)
    suspend fun goods(item: String) = api.goods(item)
    suspend fun editGoods(item: String, body: GoodsInput) = check(api.editGoods(item, body))
    suspend fun likeGoods(item: String, liked: Boolean) = check(api.likeGoods(item, LikeInput(liked)))
    suspend fun deleteGoods(item: String) = check(api.deleteGoods(item))
    suspend fun comment(item: String, body: String) = check(api.comment(item, MessageInput(body)))
    suspend fun listings(scope: String, query: String = "", campus: Boolean = false) =
        api.listings(scope, query, campus)
    suspend fun publish(body: ListingInput) = api.publish(body)
    suspend fun listing(item: String) = api.listing(item)
    suspend fun favorite(item: String, saved: Boolean) = check(api.favorite(item, FavoriteInput(saved)))
    suspend fun archive(item: String) = check(api.archive(item))
    suspend fun inbox(): Inbox {
        val response = api.inbox()
        if (response.code() == 404) return Inbox(api.threads(), emptyList(), emptyList(), emptyList())
        check(response)
        return response.body() ?: throw IOException("Inbox unavailable")
    }
    suspend fun people(query: String) = api.people(query)
    suspend fun requestFriend(peer: String): Boolean {
        val response = api.requestFriend(peer)
        if (response.code() == 404) return false
        check(response)
        return true
    }
    suspend fun respondToFriend(peer: String, accepted: Boolean) = check(api.respondToFriend(peer, FriendResponse(accepted)))
    suspend fun readThread(peer: String, through: Long) = check(api.readThread(peer, ReadInput(through)))
    suspend fun readGoodsComments(item: String, through: Long) = check(api.readGoodsComments(item, ReadInput(through)))
    suspend fun chat(peer: String) = api.chat(peer)
    suspend fun send(peer: String, body: String) = check(api.send(peer, MessageInput(body)))
    suspend fun settings() = api.settings()
    suspend fun uploadAvatar(uri: Uri) = api.uploadAvatar(AvatarInput(photo(uri, avatar = true)))
    suspend fun displayName(name: String) = check(api.displayName(DisplayNameInput(name)))
    suspend fun changePassword(username: String, current: String, replacement: String) {
        check(api.changePassword(PasswordInput(current, replacement)))
        withContext(Dispatchers.IO) { sessions.rememberLogin(server, username, replacement) }
    }
    suspend fun school(school: String) = check(api.school(SchoolInput(school)))
    suspend fun block(peer: String, blocked: Boolean) = check(api.block(peer, BlockInput(blocked)))
    suspend fun report(kind: String, id: String, reason: String) =
        check(api.report(ReportInput(kind, id, reason)))

    suspend fun image(id: String): Bitmap? = withContext(Dispatchers.IO) {
        api.image(id).use { BitmapFactory.decodeStream(it.byteStream()) }
    }

    suspend fun preview(uri: Uri): Bitmap = withContext(Dispatchers.IO) {
        decodePhoto(uri, 400)
    }

    private fun decodePhoto(uri: Uri, maxSize: Int): Bitmap {
        val source = ImageDecoder.createSource(app.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val width = info.size.width
            val height = info.size.height
            val scale = (maxSize.toFloat() / maxOf(width, height)).coerceAtMost(1f)
            decoder.setTargetSize((width * scale).roundToInt().coerceAtLeast(1),
                (height * scale).roundToInt().coerceAtLeast(1))
        }
    }

    suspend fun photo(uri: Uri, avatar: Boolean = false): String = withContext(Dispatchers.IO) {
        val bitmap = decodePhoto(uri, if (avatar) 512 else 1400)
        val image = if (avatar) {
            val edge = minOf(bitmap.width, bitmap.height)
            Bitmap.createBitmap(bitmap, (bitmap.width - edge) / 2, (bitmap.height - edge) / 2, edge, edge)
        } else bitmap
        try {
            val output = ByteArrayOutputStream()
            if (!image.compress(Bitmap.CompressFormat.JPEG, 82, output) || output.size() > 2 * 1024 * 1024) {
                throw IOException("Unable to encode photo")
            }
            Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
        } finally {
            if (image !== bitmap) image.recycle()
            bitmap.recycle()
        }
    }

    private fun check(response: Response<*>) {
        if (!response.isSuccessful) throw HttpException(response)
    }
}
