/*
This file is licensed to you under the Apache License, Version 2.0
(http://www.apache.org/licenses/LICENSE-2.0) or the MIT license
(http://opensource.org/licenses/MIT), at your option.

Unless required by applicable law or agreed to in writing, this software is
distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR REPRESENTATIONS OF
ANY KIND, either express or implied. See the LICENSE-MIT and LICENSE-APACHE
files for the specific language governing permissions and limitations under
each license.
*/

package org.contentauth.c2pa.test.shared

import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.contentauth.c2pa.Builder
import org.contentauth.c2pa.ByteArrayStream
import org.contentauth.c2pa.C2PA
import org.contentauth.c2pa.C2PAError
import org.contentauth.c2pa.C2PASettings
import org.contentauth.c2pa.CallbackStream
import org.contentauth.c2pa.CertificateManager
import org.contentauth.c2pa.DataStream
import org.contentauth.c2pa.FileStream
import org.contentauth.c2pa.KeyStoreSigner
import org.contentauth.c2pa.Reader
import org.contentauth.c2pa.SeekMode
import org.contentauth.c2pa.Signer
import org.contentauth.c2pa.SignerException
import org.contentauth.c2pa.SignerInfo
import org.contentauth.c2pa.SigningAlgorithm
import org.contentauth.c2pa.WebServiceSigner
import org.contentauth.c2pa.derToRawSignature
import org.contentauth.c2pa.manifest.ClaimGeneratorInfo
import org.contentauth.c2pa.manifest.Ingredient
import org.contentauth.c2pa.manifest.ManifestDefinition
import org.contentauth.c2pa.manifest.ManifestValidator
import org.contentauth.c2pa.settings.C2PASettingsDefinition
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.util.concurrent.TimeUnit

/**
 * Tests that drive the library's failure paths: bad input to the native wrappers, streams that
 * fail, a signing service that returns errors, model input the decoders reject, and missing
 * keystore keys. Each test collects every case that did not fail as expected and reports them
 * together, so one run shows all of them.
 */
abstract class ErrorPathTests : TestBase() {

    companion object {
        // Use 10.0.2.2 for Android emulator to access host's localhost
        private const val EMULATOR_SERVER_URL = "http://10.0.2.2:8080"
        private const val FAILURES_PATH = "/api/v1/failures/configuration"

        private fun getServerUrl(): String = System.getenv("SIGNING_SERVER_URL") ?: EMULATOR_SERVER_URL
    }

    /** Returns the [E] thrown by [block], or `null` when it returns. Any other throwable propagates. */
    protected inline fun <reified E : Throwable> failureOf(block: () -> Unit): E? = try {
        block()
        null
    } catch (e: Throwable) {
        if (e is E) e else throw e
    }

    /**
     * Records [label] unless [block] throws a [C2PAError.Api] carrying a native message: not blank
     * and not the wrapper's [fallback] text.
     */
    protected fun MutableList<String>.expectNative(label: String, fallback: String, block: () -> Unit) {
        val error =
            try {
                block()
                add("$label: did not throw")
                return
            } catch (e: C2PAError.Api) {
                e
            } catch (e: Throwable) {
                add("$label: threw ${e::class.simpleName}: ${e.message}")
                return
            }
        if (error.message.isBlank() || error.message == fallback) {
            add("$label: message was '${error.message}', not a native error")
        }
    }

    /** Records [label] unless [block] throws an [E] whose message satisfies [check]. */
    protected inline fun <reified E : Throwable> MutableList<String>.expectThrows(
        label: String,
        check: (E) -> Boolean = { true },
        block: () -> Unit,
    ) {
        val error =
            try {
                failureOf<E>(block)
            } catch (e: Throwable) {
                add("$label: threw ${e::class.simpleName}: ${e.message}")
                return
            }
        when {
            error == null -> add("$label: did not throw")
            !check(error) -> add("$label: unexpected ${error::class.simpleName}: ${error.message}")
        }
    }

    private fun result(name: String, problems: List<String>, checked: Int): TestResult = TestResult(
        name,
        problems.isEmpty(),
        if (problems.isEmpty()) {
            "All $checked failure paths failed as expected"
        } else {
            problems.joinToString("; ")
        },
        "Checked $checked cases; problems: ${problems.size}",
    )

    private fun failingReader(): CallbackStream = CallbackStream(
        reader = { _, _ -> throw IOException("read failed") },
        seeker = { _, _ -> 0L },
    )

