package com.example.data.github

import com.example.data.model.GitHubPrPayload
import com.example.data.model.GitHubPrSummaryItem
import com.example.data.model.PrFileChange
import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import android.util.Base64
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class GitHubUserDto(
    @Json(name = "login") val login: String = "unknown",
    @Json(name = "name") val name: String? = null,
    @Json(name = "avatar_url") val avatarUrl: String = ""
)

data class GitHubBranchRefDto(
    @Json(name = "ref") val ref: String = "",
    @Json(name = "sha") val sha: String = "",
    @Json(name = "repo") val repo: GitHubRepoDto? = null
)

data class GitHubPullRequestDto(
    @Json(name = "number") val number: Int = 0,
    @Json(name = "title") val title: String = "",
    @Json(name = "body") val body: String? = null,
    @Json(name = "state") val state: String = "open",
    @Json(name = "draft") val draft: Boolean = false,
    @Json(name = "html_url") val htmlUrl: String = "",
    @Json(name = "updated_at") val updatedAt: String = "",
    @Json(name = "merged_at") val mergedAt: String? = null,
    @Json(name = "additions") val additions: Int = 0,
    @Json(name = "deletions") val deletions: Int = 0,
    @Json(name = "changed_files") val changedFiles: Int = 0,
    @Json(name = "user") val user: GitHubUserDto? = null,
    @Json(name = "head") val head: GitHubBranchRefDto? = null,
    @Json(name = "base") val base: GitHubBranchRefDto? = null
)

data class GitHubPrFileDto(
    @Json(name = "filename") val filename: String = "",
    @Json(name = "status") val status: String = "modified",
    @Json(name = "additions") val additions: Int = 0,
    @Json(name = "deletions") val deletions: Int = 0,
    @Json(name = "patch") val patch: String? = null
)

data class GitHubRepoDto(
    @Json(name = "name") val name: String = "",
    @Json(name = "full_name") val fullName: String = "",
    @Json(name = "description") val description: String? = null,
    @Json(name = "default_branch") val defaultBranch: String = "main",
    @Json(name = "private") val isPrivateRepo: Boolean = false,
    @Json(name = "open_issues_count") val openIssuesCount: Int = 0,
    @Json(name = "owner") val owner: GitHubUserDto? = null
)

data class GitHubSearchIssuesResponseDto(
    @Json(name = "items") val items: List<GitHubSearchIssueItemDto> = emptyList()
)

data class GitHubSearchIssueItemDto(
    @Json(name = "number") val number: Int = 0,
    @Json(name = "title") val title: String = "",
    @Json(name = "state") val state: String = "open",
    @Json(name = "draft") val draft: Boolean = false,
    @Json(name = "html_url") val htmlUrl: String = "",
    @Json(name = "updated_at") val updatedAt: String = "",
    @Json(name = "repository_url") val repositoryUrl: String = "",
    @Json(name = "user") val user: GitHubUserDto? = null
)

data class GitHubUserRepoSummary(
    val owner: String,
    val name: String,
    val fullName: String,
    val description: String,
    val defaultBranch: String,
    val privateRepo: Boolean
)

data class GitHubFileContentDto(
    @Json(name = "name") val name: String = "",
    @Json(name = "path") val path: String = "",
    @Json(name = "sha") val sha: String = "",
    @Json(name = "size") val size: Int = 0,
    @Json(name = "encoding") val encoding: String = "base64",
    @Json(name = "content") val content: String? = null
)

data class GitHubCommitFileRequestDto(
    @Json(name = "message") val message: String,
    @Json(name = "content") val content: String,
    @Json(name = "sha") val sha: String? = null,
    @Json(name = "branch") val branch: String
)

data class GitHubCommitDetailDto(
    @Json(name = "sha") val sha: String = "",
    @Json(name = "html_url") val htmlUrl: String = "",
    @Json(name = "message") val message: String = ""
)

data class GitHubCommitFileResponseDto(
    @Json(name = "commit") val commit: GitHubCommitDetailDto? = null
)

data class GitHubRepoFileSnapshot(
    val path: String,
    val sha: String,
    val content: String
)

data class GitHubFileCommitResult(
    val path: String,
    val commitSha: String,
    val htmlUrl: String
)

interface GitHubRestApi {
    @GET("user")
    suspend fun getAuthenticatedUser(
        @Header("Authorization") authHeader: String
    ): GitHubUserDto

