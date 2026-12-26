package com.example.data

import android.net.Uri
import android.util.Base64
import com.example.config.AppConfig
import com.example.model.AuthMethod
import com.example.model.GitHubBranch
import com.example.model.GitHubRepo
import com.example.model.GitHubUser
import com.example.model.RepoItemType
import com.example.model.RepoTreeItem
import com.example.utils.RepoPathUtils
import com.squareup.moshi.JsonWriter
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.Buffer
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.IOException
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

class GitHubRepository(
    val tokenStore: SecureTokenStore
) {
    @Volatile
    private var currentUserLogin: String? = null

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val token = tokenStore.getToken()
            val builder = chain.request().newBuilder()
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "GitiApp-Android/1.0")
            if (!token.isNullOrBlank()) {
                builder.header("Authorization", "Bearer $token")
            }
            chain.proceed(builder.build())
        }
        .build()

    // عميل HTTP منفصل لخادم OAuth Proxy بدون إرسال توكن GitHub
    private val proxyHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    val api: GitHubApiService = Retrofit.Builder()
        .baseUrl(AppConfig.GITHUB_API_BASE_URL)
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(GitHubApiService::class.java)

    fun hasSavedSession(): Boolean = !tokenStore.getToken().isNullOrBlank()

    fun getCurrentAuthMethod(): AuthMethod = tokenStore.getAuthMethod()

    fun generateOAuthAuthorizeUri(): Uri {
        val randomBytes = ByteArray(24)
        SecureRandom().nextBytes(randomBytes)
        val state = Base64.encodeToString(randomBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        tokenStore.savePendingOAuthState(state)

        return Uri.parse(AppConfig.GITHUB_AUTHORIZE_URL).buildUpon()
            .appendQueryParameter("client_id", AppConfig.GITHUB_CLIENT_ID)
            .appendQueryParameter("redirect_uri", AppConfig.OAUTH_REDIRECT_URI)
            .appendQueryParameter("scope", AppConfig.OAUTH_SCOPES)
            .appendQueryParameter("state", state)
            .build()
    }

    fun isValidHttpsUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith("https://")) return false
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return false
        return !uri.host.isNullOrBlank()
    }

    fun verifyAndConsumeOAuthState(receivedState: String?): Boolean {
        val expected = tokenStore.consumePendingOAuthState()
        return !expected.isNullOrBlank() && expected == receivedState
    }

    fun normalizeProxyTokenUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.endsWith("/token")) return trimmed
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return trimmed
        val path = uri.path.orEmpty()
        return if (path.isBlank() || path == "/") "$trimmed/token" else trimmed
    }

    data class OAuthTokenBundle(
        val accessToken: String,
        val refreshToken: String? = null,
        val expiresInSeconds: Long? = null
    )

    sealed interface OAuthRefreshResult {
        data object Refreshed : OAuthRefreshResult
        data object NoRefreshToken : OAuthRefreshResult
        data object Rejected : OAuthRefreshResult
        data class TransientError(val cause: Throwable) : OAuthRefreshResult
    }

    suspend fun exchangeOAuthCodeViaProxy(
        proxyUrl: String,
        code: String
    ): String = exchangeOAuthCodeViaProxyBundle(proxyUrl, code).accessToken

    suspend fun exchangeOAuthCodeViaProxyBundle(
        proxyUrl: String,
        code: String
    ): OAuthTokenBundle = withContext(Dispatchers.IO) {
        val normalizedUrl = normalizeProxyTokenUrl(proxyUrl)
        if (!isValidHttpsUrl(normalizedUrl)) {
            throw IllegalArgumentException("Proxy URL must start with https://")
        }
        val reqAdapter = moshi.adapter(OAuthProxyRequest::class.java)
        val jsonBody = reqAdapter.toJson(
            OAuthProxyRequest(
                code = code,
                redirectUri = AppConfig.OAUTH_REDIRECT_URI,
                clientId = AppConfig.GITHUB_CLIENT_ID
            )
        )
        postOAuthProxy(normalizedUrl, jsonBody)
    }

    suspend fun refreshOAuthTokenViaProxy(
        proxyUrl: String,
        refreshToken: String
    ): OAuthTokenBundle = withContext(Dispatchers.IO) {
        val normalizedUrl = normalizeProxyTokenUrl(proxyUrl)
        if (!isValidHttpsUrl(normalizedUrl)) {
            throw IllegalArgumentException("Proxy URL must start with https://")
        }
        val reqAdapter = moshi.adapter(OAuthRefreshProxyRequest::class.java)
        val jsonBody = reqAdapter.toJson(
            OAuthRefreshProxyRequest(
                refreshToken = refreshToken,
                clientId = AppConfig.GITHUB_CLIENT_ID
            )
        )
        postOAuthProxy(normalizedUrl, jsonBody)
    }

    private fun postOAuthProxy(normalizedUrl: String, jsonBody: String): OAuthTokenBundle {
        val resAdapter = moshi.adapter(OAuthProxyResponse::class.java)
        val request = Request.Builder()
            .url(normalizedUrl)
            .post(jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("Accept", "application/json")
            .build()

        proxyHttpClient.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty().trim()
            if (!response.isSuccessful) {
                val errParsed = runCatching { resAdapter.fromJson(raw) }.getOrNull()
                val detail = errParsed?.errorDescription ?: errParsed?.error ?: raw.take(120)
                throw IOException("OAuth Proxy HTTP ${response.code}${if (detail.isNotBlank()) ": $detail" else ""}")
            }
            val parsed = runCatching { resAdapter.fromJson(raw) }.getOrNull()
            val tokenFromJson = parsed?.accessToken?.takeIf { it.isNotBlank() }
            if (tokenFromJson != null) {
                return OAuthTokenBundle(
                    accessToken = tokenFromJson,
                    refreshToken = parsed.refreshToken?.takeIf { it.isNotBlank() },
                    expiresInSeconds = parsed.expiresIn
                )
            }

            // احتياط في حال أعاد الخادم صيغة form-urlencoded
            if (raw.contains("access_token=")) {
                val fakeUri = Uri.parse("https://local/?$raw")
                val formToken = fakeUri.getQueryParameter("access_token")?.takeIf { it.isNotBlank() }
                if (formToken != null) {
                    val formRefresh = fakeUri.getQueryParameter("refresh_token")?.takeIf { it.isNotBlank() }
                    val formExpires = fakeUri.getQueryParameter("expires_in")?.toLongOrNull()
                    return OAuthTokenBundle(
                        accessToken = formToken,
                        refreshToken = formRefresh,
                        expiresInSeconds = formExpires
                    )
                }
            }

            throw IOException(parsed?.errorDescription ?: parsed?.error ?: "Missing access_token")
        }
    }

    suspend fun refreshOAuthSessionIfPossible(proxyUrl: String): OAuthRefreshResult =
        withContext(Dispatchers.IO) {
            if (tokenStore.getAuthMethod() != AuthMethod.OAUTH) {
                return@withContext OAuthRefreshResult.NoRefreshToken
            }
            val refreshToken = tokenStore.getRefreshToken()
                ?: return@withContext OAuthRefreshResult.NoRefreshToken
            try {
                val refreshed = refreshOAuthTokenViaProxy(proxyUrl, refreshToken)
                // GitHub rotates refresh tokens on every use; save the new pair immediately.
                tokenStore.saveSession(
                    token = refreshed.accessToken,
                    method = AuthMethod.OAUTH,
                    refreshToken = refreshed.refreshToken ?: refreshToken,
                    expiresInSeconds = refreshed.expiresInSeconds
                )
                OAuthRefreshResult.Refreshed
            } catch (e: IOException) {
                val msg = e.message.orEmpty().lowercase()
                val rejected = msg.contains("invalid_grant") ||
                    msg.contains("bad_refresh_token") ||
                    msg.contains("http 401") ||
                    msg.contains("http 403")
                if (rejected) OAuthRefreshResult.Rejected else OAuthRefreshResult.TransientError(e)
            } catch (e: Exception) {
                OAuthRefreshResult.TransientError(e)
            }
        }

    suspend fun fetchCurrentUser(): GitHubUser = withContext(Dispatchers.IO) {
        val dto = api.getCurrentUser()
        currentUserLogin = dto.login
        GitHubUser(
            id = dto.id,
            login = dto.login,
            name = dto.name,
            avatarUrl = dto.avatarUrl,
            email = dto.email,
            publicRepos = dto.publicRepos,
            totalPrivateRepos = dto.totalPrivateRepos,
            authMethod = tokenStore.getAuthMethod()
        )
    }

    suspend fun verifyAndSavePat(token: String): GitHubUser = withContext(Dispatchers.IO) {
        val previousToken = tokenStore.getToken()
        val previousMethod = tokenStore.getAuthMethod()
        val previousRefresh = tokenStore.getRefreshToken()
        tokenStore.saveSession(token.trim(), AuthMethod.PAT)
        try {
            fetchCurrentUser()
        } catch (e: Exception) {
            if (!previousToken.isNullOrBlank()) {
                tokenStore.saveSession(previousToken, previousMethod, refreshToken = previousRefresh)
            } else {
                tokenStore.clearSession()
            }
            throw e
        }
    }

    suspend fun verifyAndSaveOAuthToken(token: String): GitHubUser =
        verifyAndSaveOAuthTokenBundle(OAuthTokenBundle(accessToken = token))

    suspend fun verifyAndSaveOAuthTokenBundle(bundle: OAuthTokenBundle): GitHubUser =
        withContext(Dispatchers.IO) {
            tokenStore.saveSession(
                token = bundle.accessToken.trim(),
                method = AuthMethod.OAUTH,
                refreshToken = bundle.refreshToken,
                expiresInSeconds = bundle.expiresInSeconds
            )
            try {
                fetchCurrentUser()
            } catch (e: Exception) {
                tokenStore.clearSession()
                throw e
            }
        }

    fun signOut() {
        currentUserLogin = null
        tokenStore.clearSession()
    }

    private fun mapRepoDto(dto: GitHubRepoDto): GitHubRepo {
        val canAdmin = dto.permissions?.admin
            ?: currentUserLogin?.equals(dto.owner.login, ignoreCase = true)
            ?: false
        return GitHubRepo(
            id = dto.id,
            name = dto.name,
            fullName = dto.fullName,
            ownerLogin = dto.owner.login,
            description = dto.description,
            isPrivate = dto.isPrivate,
            defaultBranch = dto.defaultBranch.ifBlank { "main" },
            language = dto.language,
            stargazersCount = dto.stargazersCount,
            sizeKb = dto.size,
            updatedAt = dto.updatedAt,
            htmlUrl = dto.htmlUrl,
            canAdmin = canAdmin
        )
    }

    suspend fun fetchRepositories(): List<GitHubRepo> = withContext(Dispatchers.IO) {
        val all = mutableListOf<GitHubRepo>()
        var page = 1
        while (page <= 10) {
            val batch = api.getUserRepos(page = page)
            all.addAll(batch.map(::mapRepoDto))
            if (batch.size < 100) break
            page++
        }
        all
    }

    suspend fun createRepository(
        name: String,
        description: String?,
        isPrivate: Boolean,
        autoInit: Boolean
    ): GitHubRepo = withContext(Dispatchers.IO) {
        val dto = api.createRepo(
            CreateRepoRequest(
                name = name.trim(),
                description = description?.trim()?.takeIf { it.isNotBlank() },
                isPrivate = isPrivate,
                autoInit = autoInit
            )
        )
        mapRepoDto(dto)
    }

    suspend fun renameRepository(
        owner: String,
        repo: String,
        newName: String
    ): GitHubRepo = withContext(Dispatchers.IO) {
        val dto = api.updateRepo(
            owner = owner,
            repo = repo,
            request = UpdateRepoRequest(name = newName.trim())
        )
        mapRepoDto(dto)
    }

    suspend fun updateRepositoryVisibility(
        owner: String,
        repo: String,
        isPrivate: Boolean
    ): GitHubRepo = withContext(Dispatchers.IO) {
        val dto = api.updateRepo(
            owner = owner,
            repo = repo,
            request = UpdateRepoRequest(isPrivate = isPrivate)
        )
        mapRepoDto(dto)
    }

    suspend fun renameDefaultBranch(
        repo: GitHubRepo,
        newBranchName: String
    ): GitHubRepo = withContext(Dispatchers.IO) {
        val currentBranch = repo.defaultBranch.ifBlank { "main" }
        val targetBranch = newBranchName.trim()
        val renamed = api.renameBranch(
            owner = repo.ownerLogin,
            repo = repo.name,
            branch = encodePathSegments(currentBranch),
            request = RenameBranchRequest(newName = targetBranch)
        )
        repo.copy(defaultBranch = renamed.name.ifBlank { targetBranch })
    }

    suspend fun deleteRepository(owner: String, repo: String) = withContext(Dispatchers.IO) {
        val response = api.deleteRepo(owner, repo)
        if (!response.isSuccessful) {
            throw HttpException(response)
        }
    }

    suspend fun fetchBranches(owner: String, repo: String): List<GitHubBranch> =
        withContext(Dispatchers.IO) {
            runCatching {
                api.getBranches(owner, repo).map { GitHubBranch(it.name, it.commit.sha) }
            }.getOrDefault(emptyList())
        }

    suspend fun fetchFullTree(
        owner: String,
        repo: String,
        branch: String
    ): List<RepoTreeItem> = withContext(Dispatchers.IO) {
        val ref = try {
            api.getBranchRef(owner, repo, encodePathSegments(branch))
        } catch (e: HttpException) {
            // مستودع فارغ (409 أو 404)
            if (e.code() == 409 || e.code() == 404) return@withContext emptyList()
            throw e
        }
        val commit = api.getCommit(owner, repo, ref.refObject.sha)
        val treeResponse = api.getTree(owner, repo, commit.tree.sha, recursive = 1)
        treeResponse.tree.mapNotNull { entry ->
            val sha = entry.sha ?: return@mapNotNull null
            val type = when (entry.type) {
                "tree" -> RepoItemType.DIR
                "blob" -> RepoItemType.FILE
                else -> return@mapNotNull null
            }
            RepoTreeItem(
                path = entry.path,
                name = entry.path.substringAfterLast('/'),
                type = type,
                sizeBytes = entry.size ?: 0L,
                sha = sha
            )
        }
    }

    suspend fun fetchTextFile(
        owner: String,
        repo: String,
        branch: String,
        path: String
    ): Pair<String, RepoContentDto> = withContext(Dispatchers.IO) {
        val dto = api.getFileContent(owner, repo, encodePathSegments(path), branch)
        if (dto.size > AppConfig.MAX_EDITOR_FILE_BYTES) {
            throw BinaryOrLargeFileException(isTooLarge = true)
        }
        val rawBase64 = dto.content?.replace("\n", "")?.replace("\r", "")
            ?: throw BinaryOrLargeFileException(isTooLarge = dto.size > AppConfig.MAX_EDITOR_FILE_BYTES)
        val bytes = Base64.decode(rawBase64, Base64.DEFAULT)
        if (bytes.size > AppConfig.MAX_EDITOR_FILE_BYTES) {
            throw BinaryOrLargeFileException(isTooLarge = true)
        }
        if (looksBinary(bytes)) {
            throw BinaryOrLargeFileException(isTooLarge = false)
        }
        Pair(String(bytes, Charsets.UTF_8), dto)
    }

    suspend fun saveTextFile(
        owner: String,
        repo: String,
        branch: String,
        path: String,
        content: String,
        commitMessage: String,
        existingSha: String?
    ): String? = withContext(Dispatchers.IO) {
        val base64Content = Base64.encodeToString(content.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val res = api.putFileContent(
            owner = owner,
            repo = repo,
            path = encodePathSegments(path),
            request = PutContentRequest(
                message = commitMessage.ifBlank { "Update $path via Giti App" },
                content = base64Content,
                branch = branch,
                sha = existingSha
            )
        )
        res.commit?.sha
    }

    suspend fun deleteFile(
        owner: String,
        repo: String,
        branch: String,
        path: String,
        sha: String,
        commitMessage: String
    ) = withContext(Dispatchers.IO) {
        api.deleteFileContent(
            owner = owner,
            repo = repo,
            path = encodePathSegments(path),
            request = DeleteContentRequest(
                message = commitMessage.ifBlank { "Delete $path via Giti App" },
                sha = sha,
                branch = branch
            )
        )
    }

    /**
     * حذف مجلد بالكامل بشكل شجري ومتكرر في Commit واحد باستخدام Git Data API
     * (إرسال جميع ملفات المجلد بقيمة `"sha": null` صريحة داخل شجرة مبنية على base_tree).
     */
    suspend fun deleteFolderRecursively(
        owner: String,
        repo: String,
        branch: String,
        folderPath: String,
        allTreeItems: List<RepoTreeItem>,
        commitMessage: String
    ): Int = withContext(Dispatchers.IO) {
        val prefix = RepoPathUtils.normalizePath(folderPath) + "/"
        val filesToDelete = allTreeItems.filter {
            it.type == RepoItemType.FILE && it.path.startsWith(prefix)
        }
        if (filesToDelete.isEmpty()) return@withContext 0

        val entries = filesToDelete.map { file ->
            CreateTreeEntryRequest(
                path = file.path,
                mode = "100644",
                type = "blob",
                sha = null
            )
        }
        commitTreeEntries(
            owner = owner,
            repo = repo,
            branch = branch,
            entries = entries,
            commitMessage = commitMessage.ifBlank { "Delete folder $folderPath via Giti App" }
        )
        filesToDelete.size
    }

    /**
     * إعادة تسمية أو نقل ملف في Commit واحد ذرّي عبر Git Data API
     * مع إرسال `"sha": null` صريحة للمسار القديم حتى يُحذف فعلياً في GitHub.
     */
    suspend fun renameFile(
        owner: String,
        repo: String,
        branch: String,
        oldPath: String,
        newPath: String,
        fileSha: String,
        commitMessage: String
    ) = withContext(Dispatchers.IO) {
        val cleanOld = RepoPathUtils.normalizePath(oldPath)
        val cleanNew = RepoPathUtils.normalizePath(newPath)
        if (cleanNew.isBlank() || cleanNew == cleanOld) return@withContext

        commitTreeEntries(
            owner = owner,
            repo = repo,
            branch = branch,
            entries = listOf(
                CreateTreeEntryRequest(path = cleanNew, mode = "100644", type = "blob", sha = fileSha),
                CreateTreeEntryRequest(path = cleanOld, mode = "100644", type = "blob", sha = null)
            ),
            commitMessage = commitMessage.ifBlank { "Rename $cleanOld to $cleanNew via Giti App" }
        )
    }

    /**
     * نقل مجلد كامل (جميع الملفات الداخلية مع الحفاظ على البنية الشجرية) في Commit واحد ذرّي.
     */
    suspend fun moveFolder(
        owner: String,
        repo: String,
        branch: String,
        moveMapping: List<Pair<RepoTreeItem, String>>,
        conflictingFilePathsToClear: List<String> = emptyList(),
        commitMessage: String
    ): Int = withContext(Dispatchers.IO) {
        if (moveMapping.isEmpty()) return@withContext 0
        val entries = mutableListOf<CreateTreeEntryRequest>()

        // إزالة المسارات القديمة أولاً بقيمة sha = null
        val newPathsSet = moveMapping.map { it.second }.toSet()
        conflictingFilePathsToClear
            .filter { it !in newPathsSet }
            .forEach { conflictPath ->
                entries.add(
                    CreateTreeEntryRequest(path = conflictPath, mode = "100644", type = "blob", sha = null)
                )
            }
        moveMapping.forEach { (item, _) ->
            if (item.path !in newPathsSet) {
                entries.add(
                    CreateTreeEntryRequest(path = item.path, mode = "100644", type = "blob", sha = null)
                )
            }
        }
        // إضافة الملفات في مواقعها الجديدة بنفس الـ Blob SHA بدون إعادة رفع البيانات
        moveMapping.forEach { (item, newPath) ->
            entries.add(
                CreateTreeEntryRequest(path = newPath, mode = "100644", type = "blob", sha = item.sha)
            )
        }

        commitTreeEntries(
            owner = owner,
            repo = repo,
            branch = branch,
            entries = entries,
            commitMessage = commitMessage.ifBlank { "Move folder via Giti App" }
        )
        moveMapping.size
    }

    private suspend fun commitTreeEntries(
        owner: String,
        repo: String,
        branch: String,
        entries: List<CreateTreeEntryRequest>,
        commitMessage: String
    ) {
        val ref = api.getBranchRef(owner, repo, encodePathSegments(branch))
        val headCommit = api.getCommit(owner, repo, ref.refObject.sha)
        val rawJson = serializeCreateTreeRequest(
            CreateTreeRequest(
                baseTree = headCommit.tree.sha,
                tree = entries
            )
        )
        val newTree = api.createTreeRaw(
            owner = owner,
            repo = repo,
            body = rawJson.toRequestBody("application/json; charset=utf-8".toMediaType())
        )
        val newCommit = api.createCommit(
            owner = owner,
            repo = repo,
            request = CreateCommitRequest(
                message = commitMessage,
                tree = newTree.sha,
                parents = listOf(headCommit.sha)
            )
        )
        api.updateBranchRef(
            owner = owner,
            repo = repo,
            branch = encodePathSegments(branch),
            request = UpdateRefRequest(sha = newCommit.sha, force = false)
        )
    }

    private fun looksBinary(bytes: ByteArray): Boolean {
        val sampleSize = minOf(bytes.size, 8192)
        var nonPrintable = 0
        for (i in 0 until sampleSize) {
            val b = bytes[i].toInt() and 0xFF
            if (b == 0) return true
            if (b < 0x09 || (b in 0x0E..0x1F)) nonPrintable++
        }
        return sampleSize > 0 && (nonPrintable.toDouble() / sampleSize) > 0.15
    }

    companion object {
        fun encodePathSegments(path: String): String {
            return path.trim('/')
                .split('/')
                .filter { it.isNotEmpty() }
                .joinToString("/") { segment ->
                    URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
                }
        }

        /**
         * يبني JSON لطلب GitHub POST /git/trees بشكل صريح:
         * - يحذف `base_tree` إذا كان null.
         * - يُرسل `"sha":null` صراحةً لإزالة الملفات القديمة عند إعادة التسمية أو النقل أو الحذف.
         */
        fun serializeCreateTreeRequest(request: CreateTreeRequest): String {
            val buffer = Buffer()
            val writer = JsonWriter.of(buffer)
            writer.serializeNulls = true
            writer.beginObject()
            if (request.baseTree != null) {
                writer.name("base_tree").value(request.baseTree)
            }
            writer.name("tree")
            writer.beginArray()
            request.tree.forEach { entry ->
                writer.beginObject()
                writer.name("path").value(entry.path)
                writer.name("mode").value(entry.mode)
                writer.name("type").value(entry.type)
                writer.name("sha")
                if (entry.sha == null) {
                    writer.nullValue()
                } else {
                    writer.value(entry.sha)
                }
                writer.endObject()
            }
            writer.endArray()
            writer.endObject()
            writer.flush()
            return buffer.readUtf8()
        }
    }
}
