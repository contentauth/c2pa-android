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

package org.contentauth.c2pa

import java.io.Closeable

/**
 * C2PA Reader for reading and validating manifest stores from media files.
 *
 * The Reader class provides functionality to extract C2PA manifests from media files and access
 * embedded resources. It uses stream-based operations for memory efficiency.
 *
 * ## Usage
 *
 * ### Reading a manifest from a file
 *
 * ```kotlin
 * val stream = DataStream(imageBytes)
 * val reader = Reader.fromStream("image/jpeg", stream)
 * val manifestJson = reader.json()
 * ```
 *
 * ### Parsing manifest data
 *
 * ```kotlin
 * val manifestJson = reader.json()
 * val manifest = JSONObject(manifestJson)
 *
 * manifest.optJSONObject("active_manifest")?.let { activeManifest ->
 *     val title = activeManifest.optString("title")
 *     val claimGenerator = activeManifest.optString("claim_generator")
 * }
 * ```
 *
 * ### Extracting embedded resources
 *
 * ```kotlin
 * val thumbnailUri = "self#jumbf=/c2pa/urn:uuid:12345/c2pa.thumbnail.claim.jpeg"
 * val outputStream = ByteArrayStream()
 *
 * reader.resource(thumbnailUri, outputStream)
 * val thumbnailBytes = outputStream.getData()
 * ```
 *
 * ## Thread Safety
 *
 * Reader instances are not thread-safe. Each thread should use its own Reader instance.
 *
 * ## Resource Management
 *
 * Reader implements [Closeable] and must be closed when done to free native resources. Use `use {
 * }` or explicitly call `close()`. Calling any method after `close()` (or after a failed
 * [withStream] / [withFragment], which consume the reader) throws [IllegalStateException].
 *
 * @property ptr Internal pointer to the native C2PA reader instance
 * @see Builder
 * @see Stream
 * @since 1.0.0
 */
class Reader internal constructor(private var ptr: Long) : Closeable {

    companion object {
        init {
            loadC2PALibraries()
        }

        /**
         * Creates a reader from a stream containing media with an embedded C2PA manifest.
         *
         * This is the primary method for reading C2PA manifests from media files. The stream should
         * contain the complete media file (e.g., JPEG, PNG, MP4) with an embedded manifest.
         *
         * @param format The MIME type of the media (e.g., "image/jpeg", "image/png", "video/mp4")
         * @param stream The input stream containing the media file
         * @return A Reader instance for accessing the manifest
         * @throws C2PAError.Api if the stream doesn't contain a valid C2PA manifest or the format
         * is unsupported. An asset with no manifest has [C2PAError.Api.kind]
         * [NativeErrorKind.MANIFEST_NOT_FOUND].
         *
         * ```kotlin
         * val inputStream = FileInputStream("signed_photo.jpg")
         * val stream = Stream.fromInputStream(inputStream)
         * val reader = Reader.fromStream("image/jpeg", stream).use { reader ->
         *     reader.json()
         * }
         * ```
         */
        @JvmStatic
        @Throws(C2PAError::class)
        fun fromStream(format: String, stream: Stream): Reader =
            executeC2PAOperation("Failed to create reader from stream") {
                val handle = fromStreamNative(format.toNativeUtf8(), stream.rawPtr)
                if (handle == 0L) null else Reader(handle)
            }

        /**
         * Creates a reader from a shared [C2PAContext].
         *
         * The context can be reused to create multiple readers and builders.
         * The reader will inherit the context's settings. Use [withStream] or
         * [withFragment] to configure the reader with media data.
         *
         * @param context The context to create the reader from
         * @return A Reader instance configured with the context's settings
         * @throws C2PAError.Api if the reader cannot be created
         *
         * ```kotlin
         * val context = C2PAContext.create()
         * val reader = Reader.fromContext(context)
         *     .withStream("image/jpeg", stream)
         * val json = reader.json()
         * ```
         *
         * @see C2PAContext
         * @see withStream
         * @see withFragment
         */
        @JvmStatic
        @Throws(C2PAError::class)
        fun fromContext(context: C2PAContext): Reader =
            executeC2PAOperation("Failed to create reader from context") {
                val handle = nativeFromContext(context.ptr)
                if (handle == 0L) null else Reader(handle)
            }

        /**
         * Creates a reader from manifest data and an associated media stream.
         *
         * This method is used when the manifest is stored separately from the media file, such as
         * with sidecar manifests or remote manifests. The manifest data should be in C2PA binary
         * format.
         *
         * @param format The MIME type of the media (e.g., "image/jpeg", "image/png")
         * @param stream The input stream containing the media file
         * @param manifest The manifest data as a byte array
         * @return A Reader instance for accessing the manifest
         * @throws C2PAError.Api if the manifest data is invalid or incompatible with the media
         *
         * ```kotlin
         * val mediaStream = Stream.fromInputStream(FileInputStream("photo.jpg"))
         * val manifestBytes = File("photo.c2pa").readBytes()
         * val reader = Reader.fromManifestAndStream("image/jpeg", mediaStream, manifestBytes)
         * ```
         */
        @JvmStatic
        @Throws(C2PAError::class)
        fun fromManifestAndStream(format: String, stream: Stream, manifest: ByteArray): Reader =
            executeC2PAOperation("Failed to create reader from manifest and stream") {
                val handle = fromManifestDataAndStreamNative(format.toNativeUtf8(), stream.rawPtr, manifest)
                if (handle == 0L) null else Reader(handle)
            }

        /**
         * Returns the MIME types the reader supports for parsing.
         *
         * @return The supported MIME types (e.g. "image/jpeg"), or an empty list if none
         */
        @JvmStatic
        fun supportedMimeTypes(): List<String> =
            supportedMimeTypesNative()?.mapNotNull { it?.fromNativeUtf8() } ?: emptyList()

        @JvmStatic private external fun nativeFromContext(contextPtr: Long): Long

        @JvmStatic private external fun supportedMimeTypesNative(): Array<ByteArray?>?

        @JvmStatic private external fun fromStreamNative(format: ByteArray, streamHandle: Long): Long

        @JvmStatic
        private external fun fromManifestDataAndStreamNative(
            format: ByteArray,
            streamHandle: Long,
            manifestData: ByteArray,
        ): Long
    }

