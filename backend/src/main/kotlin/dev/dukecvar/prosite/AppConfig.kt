package dev.dukecvar.prosite

data class AppConfig(
    val port: Int,
    val dbUrl: String,
    val dbUser: String,
    val dbPassword: String,
    val staticDir: String,
    val siteUrl: String,
) {
    companion object {
        fun fromEnv(env: Map<String, String> = System.getenv()): AppConfig = AppConfig(
            port = env["PORT"]?.toInt() ?: 8080,
            dbUrl = env["DB_URL"] ?: "",
            dbUser = env["DB_USER"] ?: "",
            dbPassword = env["DB_PASSWORD"] ?: "",
            staticDir = env["STATIC_DIR"] ?: "/app/static",
            siteUrl = env["SITE_URL"] ?: "https://dukecvar.dev",
        )
    }
}