    @GET("user/repos")
    suspend fun listAuthenticatedUserRepos(
        @Query("sort") sort: String = "updated",
        @Query("per_page") perPage: Int = 30,
        @Query("affiliation") affiliation: String = "owner,collaborator,organization_member",
        @Header("Authorization") authHeader: String
    ): List<GitHubRepoDto>

    @GET("search/issues")
    suspend fun searchPullRequests(
        @Query("q") query: String,
        @Query("sort") sort: String = "updated",
        @Query("per_page") perPage: Int = 20,
        @Header("Authorization") authHeader: String
    ): GitHubSearchIssuesResponseDto

    @GET("repos/{owner}/{repo}")
    suspend fun getRepository(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Header("Authorization") authHeader: String? = null
    ): GitHubRepoDto

    @GET("repos/{owner}/{repo}/pulls")
    suspend fun listPullRequests(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Query("state") state: String = "open",
        @Query("sort") sort: String = "updated",
        @Query("direction") direction: String = "desc",
        @Query("per_page") perPage: Int = 15,
        @Header("Authorization") authHeader: String? = null
    ): List<GitHubPullRequestDto>

    @GET("repos/{owner}/{repo}/pulls/{pull_number}")
    suspend fun getPullRequest(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("pull_number") pullNumber: Int,
        @Header("Authorization") authHeader: String? = null
    ): GitHubPullRequestDto

    @GET("repos/{owner}/{repo}/pulls/{pull_number}/files")
    suspend fun getPullRequestFiles(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("pull_number") pullNumber: Int,
        @Query("per_page") perPage: Int = 30,
        @Header("Authorization") authHeader: String? = null
    ): List<GitHubPrFileDto>

    @GET("repos/{owner}/{repo}/contents/{path}")
    suspend fun getFileContents(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path(value = "path", encoded = true) encodedPath: String,
        @Query("ref") ref: String,
        @Header("Authorization") authHeader: String? = null
    ): GitHubFileContentDto

    @PUT("repos/{owner}/{repo}/contents/{path}")
    suspend fun updateFileContents(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path(value = "path", encoded = true) encodedPath: String,
        @Body request: GitHubCommitFileRequestDto,
        @Header("Authorization") authHeader: String
    ): GitHubCommitFileResponseDto
}

sealed interface ParsedGitHubTarget {
    data class PullRequest(val owner: String, val repo: String, val number: Int) : ParsedGitHubTarget
    data class Repository(val owner: String, val repo: String) : ParsedGitHubTarget
}

object GitHubTargetParser {
    private val prUrlRegex = Regex(
        """(?:https?://)?(?:www\.)?github\.com/([A-Za-z0-9_.\-]+)/([A-Za-z0-9_.\-]+)/pull/(\d+)"""
    )
    private val prShorthandRegex = Regex(
        """^([A-Za-z0-9_.\-]+)/([A-Za-z0-9_.\-]+)#(\d+)$"""
    )
    private val repoUrlRegex = Regex(
        """(?:https?://)?(?:www\.)?github\.com/([A-Za-z0-9_.\-]+)/([A-Za-z0-9_.\-]+)/?$"""
    )
    private val repoShorthandRegex = Regex(
        """^([A-Za-z0-9_.\-]+)/([A-Za-z0-9_.\-]+)$"""
    )

    fun parse(rawInput: String): ParsedGitHubTarget? {
        val input = rawInput.trim()
        if (input.isEmpty()) return null

        prUrlRegex.find(input)?.let { m ->
            val number = m.groupValues[3].toIntOrNull() ?: return null
            return ParsedGitHubTarget.PullRequest(
                owner = m.groupValues[1],
                repo = m.groupValues[2].removeSuffix(".git"),
                number = number
            )
        }
        prShorthandRegex.matchEntire(input)?.let { m ->
            val number = m.groupValues[3].toIntOrNull() ?: return null
            return ParsedGitHubTarget.PullRequest(m.groupValues[1], m.groupValues[2], number)
        }
        repoUrlRegex.find(input)?.let { m ->
            return ParsedGitHubTarget.Repository(
                owner = m.groupValues[1],
                repo = m.groupValues[2].removeSuffix(".git")
            )
        }
        repoShorthandRegex.matchEntire(input)?.let { m ->
            return ParsedGitHubTarget.Repository(m.groupValues[1], m.groupValues[2])
        }
        return null
    }
}