    /**
     * Configures the reader with a media stream.
     *
     * @param format The MIME type of the media (e.g., "image/jpeg", "video/mp4")
     * @param stream The input stream containing the media file
     * @return This reader for fluent chaining
     * @throws C2PAError.Api if the stream cannot be read or the format is unsupported. An asset
     * with no manifest has [C2PAError.Api.kind] [NativeErrorKind.MANIFEST_NOT_FOUND].
     *
     * ```kotlin
     * val reader = Reader.fromContext(context)
     *     .withStream("image/jpeg", stream)
     * val json = reader.json()
     * ```
     */
    @Throws(C2PAError::class)
    fun withStream(format: String, stream: Stream): Reader {
        val newPtr = withStreamNative(ptr, format.toNativeUtf8(), stream.rawPtr)
        if (newPtr == 0L) {
            ptr = 0
            throw C2PAError.Api(C2PA.getError() ?: "Failed to configure reader with stream")
        }
        ptr = newPtr
        return this
    }

    /**
     * Configures the reader with a fragment stream for fragmented media.
     *
     * This is used for fragmented BMFF media formats where manifests are stored
     * in separate fragments.
     *
     * @param format The MIME type of the media (e.g., "video/mp4")
     * @param stream The main asset stream
     * @param fragment The fragment stream
     * @return This reader for fluent chaining
     * @throws C2PAError.Api if the streams cannot be read or the format is unsupported
     *
     * ```kotlin
     * val reader = Reader.fromContext(context)
     *     .withFragment("video/mp4", mainStream, fragmentStream)
     * val json = reader.json()
     * ```
     */
    @Throws(C2PAError::class)
    fun withFragment(format: String, stream: Stream, fragment: Stream): Reader {
        val newPtr = withFragmentNative(ptr, format.toNativeUtf8(), stream.rawPtr, fragment.rawPtr)
        if (newPtr == 0L) {
            ptr = 0
            throw C2PAError.Api(C2PA.getError() ?: "Failed to configure reader with fragment")
        }
        ptr = newPtr
        return this
    }

    /**
     * Converts the C2PA manifest to a JSON string representation.
     *
     * The returned JSON contains the complete manifest store including all claims, assertions,
     * signatures, and validation results. The structure follows the C2PA specification's JSON
     * format.
     *
     * @return The manifest as a JSON string
     * @throws C2PAError.Api if the manifest cannot be serialized to JSON
     *
     * ```kotlin
     * val reader = Reader.fromStream("image/jpeg", stream)
     * val json = reader.json()
     * val manifest = JSONObject(json)
     * val author = manifest.getJSONObject("active_manifest")
     *     .getJSONArray("assertions")
     *     .getJSONObject(0)
     *     .getString("author")
     * ```
     *
     * @see detailedJson
     */
    @Throws(C2PAError::class)
    fun json(): String {
        val json = toJsonNative(ptr)?.fromNativeUtf8()
        if (json == null) {
            throw C2PAError.Api(C2PA.getError() ?: "Failed to convert to JSON")
        }
        return json
    }

    /**
     * Returns detailed manifest data as a JSON string.
     *
     * This method returns a more comprehensive JSON representation of the manifest that includes
     * additional internal fields not present in the standard [json] output. Use this when you need
     * access to all manifest details for debugging or advanced processing.
     *
     * @return A JSON string containing the detailed manifest data
     * @throws C2PAError.Api if the manifest cannot be read or is invalid
     *
     * ```kotlin
     * val reader = Reader.fromStream("image/jpeg", stream)
     *
     * // Standard JSON for typical use
     * val standardJSON = reader.json()
     *
     * // Detailed JSON for debugging or advanced analysis
     * val detailedJSON = reader.detailedJson()
     * ```
     *
     * @see json
     */
    @Throws(C2PAError::class)
    fun detailedJson(): String {
        val json = toDetailedJsonNative(ptr)?.fromNativeUtf8()
        if (json == null) {
            throw C2PAError.Api(C2PA.getError() ?: "Failed to convert to detailed JSON")
        }
        return json
    }

