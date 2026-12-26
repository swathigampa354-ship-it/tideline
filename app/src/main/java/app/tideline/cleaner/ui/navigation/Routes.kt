package app.tideline.cleaner.ui.navigation

/** All navigation targets in one place so nothing is a dead end. */
object Routes {
    const val ONBOARDING = "onboarding"
    const val PERMISSIONS = "permissions"
    const val HOME = "home"
    const val MONTHS = "months"
    const val SWIPE = "swipe?category={category}&month={month}&extra={extra}&title={title}"
    const val REVIEW = "review?scope={scope}&title={title}"
    const val RESULT = "result"
    const val GALLERY = "gallery?source={source}&value={value}&title={title}"
    const val ALBUMS = "albums"
    const val SEARCH = "search"
    const val DUPLICATES = "duplicates?mode={mode}"
    const val ON_THIS_DAY = "onThisDay"
    const val HISTORY = "history"
    const val STATS = "stats"
    const val STORAGE = "storage"
    const val SETTINGS = "settings"
    const val PRIVACY = "settings/privacy"
    const val TERMS = "settings/terms"
    const val HELP = "settings/help"
    const val SUPPORT = "settings/support"
    const val PERMISSION_HELP = "settings/permissions"
    const val PAYWALL = "paywall"
    const val RESTORE = "paywall/restore"
    const val SECRET_SETUP = "secret/setup"
    const val SECRET_UNLOCK = "secret/unlock"
    const val SECRET_GALLERY = "secret/gallery"
    const val PREVIEW = "preview?mediaId={mediaId}"
    const val ERROR = "error?message={message}"

    fun swipe(category: String, title: String, month: String? = null, extra: String? = null): String =
        "swipe?category=${enc(category)}&month=${enc(month ?: "")}&extra=${enc(extra ?: "")}&title=${enc(title)}"

    fun review(scope: String, title: String): String = "review?scope=${enc(scope)}&title=${enc(title)}"

    fun gallery(source: String, value: String = "", title: String): String =
        "gallery?source=${enc(source)}&value=${enc(value)}&title=${enc(title)}"

    fun preview(mediaId: Long): String = "preview?mediaId=$mediaId"

    fun duplicates(mode: String = "exact"): String = "duplicates?mode=$mode"

    fun error(message: String): String = "error?message=${enc(message)}"

    private fun enc(value: String): String = java.net.URLEncoder.encode(value, "UTF-8")
}