class GitHubRepository {
    private val api: GitHubRestApi by lazy {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
            redactHeader("Authorization")
        }
        val client = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("Accept", "application/vnd.github+json")
                    .header("X-GitHub-Api-Version", "2022-11-28")
                    .header("User-Agent", "DiffCraft-Android/1.0")
                    .build()
                chain.proceed(req)
            }
            .addInterceptor(logging)
            .build()

        val moshi = Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()

        Retrofit.Builder()
            .baseUrl("https://api.github.com/")
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(GitHubRestApi::class.java)
    }

    private fun formatAuthHeader(token: String?): String? {
        val trimmed = token?.trim().orEmpty()
        return if (trimmed.isNotEmpty()) "Bearer $trimmed" else null
    }

    suspend fun fetchAuthenticatedUser(accessToken: String): Result<GitHubUserDto> = runCatching {
        api.getAuthenticatedUser("Bearer ${accessToken.trim()}")
    }.recoverCatching { throw mapHttpError(it) }

    suspend fun listAuthenticatedUserRepositories(accessToken: String): Result<List<GitHubUserRepoSummary>> =
        runCatching {
            api.listAuthenticatedUserRepos(authHeader = "Bearer ${accessToken.trim()}")
                .mapNotNull { dto ->
                    val ownerLogin = dto.owner?.login ?: dto.fullName.substringBefore("/", "")
                    if (ownerLogin.isBlank() || dto.name.isBlank()) return@mapNotNull null
                    GitHubUserRepoSummary(
                        owner = ownerLogin,
                        name = dto.name,
                        fullName = dto.fullName.ifBlank { "$ownerLogin/${dto.name}" },
                        description = dto.description.orEmpty(),
                        defaultBranch = dto.defaultBranch.ifBlank { "main" },
                        privateRepo = dto.isPrivateRepo
                    )
                }
        }.recoverCatching { throw mapHttpError(it) }

    suspend fun listAuthenticatedUserOpenPullRequests(
        accessToken: String,
        login: String
    ): Result<List<GitHubPrSummaryItem>> = runCatching {
        val safeLogin = login.trim().replace(Regex("[^A-Za-z0-9\\-]"), "")
        require(safeLogin.isNotBlank()) { "Authenticated GitHub username is missing." }
        val response = api.searchPullRequests(
            query = "is:pr is:open involves:$safeLogin",
            authHeader = "Bearer ${accessToken.trim()}"
        )
        response.items.mapNotNull { item -> mapSearchIssueItem(item, safeLogin) }
    }.recoverCatching { throw mapHttpError(it) }

    suspend fun listRecentPullRequestsForRepo(
        owner: String,
        repo: String,
        state: String = "all",
        accessToken: String
    ): Result<List<GitHubPrSummaryItem>> = runCatching {
        val safeState = if (state in setOf("open", "closed", "all")) state else "all"
        api.listPullRequests(
            owner = owner.trim(),
            repo = repo.trim(),
            state = safeState,
            sort = "updated",
            direction = "desc",
            perPage = 25,
            authHeader = "Bearer ${accessToken.trim()}"
        ).map { dto -> mapPullRequestDto(owner, repo, dto) }
    }.recoverCatching { throw mapHttpError(it) }

    suspend fun listRecentPullRequestsFromUserRepos(
        accessToken: String,
        login: String,
        repos: List<GitHubUserRepoSummary>,
        state: String = "all"
    ): Result<List<GitHubPrSummaryItem>> = runCatching {
        val safeState = if (state in setOf("open", "closed", "all")) state else "all"
        val authHeader = "Bearer ${accessToken.trim()}"
        val safeLogin = login.trim().replace(Regex("[^A-Za-z0-9\\-]"), "")
        val targetRepos = repos.take(8)

        coroutineScope {
            val repoJobs = targetRepos.map { repo ->
                async {
                    try {
                        Result.success(
                            api.listPullRequests(
                                owner = repo.owner,
                                repo = repo.name,
                                state = safeState,
                                sort = "updated",
                                direction = "desc",
                                perPage = 8,
                                authHeader = authHeader
                            ).map { dto -> mapPullRequestDto(repo.owner, repo.name, dto) }
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Result.failure(e)
                    }
                }
            }

            val searchJob = async {
                if (safeLogin.isBlank()) {
                    Result.success(emptyList())
                } else {
                    try {
                        val stateQualifier = when (safeState) {
                            "open" -> " is:open"
                            "closed" -> " is:closed"
                            else -> ""
                        }
                        val response = api.searchPullRequests(
                            query = "is:pr$stateQualifier involves:$safeLogin",
                            sort = "updated",
                            perPage = 20,
                            authHeader = authHeader
                        )
                        Result.success(response.items.mapNotNull { mapSearchIssueItem(it, safeLogin) })
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Result.failure(e)
                    }
                }
            }

            val repoResults = repoJobs.awaitAll()
            val searchResult = searchJob.await()

            val allResults = repoResults + searchResult
            val anySuccess = allResults.any { it.isSuccess }
            if (!anySuccess) {
                val firstErr = allResults.firstNotNullOfOrNull { it.exceptionOrNull() }
                if (firstErr != null) throw firstErr
            }

            val mergedByKey = LinkedHashMap<String, GitHubPrSummaryItem>()
            // Prefer detailed /pulls entries first (they include branches and merged status)
            repoResults.forEach { res ->
                res.getOrNull().orEmpty().forEach { item ->
                    val key = "${item.owner.lowercase()}/${item.repo.lowercase()}#${item.number}"
                    mergedByKey[key] = item
                }
            }
            searchResult.getOrNull().orEmpty().forEach { item ->
                val key = "${item.owner.lowercase()}/${item.repo.lowercase()}#${item.number}"
                if (!mergedByKey.containsKey(key)) {
                    mergedByKey[key] = item
                }
            }

            mergedByKey.values.sortedByDescending { it.updatedAt }
        }
    }.recoverCatching { throw mapHttpError(it) }

    private fun mapPullRequestDto(
        owner: String,
        repo: String,
        dto: GitHubPullRequestDto
    ): GitHubPrSummaryItem = GitHubPrSummaryItem(
        owner = owner,
        repo = repo,
        number = dto.number,
        title = dto.title,
        authorLogin = dto.user?.login ?: "unknown",
        authorAvatarUrl = dto.user?.avatarUrl.orEmpty(),
        updatedAt = dto.updatedAt,
        state = dto.state,
        draft = dto.draft,
        headBranch = dto.head?.ref.orEmpty(),
        baseBranch = dto.base?.ref.orEmpty(),
        htmlUrl = dto.htmlUrl.ifBlank { "https://github.com/$owner/$repo/pull/${dto.number}" },
        merged = !dto.mergedAt.isNullOrBlank()
    )

    private fun mapSearchIssueItem(
        item: GitHubSearchIssueItemDto,
        fallbackLogin: String
    ): GitHubPrSummaryItem? {
        val segments = item.repositoryUrl.substringAfter("/repos/", "").split("/")
        if (segments.size < 2) return null
        val owner = segments[0]
        val repo = segments[1]
        return GitHubPrSummaryItem(
            owner = owner,
            repo = repo,
            number = item.number,
            title = item.title,
            authorLogin = item.user?.login ?: fallbackLogin,
            authorAvatarUrl = item.user?.avatarUrl.orEmpty(),
            updatedAt = item.updatedAt,
            state = item.state,
            draft = item.draft,
            htmlUrl = item.htmlUrl.ifBlank { "https://github.com/$owner/$repo/pull/${item.number}" }
        )
    }

    suspend fun fetchRepositoryInfo(
        owner: String,
        repo: String,
        token: String? = null
    ): Result<GitHubRepoDto> = runCatching {
        api.getRepository(owner, repo, formatAuthHeader(token))
    }.recoverCatching { throw mapHttpError(it) }

    suspend fun listOpenPullRequests(
        owner: String,
        repo: String,
        token: String? = null
    ): Result<List<GitHubPrSummaryItem>> = runCatching {
        api.listPullRequests(owner, repo, state = "open", perPage = 15, authHeader = formatAuthHeader(token))
            .map { dto -> mapPullRequestDto(owner, repo, dto) }
    }.recoverCatching { throw mapHttpError(it) }

    suspend fun fetchPullRequestWithFiles(
        owner: String,
        repo: String,
        prNumber: Int,
        token: String? = null
    ): Result<GitHubPrPayload> = runCatching {
        val auth = formatAuthHeader(token)
        val pr = api.getPullRequest(owner, repo, prNumber, auth)
        val files = api.getPullRequestFiles(owner, repo, prNumber, perPage = 30, authHeader = auth)
            .map { file ->
                PrFileChange(
                    filename = file.filename,
                    status = file.status,
                    additions = file.additions,
                    deletions = file.deletions,
                    patch = file.patch.orEmpty()
                )
            }
        val headOwner = pr.head?.repo?.owner?.login?.takeIf { it.isNotBlank() } ?: owner
        val headRepo = pr.head?.repo?.name?.takeIf { it.isNotBlank() } ?: repo
        GitHubPrPayload(
            owner = owner,
            repo = repo,
            number = pr.number,
            title = pr.title,
            body = pr.body.orEmpty(),
            authorLogin = pr.user?.login ?: "unknown",
            authorAvatarUrl = pr.user?.avatarUrl.orEmpty(),
            htmlUrl = pr.htmlUrl,
            headBranch = pr.head?.ref.orEmpty(),
            baseBranch = pr.base?.ref.orEmpty(),
            additions = pr.additions,
            deletions = pr.deletions,
            changedFiles = pr.changedFiles,
            state = pr.state,
            files = files,
            headRepoOwner = headOwner,
            headRepoName = headRepo
        )
    }.recoverCatching { throw mapHttpError(it) }

    private fun encodeGitHubPath(rawPath: String): String =
        rawPath.trim().trimStart('/').split("/")
            .filter { it.isNotEmpty() }
            .joinToString("/") { segment ->
                URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
            }

    suspend fun fetchFileContent(
        owner: String,
        repo: String,
        filePath: String,
        ref: String,
        token: String? = null
    ): Result<GitHubRepoFileSnapshot> = runCatching {
        val encodedPath = encodeGitHubPath(filePath)
        require(encodedPath.isNotBlank()) { "File path cannot be empty." }
        val dto = api.getFileContents(
            owner = owner.trim(),
            repo = repo.trim(),
            encodedPath = encodedPath,
            ref = ref.trim(),
            authHeader = formatAuthHeader(token)
        )
        val rawBase64 = dto.content?.replace("\n", "")?.replace("\r", "")
            ?: throw IllegalStateException("File $filePath is too large or binary to fetch directly.")
        val decodedBytes = Base64.decode(rawBase64, Base64.DEFAULT)
        val textContent = String(decodedBytes, Charsets.UTF_8)
        GitHubRepoFileSnapshot(
            path = dto.path.ifBlank { filePath },
            sha = dto.sha,
            content = textContent
        )
    }.recoverCatching { throw mapHttpError(it) }

    suspend fun commitFileContent(
        owner: String,
        repo: String,
        filePath: String,
        branch: String,
        commitMessage: String,
        updatedContent: String,
        originalBlobSha: String?,
        accessToken: String
    ): Result<GitHubFileCommitResult> = runCatching {
        val cleanToken = accessToken.trim()
        require(cleanToken.isNotEmpty()) { "Connect your GitHub account with write (repo) access to commit fixes." }
        val encodedPath = encodeGitHubPath(filePath)
        require(encodedPath.isNotBlank()) { "File path cannot be empty." }
        val base64Content = Base64.encodeToString(
            updatedContent.toByteArray(Charsets.UTF_8),
            Base64.NO_WRAP
        )
        val response = api.updateFileContents(
            owner = owner.trim(),
            repo = repo.trim(),
            encodedPath = encodedPath,
            request = GitHubCommitFileRequestDto(
                message = commitMessage.trim().ifBlank { "fix: apply DiffCraft review fixes" },
                content = base64Content,
                sha = originalBlobSha?.takeIf { it.isNotBlank() },
                branch = branch.trim()
            ),
            authHeader = "Bearer $cleanToken"
        )
        val commitSha = response.commit?.sha.orEmpty()
        val commitUrl = response.commit?.htmlUrl.orEmpty()
            .ifBlank {
                if (commitSha.isNotBlank()) "https://github.com/$owner/$repo/commit/$commitSha"
                else "https://github.com/$owner/$repo/tree/$branch"
            }
        GitHubFileCommitResult(
            path = filePath,
            commitSha = commitSha,
            htmlUrl = commitUrl
        )
    }.recoverCatching { throw mapHttpError(it) }

    private fun mapHttpError(t: Throwable): Exception {
        if (t is HttpException) {
            val message = when (t.code()) {
                401 -> "GitHub token expired or invalid (HTTP 401). Please reconnect GitHub."
                403 -> "GitHub access denied or rate limited (HTTP 403). Ensure your token has 'repo' write permission for this branch."
                404 -> "Repository, branch, or file not found (HTTP 404). Verify repository access and branch name."
                409 -> "Branch conflict (HTTP 409): the file changed on GitHub since the review loaded. Regenerate the fix to pull the latest version."
                422 -> "GitHub rejected the commit (HTTP 422): verify the branch exists and isn't protected from direct pushes."
                else -> "GitHub API error (HTTP ${t.code()}): ${t.message()}"
            }
            return IllegalStateException(message, t)
        }
        return Exception(t.localizedMessage ?: "Network error while contacting GitHub.", t)
    }
}
