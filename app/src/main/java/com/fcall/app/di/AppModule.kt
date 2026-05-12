package com.fcall.app.di

import android.content.Context
import com.fcall.app.core.CallManager
import com.fcall.app.core.security.FCallSecurityManager
import com.fcall.app.data.api.FCallApiService
import com.fcall.app.data.local.*
import com.fcall.app.data.repository.CustomerRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    // private const val BASE_URL = "http://192.168.1.18:3000/api/" // Local Next.js API
    // private const val BASE_URL = "http://10.0.2.2:3002/api/" // Emulator localhost Access
    // Live VPS (Product)
    private const val BASE_URL = "http://103.98.151.188:3002/api/"
    
    // Local Dev (Lan)
    // private const val BASE_URL = "http://192.168.1.18:3002/api/"

    // ==================== NETWORK ====================

    @Provides
    @Singleton
    fun provideOkHttpClient(@ApplicationContext context: Context): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BODY
        }
        
        return OkHttpClient.Builder()
            .addInterceptor(logging)
            .addInterceptor { chain ->
                val originalRequest = chain.request()
                // Get Auth Token from SharedPrefs
                val prefs = context.getSharedPreferences("fcall_auth", Context.MODE_PRIVATE)
                val token = prefs.getString("token", "") ?: ""
                
                val newRequest = originalRequest.newBuilder()
                    .header("Authorization", "Bearer $token")
                    .build()
                chain.proceed(newRequest)
            }
            // Add AuthInterceptor to detect 401 ACCOUNT_DELETED responses
            .addInterceptor(com.fcall.app.data.api.AuthInterceptor(context))
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    @Provides
    @Singleton
    fun provideRetrofit(okHttpClient: OkHttpClient): Retrofit {
        return Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }

    @Provides
    @Singleton
    fun provideFCallApiService(retrofit: Retrofit): FCallApiService {
        return retrofit.create(FCallApiService::class.java)
    }

    // ==================== DATABASE ====================

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): FCallDatabase {
        return FCallDatabase.getInstance(context)
    }

    @Provides
    fun provideCustomerDao(database: FCallDatabase): CustomerDao {
        return database.customerDao()
    }

    @Provides
    fun provideCallLogDao(database: FCallDatabase): CallLogDao {
        return database.callLogDao()
    }

    @Provides
    fun provideSmsMessageDao(database: FCallDatabase): SmsMessageDao {
        return database.smsMessageDao()
    }

    @Provides
    fun provideRecordingDao(database: FCallDatabase): RecordingDao {
        return database.recordingDao()
    }

    // ==================== SECURITY ====================

    @Provides
    @Singleton
    fun provideFCallSecurityManager(): FCallSecurityManager {
        return FCallSecurityManager()
    }
    


    // ==================== REPOSITORY ====================

    @Provides
    @Singleton
    fun provideCustomerRepository(
        @ApplicationContext context: Context,
        customerDao: CustomerDao,
        callLogDao: CallLogDao,
        smsMessageDao: SmsMessageDao,
        recordingDao: RecordingDao,
        securityManager: FCallSecurityManager,
        apiService: FCallApiService
    ): CustomerRepository {
        return CustomerRepository(
            context,
            customerDao,
            callLogDao,
            smsMessageDao,
            recordingDao,
            securityManager,
            apiService
        )
    }

    // ==================== CALL MANAGER ====================
    


    @Provides
    @Singleton
    fun provideUserPreferences(@ApplicationContext context: Context): com.fcall.app.data.local.UserPreferences {
        return com.fcall.app.data.local.UserPreferences(context)
    }

    @Provides
    @Singleton
    fun provideCallManager(
        @ApplicationContext context: Context,
        securityManager: FCallSecurityManager,
        customerRepository: CustomerRepository,
        userPreferences: com.fcall.app.data.local.UserPreferences
    ): CallManager {
        return CallManager(
            context, 
            securityManager, 
            customerRepository, 
            userPreferences
        )
    }

}
