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

/**
 * The kind of an error reported by the native C2PA library.
 *
 * The native library reports every error as a message of the form `Kind: detail`. This enum lists
 * the kinds it uses, so callers can branch on [C2PAError.Api.kind] instead of matching message
 * text. A newer native library may report a kind this enum does not list yet; its errors have a
 * null kind until it does.
 *
 * ```kotlin
 * try {
 *     C2PA.readFile(path)
 * } catch (e: C2PAError.Api) {
 *     if (e.kind == NativeErrorKind.MANIFEST_NOT_FOUND) {
 *         // The asset has no Content Credentials.
 *     } else {
 *         throw e
 *     }
 * }
 * ```
 *
 * @property prefix The kind as it appears before the colon in a native error message.
 * @see C2PAError.Api.kind
 */
enum class NativeErrorKind(val prefix: String) {
    /** An assertion could not be processed, for example a redaction that is not allowed. */
    ASSERTION("Assertion"),

    /** A referenced assertion does not exist. */
    ASSERTION_NOT_FOUND("AssertionNotFound"),

    /** Data could not be decoded. */
    DECODING("Decoding"),

    /** Data could not be encoded. */
    ENCODING("Encoding"),

    /** A file could not be found. */
    FILE_NOT_FOUND("FileNotFound"),

    /** An input or output operation failed. */
    IO("Io"),

    /** JSON could not be parsed or produced. */
    JSON("Json"),

    /** A manifest is invalid or cannot be used. */
    MANIFEST("Manifest"),

    /**
     * No manifest was found: the asset carries no C2PA data, or a requested manifest label is
     * absent. For a verifier this usually means the asset has no Content Credentials.
     */
    MANIFEST_NOT_FOUND("ManifestNotFound"),

    /** The asset type or operation is not supported. */
    NOT_SUPPORTED("NotSupported"),

    /** An error the native library does not classify further. */
    OTHER("Other"),

    /** A native object is already in use. */
    POINTER_IN_USE("PointerInUse"),

    /** A native object was passed where a different kind of object was expected. */
    WRONG_WRAPPER_KIND("WrongWrapperKind"),

    /** A native object belongs to another process. */
    FOREIGN_PROCESS("ForeignProcess"),

    /** The native library refused to track an object. */
    TRACKING_REFUSED("TrackingRefused"),

    /** A buffer size is invalid. */
    INVALID_BUFFER_SIZE("InvalidBufferSize"),

    /** A required parameter was null. */
    NULL_PARAMETER("NullParameter"),

    /** A remote manifest could not be fetched or its URL is invalid. */
    REMOTE("Remote"),

    /** A referenced resource does not exist. */
    RESOURCE_NOT_FOUND("ResourceNotFound"),

    /** Signing failed or a signature is invalid. */
    SIGNATURE("Signature"),

    /** Verification failed. */
    VERIFY("Verify"),
    ;

    companion object {
        /**
         * Returns the kind of a native error [message], or null when the message does not start
         * with a listed kind followed by a colon.
         *
         * @param message A native error message, such as `ManifestNotFound: no JUMBF data found`.
         */
        @JvmStatic
        fun fromMessage(message: String): NativeErrorKind? = entries.firstOrNull { message.startsWith("${it.prefix}:") }
    }
}
