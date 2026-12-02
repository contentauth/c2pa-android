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

import android.util.Log
import java.io.Closeable

private const val TAG = "C2PA"

/**
 * Load native C2PA libraries. Safe to call multiple times - System.loadLibrary handles duplicates.
 */
internal fun loadC2PALibraries() {
    try {
        System.loadLibrary("c2pa_c")
        System.loadLibrary("c2pa_jni")
    } catch (e: UnsatisfiedLinkError) {
        Log.w(TAG, "Failed to load C2PA libraries - they may already be loaded", e)
    }
}

/**
 * The error to raise after a native call reports failure: the native library's last error, or
 * [fallback] when it has none. The native library returns an empty message when no error is set,
 * so an empty message counts as none. The last error is kept per thread and never cleared, so a
 * failure that sets no error of its own reports the most recent earlier error on this thread;
 * [fallback] is used only when the thread has never had one.
 */
internal fun nativeError(fallback: String): C2PAError.Api =
    C2PAError.Api(C2PA.getError()?.takeIf { it.isNotEmpty() } ?: fallback)

/** Execute a C2PA operation with standard error handling */
internal inline fun <T : Any> executeC2PAOperation(errorMessage: String, operation: () -> T?): T = try {
    operation() ?: throw nativeError(errorMessage)
} catch (e: IllegalArgumentException) {
    throw C2PAError.Api(e.message ?: "Invalid arguments")
} catch (e: RuntimeException) {
    // Raised by Kotlin or the JNI bridge, not by a native failure, so the native last error
    // belongs to an earlier call and must not replace this exception's message.
    throw C2PAError.Api(e.message ?: "Runtime error")
}

/**
 * Runs [block] on this object and returns the object. If [block] throws, the object is closed
 * before the exception propagates, so a factory that creates a native object and then fails to
 * configure it does not leak the object. A failure to close is added to the original exception
 * as suppressed.
 */
internal inline fun <T : Closeable> T.closeOnFailure(block: (T) -> Unit): T {
    try {
        block(this)
    } catch (e: Throwable) {
        try {
            close()
        } catch (closeError: Throwable) {
            e.addSuppressed(closeError)
        }
        throw e
    }
    return this
}

/**
 * Converts a DER-encoded ECDSA signature to raw format (r || s) required by COSE.
 *
 * @param derSignature The DER-encoded signature
 * @param componentLength The length of each component (r and s) in bytes
 * @return Raw signature as concatenated r and s components
 */
/**
 * Encodes this string as standard UTF-8 for a native call.
 *
 * Strings cross the JNI boundary as UTF-8 bytes encoded here rather than through JNI's own string
 * functions, which use modified UTF-8 and mangle supplementary-plane characters such as emoji. An
 * unpaired surrogate is encoded as `?`.
 *
 * @throws C2PAError.Api if the string contains U+0000, which would truncate the native C string
 */
@Throws(C2PAError::class)
internal fun String.toNativeUtf8(): ByteArray {
    if (indexOf('\u0000') >= 0) {
        throw C2PAError.Api("String must not contain U+0000")
    }
    return toByteArray(Charsets.UTF_8)
}

/** Decodes a UTF-8 string returned by a native call. */
internal fun ByteArray.fromNativeUtf8(): String = String(this, Charsets.UTF_8)

fun derToRawSignature(derSignature: ByteArray, componentLength: Int): ByteArray {
    var offset = 0

    // Skip SEQUENCE tag (0x30)
    if (derSignature[offset++].toInt() != 0x30) {
        throw IllegalArgumentException("Invalid DER signature: missing SEQUENCE tag")
    }

    // Skip sequence length
    offset++

    // Read r
    if (derSignature[offset++].toInt() != 0x02) {
        throw IllegalArgumentException("Invalid DER signature: missing INTEGER tag for r")
    }

    val rLength = derSignature[offset++].toInt() and 0xFF
    val r = derSignature.copyOfRange(offset, offset + rLength)
    offset += rLength

    // Read s
    if (derSignature[offset++].toInt() != 0x02) {
        throw IllegalArgumentException("Invalid DER signature: missing INTEGER tag for s")
    }

    val sLength = derSignature[offset++].toInt() and 0xFF
    val s = derSignature.copyOfRange(offset, offset + sLength)

    // Remove leading zeros from r and s if present (DER padding)
    val rStripped = r.dropWhile { it == 0.toByte() }.toByteArray()
    val sStripped = s.dropWhile { it == 0.toByte() }.toByteArray()

    // Pad to required length
    val rPadded = ByteArray(componentLength)
    val sPadded = ByteArray(componentLength)

    System.arraycopy(rStripped, 0, rPadded, componentLength - rStripped.size, rStripped.size)
    System.arraycopy(sStripped, 0, sPadded, componentLength - sStripped.size, sStripped.size)

    // Return r || s
    return rPadded + sPadded
}

/** The version string of the native C2PA library, lazily fetched once on first access. */
val c2paVersion: String by lazy { C2PA.version() }
