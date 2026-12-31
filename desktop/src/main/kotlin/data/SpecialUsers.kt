package data

import java.security.MessageDigest

/**
 * Pure JVM mirror of ani.dantotsu.connections.anilist.SpecialUsers.
 */
object SpecialUsers {
    private val DEVELOPER_HASHES: Set<String> = setOf(
        "51cb69eed9e84dc99f6c1c7f82e838cd218377bb6e15de24a74609b4282c6337",
        "4fb9d244973f2c6dfd4ab107eb2b5992b9bb7e858e6c44229e5e26056f997f10",
    )

    fun isDeveloper(userId: Int?): Boolean {
        if (userId == null) return false
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("tsubaky-debug:$userId".toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return hex in DEVELOPER_HASHES
    }
}
