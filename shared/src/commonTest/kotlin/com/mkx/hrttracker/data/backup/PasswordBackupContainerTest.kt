package com.mkx.hrttracker.data.backup

import com.mkx.hrttracker.shared.IOException
import com.mkx.hrttracker.shared.readTestFixtureText
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The platform's real Argon2id: the reference implementation on iOS, Bouncy Castle on the host JVM. */
internal expect fun testArgon2KeyDeriver(): BackupArgon2KeyDeriver

/**
 * v2 and v3 files made by the code 1.5.1 shipped, and what it said to each. Frozen, as
 * [SnapshotJsonFixturesTest]'s are.
 */
class PasswordBackupContainerTest {
    private val vectors = Json.parseToJsonElement(readTestFixtureText("backup/password-container-vectors.json")).jsonObject
    private val files = vectors.getValue("files").jsonObject.mapValues { Base64.decode(it.value.jsonPrimitive.content) }
    private val cases = vectors.getValue("cases").jsonArray.map { it.jsonObject }
    private val container = PasswordBackupContainer(testArgon2KeyDeriver())

    @Test
    fun derivesTheSameKeys() {
        vectors.getValue("argon2id").jsonArray.map { it.jsonObject }.forEach { vector ->
            val salt = Base64.decode(vector.text("salt"))
            val key = testArgon2KeyDeriver().deriveKey(
                password = vector.text("password").encodeToByteArray(),
                salt = salt,
                parameters = BackupArgon2Parameters(
                    timeCostInIterations = vector.getValue("timeCost").jsonPrimitive.int,
                    memoryCostInKibibyte = vector.getValue("memoryKiB").jsonPrimitive.int,
                    parallelism = vector.getValue("parallelism").jsonPrimitive.int,
                    hashLengthBytes = 32,
                ),
            )
            assertContentEquals(Base64.decode(vector.text("key")), key)
        }
    }

    @Test
    fun opensAndRefusesEachFileAsBefore() {
        assertTrue(cases.size > 100)
        cases.forEach { case ->
            val name = case.text("name")
            val file = case.file()
            val copy = file.copyOf()
            var opens: String? = null
            val refused = outcome {
                opens = container.decrypt(file, case.text("password").toCharArray()).decodeToString()
            }
            assertEquals(case["opens"]?.jsonPrimitive?.contentOrNull, opens, name)
            assertEquals(case["refused"]?.jsonPrimitive?.contentOrNull, refused, name)
            assertEquals(case["headerRefused"]?.jsonPrimitive?.contentOrNull, outcome { container.validate(file) }, name)
            assertContentEquals(copy, file, name)
        }
    }

    // Everything but the compressed bytes, which each platform's zlib makes its own way.
    @Test
    fun writesTheHeaderAsBefore() {
        val case = cases.single { it.text("name") == "v3" }
        val before = files.getValue("v3")
        val password = case.text("password").toCharArray()
        val plaintext = case.text("opens").encodeToByteArray()
        var next = 0xA0
        val file = container.encrypt(plaintext, password, randomBytes = { size -> ByteArray(size) { (next++).toByte() } })

        assertContentEquals(before.copyOf(HEADER_LENGTH), file.copyOf(HEADER_LENGTH))
        assertContentEquals(plaintext, container.decrypt(file, password))
    }

    @Test
    fun aNewFileOpensWithItsPasswordOnly() {
        val plaintext = ByteArray(200_000) { (it * 31 / 7).toByte() }
        val password = "Pässwörd 雌二醇 🔑".toCharArray()
        val file = container.encrypt(plaintext, password, LIGHT)
        val again = container.encrypt(plaintext, password, LIGHT)

        assertContentEquals(plaintext, container.decrypt(file, password))
        assertEquals("wrongPassword", outcome { container.decrypt(file, "Passwort".toCharArray()) })
        // The salt and the nonce are new each time.
        assertTrue(file.copyOfRange(37, 53).toList() != again.copyOfRange(37, 53).toList())
        assertTrue(file.copyOfRange(53, HEADER_LENGTH).toList() != again.copyOfRange(53, HEADER_LENGTH).toList())
    }

    @Test
    fun refusesToWriteWhatItWouldNotRead() {
        val unused = PasswordBackupContainer { _, _, _ -> error("The key was derived.") }
        listOf(
            LIGHT.copy(timeCostInIterations = 0),
            LIGHT.copy(timeCostInIterations = 11),
            LIGHT.copy(memoryCostInKibibyte = 0),
            LIGHT.copy(memoryCostInKibibyte = 256 * 1024 + 1),
            LIGHT.copy(parallelism = 0),
            LIGHT.copy(parallelism = 5),
            LIGHT.copy(hashLengthBytes = 16),
        ).forEach { parameters ->
            assertFailsWith<IllegalArgumentException>("$parameters") {
                unused.encrypt(byteArrayOf(1), charArrayOf('p'), parameters)
            }
        }
        container.validate(container.encrypt(byteArrayOf(1), charArrayOf('p'), LIGHT.copy(timeCostInIterations = 10)))
    }

    @Test
    fun clearsThePasswordBytesAndTheKey() {
        val seen = mutableListOf<ByteArray>()
        val container = PasswordBackupContainer { password, salt, parameters ->
            assertContentEquals("né🔑".encodeToByteArray(), password)
            seen += password
            testArgon2KeyDeriver().deriveKey(password, salt, parameters).also { seen += it }
        }
        val file = container.encrypt(byteArrayOf(1), "né🔑".toCharArray(), LIGHT)
        container.decrypt(file, "né🔑".toCharArray())

        assertEquals(4, seen.size)
        seen.forEach { bytes -> assertTrue(bytes.isNotEmpty() && bytes.all { it == 0.toByte() }) }
    }

    @Test
    fun refusesAPasswordThatIsHalfASurrogatePair() {
        listOf("a\ud83d", "\udd11a", "\ud83d\ud83d\udd11").forEach { password ->
            assertFailsWith<IOException> { container.encrypt(byteArrayOf(1), password.toCharArray(), LIGHT) }
        }
    }

    @Test
    fun refusesAKeyOfAnotherLength() {
        val short = PasswordBackupContainer { _, _, _ -> ByteArray(16) }
        assertFailsWith<IllegalArgumentException> { short.encrypt(byteArrayOf(1), charArrayOf('p'), LIGHT) }
    }

    private fun outcome(block: () -> Unit): String? = try {
        block()
        null
    } catch (_: DamagedBackupFileException) {
        "damaged"
    } catch (_: BackupDecryptionException) {
        "wrongPassword"
    } catch (_: NewerBackupVersionException) {
        "newer"
    } catch (_: IOException) {
        "failed"
    } catch (_: IllegalArgumentException) {
        "malformed"
    }

    /** The case's file with its edit: cut short, bytes set, one bit flipped, or bytes added. */
    private fun JsonObject.file(): ByteArray {
        val file = files.getValue(text("file")).let { it.copyOf(number("cutAt") ?: it.size) }
        number("setAt")?.let { Base64.decode(text("bytes")).copyInto(file, it) }
        number("flipAt")?.let { file[it] = (file[it].toInt() xor 1).toByte() }
        return this["append"]?.let { file + Base64.decode(it.jsonPrimitive.content) } ?: file
    }

    private fun JsonObject.text(name: String): String = getValue(name).jsonPrimitive.content
    private fun JsonObject.number(name: String): Int? = this[name]?.jsonPrimitive?.int

    private companion object {
        private const val HEADER_LENGTH = 65
        private val LIGHT = BackupArgon2Parameters(1, 64, 1, 32)
    }
}