    private fun failingWriter(): CallbackStream = CallbackStream(
        writer = { _, _ -> throw IOException("write failed") },
        seeker = { _, _ -> 0L },
        flusher = { 0 },
    )

    private fun jpeg(): ByteArray = loadResourceAsBytes("adobe_20220124_ci")

    // Native wrappers

    suspend fun testBuilderNativeErrorPaths(): TestResult = withContext(Dispatchers.IO) {
        runTest("Builder Native Error Paths") {
            val problems = mutableListOf<String>()
            val image = jpeg()

            fun withBuilder(block: (Builder) -> Unit) = Builder.fromJson(TEST_MANIFEST_JSON).use(block)

            problems.expectNative("withArchive(garbage)", "Failed to set builder archive") {
                withBuilder { b ->
                    ByteArrayStream(byteArrayOf(0, 1, 2, 3)).use { b.withArchive(it) }
                }
            }
            problems.expectNative("addIngredient(invalid JSON)", "Failed to add ingredient") {
                withBuilder { b ->
                    ByteArrayStream(image).use { b.addIngredient("{not json", "image/jpeg", it) }
                }
            }
            // A stream callback's own exception is rethrown in place of the native error.
            problems.expectThrows<IOException>("addResource(failing stream)", { it.message == "read failed" }) {
                withBuilder { b -> failingReader().use { b.addResource("thumb.jpg", it) } }
            }
            problems.expectThrows<IOException>("toArchive(failing stream)", { it.message == "write failed" }) {
                withBuilder { b -> failingWriter().use { b.toArchive(it) } }
            }
            // The JNI layer range-checks the chunk size before calling into the core.
            problems.expectThrows<IllegalArgumentException>("setFixedSizeMerkle(-1)") {
                withBuilder { b -> b.setFixedSizeMerkle(-1) }
            }

            result("Builder Native Error Paths", problems, 5)
        }
    }

    suspend fun testReaderWithFragmentErrorPath(): TestResult = withContext(Dispatchers.IO) {
        runTest("Reader withFragment Error Path") {
            val problems = mutableListOf<String>()
            ByteArrayStream(jpeg()).use { source ->
                Reader.fromStream("image/jpeg", source).use { reader ->
                    ByteArrayStream(ByteArray(16)).use { init ->
                        ByteArrayStream(ByteArray(16)).use { fragment ->
                            problems.expectNative(
                                "withFragment(garbage)",
                                "Failed to configure reader with fragment",
                            ) {
                                reader.withFragment("video/mp4", init, fragment)
                            }
                        }
                    }
                }
            }
            result("Reader withFragment Error Path", problems, 1)
        }
    }

    suspend fun testSettingsSetValueErrorPath(): TestResult = withContext(Dispatchers.IO) {
        runTest("Settings setValue Error Path") {
            val problems = mutableListOf<String>()
            problems.expectNative("setValue(bool path, non-bool value)", "Failed to set settings value") {
                C2PASettings.create().use { it.setValue("verify.verify_after_sign", "not-a-bool") }
            }
            result("Settings setValue Error Path", problems, 1)
        }
    }

    suspend fun testCawgRolesLimit(): TestResult = withContext(Dispatchers.IO) {
        runTest("CAWG Roles Limit") {
            val problems = mutableListOf<String>()
            val certPem = loadResourceAsString("es256_certs")
            val keyPem = loadResourceAsString("es256_private")
            Signer.fromKeys(certPem, keyPem, SigningAlgorithm.ES256).use { c2paSigner ->
                Signer.fromKeys(certPem, keyPem, SigningAlgorithm.ES256).use { identitySigner ->
                    problems.expectThrows<C2PAError.Api>(
                        "256 roles",
                        { it.message.startsWith("roles cannot exceed") },
                    ) {
                        Signer.withCawgIdentity(
                            c2pa = c2paSigner,
                            identity = identitySigner,
                            referencedAssertions = listOf("c2pa.actions"),
                            roles = List(256) { "cawg.creator" },
                        ).close()
                    }
                }
            }
            result("CAWG Roles Limit", problems, 1)
        }
    }

