package community.goods.core.community

data class GoodsCard(
    val id: String, val ownerId: String, val username: String,
    val title: String, val note: String, val imageId: String, val avatarImage: String?,
)

data class Tag(val name: String, val uses: Int)
data class HomeFeed(val goods: List<GoodsCard>, val tags: List<Tag>, val matchingTags: List<Tag>)

data class Cabinet(
    val ownerId: String, val name: String, val username: String, val caption: String,
    val theme: String, val pinnedId: String?, val coverImage: String?,
    val items: List<Goods>, val tags: List<String>, val avatarImage: String?,
)

data class CabinetEdit(
    val name: String, val caption: String, val theme: String, val tags: List<String>,
    val coverId: String?, val pinnedId: String?, val order: List<String>,
)

data class Goods(
    val id: String, val ownerId: String, val imageId: String, val title: String,
    val note: String, val work: String, val character: String, val category: String,
    val comments: List<Comment>? = null, val tags: List<String>? = null,
    val imageIds: List<String>? = null,
)

data class Comment(val id: Long, val authorId: String, val username: String, val body: String, val avatarImage: String?)

data class GoodsInput(
    val photos: List<String>?, val note: String, val title: String,
    val work: String, val character: String, val category: String, val tags: List<String>,
)

data class Listing(
    val id: String, val sellerId: String, val seller: String, val title: String,
    val note: String, val imageId: String, val priceCents: Long?,
    val archived: Int, val saved: Int, val school: String, val avatarImage: String?,
    val imageIds: List<String>? = null,
)

data class ListingInput(val photos: List<String>, val title: String, val note: String, val priceCents: Long?)
data class IdResult(val id: String)
data class MessageInput(val body: String)
data class FavoriteInput(val saved: Boolean)
data class BlockInput(val blocked: Boolean)
data class AvatarInput(val photo: String)
data class SchoolInput(val school: String)
data class ReportInput(val kind: String, val targetId: String, val reason: String)

data class ThreadSummary(val peerId: String, val username: String, val body: String, val createdAt: Long, val avatarImage: String?)
data class Message(val id: Long, val senderId: String, val body: String, val createdAt: Long)
data class Chat(val peerId: String, val username: String, val items: List<Message>, val avatarImage: String?)
data class Settings(val school: String, val blocked: List<BlockedAccount>, val avatarImage: String?)
data class BlockedAccount(val peerId: String, val username: String)
