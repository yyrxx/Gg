package com.example.data

import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.HTTP
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

interface GitHubApiService {

    @GET("user")
    suspend fun getCurrentUser(): GitHubUserDto

    @GET("user/repos")
    suspend fun getUserRepos(
        @Query("sort") sort: String = "updated",
        @Query("direction") direction: String = "desc",
        @Query("per_page") perPage: Int = 100,
        @Query("page") page: Int = 1,
        @Query("affiliation") affiliation: String = "owner,collaborator,organization_member"
    ): List<GitHubRepoDto>

    @POST("user/repos")
    suspend fun createRepo(
        @Body request: CreateRepoRequest
    ): GitHubRepoDto

    @PATCH("repos/{owner}/{repo}")
    suspend fun updateRepo(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Body request: UpdateRepoRequest
    ): GitHubRepoDto

    @DELETE("repos/{owner}/{repo}")
    suspend fun deleteRepo(
        @Path("owner") owner: String,
        @Path("repo") repo: String
    ): Response<Unit>

    @GET("repos/{owner}/{repo}/branches")
    suspend fun getBranches(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Query("per_page") perPage: Int = 100
    ): List<GitHubBranchDto>

    @POST("repos/{owner}/{repo}/branches/{branch}/rename")
    suspend fun renameBranch(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path(value = "branch", encoded = true) branch: String,
        @Body request: RenameBranchRequest
    ): GitHubBranchDto

    @GET("repos/{owner}/{repo}/git/ref/heads/{branch}")
    suspend fun getBranchRef(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path(value = "branch", encoded = true) branch: String
    ): GitRefDto

    @GET("repos/{owner}/{repo}/git/commits/{commitSha}")
    suspend fun getCommit(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("commitSha") commitSha: String
    ): GitCommitDto

    @GET("repos/{owner}/{repo}/git/trees/{treeSha}")
    suspend fun getTree(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("treeSha") treeSha: String,
        @Query("recursive") recursive: Int = 1
    ): GitTreeResponseDto

    @POST("repos/{owner}/{repo}/git/blobs")
    suspend fun createBlob(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Body request: CreateBlobRequest
    ): CreateBlobResponse

    @POST("repos/{owner}/{repo}/git/trees")
    suspend fun createTree(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Body request: CreateTreeRequest
    ): CreateTreeResponse

    @POST("repos/{owner}/{repo}/git/trees")
    suspend fun createTreeRaw(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Body body: RequestBody
    ): CreateTreeResponse

    @POST("repos/{owner}/{repo}/git/commits")
    suspend fun createCommit(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Body request: CreateCommitRequest
    ): CreateCommitResponse

    @PATCH("repos/{owner}/{repo}/git/refs/heads/{branch}")
    suspend fun updateBranchRef(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path(value = "branch", encoded = true) branch: String,
        @Body request: UpdateRefRequest
    ): GitRefDto

    @POST("repos/{owner}/{repo}/git/refs")
    suspend fun createRef(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Body request: CreateRefRequest
    ): GitRefDto

    @GET("repos/{owner}/{repo}/contents/{path}")
    suspend fun getFileContent(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path(value = "path", encoded = true) path: String,
        @Query("ref") ref: String
    ): RepoContentDto

    @PUT("repos/{owner}/{repo}/contents/{path}")
    suspend fun putFileContent(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path(value = "path", encoded = true) path: String,
        @Body request: PutContentRequest
    ): ContentCommitWrapperDto

    @HTTP(method = "DELETE", path = "repos/{owner}/{repo}/contents/{path}", hasBody = true)
    suspend fun deleteFileContent(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path(value = "path", encoded = true) path: String,
        @Body request: DeleteContentRequest
    ): ContentCommitWrapperDto

    // --- GitHub Pages ---

    @GET("repos/{owner}/{repo}/pages")
    suspend fun getPages(
        @Path("owner") owner: String,
        @Path("repo") repo: String
    ): Response<GitHubPagesDto>

    @POST("repos/{owner}/{repo}/pages")
    suspend fun createPages(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Body request: CreatePagesRequestDto
    ): Response<GitHubPagesDto>