    suspend fun testC2PAFileErrorPaths(): TestResult = withContext(Dispatchers.IO) {
        runTest("C2PA File Error Paths") {
            val problems = mutableListOf<String>()
            val dir = getContext().cacheDir
            val signerInfo =
                SignerInfo(
                    algorithm = SigningAlgorithm.ES256,
                    certificatePEM = loadResourceAsString("es256_certs"),
                    privateKeyPEM = loadResourceAsString("es256_private"),
                )
            val source = copyResourceToFile("adobe_20220124_ci", "error_path_source.jpg")
            try {
                problems.expectThrows<C2PAError.Api>("read(missing file)", {
                    it.message.startsWith("File not found")
                }) {
                    C2PA.read(File(dir, "error_path_missing.jpg"))
                }
                problems.expectThrows<C2PAError.Api>(
                    "signFile(missing source)",
                    { it.message.startsWith("Source file not found") },
                ) {
                    C2PA.signFile(
                        File(dir, "error_path_missing.jpg").absolutePath,
                        File(dir, "error_path_out.jpg").absolutePath,
                        TEST_MANIFEST_JSON,
                        signerInfo,
                    )
                }
                problems.expectThrows<C2PAError.Api>(
                    "signFile(destination in missing directory)",
                    // FileStream's IOException (ENOENT) is wrapped as-is by signFile.
                    { it.message == "No such file or directory" },
                ) {
                    C2PA.signFile(
                        source.absolutePath,
                        File(dir, "error_path_no_such_dir/out.jpg").absolutePath,
                        TEST_MANIFEST_JSON,
                        signerInfo,
                    )
                }
                problems.expectNative("ed25519Sign(invalid key)", "Failed to sign with Ed25519") {
                    C2PA.ed25519Sign(byteArrayOf(1), "not a key")
                }
            } finally {
                source.delete()
            }
            result("C2PA File Error Paths", problems, 4)
        }
    }

    // Streams, DER parsing and the web-service signer

    suspend fun testStreamErrorPaths(): TestResult = withContext(Dispatchers.IO) {
        runTest("Stream Error Paths") {
            val problems = mutableListOf<String>()
            val bytes = byteArrayOf(1, 2, 3, 4)
            val invalidMode = 99

            DataStream(bytes).use { s ->
                problems.expectThrows<UnsupportedOperationException>("DataStream.write") { s.write(bytes, 1) }
                problems.expectThrows<UnsupportedOperationException>("DataStream.flush") { s.flush() }
                if (s.seek(0, invalidMode) != -1L) problems.add("DataStream.seek(invalid mode) did not return -1")
            }
            ByteArrayStream(bytes).use { s ->
                if (s.seek(0, invalidMode) != -1L) problems.add("ByteArrayStream.seek(invalid mode) did not return -1")
            }
            CallbackStream(reader = { _, _ -> 0 }).use { s ->
                problems.expectThrows<UnsupportedOperationException>("CallbackStream.seek(no seeker)") {
                    s.seek(0, SeekMode.START.value)
                }
            }
            CallbackStream(seeker = { _, _ -> 0L }).use { s ->
                problems.expectThrows<IllegalArgumentException>("CallbackStream.seek(invalid mode)") {
                    s.seek(0, invalidMode)
                }
            }
            CallbackStream().use { s ->
                problems.expectThrows<UnsupportedOperationException>("CallbackStream.read(no reader)") {
                    s.read(ByteArray(1), 1)
                }
                problems.expectThrows<UnsupportedOperationException>("CallbackStream.write(no writer)") {
                    s.write(bytes, 1)
                }
                problems.expectThrows<UnsupportedOperationException>("CallbackStream.flush(no flusher)") { s.flush() }
            }

            val file = File(getContext().cacheDir, "error_path_stream.bin")
            try {
                FileStream(file).use { s ->
                    problems.expectThrows<IllegalArgumentException>("FileStream.seek(invalid mode)") {
                        s.seek(0, invalidMode)
                    }
                }
                // After close() the underlying file is closed, so every operation hits its catch.
                val closed = FileStream(file)
                closed.close()
                problems.expectThrows<IOException>("FileStream.read(closed)") { closed.read(ByteArray(1), 1) }
                problems.expectThrows<IOException>("FileStream.write(closed)") { closed.write(bytes, 1) }
                problems.expectThrows<IOException>("FileStream.seek(closed)") { closed.seek(0, SeekMode.START.value) }
                problems.expectThrows<IOException>("FileStream.flush(closed)") { closed.flush() }
            } finally {
                file.delete()
            }

            result("Stream Error Paths", problems, 14)
        }
    }

