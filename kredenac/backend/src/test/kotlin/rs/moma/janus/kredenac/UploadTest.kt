package rs.moma.janus.kredenac

import rs.moma.janus.kredenac.repositories.RefreshTokenRepository
import rs.moma.janus.kredenac.repositories.CredentialRepository
import rs.moma.janus.kredenac.repositories.FilesRepository
import rs.moma.janus.kredenac.repositories.NotesRepository
import rs.moma.janus.kredenac.repositories.TokenRepository
import rs.moma.janus.kredenac.repositories.UserRepository
import io.lettuce.core.ExperimentalLettuceCoroutinesApi
import rs.moma.janus.kredenac.common.BadRequestException
import rs.moma.janus.kredenac.services.EmailService
import rs.moma.janus.kredenac.services.FilesService
import rs.moma.janus.kredenac.services.UserService
import rs.moma.janus.kredenac.utils.TestInfra
import rs.moma.janus.kredenac.common.Owner
import kotlin.test.assertContentEquals
import kotlinx.coroutines.runBlocking
import kotlin.test.assertFailsWith
import java.io.SequenceInputStream
import kotlin.test.assertEquals
import kotlin.test.BeforeTest
import java.io.InputStream
import kotlin.test.Test
import kotlin.uuid.Uuid

@OptIn(ExperimentalLettuceCoroutinesApi::class)
class UploadTest {
    private val users = UserRepository(TestInfra.hmacSecret, TestInfra.piiEncryptionKey, TestInfra.masterKey)
    private val files = FilesRepository()
    private val userService = UserService(
        users,
        CredentialRepository(TestInfra.hmacSecret, TestInfra.piiEncryptionKey),
        RefreshTokenRepository(TestInfra.hmacSecret),
        NotesRepository(),
        files,
        TestInfra.storage,
        EmailService("", "", ""),
        TokenRepository(TestInfra.redis, TestInfra.tokenEncryptionKey, TestInfra.hmacSecret)
    )
    private val service = FilesService(files, TestInfra.storage, userService)

    private var owner = Owner(Uuid.NIL)

    private val singlePart = 1_000
    private val multipart = 6 * 1024 * 1024
    private val sizes = listOf(singlePart, multipart)

    @BeforeTest
    fun setUp() = runBlocking {
        TestInfra.reset()
        TestInfra.resetStorage()
        owner = Owner(users.insert("alice@example.com"))
    }

    private fun bytes(size: Int) = ByteArray(size) { it.toByte() }

    private suspend fun assertNothingStored() {
        assertEquals(emptyList(), context(owner) { files.findAll() }.map { it.id }, "a row was left behind")
        assertEquals(emptyList(), TestInfra.storedObjects(), "an object was left behind")
    }

    @Test
    fun `an uploaded file reads back as it was sent`(): Unit = runBlocking {
        for (size in sizes) context(owner) {
            service.upload("$size.bin", bytes(size).inputStream(), size.toLong())
            val file = service.list().single { it.filename == "$size.bin" }
            assertEquals(size.toLong(), file.size)
            assertContentEquals(bytes(size), service.download(Uuid.parse(file.id)).bytes)
        }
    }

    @Test
    fun `a file longer than declared is refused`(): Unit = runBlocking {
        for (size in sizes) assertFailsWith<BadRequestException> {
            context(owner) { service.upload("long.bin", bytes(size + 1).inputStream(), size.toLong()) }
        }
        assertNothingStored()
    }

    @Test
    fun `a file shorter than declared is refused`(): Unit = runBlocking {
        for (size in sizes) assertFailsWith<BadRequestException> {
            context(owner) { service.upload("short.bin", bytes(size - 1).inputStream(), size.toLong()) }
        }
        assertNothingStored()
    }

    @Test
    fun `a file whose row cannot be saved is not kept in the store`(): Unit = runBlocking {
        val content = bytes(singlePart)
        val accountDeletion = object : InputStream() {
            override fun read(): Int = runBlocking { users.delete(owner.userId) }.let { -1 }
        }
        assertFailsWith<Exception> {
            val stream = SequenceInputStream(content.inputStream(), accountDeletion)
            context(owner) { service.upload("orphan.bin", stream, content.size.toLong()) }
        }
        assertNothingStored()
    }
}
