package community.goods.core.community

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming

internal interface CommunityApi {
    @GET("community/feed")
    suspend fun home(@Query("q") query: String, @Query("tag") tag: String, @Query("sort") sort: String): HomeFeed

    @GET("community/cabinets/{id}")
    suspend fun cabinet(@Path("id") owner: String): Cabinet

    @PUT("community/cabinet/cover")
    suspend fun cabinetCover(@Body body: AvatarInput): Response<Unit>

    @PUT("community/cabinet")
    suspend fun editCabinet(@Body body: CabinetEdit): Cabinet

    @POST("community/goods")
    suspend fun addGoods(@Body body: GoodsInput): IdResult

    @GET("community/goods/{id}")
    suspend fun goods(@Path("id") item: String): Goods

    @PUT("community/goods/{id}")
    suspend fun editGoods(@Path("id") item: String, @Body body: GoodsInput): Response<Unit>

    @PUT("community/goods/{id}/like")
    suspend fun likeGoods(@Path("id") item: String, @Body body: LikeInput): Response<Unit>

    @DELETE("community/goods/{id}")
    suspend fun deleteGoods(@Path("id") item: String): Response<Unit>

    @POST("community/goods/{id}/comments")
    suspend fun comment(@Path("id") item: String, @Body body: MessageInput): Response<Unit>

    @Streaming
    @GET("community/images/{id}")
    suspend fun image(@Path("id") id: String): ResponseBody

    @GET("community/listings")
    suspend fun listings(
        @Query("scope") scope: String, @Query("q") query: String, @Query("campus") campus: Boolean,
    ): List<Listing>

    @POST("community/listings")
    suspend fun publish(@Body body: ListingInput): IdResult

    @GET("community/listings/{id}")
    suspend fun listing(@Path("id") item: String): Listing

    @PUT("community/listings/{id}/favorite")
    suspend fun favorite(@Path("id") item: String, @Body body: FavoriteInput): Response<Unit>

    @POST("community/listings/{id}/archive")
    suspend fun archive(@Path("id") item: String): Response<Unit>

    @GET("community/inbox")
    suspend fun inbox(): Response<Inbox>

    @GET("community/threads")
    suspend fun threads(): List<ThreadSummary>

    @GET("community/people")
    suspend fun people(@Query("q") query: String): List<Contact>

    @PUT("community/friends/{id}/request")
    suspend fun requestFriend(@Path("id") peer: String): Response<Unit>

    @PUT("community/friends/{id}/response")
    suspend fun respondToFriend(@Path("id") peer: String, @Body body: FriendResponse): Response<Unit>

    @PUT("community/threads/{id}/read")
    suspend fun readThread(@Path("id") peer: String, @Body body: ReadInput): Response<Unit>

    @PUT("community/goods/{id}/comments/read")
    suspend fun readGoodsComments(@Path("id") item: String, @Body body: ReadInput): Response<Unit>

    @GET("community/threads/{id}")
    suspend fun chat(@Path("id") peer: String): Chat

    @POST("community/threads/{id}")
    suspend fun send(@Path("id") peer: String, @Body body: MessageInput): Response<Unit>

    @GET("community/settings")
    suspend fun settings(): Settings

    @PUT("community/settings/avatar")
    suspend fun uploadAvatar(@Body body: AvatarInput): IdResult

    @PUT("community/settings/name")
    suspend fun displayName(@Body body: DisplayNameInput): Response<Unit>

    @PUT("community/settings/password")
    suspend fun changePassword(@Body body: PasswordInput): Response<Unit>

    @PUT("community/settings/school")
    suspend fun school(@Body body: SchoolInput): Response<Unit>

    @PUT("community/blocks/{id}")
    suspend fun block(@Path("id") peer: String, @Body body: BlockInput): Response<Unit>

    @POST("community/reports")
    suspend fun report(@Body body: ReportInput): Response<Unit>
}