    suspend fun testDerSignatureErrorPaths(): TestResult = withContext(Dispatchers.IO) {
        runTest("DER Signature Error Paths") {
            val problems = mutableListOf<String>()
            fun der(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

            problems.expectThrows<IllegalArgumentException>("missing SEQUENCE", { it.message!!.contains("SEQUENCE") }) {
                derToRawSignature(der(0x31, 0x06, 0x02, 0x01, 0x01, 0x02, 0x01, 0x01), 32)
            }
            problems.expectThrows<IllegalArgumentException>(
                "missing INTEGER for r",
                { it.message!!.contains("INTEGER tag for r") },
            ) {
                derToRawSignature(der(0x30, 0x06, 0x03, 0x01, 0x01, 0x02, 0x01, 0x01), 32)
            }
            problems.expectThrows<IllegalArgumentException>(
                "missing INTEGER for s",
                { it.message!!.contains("INTEGER tag for s") },
            ) {
                derToRawSignature(der(0x30, 0x06, 0x02, 0x01, 0x01, 0x03, 0x01, 0x01), 32)
            }

            result("DER Signature Error Paths", problems, 3)
        }
    }

    private suspend fun isSigningServerAvailable(): Boolean = withContext(Dispatchers.IO) {
        try {
            val client =
                OkHttpClient.Builder()
                    .connectTimeout(5, TimeUnit.SECONDS)
                    .readTimeout(5, TimeUnit.SECONDS)
                    .build()
            val request = Request.Builder().url("${getServerUrl()}/health").build()
            client.newCall(request).execute().use { it.isSuccessful }
        } catch (e: Exception) {
            false
        }
    }

    private fun failureSigner(case: String): WebServiceSigner =
        WebServiceSigner("${getServerUrl()}$FAILURES_PATH/$case")

    suspend fun testWebServiceSignerErrorPaths(): TestResult = withContext(Dispatchers.IO) {
        val name = "Web Service Signer Error Paths"
        if (!isSigningServerAvailable()) return@withContext signingServerUnavailable(name)
        runTest(name) {
            val problems = mutableListOf<String>()

            problems.expectThrows<SignerException.HttpError>("configuration 500", { it.statusCode == 500 }) {
                failureSigner("http-error").createSigner().close()
            }
            problems.expectThrows<SignerException.UnsupportedAlgorithm>(
                "unsupported algorithm",
                { it.algorithm == "rs999" },
            ) {
                failureSigner("unsupported-algorithm").createSigner().close()
            }
            problems.expectThrows<SignerException.InvalidCertificateChain>("invalid chain") {
                failureSigner("invalid-chain").createSigner().close()
            }
            val message = SignerException.HttpError(500, "boom").message
            if (message != "HTTP error: 500 - boom") problems.add("HttpError message was '$message'")

            result(name, problems, 4)
        }
    }

    suspend fun testWebServiceSignFailure(): TestResult = withContext(Dispatchers.IO) {
        val name = "Web Service Sign Failure"
        if (!isSigningServerAvailable()) return@withContext signingServerUnavailable(name)
        runTest(name) {
            val problems = mutableListOf<String>()
            failureSigner("sign-fails").createSigner().use { signer ->
                Builder.fromJson(TEST_MANIFEST_JSON).use { builder ->
                    ByteArrayStream(jpeg()).use { source ->
                        ByteArrayStream().use { dest ->
                            // The signer callback's HttpError is rethrown in place of the native error.
                            problems.expectThrows<SignerException.HttpError>(
                                "sign with failing signing service",
                                { it.statusCode == 500 && it.body == "boom" },
                            ) {
                                builder.sign("image/jpeg", source, dest, signer)
                            }
                        }
                    }
                }
            }
            result(name, problems, 1)
        }
    }

    // Settings and manifest models

    suspend fun testSettingsDefinitionRejects(): TestResult = withContext(Dispatchers.IO) {
        runTest("Settings Definition Rejects") {
            val problems = mutableListOf<String>()
            val cases =
                listOf(
                    """{"builder":{"intent":"bogus"}}""" to "Unknown intent string",
                    """{"builder":{"intent":{"edit":1}}}""" to "Expected 'create' key",
                    """{"builder":{"intent":[1]}}""" to "Unexpected JSON element",
                    """{"signer":{"neither":{}}}""" to "Expected 'local' or 'remote'",
                )
            for ((json, expected) in cases) {
                problems.expectThrows<Exception>(json, { it.message.orEmpty().contains(expected) }) {
                    C2PASettingsDefinition.fromJson(json)
                }
            }
            result("Settings Definition Rejects", problems, cases.size)
        }
    }

    suspend fun testAssertionDefinitionRejects(): TestResult = withContext(Dispatchers.IO) {
        runTest("Assertion Definition Rejects") {
            val problems = mutableListOf<String>()
            fun manifest(assertion: String) =
                """{"title":"t","claim_generator_info":[{"name":"test"}],"assertions":[$assertion]}"""

            problems.expectThrows<Exception>("assertion without label", {
                it.message.orEmpty().contains("Missing label")
            }) {
                ManifestDefinition.fromJson(manifest("""{"data":{}}"""))
            }
            problems.expectThrows<Exception>("assertion without data", {
                it.message.orEmpty().contains("Missing data")
            }) {
                ManifestDefinition.fromJson(manifest("""{"label":"c2pa.actions"}"""))
            }
            result("Assertion Definition Rejects", problems, 2)
        }
    }

    suspend fun testValidatorIngredientWithoutRelationship(): TestResult = withContext(Dispatchers.IO) {
        runTest("Validator Ingredient Without Relationship") {
            val manifest =
                ManifestDefinition(
                    title = "t",
                    claimGeneratorInfo = listOf(ClaimGeneratorInfo(name = "test")),
                    ingredients = listOf(Ingredient(title = "orphan.jpg")),
                )
            val warnings = ManifestValidator.validate(manifest).warnings
            val found = warnings.any { it.contains("has no relationship specified") }
            TestResult(
                "Validator Ingredient Without Relationship",
                found,
                if (found) "Ingredient without relationship was flagged" else "No warning; warnings were $warnings",
            )
        }
    }

    // Keystore and certificate manager

    private fun missingAlias(test: String) = "error-path-$test-${System.nanoTime()}"

    private fun deleteAlias(alias: String) {
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(alias)
    }

    suspend fun testCertificateManagerMissingKey(): TestResult = withContext(Dispatchers.IO) {
        runTest("Certificate Manager Missing Key") {
            val problems = mutableListOf<String>()
            val alias = missingAlias("csr")
            try {
                problems.expectThrows<C2PAError.Api>(
                    "createCSR(missing alias)",
                    { it.message.startsWith("Private key not found") },
                ) {
                    CertificateManager.createCSR(alias, CertificateManager.CertificateConfig(commonName = "x"))
                }
                if (CertificateManager.isKeyHardwareBacked(alias)) {
                    problems.add("isKeyHardwareBacked(missing alias) returned true")
                }
                var checked = 2
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    checked++
                    if (CertificateManager.isKeyStrongBoxBacked(alias)) {
                        problems.add("isKeyStrongBoxBacked(missing alias) returned true")
                    }
                }
                result("Certificate Manager Missing Key", problems, checked)
            } finally {
                deleteAlias(alias)
            }
        }
    }

