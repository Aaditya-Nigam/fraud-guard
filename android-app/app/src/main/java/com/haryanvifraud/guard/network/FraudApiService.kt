package com.haryanvifraud.guard.network

import com.haryanvifraud.guard.models.ConfigStatusResponse
import com.haryanvifraud.guard.models.DiagnosticCheckResponse
import com.haryanvifraud.guard.models.HealthResponse
import com.haryanvifraud.guard.models.LiveAnalysisResponse
import com.haryanvifraud.guard.models.LiveSessionEndRequest
import com.haryanvifraud.guard.models.LiveSessionEndResponse
import com.haryanvifraud.guard.models.LiveSessionStartRequest
import com.haryanvifraud.guard.models.LiveSessionStartResponse
import com.haryanvifraud.guard.models.LiveSessionStatusResponse
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path

interface FraudApiService {

    @GET("/api/health")
    suspend fun getHealth(): Response<HealthResponse>

    @GET("/api/config/status")
    suspend fun getConfigStatus(): Response<ConfigStatusResponse>

    @POST("/api/live/session/start")
    suspend fun startLiveSession(
        @Body request: LiveSessionStartRequest
    ): Response<LiveSessionStartResponse>

    @Multipart
    @POST("/api/live/session/{session_id}/analyze")
    suspend fun analyzeSnapshot(
        @Path("session_id") sessionId: String,
        @Part file: MultipartBody.Part,
        @Part("sequence_number") sequenceNumber: RequestBody,
        @Part("recording_duration_seconds") recordingDurationSeconds: RequestBody?,
        @Part("snapshot_timestamp") snapshotTimestamp: RequestBody,
        @Part("is_final") isFinal: RequestBody,
        @Part("is_test_mode") isTestMode: RequestBody
    ): Response<LiveAnalysisResponse>

    @GET("/api/live/session/{session_id}/status")
    suspend fun getSessionStatus(
        @Path("session_id") sessionId: String
    ): Response<LiveSessionStatusResponse>

    @POST("/api/live/session/{session_id}/end")
    suspend fun endLiveSession(
        @Path("session_id") sessionId: String,
        @Body request: LiveSessionEndRequest
    ): Response<LiveSessionEndResponse>

    @Multipart
    @POST("/api/live/diagnostic/check")
    suspend fun diagnosticCheck(
        @Part file: MultipartBody.Part
    ): Response<DiagnosticCheckResponse>
}
