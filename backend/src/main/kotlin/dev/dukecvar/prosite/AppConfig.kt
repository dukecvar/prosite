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
            port = env["PORT"]?.let { raw ->
                raw.trim().toIntOrNull() ?: throw IllegalStateException("PORT must be an integer, got \"$raw\"")
            } ?: 8080,
            dbUrl = env["DB_URL"]?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("DB_URL is required (e.g. jdbc:postgresql://localhost:5432/prosite)"),
            dbUser = env["DB_USER"] ?: "",
            dbPassword = env["DB_PASSWORD"] ?: "",
            staticDir = env["STATIC_DIR"] ?: "/app/static",
            siteUrl = env["SITE_URL"] ?: "https://dukecvar.dev",
        )
    }
}
