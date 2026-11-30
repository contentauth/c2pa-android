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

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Base class for all test suites. Provides common functionality for loading resources and running
 * tests.
 */
abstract class TestBase {

    /** Status of an individual test execution. */
    enum class TestStatus {
        PASSED,
        FAILED,
        SKIPPED,
    }

    /**
     * Result of a single test execution.
     *
     * @property name The test name.
     * @property success Whether the test passed.
     * @property message A human-readable summary of the outcome.
     * @property details Optional additional details (e.g., stack traces, data dumps).
     * @property status The test status, derived from [success] by default.
     */
    data class TestResult(
        val name: String,
        val success: Boolean,
        val message: String,
        val details: String? = null,
        val status: TestStatus = if (success) TestStatus.PASSED else TestStatus.FAILED,
    )

    companion object {
        /**
         * Instrumentation argument that, set to `true`, fails tests needing the signing server when
         * it is not running instead of skipping them. `make tests-with-server` sets it.
         */
        const val REQUIRE_SIGNING_SERVER_ARGUMENT = "requireSigningServer"

        // Note: C2PA 2.3 spec requires first action to be "c2pa.created" or "c2pa.opened"
        const val TEST_MANIFEST_JSON =
            """{
            "claim_generator": "test_app/1.0",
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

        /** Load a test resource from the classpath (test-shared module resources). */
        fun loadSharedResourceAsBytes(resourceName: String): ByteArray? = try {
            TestBase::class.java.classLoader?.getResourceAsStream(resourceName)?.use {
                it.readBytes()
            }
        } catch (e: Exception) {
            null
        }

        fun loadSharedResourceAsString(resourceName: String): String? = try {
            TestBase::class.java.classLoader?.getResourceAsStream(resourceName)?.use {
                it.bufferedReader().readText()
            }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * The result for a test that needs the test signing server when the server is not running.
     *
     * A skip by default, so local runs without the server still pass. When the instrumentation
     * argument [REQUIRE_SIGNING_SERVER_ARGUMENT] is `true`, a missing server fails the test instead,
     * so a server that did not start cannot pass as a run of skips.
     */
    protected fun signingServerUnavailable(name: String): TestResult =
        if (isSigningServerRequired()) {
            TestResult(name, false, "Signing server required ($REQUIRE_SIGNING_SERVER_ARGUMENT=true) but not available")
        } else {
            TestResult(name, true, "SKIPPED: Signing server not available", status = TestStatus.SKIPPED)
        }

    // Outside an instrumentation run, such as in the test app, there are no arguments.
    private fun isSigningServerRequired(): Boolean = try {
        InstrumentationRegistry.getArguments().getString(REQUIRE_SIGNING_SERVER_ARGUMENT) == "true"
    } catch (e: IllegalStateException) {
        false
    }

    // Abstract methods to be implemented by subclasses
    protected abstract fun getContext(): Context
    protected abstract fun loadResourceAsBytes(resourceName: String): ByteArray
    protected abstract fun loadResourceAsString(resourceName: String): String
    protected abstract fun copyResourceToFile(resourceName: String, fileName: String): File

    /** Helper function to run a test with error handling */
    protected suspend fun <T> runTest(name: String, block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: Exception) {
            throw Exception("Test '$name' failed: ${e.message}", e)
        }
    }

    /** Helper function to create a simple JPEG thumbnail for testing */
    protected open fun createSimpleJPEGThumbnail(): ByteArray = byteArrayOf(
        0xFF.toByte(),
        0xD8.toByte(),
        0xFF.toByte(),
        0xE0.toByte(),
        0x00,
        0x10,
        0x4A,
        0x46,
        0x49,
        0x46,
        0x00,
        0x01,
        0x01,
        0x01,
        0x00,
        0x48,
        0x00,
        0x48,
        0x00,
        0x00,
        0xFF.toByte(),
        0xD9.toByte(),
    )
}