    /**
     * Returns the manifest store as a crJSON string.
     *
     * crJSON is the Content Credentials JSON export format defined by the crJSON specification.
     * It is primarily used for testing application conformance, but may evolve to have other uses.
     * Use [json] for the standard representation or [detailedJson] for the verbose one.
     *
     * @return The manifest as a crJSON string
     * @throws C2PAError.Api if the manifest cannot be serialized
     *
     * @see json
     * @see detailedJson
     */
    @Throws(C2PAError::class)
    fun crJSON(): String {
        val json = crjsonNative(ptr)?.fromNativeUtf8()
        if (json == null) {
            throw C2PAError.Api(C2PA.getError() ?: "Failed to convert to crJSON")
        }
        return json
    }

    /**
     * Returns the remote URL where the manifest is hosted, if available.
     *
     * This method returns the URL specified when the manifest was created with
     * [Builder.setNoEmbed] and [Builder.setRemoteURL]. The URL indicates where the manifest can be
     * retrieved separately from the media file.
     *
     * @return The remote URL string, or `null` if the manifest is embedded
     *
     * ```kotlin
     * val reader = Reader.fromStream("image/jpeg", stream)
     * val remoteURL = reader.remoteUrl()
     * if (remoteURL != null) {
     *     println("Manifest hosted at: $remoteURL")
     * } else {
     *     println("Manifest is embedded")
     * }
     * ```
     *
     * @see isEmbedded
     */
    fun remoteUrl(): String? {
        return remoteUrlNative(ptr)?.fromNativeUtf8()
    }

    /**
     * Returns whether the manifest is embedded in the media file.
     *
     * This method checks if the manifest data is stored directly within the media file or if it is
     * stored remotely and referenced via URL.
     *
     * @return `true` if the manifest is embedded, `false` if it is remote
     *
     * ```kotlin
     * val reader = Reader.fromStream("image/jpeg", stream)
     * if (reader.isEmbedded()) {
     *     println("Manifest is embedded in the file")
     * } else {
     *     println("Manifest is stored remotely at: ${reader.remoteUrl()}")
     * }
     * ```
     *
     * @see remoteUrl
     */
    fun isEmbedded(): Boolean {
        return isEmbeddedNative(ptr)
    }

    /**
     * Extracts an embedded resource from the manifest and writes it to a stream.
     *
     * C2PA manifests can contain embedded resources such as thumbnails, ingredient images, or other
     * assets. This method allows you to extract these resources by their URI.
     *
     * Resource URIs typically follow the pattern:
     * `self#jumbf=/c2pa/urn:uuid:<manifest-id>/<resource-name>`
     *
     * @param uri The URI of the resource to extract (found in the manifest JSON)
     * @param to The output stream to write the resource data to
     * @throws C2PAError.Api if the resource URI is not found or cannot be extracted
     *
     * ```kotlin
     * val reader = Reader.fromStream("image/jpeg", stream)
     * val manifestJson = reader.json()
     *
     * // Parse JSON to find thumbnail URI
     * val thumbnailUri = "self#jumbf=/c2pa/urn:uuid:12345/c2pa.thumbnail.claim.jpeg"
     *
     * val outputStream = FileOutputStream("thumbnail.jpg")
     * val outputStreamWrapper = Stream.fromOutputStream(outputStream)
     * reader.resource(thumbnailUri, outputStreamWrapper)
     * ```
     */
    @Throws(C2PAError::class)
    fun resource(uri: String, to: Stream) {
        val result = resourceToStreamNative(ptr, uri.toNativeUtf8(), to.rawPtr)
        if (result < 0) {
            throw C2PAError.Api(C2PA.getError() ?: "Failed to write resource")
        }
    }

    /**
     * Closes the reader and releases native resources.
     *
     * This method must be called when the reader is no longer needed to prevent native memory
     * leaks. It's safe to call this method multiple times.
     */
    override fun close() {
        if (ptr != 0L) {
            free(ptr)
            ptr = 0
        }
    }

    private external fun free(handle: Long)
    private external fun withStreamNative(handle: Long, format: ByteArray, streamHandle: Long): Long
    private external fun withFragmentNative(
        handle: Long,
        format: ByteArray,
        streamHandle: Long,
        fragmentHandle: Long,
    ): Long
    private external fun toJsonNative(handle: Long): ByteArray?
    private external fun toDetailedJsonNative(handle: Long): ByteArray?
    private external fun crjsonNative(handle: Long): ByteArray?
    private external fun remoteUrlNative(handle: Long): ByteArray?
    private external fun isEmbeddedNative(handle: Long): Boolean
    private external fun resourceToStreamNative(handle: Long, uri: ByteArray, streamHandle: Long): Long
}
