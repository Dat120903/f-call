package com.fcall.app.worker

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.fcall.app.data.repository.CustomerRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Worker to sync pending data (recordings, logs) to server
 */
@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val repository: CustomerRepository
) : CoroutineWorker(appContext, workerParams) {

    private val TAG = "SyncWorker"

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        Log.d(TAG, "Starting FULL sync...")
        try {
            val prefs = applicationContext.getSharedPreferences("fcall_auth", Context.MODE_PRIVATE)
            val saleId = prefs.getString("sale_id", null)

            // 1. Sync Customers (Downstream)
            if (!saleId.isNullOrEmpty()) {
                Log.d(TAG, "Syncing customers for sale: $saleId")
                repository.syncCustomersFromServer(saleId)
                repository.syncDeletedRecords()
            } else {
                Log.w(TAG, "No saleId found, skipping downstream sync")
            }

            // 2. Sync Recordings (Upstream)
            val pendingRecordings = repository.getPendingRecordingUploads()
            Log.d(TAG, "Found ${pendingRecordings.size} pending recordings")
            
            var successCount = 0
            for (recording in pendingRecordings) {
                val success = repository.uploadRecording(recording)
                if (success) {
                    successCount++
                } else {
                    Log.w(TAG, "Failed to upload recording: ${recording.id}")
                }
            }
            
            Log.d(TAG, "Sync finished. Uploaded $successCount/${pendingRecordings.size}")
            
            if (successCount == pendingRecordings.size) {
                Result.success()
            } else {
                // If some failed, retry later
                Result.retry()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Sync failed", e)
            Result.retry()
        }
    }
}