    @PUT("repos/{owner}/{repo}/pages")
    suspend fun updatePages(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Body request: UpdatePagesRequestDto
    ): Response<Unit>

    @PUT("repos/{owner}/{repo}/pages")
    suspend fun updatePagesRaw(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Body body: RequestBody
    ): Response<Unit>

    @DELETE("repos/{owner}/{repo}/pages")
    suspend fun deletePages(
        @Path("owner") owner: String,
        @Path("repo") repo: String
    ): Response<Unit>

    @GET("repos/{owner}/{repo}/pages/builds/latest")
    suspend fun getLatestPagesBuild(
        @Path("owner") owner: String,
        @Path("repo") repo: String
    ): Response<PagesBuildDto>

    // --- GitHub Actions ---

    @POST("repos/{owner}/{repo}/actions/workflows/{workflow_id}/dispatches")
    suspend fun dispatchWorkflow(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("workflow_id") workflowId: String,
        @Body request: DispatchWorkflowRequestDto
    ): Response<Unit>

    @GET("repos/{owner}/{repo}/actions/runs")
    suspend fun getWorkflowRuns(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Query("per_page") perPage: Int = 20
    ): WorkflowRunsResponseDto

    @GET("repos/{owner}/{repo}/actions/runs/{run_id}")
    suspend fun getWorkflowRun(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("run_id") runId: Long
    ): WorkflowRunDto

    @POST("repos/{owner}/{repo}/actions/runs/{run_id}/cancel")
    suspend fun cancelWorkflowRun(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("run_id") runId: Long
    ): Response<Unit>

    @GET("repos/{owner}/{repo}/actions/runs/{run_id}/jobs")
    suspend fun getWorkflowRunJobs(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("run_id") runId: Long,
        @Query("per_page") perPage: Int = 50
    ): WorkflowJobsResponseDto

    @GET("repos/{owner}/{repo}/actions/runs/{run_id}/artifacts")
    suspend fun getWorkflowRunArtifacts(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("run_id") runId: Long,
        @Query("per_page") perPage: Int = 30
    ): ArtifactsResponseDto

    @GET("repos/{owner}/{repo}/actions/artifacts")
    suspend fun getRepoArtifacts(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Query("per_page") perPage: Int = 30
    ): ArtifactsResponseDto

    // --- Actions Secrets ---

    @GET("repos/{owner}/{repo}/actions/secrets")
    suspend fun listRepoSecrets(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Query("per_page") perPage: Int = 100
    ): SecretsListResponseDto

    @GET("repos/{owner}/{repo}/actions/secrets/public-key")
    suspend fun getRepoPublicKey(
        @Path("owner") owner: String,
        @Path("repo") repo: String
    ): RepoPublicKeyDto

    @PUT("repos/{owner}/{repo}/actions/secrets/{secret_name}")
    suspend fun upsertRepoSecret(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("secret_name") secretName: String,
        @Body request: UpsertSecretRequestDto
    ): Response<Unit>

    @DELETE("repos/{owner}/{repo}/actions/secrets/{secret_name}")
    suspend fun deleteRepoSecret(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("secret_name") secretName: String
    ): Response<Unit>

    // --- Actions Variables ---

    @GET("repos/{owner}/{repo}/actions/variables")
    suspend fun listRepoVariables(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Query("per_page") perPage: Int = 100
    ): VariablesListResponseDto

    @POST("repos/{owner}/{repo}/actions/variables")
    suspend fun createRepoVariable(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Body request: CreateVariableRequestDto
    ): Response<Unit>

    @PATCH("repos/{owner}/{repo}/actions/variables/{name}")
    suspend fun updateRepoVariable(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("name") name: String,
        @Body request: UpdateVariableRequestDto
    ): Response<Unit>

    @DELETE("repos/{owner}/{repo}/actions/variables/{name}")
    suspend fun deleteRepoVariable(
        @Path("owner") owner: String,
        @Path("repo") repo: String,
        @Path("name") name: String
    ): Response<Unit>
}
