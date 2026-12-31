package rs.moma.janus.kredenac.repositories

import rs.moma.janus.kredenac.common.Owner
import javax.net.ssl.TrustManagerFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.net.ssl.X509TrustManager
import io.minio.BucketExistsArgs
import io.minio.RemoveObjectArgs
import javax.net.ssl.SSLContext
import io.minio.MakeBucketArgs
import io.minio.GetObjectArgs
import io.minio.PutObjectArgs
import io.minio.MinioClient
import okhttp3.OkHttpClient
import java.io.InputStream
import kotlin.uuid.Uuid
import io.minio.Http

class FileContentRepository(
    host: String,
    port: String,
    accessKey: String,
    secretKey: String,
    private val bucket: String,
    trustManager: TrustManagerFactory
) {
    private val client = MinioClient.builder().endpoint("https://$host:$port").region("local")
        .credentials(accessKey, secretKey).httpClient(httpClient(trustManager)).build()

    init {
        if (!client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build()))
            client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build())
    }

    private fun httpClient(trustManager: TrustManagerFactory): OkHttpClient {
        val trusted = trustManager.trustManagers.first() as X509TrustManager
        val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trusted), null) }
        return Http.newDefaultClient().newBuilder().sslSocketFactory(context.socketFactory, trusted).build()
    }

    private fun objectKey(userId: Uuid, fileId: Uuid) = "$userId/$fileId"

    context(owner: Owner)
    suspend fun put(fileId: Uuid, stream: InputStream, size: Long) {
        withContext(Dispatchers.IO) {
            client.putObject(
                PutObjectArgs.builder()
                    .bucket(bucket)
                    .`object`(objectKey(owner.userId, fileId))
                    .stream(stream, size, -1)
                    .build()
            )
        }
    }

    context(owner: Owner)
    suspend fun get(fileId: Uuid): InputStream = withContext(Dispatchers.IO) {
        client.getObject(
            GetObjectArgs.builder()
                .bucket(bucket)
                .`object`(objectKey(owner.userId, fileId))
                .build()
        )
    }

    context(owner: Owner)
    suspend fun delete(fileId: Uuid) = withContext(Dispatchers.IO) {
        client.removeObject(
            RemoveObjectArgs.builder()
                .bucket(bucket)
                .`object`(objectKey(owner.userId, fileId))
                .build()
        )
    }
}