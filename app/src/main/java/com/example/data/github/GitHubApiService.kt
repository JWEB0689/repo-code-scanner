package com.example.data.github

import com.example.data.model.GitHubPrPayload
import com.example.data.model.GitHubPrSummaryItem
import com.example.data.model.PrFileChange
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class GitHubUserDto(
    @Json(name = "login") val login: String = "unknown",
    @Json(name = "avatar_url") val avatarUrl: String = ""
)

@JsonClass(generateAdapter = true)
data class GitHubBranchRefDto(
    @Json(name = "ref") val ref: String = ""
)

@JsonClass(generateAdapter = true)
data class GitHubPullRequestDto(
    @Json(name = "number") val number: Int = 0,
    @Json(name = "title") val title: String = "",
    @Json(name = "body") val body: String? = null,
    @Json(name = "state") val state: String = "open",
    @Json(name = "draft") val draft: Boolean = false,
    @Json(name = "html_url") val htmlUrl: String = "",
    @Json(name = "updated_at") val updatedAt: String = "",
    @Json(name = "additions") val additions: Int = 0,
    @Json(name = "deletions") val deletions: Int = 0,
    @Json(name = "changed_files") val changedFiles: Int = 0,
    @Json(name = "user") val user: GitHubUserDto? = null,
    @Json(name = "head") val head: GitHubBranchRefDto? = null,
    @Json(name = "base") val base: GitHubBranchRefDto? = null
)

@JsonClass(generateAdapter = true)
data class GitHubPrFileDto(
    @Json(name = "filename") val filename: String = "",
    @Json(name = "status") val status: String = "modified",
    @Json(name = "additions") val additions: Int = 0,
    @Json(name = "deletions") val deletions: Int = 0,
    @Json(name = "patch") val patch: String? = null
)

@JsonClass(generateAdapter = true)
data class GitHubRepoDto(
    @Json(name = "name") val name: String = "",
    @Json(name = "full_name") val fullName: String = "",
    @Json(name = "description") val description: String? = null,
    @Json(name = "default_branch") val defaultBranch: String = "main",
    @Json(name = "owner") val owner: GitHubUserDto? = null
)

interface GitHubRestApi {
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
            .map { dto ->
                GitHubPrSummaryItem(
                    owner = owner,
                    repo = repo,
                    number = dto.number,
                    title = dto.title,
                    authorLogin = dto.user?.login ?: "unknown",
                    authorAvatarUrl = dto.user?.avatarUrl.orEmpty(),
                    updatedAt = dto.updatedAt,
                    state = dto.state,
                    draft = dto.draft
                )
            }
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
            files = files
        )
    }.recoverCatching { throw mapHttpError(it) }

    private fun mapHttpError(t: Throwable): Exception {
        if (t is HttpException) {
            val message = when (t.code()) {
                401 -> "GitHub token rejected (HTTP 401). Check your Personal Access Token."
                403 -> "GitHub API rate limit reached or repo is private (HTTP 403). Add a GitHub token in Settings."
                404 -> "Repository or Pull Request not found (HTTP 404). Verify owner/repo and PR number."
                else -> "GitHub API error (HTTP ${t.code()}): ${t.message()}"
            }
            return IllegalStateException(message, t)
        }
        return Exception(t.localizedMessage ?: "Network error while contacting GitHub.", t)
    }
}
