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

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.Executors
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * Tests the library's internal handling of native errors. These need `internal` access, so they
 * live in this module rather than in the shared suite.
 */
@RunWith(AndroidJUnit4::class)
class NativeErrorTest {

    /** Leaves a native error behind on the calling thread. */
    private fun provokeNativeFailure() {
        assertFailsWith<C2PAError.Api> {
            ByteArrayStream("not a media file".toByteArray()).use {
                Reader.fromStream("application/x-unsupported", it).close()
            }
        }
    }

    @Test
    fun nativeErrorFallsBackWhenNoNativeError() {
        // The native last error is per thread, so a fresh thread has none: the native library then
        // returns an empty message, which must count as missing. Running it through an executor
        // brings any exception on that thread back here through get().
        val executor = Executors.newSingleThreadExecutor()
        val (nativeMessage, built) = try {
            executor.submit<Pair<String?, String>> {
                C2PA.getError() to nativeError("fallback").message
            }.get()
        } finally {
            executor.shutdown()
        }
        assertEquals("", nativeMessage, "precondition: a fresh thread has no native error")
        assertEquals("fallback", built)
    }

    @Test
    fun nativeErrorUsesTheNativeMessage() {
        provokeNativeFailure()
        assertEquals(NativeErrorKind.NOT_SUPPORTED, nativeError("fallback").kind)
    }

    @Test
    fun runtimeExceptionKeepsItsOwnMessage() {
        provokeNativeFailure()

        // The exception comes from Kotlin, not from a native failure, so the native error left by
        // the earlier call must not replace its message.
        val error = assertFailsWith<C2PAError.Api> {
            executeC2PAOperation<Any>("op failed") { throw IllegalStateException("boom") }
        }
        assertEquals("boom", error.message)
    }
}
