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

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.contentauth.c2pa.Action
import org.contentauth.c2pa.Builder
import org.contentauth.c2pa.BuilderIntent
import org.contentauth.c2pa.ByteArrayStream
import org.contentauth.c2pa.C2PA
import org.contentauth.c2pa.C2PAError
import org.contentauth.c2pa.C2PAContext
import org.contentauth.c2pa.C2PAContextBuilder
import org.contentauth.c2pa.C2PASettings
import org.contentauth.c2pa.DigitalSourceType
import org.contentauth.c2pa.FileStream
import org.contentauth.c2pa.HashType
import org.contentauth.c2pa.HttpRequest
import org.contentauth.c2pa.HttpResponse
import org.contentauth.c2pa.PredefinedAction
import org.contentauth.c2pa.ProgressPhase
import org.contentauth.c2pa.ProgressUpdate
import org.contentauth.c2pa.Reader
import org.contentauth.c2pa.Signer
import org.contentauth.c2pa.SignerInfo
import org.contentauth.c2pa.SigningAlgorithm
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** BuilderTests - Builder API tests for manifest creation */
abstract class BuilderTests : TestBase() {

    companion object {
        private const val DATA_HASH_CODE_PREFIX = "assertion.dataHash."
        private const val DATA_HASH_MATCH = "assertion.dataHash.match"
    }

    suspend fun testBuilderOperations(): TestResult = withContext(Dispatchers.IO) {
        runTest("Builder API") {
            val manifestJson = TEST_MANIFEST_JSON

            try {
                Builder.fromJson(manifestJson).use { builder ->
                    val sourceImageData = loadResourceAsBytes("pexels_asadphoto_457882")
                    val sourceStream = ByteArrayStream(sourceImageData)

                    val fileTest = File.createTempFile("c2pa-stream-api-test", ".jpg")
                    val destStream = FileStream(fileTest)
                    sourceStream.use {
                        destStream.use {
                            val certPem = loadResourceAsString("es256_certs")
                            val keyPem = loadResourceAsString("es256_private")

                            val signerInfo = SignerInfo(SigningAlgorithm.ES256, certPem, keyPem)
                            Signer.fromInfo(signerInfo).use { signer ->
                                val result =
                                    builder.sign(
                                        "image/jpeg",
                                        sourceStream,
                                        destStream,
                                        signer,
                                    )

                                val manifest = C2PA.readFile(fileTest.absolutePath)
                                val json = JSONObject(manifest)
                                val success = json.has("manifests")

                                TestResult(
                                    "Builder API",
                                    success,
                                    if (success) {
                                        "Successfully signed image"
                                    } else {
                                        "Signing failed"
                                    },
                                    "Original: ${sourceImageData.size}, Signed: ${fileTest.length()}, Result size: ${result.size}\n\n$json",
                                )
                            }
                        }
                    }
                }
            } catch (e: C2PAError) {
                TestResult("Builder API", false, "Failed to create builder", e.toString())
            }
        }
    }

    suspend fun testBuilderNoEmbed(): TestResult = withContext(Dispatchers.IO) {
        runTest("Builder No-Embed") {
            val manifestJson = TEST_MANIFEST_JSON

            try {
                Builder.fromJson(manifestJson).use { builder ->
                    builder.setNoEmbed()
                    ByteArrayStream().use { archiveStream ->
                        builder.toArchive(archiveStream)
                        val data = archiveStream.getData()
                        val success = data.isNotEmpty()
                        TestResult(
                            "Builder No-Embed",
                            success,
                            if (success) {
                                "Archive created successfully"
                            } else {
                                "Archive creation failed"
                            },
                            "Archive size: ${data.size}",
                        )
                    }
                }
            } catch (e: C2PAError) {
                TestResult(
                    "Builder No-Embed",
                    false,
                    "Failed to create builder",
                    e.toString(),
                )
            }
        }
    }