    suspend fun testKeyStoreSignerErrorPaths(): TestResult = withContext(Dispatchers.IO) {
        runTest("KeyStore Signer Error Paths") {
            val problems = mutableListOf<String>()
            val chain = loadResourceAsString("es256_certs")
            val alias = missingAlias("keystore")
            try {
                problems.expectThrows<C2PAError.Api>(
                    "createSigner(ED25519)",
                    { it.message == "Ed25519 not supported by Android KeyStore" },
                ) {
                    KeyStoreSigner.createSigner(SigningAlgorithm.ED25519, chain, alias).close()
                }
                KeyStoreSigner.createSigner(SigningAlgorithm.ES256, chain, alias).use { signer ->
                    Builder.fromJson(TEST_MANIFEST_JSON).use { builder ->
                        ByteArrayStream(jpeg()).use { source ->
                            ByteArrayStream().use { dest ->
                                // The keystore callback's error is rethrown in place of the native error.
                                problems.expectThrows<C2PAError.Api>(
                                    "sign with missing keystore key",
                                    { it.message == "Key '$alias' not found in KeyStore" },
                                ) {
                                    builder.sign("image/jpeg", source, dest, signer)
                                }
                            }
                        }
                    }
                }
            } finally {
                deleteAlias(alias)
            }
            result("KeyStore Signer Error Paths", problems, 2)
        }
    }
}
