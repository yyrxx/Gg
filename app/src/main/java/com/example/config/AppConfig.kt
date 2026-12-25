package com.example.config

/**
 * الإعدادات المركزية لتطبيق Giti App.
 * لا تضع أبداً Client Secret هنا داخل التطبيق؛ استخدم خادماً وسيطاً (HTTPS Proxy) لتبادل رمز OAuth.
 */
object AppConfig {
    const val APP_NAME = "Giti App"
    const val APP_VERSION = "1.0.0"

    // بيانات المطور والحقوق
    const val DEVELOPER_NAME = "Hassan Jasim"
    const val COPYRIGHT_YEAR = "2026"
    const val COPYRIGHT_LINE = "© 2026 Hassan Jasim. All rights reserved."
    const val APP_REPO_URL = "https://github.com/yyrxx/giti-app"
    const val APP_RELEASES_URL = "https://github.com/yyrxx/giti-app/releases"
    const val CONTACT_EMAIL = "hdtvanlll@gmail.com"
    const val WHATSAPP_PHONE = "7844127211"
    const val WHATSAPP_URL = "https://wa.me/9647844127211"
    const val TELEGRAM_HANDLE = "yyr_x"
    const val TELEGRAM_URL = "https://t.me/yyr_x"

    // إعدادات GitHub OAuth Web Flow (بدون Device Flow)
    const val GITHUB_CLIENT_ID = "Ov23liUKDwwAr7NGAr0K"
    const val GITHUB_AUTHORIZE_URL = "https://github.com/login/oauth/authorize"
    const val GITHUB_API_BASE_URL = "https://api.github.com/"
    const val OAUTH_SCHEME = "gitiapp"
    const val OAUTH_HOST = "auth"
    const val OAUTH_PATH = "/callback"
    const val OAUTH_HTTPS_SCHEME = "https"
    const val OAUTH_HTTPS_HOST = "client-secret.hdtvanlll.workers.dev"
    const val OAUTH_HTTPS_PATH = "/callback"
    const val OAUTH_REDIRECT_URI = "https://client-secret.hdtvanlll.workers.dev/callback"
    const val OAUTH_SCOPES = "repo delete_repo read:user workflow"

    // رابط خادم تبادل رمز OAuth (Cloudflare Worker)
    // يستقبل POST JSON: {"code":"...","redirect_uri":"https://client-secret.hdtvanlll.workers.dev/callback"}
    // ويرجع JSON: {"access_token":"..."}
    const val DEFAULT_OAUTH_PROXY_URL = "https://client-secret.hdtvanlll.workers.dev/token"

    // حدود المحرر والرفع والحماية
    const val MAX_EDITOR_FILE_BYTES = 1 * 1024 * 1024 // 1 MB
    const val MAX_ZIP_ENTRIES = 10_000
    const val MAX_ZIP_UNCOMPRESSED_BYTES = 250L * 1024L * 1024L // 250 MB
    const val MAX_SINGLE_FILE_BYTES = 50L * 1024L * 1024L // 50 MB (GitHub blob limit practical guard)
    const val UPLOAD_CONCURRENCY_LIMIT = 6

    // ملفات ومجلدات مهملة يتم تجاهلها تلقائياً أثناء الرفع
    val IGNORED_SEGMENT_NAMES = setOf(
        "__MACOSX",
        ".DS_Store",
        "Thumbs.db",
        "desktop.ini",
        ".git"
    )

    val IGNORED_EXTENSIONS = setOf(
        "swp",
        "tmp"
    )
}