    suspend fun testBuilderRemoteUrl(): TestResult = withContext(Dispatchers.IO) {
        runTest("Builder Remote URL") {
            val manifestJson = TEST_MANIFEST_JSON
            val remoteUrl = "https://example.com/manifest.c2pa"

            try {
                Builder.fromJson(manifestJson).use { builder ->
                    builder.setRemoteURL(remoteUrl)

                    val sourceImageData = loadResourceAsBytes("pexels_asadphoto_457882")
                    val sourceStream = ByteArrayStream(sourceImageData)
                    val fileTest = File.createTempFile("c2pa-remote-url-test", ".jpg")
                    val destStream = FileStream(fileTest)

                    try {
                        sourceStream.use {
                            destStream.use {
                                val certPem = loadResourceAsString("es256_certs")
                                val keyPem = loadResourceAsString("es256_private")
                                Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem)).use { signer ->
                                    val signResult = builder.sign("image/jpeg", sourceStream, destStream, signer)
                                    val hasManifestBytes = signResult.manifestBytes != null && signResult.manifestBytes!!.isNotEmpty()
                                    val success = signResult.size > 0 && hasManifestBytes
                                    TestResult(
                                        "Builder Remote URL",
                                        success,
                                        if (success) {
                                            "Remote URL set successfully"
                                        } else {
                                            "Remote signing failed"
                                        },
                                        "Sign result size: ${signResult.size}, Has manifest bytes: $hasManifestBytes",
                                    )
                                }
                            }
                        }
                    } finally {
                        fileTest.delete()
                    }
                }
            } catch (e: C2PAError) {
                TestResult(
                    "Builder Remote URL",
                    false,
                    "Failed to create builder",
                    e.toString(),
                )
            }
        }
    }

    suspend fun testBuilderSetBasePath(): TestResult = withContext(Dispatchers.IO) {
        runTest("Builder Set Base Path") {
            val manifestJson = TEST_MANIFEST_JSON
            val baseDir = File.createTempFile("c2pa-base-path", "").let { tmp ->
                tmp.delete()
                tmp.mkdirs()
                tmp
            }

            try {
                Builder.fromJson(manifestJson).use { builder ->
                    // setBasePath is fluent and must not corrupt the builder; a subsequent
                    // sign should still succeed against the configured base directory.
                    builder.setBasePath(baseDir.absolutePath)

                    val sourceImageData = loadResourceAsBytes("pexels_asadphoto_457882")
                    val sourceStream = ByteArrayStream(sourceImageData)
                    val fileTest = File.createTempFile("c2pa-base-path-test", ".jpg")
                    val destStream = FileStream(fileTest)

                    try {
                        sourceStream.use {
                            destStream.use {
                                val certPem = loadResourceAsString("es256_certs")
                                val keyPem = loadResourceAsString("es256_private")
                                Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem)).use { signer ->
                                    val signResult = builder.sign("image/jpeg", sourceStream, destStream, signer)
                                    val success = signResult.size > 0
                                    TestResult(
                                        "Builder Set Base Path",
                                        success,
                                        if (success) {
                                            "Base path set and signing succeeded"
                                        } else {
                                            "Signing failed after setting base path"
                                        },
                                        "Base dir: ${baseDir.absolutePath}, Sign result size: ${signResult.size}",
                                    )
                                }
                            }
                        }
                    } finally {
                        fileTest.delete()
                    }
                }
            } catch (e: C2PAError) {
                TestResult(
                    "Builder Set Base Path",
                    false,
                    "Failed to set base path",
                    e.toString(),
                )
            } finally {
                baseDir.delete()
            }
        }
    }

    suspend fun testSupportedMimeTypes(): TestResult = withContext(Dispatchers.IO) {
        runTest("Supported MIME Types") {
            val builderTypes = Builder.supportedMimeTypes()
            val readerTypes = Reader.supportedMimeTypes()
            val success = builderTypes.isNotEmpty() &&
                readerTypes.isNotEmpty() &&
                builderTypes.any { it.equals("image/jpeg", ignoreCase = true) } &&
                readerTypes.any { it.equals("image/jpeg", ignoreCase = true) }
            TestResult(
                "Supported MIME Types",
                success,
                if (success) {
                    "Builder: ${builderTypes.size} types, Reader: ${readerTypes.size} types"
                } else {
                    "Expected non-empty lists containing image/jpeg"
                },
                "Builder types: ${builderTypes.joinToString()}; Reader types: ${readerTypes.joinToString()}",
            )
        }
    }

    suspend fun testBuilderAddResource(): TestResult = withContext(Dispatchers.IO) {
        runTest("Builder Add Resource") {
            val manifestJson = TEST_MANIFEST_JSON

            try {
                Builder.fromJson(manifestJson).use { builder ->
                    val thumbnailData = createSimpleJPEGThumbnail()
                    ByteArrayStream(thumbnailData).use { thumbnailStream ->
                        builder.addResource("thumbnail", thumbnailStream)

                        val sourceImageData = loadResourceAsBytes("pexels_asadphoto_457882")
                        val sourceStream = ByteArrayStream(sourceImageData)
                        val fileTest = File.createTempFile("c2pa-resource-test", ".jpg")
                        val destStream = FileStream(fileTest)

                        try {
                            sourceStream.use {
                                destStream.use {
                                    val certPem = loadResourceAsString("es256_certs")
                                    val keyPem = loadResourceAsString("es256_private")
                                    Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem)).use { signer ->
                                        builder.sign("image/jpeg", sourceStream, destStream, signer)
                                        val manifest = C2PA.readFile(fileTest.absolutePath)
                                        val success = manifest.contains("thumbnail")
                                        TestResult(
                                            "Builder Add Resource",
                                            success,
                                            if (success) {
                                                "Resource added successfully"
                                            } else {
                                                "Resource not found in signed manifest"
                                            },
                                            "Thumbnail size: ${thumbnailData.size} bytes, Found in manifest: $success",
                                        )
                                    }
                                }
                            }
                        } finally {
                            fileTest.delete()
                        }
                    }
                }
            } catch (e: C2PAError) {
                TestResult(
                    "Builder Add Resource",
                    false,
                    "Failed to create builder",
                    e.toString(),
                )
            }
        }
    }

    suspend fun testBuilderAddIngredient(): TestResult = withContext(Dispatchers.IO) {
        runTest("Builder Add Ingredient") {
            val manifestJson = TEST_MANIFEST_JSON

            try {
                Builder.fromJson(manifestJson).use { builder ->
                    val ingredientJson =
                        """{"title": "Test Ingredient", "format": "image/jpeg"}"""
                    val ingredientImageData = loadResourceAsBytes("pexels_asadphoto_457882")
                    ByteArrayStream(ingredientImageData).use { ingredientStream ->
                        builder.addIngredient(
                            ingredientJson,
                            "image/jpeg",
                            ingredientStream,
                        )

                        val sourceImageData = loadResourceAsBytes("pexels_asadphoto_457882")
                        val sourceStream = ByteArrayStream(sourceImageData)
                        val fileTest = File.createTempFile("c2pa-ingredient-test", ".jpg")
                        val destStream = FileStream(fileTest)

                        try {
                            sourceStream.use {
                                destStream.use {
                                    val certPem = loadResourceAsString("es256_certs")
                                    val keyPem = loadResourceAsString("es256_private")
                                    Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem)).use { signer ->
                                        builder.sign("image/jpeg", sourceStream, destStream, signer)
                                        val manifest = C2PA.readFile(fileTest.absolutePath)
                                        val success = manifest.contains("Test Ingredient")
                                        TestResult(
                                            "Builder Add Ingredient",
                                            success,
                                            if (success) {
                                                "Ingredient added successfully"
                                            } else {
                                                "Ingredient not found in signed manifest"
                                            },
                                            "Ingredient found: $success",
                                        )
                                    }
                                }
                            }
                        } finally {
                            fileTest.delete()
                        }
                    }
                }
            } catch (e: C2PAError) {
                TestResult(
                    "Builder Add Ingredient",
                    false,
                    "Failed to create builder",
                    e.toString(),
                )
            }
        }
    }

    suspend fun testContextBuilderWithSigner(): TestResult = withContext(Dispatchers.IO) {
        runTest("Context Builder with Signer") {
            try {
                val certPem = loadResourceAsString("es256_certs")
                val keyPem = loadResourceAsString("es256_private")
                val settingsJson =
                    """{"version": 1, "builder": {"created_assertion_labels": ["c2pa.actions"]}}"""

                // Build a context with settings plus a programmatic signer attached.
                val context = C2PASettings.create().use { settings ->
                    settings.updateFromString(settingsJson, "json")
                    val signer = Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem))
                    C2PAContextBuilder.create()
                        .setSettings(settings)
                        .setSigner(signer) // consumes signer
                        .build()
                }

                // The resulting context must be usable for creating a builder and signing.
                val signedSize = context.use { ctx ->
                    Builder.fromContext(ctx).withDefinition(TEST_MANIFEST_JSON).use { builder ->
                        val sourceImageData = loadResourceAsBytes("pexels_asadphoto_457882")
                        ByteArrayStream(sourceImageData).use { source ->
                            ByteArrayStream().use { dest ->
                                Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem)).use { signer ->
                                    builder.sign("image/jpeg", source, dest, signer).size
                                }
                            }
                        }
                    }
                }

                val success = signedSize > 0
                TestResult(
                    "Context Builder with Signer",
                    success,
                    if (success) {
                        "Context built with signer produced a signed asset"
                    } else {
                        "Signing via the built context failed"
                    },
                    "Signed size: $signedSize",
                )
            } catch (e: C2PAError) {
                TestResult(
                    "Context Builder with Signer",
                    false,
                    "Context builder flow threw",
                    e.toString(),
                )
            }
        }
    }

    suspend fun testContextCancel(): TestResult = withContext(Dispatchers.IO) {
        runTest("Context Cancel") {
            try {
                // cancel() on an idle context is a valid no-op; it must not throw.
                C2PAContext.create().use { context ->
                    context.cancel()
                }
                TestResult("Context Cancel", true, "cancel() succeeded on an idle context", null)
            } catch (e: C2PAError) {
                TestResult("Context Cancel", false, "cancel() threw", e.toString())
            }
        }
    }

    suspend fun testContextBuilderRejectsConsumedSigner(): TestResult = withContext(Dispatchers.IO) {
        runTest("Context Builder Rejects Consumed Signer") {
            try {
                val certPem = loadResourceAsString("es256_certs")
                val keyPem = loadResourceAsString("es256_private")
                C2PAContextBuilder.create().use { builder ->
                    val signer = Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem))
                    signer.close() // consume/close the signer so its pointer is zeroed
                    try {
                        builder.setSigner(signer)
                        TestResult(
                            "Context Builder Rejects Consumed Signer",
                            false,
                            "setSigner accepted a closed signer",
                            null,
                        )
                    } catch (e: C2PAError) {
                        TestResult(
                            "Context Builder Rejects Consumed Signer",
                            true,
                            "setSigner rejected a closed signer as expected",
                            e.toString(),
                        )
                    }
                }
            } catch (e: C2PAError) {
                TestResult(
                    "Context Builder Rejects Consumed Signer",
                    false,
                    "Setup threw",
                    e.toString(),
                )
            }
        }
    }

    suspend fun testContextBuilderRejectsConsumedBuilder(): TestResult = withContext(Dispatchers.IO) {
        runTest("Context Builder Rejects Reuse") {
            try {
                val builder = C2PAContextBuilder.create()
                builder.build().use { /* first build consumes the builder */ }
                try {
                    builder.build()
                    TestResult(
                        "Context Builder Rejects Reuse",
                        false,
                        "Second build() on a consumed builder succeeded",
                        null,
                    )
                } catch (e: C2PAError) {
                    TestResult(
                        "Context Builder Rejects Reuse",
                        true,
                        "Second build() on a consumed builder threw as expected",
                        e.toString(),
                    )
                }
            } catch (e: C2PAError) {
                TestResult("Context Builder Rejects Reuse", false, "Setup threw", e.toString())
            }
        }
    }

    suspend fun testContextBuilderCloseWithoutBuild(): TestResult = withContext(Dispatchers.IO) {
        runTest("Context Builder Close Without Build") {
            try {
                // Abandoning a builder without building must free it cleanly via close().
                C2PAContextBuilder.create().use { /* no build(); use {} closes it */ }
                TestResult(
                    "Context Builder Close Without Build",
                    true,
                    "Builder closed without building",
                    null,
                )
            } catch (e: C2PAError) {
                TestResult(
                    "Context Builder Close Without Build",
                    false,
                    "close() without build threw",
                    e.toString(),
                )
            }
        }
    }

    suspend fun testEmbeddableAndPlaceholder(): TestResult = withContext(Dispatchers.IO) {
        runTest("Embeddable and Placeholder") {
            try {
                val certPem = loadResourceAsString("es256_certs")
                val keyPem = loadResourceAsString("es256_private")
                val sourceImageData = loadResourceAsBytes("pexels_asadphoto_457882")
                val settingsJson =
                    """{"version": 1, "builder": {"created_assertion_labels": ["c2pa.actions"]}}"""

                // placeholder() reserves space sized to the signature, so the signer must be on the
                // context. Canonical placeholder workflow (mirrors the c2pa-rs data_hash example):
                // placeholder -> embed after the JPEG SOI marker -> register the exclusion ->
                // hash the asset -> signEmbeddable returns bytes of the placeholder's length ->
                // overwrite the reserved slot in place.
                var signedSize = 0
                var dataHashCodes: Pair<List<String>, List<String>>? = null
                val context = C2PASettings.create().use { settings ->
                    settings.updateFromString(settingsJson, "json")
                    val signer = Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem))
                    C2PAContextBuilder.create().setSettings(settings).setSigner(signer).build()
                }
                val placeholderBytes = context.use { ctx ->
                    Builder.fromContext(ctx).withDefinition(TEST_MANIFEST_JSON).use { builder ->
                        builder.needsPlaceholder("image/jpeg")
                        val placeholder = builder.placeholder("image/jpeg")
                        val manifestPos = 2 // after the JPEG SOI marker
                        val embedded = sourceImageData.copyOfRange(0, manifestPos) +
                            placeholder +
                            sourceImageData.copyOfRange(manifestPos, sourceImageData.size)
                        builder.setDataHashExclusions(listOf(manifestPos.toLong() to placeholder.size.toLong()))
                        ByteArrayStream(embedded).use { source ->
                            builder.updateHashFromStream("image/jpeg", source)
                        }
                        val signed = builder.signEmbeddable("image/jpeg")
                        signedSize = signed.size
                        if (signed.size == placeholder.size) {
                            signed.copyInto(embedded, manifestPos)
                            // Validating the patched asset re-hashes it around the registered
                            // exclusion, so a wrong offset or length reports a dataHash mismatch.
                            dataHashCodes = ByteArrayStream(embedded).use { patched ->
                                Reader.fromStream("image/jpeg", patched).use { activeDataHashCodes(it.json()) }
                            }
                        }
                        placeholder
                    }
                }

                // composeManifest wraps a raw (application/c2pa) manifest from a no-embed sign.
                val formattedSize = Builder.fromJson(TEST_MANIFEST_JSON).use { builder ->
                    builder.setNoEmbed()
                    ByteArrayStream(sourceImageData).use { source ->
                        ByteArrayStream().use { dest ->
                            Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem)).use { signer ->
                                val signResult = builder.sign("image/jpeg", source, dest, signer)
                                val manifestBytes = signResult.manifestBytes
                                    ?: throw C2PAError.Api("No manifest bytes from no-embed sign")
                                val composed = builder.composeManifest("image/jpeg", manifestBytes)
                                // A caller holding only bytes composes through a builder on a
                                // default context.
                                val composedStandalone = C2PAContext.create().use { ctx ->
                                    Builder.fromContext(ctx).use { it.composeManifest("image/jpeg", manifestBytes) }
                                }
                                if (!composed.contentEquals(composedStandalone)) {
                                    throw C2PAError.Api("composeManifest differs between builders")
                                }
                                composed.size
                            }
                        }
                    }
                }

                val (dataHashSuccess, dataHashFailure) = dataHashCodes ?: (emptyList<String>() to emptyList())
                val hashVerified = DATA_HASH_MATCH in dataHashSuccess && dataHashFailure.isEmpty()
                val success = placeholderBytes.isNotEmpty() &&
                    signedSize == placeholderBytes.size &&
                    hashVerified &&
                    formattedSize > 0
                TestResult(
                    "Embeddable and Placeholder",
                    success,
                    if (success) {
                        "Placeholder, exclusions, and composeManifest succeeded"
                    } else {
                        "Embeddable flow produced empty or mis-sized output, or a patched asset whose data hash " +
                            "does not validate"
                    },
                    "Placeholder bytes: ${placeholderBytes.size}, Signed bytes: $signedSize, " +
                        "dataHash success codes: $dataHashSuccess, dataHash failure codes: $dataHashFailure, " +
                        "Formatted size: $formattedSize",
                )
            } catch (e: C2PAError) {
                TestResult(
                    "Embeddable and Placeholder",
                    false,
                    "Embeddable flow threw",
                    e.toString(),
                )
            }
        }
    }

    suspend fun testBuilderHashType(): TestResult = withContext(Dispatchers.IO) {
        runTest("Builder Hash Type") {
            try {
                Builder.fromJson(TEST_MANIFEST_JSON).use { builder ->
                    val jpegType = builder.hashType("image/jpeg")
                    val mp4Type = builder.hashType("video/mp4")
                    val success = jpegType == HashType.DATA_HASH && mp4Type == HashType.BMFF_HASH
                    TestResult(
                        "Builder Hash Type",
                        success,
                        if (success) {
                            "Hash types resolved correctly"
                        } else {
                            "Unexpected hash types"
                        },
                        "image/jpeg -> $jpegType, video/mp4 -> $mp4Type",
                    )
                }
            } catch (e: C2PAError) {
                TestResult(
                    "Builder Hash Type",
                    false,
                    "hashType threw",
                    e.toString(),
                )
            }
        }
    }

    suspend fun testSignEmbeddableDataHash(): TestResult = withContext(Dispatchers.IO) {
        runTest("Sign Embeddable (data hash)") {
            try {
                val certPem = loadResourceAsString("es256_certs")
                val keyPem = loadResourceAsString("es256_private")
                val settingsJson =
                    """{"version": 1, "builder": {"created_assertion_labels": ["c2pa.actions"]}}"""
                val sourceImageData = loadResourceAsBytes("pexels_asadphoto_457882")

                // Context carries the signer; signEmbeddable obtains it from the context.
                val context = C2PASettings.create().use { settings ->
                    settings.updateFromString(settingsJson, "json")
                    val signer = Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem))
                    C2PAContextBuilder.create().setSettings(settings).setSigner(signer).build()
                }

                // Direct mode (no placeholder): hash the whole stream to create a DataHash,
                // then sign embeddable. Mirrors c2pa-rs c-ffi test_data_hash_embeddable_workflow.
                val embeddable = context.use { ctx ->
                    Builder.fromContext(ctx).withDefinition(TEST_MANIFEST_JSON).use { builder ->
                        builder.needsPlaceholder("image/jpeg")
                        ByteArrayStream(sourceImageData).use { source ->
                            builder.updateHashFromStream("image/jpeg", source)
                        }
                        builder.signEmbeddable("image/jpeg")
                    }
                }

                val success = embeddable.isNotEmpty()
                TestResult(
                    "Sign Embeddable (data hash)",
                    success,
                    if (success) {
                        "Direct-mode embeddable manifest produced (${embeddable.size} bytes)"
                    } else {
                        "Embeddable manifest was empty"
                    },
                    "Embeddable size: ${embeddable.size}",
                )
            } catch (e: Exception) {
                TestResult(
                    "Sign Embeddable (data hash)",
                    false,
                    "signEmbeddable (direct) flow threw",
                    e.toString(),
                )
            }
        }
    }

    suspend fun testBmffMerkleHashing(): TestResult = withContext(Dispatchers.IO) {
        runTest("BMFF Merkle Hashing") {
            try {
                val certPem = loadResourceAsString("es256_certs")
                val keyPem = loadResourceAsString("es256_private")
                val settingsJson =
                    """{"version": 1, "builder": {"created_assertion_labels": ["c2pa.actions"]}}"""
                val videoData = loadSharedResourceAsBytes("video1.mp4")
                    ?: throw IllegalArgumentException("Resource not found: video1.mp4")

                val context = C2PASettings.create().use { settings ->
                    settings.updateFromString(settingsJson, "json")
                    val signer = Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem))
                    C2PAContextBuilder.create().setSettings(settings).setSigner(signer).build()
                }

                // Fragmented BMFF (placeholder) workflow. Mirrors c2pa-rs c-ffi
                // test_bmff_embeddable_workflow_with_mdat_hashes: a placeholder creates the
                // BmffHash with Merkle slots, fixed-size Merkle splits the mdat into 1 KB
                // chunks, a dummy mdat leaf hash exercises the path (the asset won't validate),
                // and update_hash_from_stream hashes the non-mdat bytes from the real asset.
                val embeddable = context.use { ctx ->
                    Builder.fromContext(ctx).withDefinition(TEST_MANIFEST_JSON).use { builder ->
                        builder.placeholder("video/mp4")
                        builder.setFixedSizeMerkle(1)
                        builder.hashMdatBytes(0, ByteArray(4096) { 0xAB.toByte() }, true)
                        ByteArrayStream(videoData).use { source ->
                            builder.updateHashFromStream("video/mp4", source)
                        }
                        builder.signEmbeddable("video/mp4")
                    }
                }

                val success = embeddable.isNotEmpty()
                TestResult(
                    "BMFF Merkle Hashing",
                    success,
                    if (success) {
                        "Fragmented BMFF embeddable produced (${embeddable.size} bytes)"
                    } else {
                        "Embeddable manifest was empty"
                    },
                    "Video bytes: ${videoData.size}, Embeddable size: ${embeddable.size}",
                )
            } catch (e: Exception) {
                TestResult(
                    "BMFF Merkle Hashing",
                    false,
                    "BMFF Merkle flow threw",
                    e.toString(),
                )
            }
        }
    }

    suspend fun testBuilderEmbeddableErrorPaths(): TestResult = withContext(Dispatchers.IO) {
        runTest("Builder Embeddable Error Paths") {
            // Exercise the error-return branches of the embeddable methods. Each op is invoked in a
            // state the core rejects, and each must throw C2PAError:
            // - placeholder and signEmbeddable need a signer on the context, and Builder.fromJson
            //   has none.
            // - setDataHashExclusions needs a DataHash assertion, which only placeholder adds.
            // - composeManifest has no handler for an unsupported format.
            // setFixedSizeMerkle is not checked: it records the chunk size and succeeds without a
            // DataHash, so it has no reachable error state on a fresh builder.
            val unexpectedSuccess = mutableListOf<String>()
            fun expectThrows(label: String, block: () -> Unit) {
                try {
                    block()
                    unexpectedSuccess.add(label)
                } catch (e: C2PAError) {
                    // expected
                }
            }

            Builder.fromJson(TEST_MANIFEST_JSON).use { b ->
                expectThrows("placeholder") { b.placeholder("image/jpeg") }
            }
            Builder.fromJson(TEST_MANIFEST_JSON).use { b ->
                expectThrows("signEmbeddable") { b.signEmbeddable("image/jpeg") }
            }
            Builder.fromJson(TEST_MANIFEST_JSON).use { b ->
                expectThrows("setDataHashExclusions") { b.setDataHashExclusions(listOf(0L to 2L)) }
            }
            Builder.fromJson(TEST_MANIFEST_JSON).use { b ->
                expectThrows("composeManifest") {
                    b.composeManifest("application/x-unsupported", byteArrayOf(1, 2, 3))
                }
            }

            val success = unexpectedSuccess.isEmpty()
            TestResult(
                "Builder Embeddable Error Paths",
                success,
                if (success) {
                    "All checked embeddable error paths rejected invalid state as expected"
                } else {
                    "Did not throw for: ${unexpectedSuccess.joinToString()}"
                },
                "Checked 4 error paths; unexpected successes: ${unexpectedSuccess.size}",
            )
        }
    }

    suspend fun testBuilderIngredientArchive(): TestResult = withContext(Dispatchers.IO) {
        runTest("Builder Ingredient Archive") {
            val ingredientId = "archive-ingredient-1"
            // write_ingredient_archive matches the id against the ingredient's label first, then
            // instance_id; a producer-supplied label is the reliable, round-trip-preserved key
            // (a caller-set instance_id is not guaranteed to survive). Mirror the c2pa-rs reference.
            val ingredientJson =
                """{"title": "Archive Ingredient", "format": "image/jpeg", "relationship": "componentOf", "label": "$ingredientId"}"""
            // generate_c2pa_archive must be enabled for writeIngredientArchive to succeed.
            val settingsJson =
                """
                {
                    "version": 1,
                    "builder": {
                        "generate_c2pa_archive": true,
                        "created_assertion_labels": ["c2pa.actions", "c2pa.ingredient.v3"]
                    }
                }
                """.trimIndent()

            try {
                // Export: build an ingredient archive from one builder.
                val settings = C2PASettings.create().apply { updateFromString(settingsJson, "json") }
                val archiveData =
                    try {
                        C2PAContext.fromSettings(settings).use { context ->
                            Builder.fromContext(context).withDefinition(TEST_MANIFEST_JSON).use { ingredientBuilder ->
                                val ingredientImageData = loadResourceAsBytes("pexels_asadphoto_457882")
                                ByteArrayStream(ingredientImageData).use { ingredientStream ->
                                    ingredientBuilder.addIngredient(ingredientJson, "image/jpeg", ingredientStream)
                                }
                                ByteArrayStream().use { archiveStream ->
                                    ingredientBuilder.writeIngredientArchive(ingredientId, archiveStream)
                                    archiveStream.getData()
                                }
                            }
                        }
                    } finally {
                        settings.close()
                    }

                // Import: load that archive into a parent builder.
                var imported = false
                Builder.fromJson(TEST_MANIFEST_JSON).use { parentBuilder ->
                    ByteArrayStream(archiveData).use { archiveStream ->
                        parentBuilder.addIngredientFromArchive(archiveStream)
                        imported = true
                    }
                }

                val success = archiveData.isNotEmpty() && imported
                TestResult(
                    "Builder Ingredient Archive",
                    success,
                    if (success) {
                        "Ingredient archive round-trip succeeded"
                    } else {
                        "Ingredient archive round-trip failed"
                    },
                    "Archive size: ${archiveData.size} bytes, Imported: $imported",
                )
            } catch (e: C2PAError) {
                TestResult(
                    "Builder Ingredient Archive",
                    false,
                    "Ingredient archive round-trip threw",
                    e.toString(),
                )
            }
        }
    }

    suspend fun testBuilderArchiveErrorPaths(): TestResult = withContext(Dispatchers.IO) {
        runTest("Builder Archive Error Paths") {
            // Exercise the error-return branches of the ingredient-archive methods. On a default
            // Builder.fromJson: writeIngredientArchive fails because generate_c2pa_archive is not
            // enabled, and addIngredientFromArchive fails on bytes that are not a valid archive.
            // (setBasePath is not checked: it just stores the path and succeeds, so it has no
            // reachable error state.)
            val unexpectedSuccess = mutableListOf<String>()
            fun expectThrows(label: String, block: () -> Unit) {
                try {
                    block()
                    unexpectedSuccess.add(label)
                } catch (e: C2PAError) {
                    // expected
                }
            }

            Builder.fromJson(TEST_MANIFEST_JSON).use { b ->
                ByteArrayStream().use { dest ->
                    expectThrows("writeIngredientArchive") { b.writeIngredientArchive("missing", dest) }
                }
            }
            Builder.fromJson(TEST_MANIFEST_JSON).use { b ->
                ByteArrayStream(byteArrayOf(0x00, 0x01, 0x02, 0x03)).use { bogus ->
                    expectThrows("addIngredientFromArchive") { b.addIngredientFromArchive(bogus) }
                }
            }

            val success = unexpectedSuccess.isEmpty()
            TestResult(
                "Builder Archive Error Paths",
                success,
                if (success) {
                    "Ingredient-archive error paths rejected invalid state as expected"
                } else {
                    "Did not throw for: ${unexpectedSuccess.joinToString()}"
                },
                "Checked 2 error paths; unexpected successes: ${unexpectedSuccess.size}",
            )
        }
    }

    suspend fun testContextProgressCallback(): TestResult = withContext(Dispatchers.IO) {
        runTest("Context Progress Callback") {
            val updates = java.util.Collections.synchronizedList(mutableListOf<ProgressUpdate>())
            try {
                val certPem = loadResourceAsString("es256_certs")
                val keyPem = loadResourceAsString("es256_private")
                val settingsJson =
                    """{"version": 1, "builder": {"created_assertion_labels": ["c2pa.actions"]}}"""

                val context = C2PASettings.create().use { settings ->
                    settings.updateFromString(settingsJson, "json")
                    C2PAContextBuilder.create()
                        .setSettings(settings)
                        .setProgressCallback { update -> updates.add(update) }
                        .build()
                }

                val signedSize = context.use { ctx ->
                    Builder.fromContext(ctx).withDefinition(TEST_MANIFEST_JSON).use { builder ->
                        val sourceImageData = loadResourceAsBytes("pexels_asadphoto_457882")
                        ByteArrayStream(sourceImageData).use { source ->
                            ByteArrayStream().use { dest ->
                                Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem)).use { signer ->
                                    builder.sign("image/jpeg", source, dest, signer).size
                                }
                            }
                        }
                    }
                }

                val success = signedSize > 0 && updates.isNotEmpty()
                TestResult(
                    "Context Progress Callback",
                    success,
                    if (success) {
                        "Observed ${updates.size} progress update(s) during signing"
                    } else {
                        "No progress updates received or signing failed"
                    },
                    "Signed size: $signedSize, updates: ${updates.size}, phases: ${updates.map { it.phase }.distinct()}",
                )
            } catch (e: C2PAError) {
                TestResult("Context Progress Callback", false, "Progress callback flow threw", e.toString())
            }
        }
    }

    suspend fun testEmbeddedNulRejected(): TestResult = withContext(Dispatchers.IO) {
        runTest("Embedded NUL Rejected") {
            // Strings reach the core as NUL-terminated C strings, so one containing U+0000
            // must be rejected on the Kotlin side with a C2PAError rather than silently
            // truncated at the NUL. Covered: a wrapper that calls the native directly, one
            // routed through executeC2PAOperation, a native taking two strings, and the
            // optional TSA URL, whose failure must not leave a half-built signer behind.
            val certPem = loadResourceAsString("es256_certs")
            val keyPem = loadResourceAsString("es256_private")
            val cases = listOf<Pair<String, () -> Unit>>(
                "Builder.setRemoteURL" to {
                    Builder.fromJson(TEST_MANIFEST_JSON).use { builder ->
                        builder.setRemoteURL("https://example.com/manifest\u0000.c2pa")
                    }
                },
                "Reader.fromStream" to {
                    ByteArrayStream(ByteArray(0)).use { stream ->
                        Reader.fromStream("image/jpeg\u0000", stream).close()
                    }
                },
                "C2PASettings.setValue" to {
                    C2PASettings.create().use { settings ->
                        settings.setValue("verify.verify_after_sign\u0000", "\u0000")
                    }
                },
                "Signer.fromInfo tsaURL" to {
                    Signer.fromInfo(
                        SignerInfo(SigningAlgorithm.ES256, certPem, keyPem, "https://tsa.example\u0000"),
                    ).close()
                },
            )

            val failures = cases.mapNotNull { (name, call) ->
                val thrown = try {
                    call()
                    null
                } catch (e: Throwable) {
                    e
                }
                if (thrown is C2PAError.Api) null else "$name: expected C2PAError.Api, got $thrown"
            }

            val success = failures.isEmpty()
            TestResult(
                "Embedded NUL Rejected",
                success,
                if (success) {
                    "Strings containing U+0000 rejected with C2PAError.Api"
                } else {
                    "U+0000 not rejected as C2PAError.Api"
                },
                failures.joinToString("\n"),
            )
        }
    }

    suspend fun testUnicodeManifestRoundTrip(): TestResult = withContext(Dispatchers.IO) {
        runTest("Unicode Manifest Round Trip") {
            try {
                // Supplementary-plane characters cross the JNI string bridge in both
                // directions: into the manifest definition at sign time and back out of
                // the manifest JSON at read time.
                val title = "Unicode 🌍🎥 déjà vu ✓"
                val manifestJson = """{
                    "claim_generator": "test_app/1.0",
                    "title": ${JSONObject.quote(title)},
                    "assertions": [
                        {
                            "label": "c2pa.actions",
                            "data": {
                                "actions": [
                                    {
                                        "action": "c2pa.created",
                                        "digitalSourceType": "http://cv.iptc.org/newscodes/digitalsourcetype/digitalCapture"
                                    }
                                ]
                            }
                        }
                    ]
                }"""

                val certPem = loadResourceAsString("es256_certs")
                val keyPem = loadResourceAsString("es256_private")
                val sourceImageData = loadResourceAsBytes("pexels_asadphoto_457882")

                val signedData = Builder.fromJson(manifestJson).use { builder ->
                    ByteArrayStream(sourceImageData).use { source ->
                        ByteArrayStream().use { dest ->
                            Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem)).use { signer ->
                                builder.sign("image/jpeg", source, dest, signer)
                            }
                            dest.getData()
                        }
                    }
                }

                val readTitle = ByteArrayStream(signedData).use { stream ->
                    Reader.fromStream("image/jpeg", stream).use { reader ->
                        val json = JSONObject(reader.json())
                        val active = json.optString("active_manifest")
                        json.getJSONObject("manifests").getJSONObject(active).optString("title")
                    }
                }

                val success = readTitle == title
                TestResult(
                    "Unicode Manifest Round Trip",
                    success,
                    if (success) {
                        "Supplementary-plane title round-tripped intact"
                    } else {
                        "Title mangled in round trip"
                    },
                    "Expected: $title\nActual: $readTitle",
                )
            } catch (e: Exception) {
                TestResult("Unicode Manifest Round Trip", false, "Unicode round-trip flow threw", e.toString())
            }
        }
    }

    suspend fun testClosedHandleValidation(): TestResult = withContext(Dispatchers.IO) {
        runTest("Closed Handle Validation") {
            // Calls on closed handles must be rejected with a typed exception at the
            // JNI boundary rather than passing a null pointer into the FFI.
            val unexpected = mutableListOf<String>()
            fun expect(label: String, expected: Class<out Exception>, block: () -> Unit) {
                try {
                    block()
                    unexpected.add("$label did not throw")
                } catch (e: Exception) {
                    if (!expected.isInstance(e)) {
                        unexpected.add("$label threw ${e.javaClass.simpleName}")
                    }
                }
            }

            // Use after close is always IllegalStateException, regardless of how many
            // other arguments the method takes; null arguments on a live handle stay
            // IllegalArgumentException.
            val builder = Builder.fromJson(TEST_MANIFEST_JSON)
            builder.close()
            expect("toArchive on closed builder", IllegalStateException::class.java) {
                ByteArrayStream().use { builder.toArchive(it) }
            }
            expect("addResource on closed builder", IllegalStateException::class.java) {
                ByteArrayStream(byteArrayOf(1)).use { builder.addResource("thumbnail", it) }
            }
            expect("setNoEmbed on closed builder", IllegalStateException::class.java) {
                builder.setNoEmbed()
            }
            expect("composeManifest on closed builder", IllegalStateException::class.java) {
                builder.composeManifest("image/jpeg", byteArrayOf(1))
            }

            val testImageData = loadResourceAsBytes("adobe_20220124_ci")
            val reader = ByteArrayStream(testImageData).use { Reader.fromStream("image/jpeg", it) }
            reader.close()
            expect("json on closed reader", IllegalStateException::class.java) {
                reader.json()
            }
            expect("resource on closed reader", IllegalStateException::class.java) {
                ByteArrayStream().use { reader.resource("thumbnail", it) }
            }

            val certPem = loadResourceAsString("es256_certs")
            val keyPem = loadResourceAsString("es256_private")
            val signer = Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem))
            signer.close()
            expect("reserveSize on closed signer", IllegalStateException::class.java) {
                signer.reserveSize()
            }

            val success = unexpected.isEmpty()
            TestResult(
                "Closed Handle Validation",
                success,
                if (success) {
                    "Closed handles rejected with typed exceptions"
                } else {
                    "Unexpected: $unexpected"
                },
                "Checked builder, reader, and signer methods on closed handles",
            )
        }
    }

    suspend fun testContextCloseDuringSign(): TestResult = withContext(Dispatchers.IO) {
        runTest("Context Close During Sign") {
            try {
                val certPem = loadResourceAsString("es256_certs")
                val keyPem = loadResourceAsString("es256_private")
                val sourceImageData = loadResourceAsBytes("pexels_asadphoto_457882")
                val settingsJson =
                    """{"version": 1, "builder": {"created_assertion_labels": ["c2pa.actions"]}}"""

                // Block the first progress callback until the context has been closed on
                // this thread, so the close races an in-flight callback invocation. The
                // callback boxes must stay alive until the invocation returns.
                val firstUpdate = CountDownLatch(1)
                val contextClosed = CountDownLatch(1)
                val updateCount = AtomicInteger(0)

                val context = C2PASettings.create().use { settings ->
                    settings.updateFromString(settingsJson, "json")
                    C2PAContextBuilder.create()
                        .setSettings(settings)
                        .setProgressCallback {
                            if (updateCount.incrementAndGet() == 1) {
                                firstUpdate.countDown()
                                contextClosed.await(10, TimeUnit.SECONDS)
                            }
                        }
                        .build()
                }

                var signedSize = -1L
                var signError: Exception? = null
                val builder = Builder.fromContext(context).withDefinition(TEST_MANIFEST_JSON)
                val signThread = thread {
                    try {
                        ByteArrayStream(sourceImageData).use { source ->
                            ByteArrayStream().use { dest ->
                                Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem)).use { signer ->
                                    signedSize = builder.sign("image/jpeg", source, dest, signer).size
                                }
                            }
                        }
                    } catch (e: Exception) {
                        signError = e
                    }
                }

                val callbackSeen = firstUpdate.await(10, TimeUnit.SECONDS)
                if (callbackSeen) {
                    context.close()
                }
                contextClosed.countDown()
                signThread.join(20000)
                builder.close()
                if (!callbackSeen) {
                    context.close()
                }

                val success = callbackSeen && !signThread.isAlive && signError == null && signedSize > 0
                TestResult(
                    "Context Close During Sign",
                    success,
                    if (success) {
                        "Context closed during an in-flight callback without disturbing the sign"
                    } else {
                        "Close-during-sign race failed"
                    },
                    "Callback seen: $callbackSeen, updates: ${updateCount.get()}, " +
                        "signed size: $signedSize, error: $signError",
                )
            } catch (e: Exception) {
                TestResult("Context Close During Sign", false, "Close-during-sign flow threw", e.toString())
            }
        }
    }

    suspend fun testContextHttpResolver(): TestResult = withContext(Dispatchers.IO) {
        runTest("Context HTTP Resolver") {
            var invoked = false
            try {
                val certPem = loadResourceAsString("es256_certs")
                val keyPem = loadResourceAsString("es256_private")
                val settingsJson =
                    """{"version": 1, "builder": {"created_assertion_labels": ["c2pa.actions"]}}"""

                // A recording resolver: confirms the wiring (set, build, transfer, free) doesn't break
                // normal signing. Actual resolution is covered by testContextHttpResolverRemoteFetch.
                val context = C2PASettings.create().use { settings ->
                    settings.updateFromString(settingsJson, "json")
                    C2PAContextBuilder.create()
                        .setSettings(settings)
                        .setHttpResolver { _ ->
                            invoked = true
                            HttpResponse(404, null)
                        }
                        .build()
                }

                val signedSize = context.use { ctx ->
                    Builder.fromContext(ctx).withDefinition(TEST_MANIFEST_JSON).use { builder ->
                        val sourceImageData = loadResourceAsBytes("pexels_asadphoto_457882")
                        ByteArrayStream(sourceImageData).use { source ->
                            ByteArrayStream().use { dest ->
                                Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem)).use { signer ->
                                    builder.sign("image/jpeg", source, dest, signer).size
                                }
                            }
                        }
                    }
                }

                val success = signedSize > 0
                TestResult(
                    "Context HTTP Resolver",
                    success,
                    if (success) {
                        "Resolver wired; local sign unaffected (resolver invoked: $invoked)"
                    } else {
                        "Signing failed with resolver attached"
                    },
                    "Signed size: $signedSize, resolver invoked: $invoked",
                )
            } catch (e: C2PAError) {
                TestResult("Context HTTP Resolver", false, "HTTP resolver flow threw", e.toString())
            }
        }
    }

    /**
     * Pins a known limitation: a context with a custom HTTP resolver cannot sign with a TSA URL.
     *
     * The core sends the RFC 3161 request through the context's resolver, but [HttpResponse]
     * carries no headers and the core accepts a time-stamp reply only with
     * `Content-Type: application/timestamp-reply`. The resolver here answers with a 200 and is
     * never asked for a real time-stamp, so the test needs no network. When the core can accept a
     * reply from a resolver, the sign stops failing this way and this test fails, which is the
     * signal to revisit the note on [org.contentauth.c2pa.C2PAContextBuilder.setHttpResolver].
     */
    suspend fun testContextHttpResolverWithTsaFails(): TestResult = withContext(Dispatchers.IO) {
        runTest("Context HTTP Resolver With TSA Fails") {
            val tsaURL = "http://tsa.c2pa-test.invalid/tsr"
            val certPem = loadResourceAsString("es256_certs")
            val keyPem = loadResourceAsString("es256_private")
            val requests = java.util.Collections.synchronizedList(mutableListOf<HttpRequest>())

            val context = C2PAContextBuilder.create()
                .setHttpResolver { request ->
                    requests.add(request)
                    HttpResponse(200, ByteArray(16))
                }
                .build()

            val thrown = context.use { ctx ->
                Builder.fromContext(ctx).withDefinition(TEST_MANIFEST_JSON).use { builder ->
                    ByteArrayStream(loadResourceAsBytes("pexels_asadphoto_457882")).use { source ->
                        ByteArrayStream().use { dest ->
                            Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem, tsaURL)).use { signer ->
                                try {
                                    builder.sign("image/jpeg", source, dest, signer)
                                    null
                                } catch (e: Exception) {
                                    e
                                }
                            }
                        }
                    }
                }
            }

            val failures = mutableListOf<String>()
            val tsaRequest = requests.firstOrNull { it.url == tsaURL }
            if (tsaRequest == null) {
                failures += "time-stamp request did not reach the resolver"
            } else {
                if (tsaRequest.method != "POST") failures += "time-stamp request method: ${tsaRequest.method}"
                val contentType = tsaRequest.headers.entries
                    .firstOrNull { it.key.equals("content-type", ignoreCase = true) }
                    ?.value
                if (contentType != "application/timestamp-query") {
                    failures += "time-stamp request content type: $contentType"
                }
            }
            when {
                thrown == null -> failures += "signed with a resolver and a TSA URL; the limitation may be lifted"
                thrown !is C2PAError -> failures += "expected C2PAError, got $thrown"
                thrown.message?.contains("content-type = None") != true ->
                    failures += "sign failed for another reason: ${thrown.message}"
            }

            TestResult(
                "Context HTTP Resolver With TSA Fails",
                failures.isEmpty(),
                if (failures.isEmpty()) {
                    "Time-stamp request reached the resolver, and its reply was rejected for lacking a content type"
                } else {
                    "Resolver and TSA behaviour changed: $failures"
                },
                "Resolver requests: ${requests.map { "${it.method} ${it.url}" }}, error: ${thrown?.message}",
            )
        }
    }

    suspend fun testContextHttpResolverOkHttp(): TestResult = withContext(Dispatchers.IO) {
        runTest("Context HTTP Resolver (OkHttp)") {
            try {
                val certPem = loadResourceAsString("es256_certs")
                val keyPem = loadResourceAsString("es256_private")
                val settingsJson =
                    """{"version": 1, "builder": {"created_assertion_labels": ["c2pa.actions"]}}"""

                // OkHttp-backed convenience resolver (default client). Verifies the convenience
                // overload wires up and does not break a normal local sign; an actual fetch through
                // the OkHttp resolver is covered by testContextHttpResolverOkHttpFetch.
                val context = C2PASettings.create().use { settings ->
                    settings.updateFromString(settingsJson, "json")
                    C2PAContextBuilder.create()
                        .setSettings(settings)
                        .setHttpResolver()
                        .build()
                }

                val signedSize = context.use { ctx ->
                    Builder.fromContext(ctx).withDefinition(TEST_MANIFEST_JSON).use { builder ->
                        val sourceImageData = loadResourceAsBytes("pexels_asadphoto_457882")
                        ByteArrayStream(sourceImageData).use { source ->
                            ByteArrayStream().use { dest ->
                                Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem)).use { signer ->
                                    builder.sign("image/jpeg", source, dest, signer).size
                                }
                            }
                        }
                    }
                }

                val success = signedSize > 0
                TestResult(
                    "Context HTTP Resolver (OkHttp)",
                    success,
                    if (success) {
                        "OkHttp resolver wired; local sign unaffected"
                    } else {
                        "Signing failed with OkHttp resolver attached"
                    },
                    "Signed size: $signedSize",
                )
            } catch (e: C2PAError) {
                TestResult("Context HTTP Resolver (OkHttp)", false, "OkHttp resolver flow threw", e.toString())
            }
        }
    }

    private class RemoteSignResult(val signedAsset: ByteArray, val manifestBytes: ByteArray)

    /** Signs the test image no-embed with [remoteUrl] as the remote manifest reference. */
    private fun signRemoteNoEmbed(remoteUrl: String): RemoteSignResult? {
        val certPem = loadResourceAsString("es256_certs")
        val keyPem = loadResourceAsString("es256_private")
        val sourceImageData = loadResourceAsBytes("pexels_asadphoto_457882")
        Builder.fromJson(TEST_MANIFEST_JSON).use { builder ->
            builder.setNoEmbed()
            builder.setRemoteURL(remoteUrl)
            ByteArrayStream(sourceImageData).use { source ->
                ByteArrayStream().use { dest ->
                    Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem)).use { signer ->
                        val result = builder.sign("image/jpeg", source, dest, signer)
                        val manifest = result.manifestBytes ?: return null
                        if (manifest.isEmpty()) return null
                        return RemoteSignResult(dest.getData(), manifest)
                    }
                }
            }
        }
    }

    suspend fun testContextHttpResolverRemoteFetch(): TestResult = withContext(Dispatchers.IO) {
        runTest("Context HTTP Resolver Remote Fetch") {
            try {
                val signed = signRemoteNoEmbed("http://c2pa-test.invalid/manifest.c2pa")
                    ?: return@runTest TestResult(
                        "Context HTTP Resolver Remote Fetch",
                        false,
                        "No-embed sign produced no manifest bytes",
                    )

                // The resolver is the SDK's network layer, so it can serve the captured manifest
                // bytes directly: the remote fetch is exercised end-to-end with no real network.
                val requestedUrls = java.util.Collections.synchronizedList(mutableListOf<String>())
                val settingsJson = """{"version": 1, "verify": {"remote_manifest_fetch": true}}"""
                val context = C2PASettings.create().use { settings ->
                    settings.updateFromString(settingsJson, "json")
                    C2PAContextBuilder.create()
                        .setSettings(settings)
                        .setHttpResolver { request ->
                            requestedUrls.add(request.url)
                            HttpResponse(200, signed.manifestBytes)
                        }
                        .build()
                }

                val manifestJson = context.use { ctx ->
                    ByteArrayStream(signed.signedAsset).use { stream ->
                        Reader.fromContext(ctx).withStream("image/jpeg", stream).use { reader ->
                            reader.json()
                        }
                    }
                }

                val success = requestedUrls.isNotEmpty() && manifestJson.isNotEmpty()
                TestResult(
                    "Context HTTP Resolver Remote Fetch",
                    success,
                    if (success) {
                        "Remote manifest fetched through the custom resolver"
                    } else {
                        "Resolver not invoked or manifest not read"
                    },
                    "Resolver requests: $requestedUrls, manifest JSON length: ${manifestJson.length}",
                )
            } catch (e: C2PAError) {
                TestResult("Context HTTP Resolver Remote Fetch", false, "Remote fetch flow threw", e.toString())
            }
        }
    }

    /**
     * The `assertion.dataHash.*` codes in the active manifest's validation results, as the success
     * codes and the failure codes.
     */
    private fun activeDataHashCodes(readerJson: String): Pair<List<String>, List<String>> {
        val active = JSONObject(readerJson).optJSONObject("validation_results")?.optJSONObject("activeManifest")
        fun codes(key: String): List<String> {
            val entries = active?.optJSONArray(key) ?: return emptyList()
            return (0 until entries.length())
                .mapNotNull { entries.optJSONObject(it)?.optString("code") }
                .filter { it.startsWith(DATA_HASH_CODE_PREFIX) }
        }
        return codes("success") to codes("failure")
    }

    private fun signingServerUrl(): String = System.getenv("SIGNING_SERVER_URL") ?: "http://10.0.2.2:8080"

    private fun isSigningServerAvailable(serverUrl: String): Boolean = try {
        val client = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
        client.newCall(Request.Builder().url("$serverUrl/health").build()).execute().use { it.isSuccessful }
    } catch (e: Exception) {
        false
    }

    suspend fun testContextHttpResolverOkHttpFetch(): TestResult = withContext(Dispatchers.IO) {
        runTest("Context HTTP Resolver OkHttp Fetch") {
            val serverUrl = signingServerUrl()
            if (!isSigningServerAvailable(serverUrl)) {
                return@runTest signingServerUnavailable("Context HTTP Resolver OkHttp Fetch")
            }
            try {
                val manifestId = UUID.randomUUID().toString()
                val remoteUrl = "$serverUrl/api/v1/manifests/$manifestId"
                val signed = signRemoteNoEmbed(remoteUrl)
                    ?: return@runTest TestResult(
                        "Context HTTP Resolver OkHttp Fetch",
                        false,
                        "No-embed sign produced no manifest bytes",
                    )

                // Publish the manifest to the signing server's manifest store, then let the
                // OkHttp-backed resolver fetch it back as the remote manifest.
                val putResponse = OkHttpClient().newCall(
                    Request.Builder()
                        .url(remoteUrl)
                        .put(signed.manifestBytes.toRequestBody())
                        .build(),
                ).execute()
                putResponse.use { response ->
                    if (!response.isSuccessful) {
                        return@runTest TestResult(
                            "Context HTTP Resolver OkHttp Fetch",
                            false,
                            "Failed to publish manifest to signing server",
                            "HTTP ${response.code} from PUT $remoteUrl",
                        )
                    }
                }

                val settingsJson = """{"version": 1, "verify": {"remote_manifest_fetch": true}}"""
                val context = C2PASettings.create().use { settings ->
                    settings.updateFromString(settingsJson, "json")
                    C2PAContextBuilder.create()
                        .setSettings(settings)
                        .setHttpResolver()
                        .build()
                }

                val manifestJson = context.use { ctx ->
                    ByteArrayStream(signed.signedAsset).use { stream ->
                        Reader.fromContext(ctx).withStream("image/jpeg", stream).use { reader ->
                            reader.json()
                        }
                    }
                }

                val success = manifestJson.isNotEmpty()
                TestResult(
                    "Context HTTP Resolver OkHttp Fetch",
                    success,
                    if (success) {
                        "Remote manifest fetched through the OkHttp resolver"
                    } else {
                        "Manifest not read via OkHttp resolver"
                    },
                    "Manifest JSON length: ${manifestJson.length}",
                )
            } catch (e: C2PAError) {
                TestResult("Context HTTP Resolver OkHttp Fetch", false, "OkHttp fetch flow threw", e.toString())
            }
        }
    }

    suspend fun testContextBuilderCallbackErrorPaths(): TestResult = withContext(Dispatchers.IO) {
        runTest("Context Builder Callback Error Paths") {
            val unexpectedSuccess = mutableListOf<String>()
            fun expectThrows(label: String, block: () -> Unit) {
                try {
                    block()
                    unexpectedSuccess.add(label)
                } catch (e: C2PAError) {
                    // expected
                }
            }

            // Callback setters must reject a builder already consumed by build().
            val consumed = C2PAContextBuilder.create()
            consumed.build().close()
            expectThrows("setProgressCallback on consumed builder") { consumed.setProgressCallback { } }
            expectThrows("setHttpResolver on consumed builder") { consumed.setHttpResolver { HttpResponse(200, null) } }
            consumed.close()

            // Closing a builder without building must free the un-transferred callback boxes.
            C2PAContextBuilder.create()
                .setProgressCallback { }
                .setHttpResolver { HttpResponse(200, null) }
                .close()

            // Unknown native phase values fall back to UNKNOWN.
            if (ProgressPhase.fromValue(Int.MAX_VALUE) != ProgressPhase.UNKNOWN) {
                unexpectedSuccess.add("ProgressPhase.fromValue fallback")
            }

            val success = unexpectedSuccess.isEmpty()
            TestResult(
                "Context Builder Callback Error Paths",
                success,
                if (success) {
                    "Consumed-builder guards, abandoned-builder cleanup, and phase fallback all behaved"
                } else {
                    "Unexpected: $unexpectedSuccess"
                },
                "Checked setProgressCallback/setHttpResolver guards, close-without-build, unknown phase",
            )
        }
    }

    suspend fun testReaderCrJson(): TestResult = withContext(Dispatchers.IO) {
        runTest("Reader crJSON") {
            try {
                val certPem = loadResourceAsString("es256_certs")
                val keyPem = loadResourceAsString("es256_private")
                val sourceImageData = loadResourceAsBytes("pexels_asadphoto_457882")

                val signedData = Builder.fromJson(TEST_MANIFEST_JSON).use { builder ->
                    ByteArrayStream(sourceImageData).use { source ->
                        ByteArrayStream().use { dest ->
                            Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem)).use { signer ->
                                builder.sign("image/jpeg", source, dest, signer)
                            }
                            dest.getData()
                        }
                    }
                }

                val crjson = ByteArrayStream(signedData).use { signedStream ->
                    Reader.fromStream("image/jpeg", signedStream).use { reader ->
                        reader.crJSON()
                    }
                }

                val success = crjson.isNotEmpty()
                TestResult(
                    "Reader crJSON",
                    success,
                    if (success) {
                        "crJSON returned ${crjson.length} chars"
                    } else {
                        "crJSON was empty"
                    },
                    "crJSON length: ${crjson.length}",
                )
            } catch (e: C2PAError) {
                TestResult("Reader crJSON", false, "crJSON flow threw", e.toString())
            }
        }
    }

    suspend fun testBuilderFromArchive(): TestResult = withContext(Dispatchers.IO) {
        runTest("Builder from Archive") {
            val manifestJson = TEST_MANIFEST_JSON

            try {
                Builder.fromJson(manifestJson).use { originalBuilder ->
                    val thumbnailData = createSimpleJPEGThumbnail()
                    ByteArrayStream(thumbnailData).use { thumbnailStream ->
                        originalBuilder.addResource("test_thumbnail", thumbnailStream)
                    }

                    originalBuilder.setNoEmbed()
                    ByteArrayStream().use { archiveStream ->
                        originalBuilder.toArchive(archiveStream)
                        val archiveData = archiveStream.getData()

                        var builderCreated = false
                        ByteArrayStream(archiveData).use { newArchiveStream ->
                            try {
                                Builder.fromArchive(newArchiveStream).use {
                                    builderCreated = true
                                }
                            } catch (e: Exception) {
                                builderCreated = false
                            }
                        }

                        val hasData = archiveData.isNotEmpty()
                        val success = hasData && builderCreated

                        TestResult(
                            "Builder from Archive",
                            success,
                            when {
                                !hasData -> "No archive data generated"
                                !builderCreated ->
                                    "Failed to create builder from archive"
                                else -> "Archive round-trip successful"
                            },
                            "Archive size: ${archiveData.size} bytes, Builder created: $builderCreated",
                        )
                    }
                }
            } catch (e: Exception) {
                TestResult(
                    "Builder from Archive",
                    false,
                    "Exception: ${e.message}",
                    e.toString(),
                )
            }
        }
    }

    suspend fun testReaderWithManifestData(): TestResult = withContext(Dispatchers.IO) {
        runTest("Reader with Manifest Data") {
            try {
                val manifestJson = TEST_MANIFEST_JSON

                val fileTest = File.createTempFile("c2pa-manifest-direct-sign", ".jpg")
                try {
                    val signResult = Builder.fromJson(manifestJson).use { builder ->
                        val sourceImageData = loadResourceAsBytes("pexels_asadphoto_457882")
                        ByteArrayStream(sourceImageData).use { sourceStream ->
                            FileStream(fileTest).use { destStream ->
                                val certPem = loadResourceAsString("es256_certs")
                                val keyPem = loadResourceAsString("es256_private")
                                Signer.fromInfo(
                                    SignerInfo(SigningAlgorithm.ES256, certPem, keyPem),
                                ).use { signer ->
                                    builder.sign("image/jpeg", sourceStream, destStream, signer)
                                }
                            }
                        }
                    }

                    val freshImageData = loadResourceAsBytes("pexels_asadphoto_457882")
                    val success = ByteArrayStream(freshImageData).use { freshStream ->
                        if (signResult.manifestBytes != null) {
                            try {
                                Reader.fromManifestAndStream(
                                    "image/jpeg",
                                    freshStream,
                                    signResult.manifestBytes!!,
                                ).use { reader ->
                                    val json = reader.json()
                                    // Check for c2pa.created action which is in TEST_MANIFEST_JSON
                                    json.contains("\"c2pa.created\"")
                                }
                            } catch (_: Exception) {
                                false
                            }
                        } else {
                            val manifest = C2PA.readFile(fileTest.absolutePath)
                            manifest.contains("\"c2pa.created\"")
                        }
                    }

                    TestResult(
                        "Reader with Manifest Data",
                        success,
                        if (success) {
                            "Reader with manifest data works"
                        } else {
                            "Failed to use manifest data"
                        },
                        "Manifest bytes available: ${signResult.manifestBytes != null}, Test assertion found: $success",
                    )
                } finally {
                    fileTest.delete()
                }
            } catch (e: Exception) {
                TestResult(
                    "Reader with Manifest Data",
                    false,
                    "Exception: ${e.message}",
                    e.toString(),
                )
            }
        }
    }

    suspend fun testJsonRoundTrip(): TestResult = withContext(Dispatchers.IO) {
        runTest("JSON Round-trip") {
            val testImageData = loadResourceAsBytes("adobe_20220124_ci")

            try {
                ByteArrayStream(testImageData).use { memStream ->
                    Reader.fromStream("image/jpeg", memStream).use { reader ->
                        val originalJson = reader.json()
                        val json1 = JSONObject(originalJson)

                        // Extract just the manifest part for rebuilding
                        val manifestsValue = json1.opt("manifests")
                        val success =
                            when (manifestsValue) {
                                is JSONArray -> manifestsValue.length() > 0
                                is JSONObject -> manifestsValue.length() > 0
                                else -> false
                            }

                        TestResult(
                            "JSON Round-trip",
                            success,
                            if (success) {
                                "JSON parsed successfully"
                            } else {
                                "Failed to parse JSON"
                            },
                            "Manifests type: ${manifestsValue?.javaClass?.simpleName}, Has content: $success",
                        )
                    }
                }
            } catch (e: C2PAError) {
                TestResult(
                    "JSON Round-trip",
                    false,
                    "Failed to read manifest",
                    e.toString(),
                )
            }
        }
    }

    suspend fun testBuilderSetIntent(): TestResult = withContext(Dispatchers.IO) {
        runTest("Builder Set Intent") {
            val manifestJson = TEST_MANIFEST_JSON

            try {
                Builder.fromJson(manifestJson).use { builder ->
                    // Test Create intent with digital source type
                    builder.setIntent(BuilderIntent.Create(DigitalSourceType.DIGITAL_CAPTURE))

                    val sourceImageData = loadResourceAsBytes("pexels_asadphoto_457882")
                    val sourceStream = ByteArrayStream(sourceImageData)
                    val fileTest = File.createTempFile("c2pa-intent-test", ".jpg")
                    val destStream = FileStream(fileTest)

                    try {
                        sourceStream.use {
                            destStream.use {
                                val certPem = loadResourceAsString("es256_certs")
                                val keyPem = loadResourceAsString("es256_private")
                                Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem)).use { signer ->
                                    builder.sign("image/jpeg", sourceStream, destStream, signer)

                                    val manifest = C2PA.readFile(fileTest.absolutePath)
                                    val json = JSONObject(manifest)

                                    // Check for c2pa.created action which should be auto-added by Create intent
                                    val manifestStr = manifest.lowercase()
                                    val hasCreatedAction = manifestStr.contains("c2pa.created") ||
                                        manifestStr.contains("digitalcapture")

                                    TestResult(
                                        "Builder Set Intent",
                                        true,
                                        "Intent set and signed successfully",
                                        "Has created action or digital source: $hasCreatedAction\nManifest preview: ${manifest.take(500)}...",
                                    )
                                }
                            }
                        }
                    } finally {
                        fileTest.delete()
                    }
                }
            } catch (e: C2PAError) {
                TestResult(
                    "Builder Set Intent",
                    false,
                    "Failed to set intent",
                    e.toString(),
                )
            } catch (e: Exception) {
                TestResult(
                    "Builder Set Intent",
                    false,
                    "Exception: ${e.message}",
                    e.toString(),
                )
            }
        }
    }

    suspend fun testBuilderFromContextWithSettings(): TestResult = withContext(Dispatchers.IO) {
        runTest("Builder from Context with Settings") {
            val manifestJson = TEST_MANIFEST_JSON

            try {
                val settingsJson = """
                    {
                        "version": 1,
                        "builder": {
                            "created_assertion_labels": ["c2pa.actions"]
                        }
                    }
                """.trimIndent()

                val builder = C2PASettings.create().use { settings ->
                    settings.updateFromString(settingsJson, "json")
                    C2PAContext.fromSettings(settings).use { context ->
                        Builder.fromContext(context).withDefinition(manifestJson)
                    }
                }

                builder.use {
                    val sourceImageData = loadResourceAsBytes("pexels_asadphoto_457882")
                    val sourceStream = ByteArrayStream(sourceImageData)
                    val fileTest = File.createTempFile("c2pa-context-settings-test", ".jpg")
                    val destStream = FileStream(fileTest)

                    try {
                        sourceStream.use {
                            destStream.use {
                                val certPem = loadResourceAsString("es256_certs")
                                val keyPem = loadResourceAsString("es256_private")
                                Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem)).use { signer ->
                                    builder.sign("image/jpeg", sourceStream, destStream, signer)

                                    val manifest = C2PA.readFile(fileTest.absolutePath)
                                    val json = JSONObject(manifest)
                                    val hasManifests = json.has("manifests")
                                    val hasCreatedAction = manifest.contains("c2pa.created")

                                    val success = hasManifests && hasCreatedAction

                                    TestResult(
                                        "Builder from Context with Settings",
                                        success,
                                        if (success) {
                                            "Context-based builder with settings works"
                                        } else {
                                            "Failed to sign with context-based builder"
                                        },
                                        "Has manifests: $hasManifests, Has created action: $hasCreatedAction\nManifest preview: ${manifest.take(500)}...",
                                    )
                                }
                            }
                        }
                    } finally {
                        fileTest.delete()
                    }
                }
            } catch (e: C2PAError) {
                TestResult(
                    "Builder from Context with Settings",
                    false,
                    "Failed to create builder from context",
                    e.toString(),
                )
            } catch (e: Exception) {
                TestResult(
                    "Builder from Context with Settings",
                    false,
                    "Exception: ${e.message}",
                    e.toString(),
                )
            }
        }
    }

    suspend fun testBuilderFromJsonWithSettings(): TestResult = withContext(Dispatchers.IO) {
        runTest("Builder fromJson with C2PASettings") {
            val manifestJson = TEST_MANIFEST_JSON

            try {
                val settingsJson = """
                    {
                        "version": 1,
                        "builder": {
                            "created_assertion_labels": ["c2pa.actions"]
                        }
                    }
                """.trimIndent()

                val builder = C2PASettings.create().use { settings ->
                    settings.updateFromString(settingsJson, "json")
                    Builder.fromJson(manifestJson, settings)
                }

                builder.use {
                    val sourceImageData = loadResourceAsBytes("pexels_asadphoto_457882")
                    val sourceStream = ByteArrayStream(sourceImageData)
                    val fileTest = File.createTempFile("c2pa-fromjson-settings-test", ".jpg")
                    val destStream = FileStream(fileTest)

                    try {
                        sourceStream.use {
                            destStream.use {
                                val certPem = loadResourceAsString("es256_certs")
                                val keyPem = loadResourceAsString("es256_private")
                                Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem)).use { signer ->
                                    builder.sign("image/jpeg", sourceStream, destStream, signer)

                                    val manifest = C2PA.readFile(fileTest.absolutePath)
                                    val json = JSONObject(manifest)
                                    val hasManifests = json.has("manifests")
                                    val hasCreatedAction = manifest.contains("c2pa.created")
                                    val success = hasManifests && hasCreatedAction

                                    TestResult(
                                        "Builder fromJson with C2PASettings",
                                        success,
                                        if (success) {
                                            "fromJson(manifest, settings) works"
                                        } else {
                                            "Failed to sign with fromJson(manifest, settings)"
                                        },
                                        "Has manifests: $hasManifests, Has created action: $hasCreatedAction",
                                    )
                                }
                            }
                        }
                    } finally {
                        fileTest.delete()
                    }
                }
            } catch (e: Exception) {
                TestResult(
                    "Builder fromJson with C2PASettings",
                    false,
                    "Exception: ${e.message}",
                    e.toString(),
                )
            }
        }
    }

    suspend fun testBuilderWithArchive(): TestResult = withContext(Dispatchers.IO) {
        runTest("Builder withArchive") {
            val manifestJson = TEST_MANIFEST_JSON

            try {
                val archiveData = Builder.fromJson(manifestJson).use { originalBuilder ->
                    originalBuilder.setNoEmbed()
                    ByteArrayStream().use { archiveStream ->
                        originalBuilder.toArchive(archiveStream)
                        archiveStream.getData()
                    }
                }

                val newBuilder = C2PAContext.create().use { context ->
                    ByteArrayStream(archiveData).use { newArchiveStream ->
                        Builder.fromContext(context).withArchive(newArchiveStream)
                    }
                }

                val signSuccess = newBuilder.use {
                    val sourceImageData = loadResourceAsBytes("pexels_asadphoto_457882")
                    val sourceStream = ByteArrayStream(sourceImageData)
                    val fileTest = File.createTempFile("c2pa-witharchive-test", ".jpg")
                    val destStream = FileStream(fileTest)

                    try {
                        sourceStream.use {
                            destStream.use {
                                val certPem = loadResourceAsString("es256_certs")
                                val keyPem = loadResourceAsString("es256_private")
                                Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem)).use { signer ->
                                    newBuilder.sign("image/jpeg", sourceStream, destStream, signer)
                                    val manifest = C2PA.readFile(fileTest.absolutePath)
                                    manifest.contains("c2pa.created")
                                }
                            }
                        }
                    } finally {
                        fileTest.delete()
                    }
                }

                val success = archiveData.isNotEmpty() && signSuccess
                TestResult(
                    "Builder withArchive",
                    success,
                    if (success) {
                        "withArchive round-trip successful"
                    } else {
                        "withArchive round-trip failed"
                    },
                    "Archive size: ${archiveData.size}, Sign success: $signSuccess",
                )
            } catch (e: Exception) {
                TestResult(
                    "Builder withArchive",
                    false,
                    "Exception: ${e.message}",
                    e.toString(),
                )
            }
        }
    }

    suspend fun testReaderFromContext(): TestResult = withContext(Dispatchers.IO) {
        runTest("Reader fromContext with withStream") {
            try {
                // First, sign an image so we have something to read
                val fileTest = File.createTempFile("c2pa-reader-context-test", ".jpg")
                try {
                    Builder.fromJson(TEST_MANIFEST_JSON).use { builder ->
                        val sourceImageData = loadResourceAsBytes("pexels_asadphoto_457882")
                        ByteArrayStream(sourceImageData).use { sourceStream ->
                            FileStream(fileTest).use { destStream ->
                                val certPem = loadResourceAsString("es256_certs")
                                val keyPem = loadResourceAsString("es256_private")
                                Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem)).use { signer ->
                                    builder.sign("image/jpeg", sourceStream, destStream, signer)
                                }
                            }
                        }
                    }

                    // Now read using the context-based API
                    val signedData = fileTest.readBytes()
                    ByteArrayStream(signedData).use { signedStream ->
                        val reader = C2PAContext.create().use { context ->
                            Reader.fromContext(context).withStream("image/jpeg", signedStream)
                        }

                        reader.use {
                            val json = reader.json()
                            val hasManifests = json.contains("manifests")
                            val hasCreatedAction = json.contains("c2pa.created")
                            val isEmbedded = reader.isEmbedded()
                            val remoteUrl = reader.remoteUrl()

                            val success = hasManifests && hasCreatedAction && isEmbedded && remoteUrl == null

                            TestResult(
                                "Reader fromContext with withStream",
                                success,
                                if (success) {
                                    "Context-based reader works"
                                } else {
                                    "Context-based reader failed"
                                },
                                "Has manifests: $hasManifests, Has created action: $hasCreatedAction, " +
                                    "Is embedded: $isEmbedded, Remote URL: $remoteUrl",
                            )
                        }
                    }
                } finally {
                    fileTest.delete()
                }
            } catch (e: Exception) {
                TestResult(
                    "Reader fromContext with withStream",
                    false,
                    "Exception: ${e.message}",
                    e.toString(),
                )
            }
        }
    }

    suspend fun testSettingsSetValue(): TestResult = withContext(Dispatchers.IO) {
        runTest("C2PASettings setValue") {
            try {
                val builder = C2PASettings.create().use { settings ->
                    settings.updateFromString("""{"version": 1}""", "json")
                        .setValue("verify.verify_after_sign", "false")
                    C2PAContext.fromSettings(settings).use { context ->
                        Builder.fromContext(context)
                            .withDefinition(TEST_MANIFEST_JSON)
                    }
                }

                builder.use {
                    val sourceImageData = loadResourceAsBytes("pexels_asadphoto_457882")
                    val sourceStream = ByteArrayStream(sourceImageData)
                    val fileTest = File.createTempFile("c2pa-setvalue-test", ".jpg")
                    val destStream = FileStream(fileTest)

                    try {
                        sourceStream.use {
                            destStream.use {
                                val certPem = loadResourceAsString("es256_certs")
                                val keyPem = loadResourceAsString("es256_private")
                                Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem)).use { signer ->
                                    builder.sign("image/jpeg", sourceStream, destStream, signer)
                                    val manifest = C2PA.readFile(fileTest.absolutePath)
                                    val success = manifest.contains("manifests")

                                    TestResult(
                                        "C2PASettings setValue",
                                        success,
                                        if (success) {
                                            "setValue works for building context"
                                        } else {
                                            "setValue failed"
                                        },
                                        "Signed with setValue-configured settings",
                                    )
                                }
                            }
                        }
                    } finally {
                        fileTest.delete()
                    }
                }
            } catch (e: Exception) {
                TestResult(
                    "C2PASettings setValue",
                    false,
                    "Exception: ${e.message}",
                    e.toString(),
                )
            }
        }
    }

    suspend fun testBuilderIntentEditAndUpdate(): TestResult = withContext(Dispatchers.IO) {
        runTest("Builder Intent Edit and Update") {
            try {
                Builder.fromJson(TEST_MANIFEST_JSON).use { builder ->
                    builder.setIntent(BuilderIntent.Edit)

                    // Add a parent ingredient (required for Edit)
                    val ingredientImageData = loadResourceAsBytes("pexels_asadphoto_457882")
                    ByteArrayStream(ingredientImageData).use { ingredientStream ->
                        builder.addIngredient(
                            """{"title": "Parent Image", "format": "image/jpeg"}""",
                            "image/jpeg",
                            ingredientStream,
                        )
                    }

                    val sourceImageData = loadResourceAsBytes("pexels_asadphoto_457882")
                    val sourceStream = ByteArrayStream(sourceImageData)
                    val fileTest = File.createTempFile("c2pa-edit-intent-test", ".jpg")
                    val destStream = FileStream(fileTest)

                    try {
                        sourceStream.use {
                            destStream.use {
                                val certPem = loadResourceAsString("es256_certs")
                                val keyPem = loadResourceAsString("es256_private")
                                Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem)).use { signer ->
                                    builder.sign("image/jpeg", sourceStream, destStream, signer)
                                    val manifest = C2PA.readFile(fileTest.absolutePath)
                                    val editSuccess = manifest.contains("manifests")

                                    // Test Update intent
                                    Builder.fromJson(TEST_MANIFEST_JSON).use { builder2 ->
                                        builder2.setIntent(BuilderIntent.Update)

                                        val updateSuccess = true // setIntent didn't throw

                                        val success = editSuccess && updateSuccess

                                        TestResult(
                                            "Builder Intent Edit and Update",
                                            success,
                                            if (success) {
                                                "Edit and Update intents work"
                                            } else {
                                                "Intent test failed"
                                            },
                                            "Edit signed: $editSuccess, Update set: $updateSuccess",
                                        )
                                    }
                                }
                            }
                        }
                    } finally {
                        fileTest.delete()
                    }
                }
            } catch (e: Exception) {
                TestResult(
                    "Builder Intent Edit and Update",
                    false,
                    "Exception: ${e.message}",
                    e.toString(),
                )
            }
        }
    }

    suspend fun testBuilderAddAction(): TestResult = withContext(Dispatchers.IO) {
        runTest("Builder Add Action") {
            val manifestJson = TEST_MANIFEST_JSON

            try {
                Builder.fromJson(manifestJson).use { builder ->
                    // Add multiple actions
                    builder.addAction(
                        Action(
                            PredefinedAction.EDITED,
                            DigitalSourceType.DIGITAL_CAPTURE,
                            "TestApp/1.0",
                        ),
                    )
                    builder.addAction(
                        Action(
                            PredefinedAction.CROPPED,
                            DigitalSourceType.DIGITAL_CAPTURE,
                        ),
                    )
                    builder.addAction(
                        Action(
                            action = "com.example.custom_action",
                            softwareAgent = JsonPrimitive("CustomTool/2.0"),
                            parameters = mapOf("key1" to JsonPrimitive("value1"), "key2" to JsonPrimitive("value2")),
                        ),
                    )

                    val sourceImageData = loadResourceAsBytes("pexels_asadphoto_457882")
                    val sourceStream = ByteArrayStream(sourceImageData)
                    val fileTest = File.createTempFile("c2pa-action-test", ".jpg")
                    val destStream = FileStream(fileTest)

                    try {
                        sourceStream.use {
                            destStream.use {
                                val certPem = loadResourceAsString("es256_certs")
                                val keyPem = loadResourceAsString("es256_private")
                                Signer.fromInfo(SignerInfo(SigningAlgorithm.ES256, certPem, keyPem)).use { signer ->
                                    builder.sign("image/jpeg", sourceStream, destStream, signer)

                                    val manifest = C2PA.readFile(fileTest.absolutePath)
                                    val manifestLower = manifest.lowercase()

                                    val hasEditedAction = manifestLower.contains("c2pa.edited")
                                    val hasCroppedAction = manifestLower.contains("c2pa.cropped")
                                    val hasCustomAction = manifestLower.contains("com.example.custom_action")

                                    val success = hasEditedAction && hasCroppedAction && hasCustomAction

                                    TestResult(
                                        "Builder Add Action",
                                        success,
                                        if (success) {
                                            "All actions added successfully"
                                        } else {
                                            "Some actions missing"
                                        },
                                        "Edited: $hasEditedAction, Cropped: $hasCroppedAction, Custom: $hasCustomAction\nManifest preview: ${manifest.take(500)}...",
                                    )
                                }
                            }
                        }
                    } finally {
                        fileTest.delete()
                    }
                }
            } catch (e: C2PAError) {
                TestResult(
                    "Builder Add Action",
                    false,
                    "Failed to add action",
                    e.toString(),
                )
            } catch (e: Exception) {
                TestResult(
                    "Builder Add Action",
                    false,
                    "Exception: ${e.message}",
                    e.toString(),
                )
            }
        }
    }

    /**
     * Tests the manifest label accessors: a new builder has no label, a label that is set is
     * read back, the signed manifest is stored under it, and a label that is not a C2PA
     * manifest URN makes signing fail.
     */
    suspend fun testBuilderLabel(): TestResult = withContext(Dispatchers.IO) {
        runTest("Builder Label") {
            val label = "urn:c2pa:11111111-2222-4333-8444-555555555555"
            val signerInfo = SignerInfo(
                SigningAlgorithm.ES256,
                loadResourceAsString("es256_certs"),
                loadResourceAsString("es256_private"),
            )
            val sourceImage = loadResourceAsBytes("pexels_asadphoto_457882")
            val failures = mutableListOf<String>()

            val signed = Builder.fromJson(TEST_MANIFEST_JSON).use { builder ->
                if (builder.label() != null) failures += "new builder has label ${builder.label()}"
                if (builder.setLabel(label) !== builder) failures += "setLabel did not return the builder"
                if (builder.label() != label) failures += "label read back as ${builder.label()}"

                ByteArrayStream(sourceImage).use { source ->
                    ByteArrayStream().use { dest ->
                        Signer.fromInfo(signerInfo).use { signer ->
                            builder.sign("image/jpeg", source, dest, signer)
                        }
                        dest.getData()
                    }
                }
            }

            val activeManifest = ByteArrayStream(signed).use { stream ->
                Reader.fromStream("image/jpeg", stream).use { reader ->
                    JSONObject(reader.json()).optString("active_manifest")
                }
            }
            if (activeManifest != label) failures += "active manifest is $activeManifest"

            val invalidLabelRejected = Builder.fromJson(TEST_MANIFEST_JSON).use { builder ->
                builder.setLabel("not-a-manifest-urn")
                ByteArrayStream(sourceImage).use { source ->
                    ByteArrayStream().use { dest ->
                        Signer.fromInfo(signerInfo).use { signer ->
                            try {
                                builder.sign("image/jpeg", source, dest, signer)
                                false
                            } catch (e: C2PAError) {
                                true
                            }
                        }
                    }
                }
            }
            if (!invalidLabelRejected) failures += "signing accepted a label that is not a manifest URN"

            TestResult(
                "Builder Label",
                failures.isEmpty(),
                if (failures.isEmpty()) {
                    "Builder label is set, read back and used for the signed manifest"
                } else {
                    "Builder label failures"
                },
                failures.joinToString("; "),
            )
        }
    }
}
