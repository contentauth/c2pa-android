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

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.contentauth.c2pa.test.shared.SignerTests
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertTrue

/** Android instrumented tests for signing operations. */
@RunWith(AndroidJUnit4::class)
class AndroidSignerTests : SignerTests() {

    private val targetContext = InstrumentationRegistry.getInstrumentation().targetContext

    override fun getContext(): Context = targetContext

    override fun loadResourceAsBytes(resourceName: String): ByteArray =
        ResourceTestHelper.loadResourceAsBytes(resourceName)

    override fun loadResourceAsString(resourceName: String): String =
        ResourceTestHelper.loadResourceAsString(resourceName)

    override fun copyResourceToFile(resourceName: String, fileName: String): File =
        ResourceTestHelper.copyResourceToFile(targetContext, resourceName, fileName)

    @Test
    fun runTestSignerWithCallback() = runBlocking {
        val result = testSignerWithCallback()
        assertTrue(result.success, "Signer with Callback test failed: ${result.message}")
    }

    @Test
    fun runTestHardwareSignerCreation() = runBlocking {
        val result = testHardwareSignerCreation()
        assertTrue(result.success, "Hardware Signer Creation test failed: ${result.message}")
    }

    @Test
    fun runTestStrongBoxSignerCreation() = runBlocking {
        val result = testStrongBoxSignerCreation()
        assertTrue(result.success, "StrongBox Signer Creation test failed: ${result.message}")
    }

    @Test
    fun runTestSigningAlgorithms() = runBlocking {
        val result = testSigningAlgorithms()
        assertTrue(result.success, "Signing Algorithms test failed: ${result.message}")
    }

    @Test
    fun runTestSignerReserveSize() = runBlocking {
        val result = testSignerReserveSize()
        assertTrue(result.success, "Signer Reserve Size test failed: ${result.message}")
    }

    @Test
    fun runTestSignFile() = runBlocking {
        val result = testSignFile()
        assertTrue(result.success, "Sign File test failed: ${result.message}")
    }

    @Test
    fun runTestAlgorithmCoverage() = runBlocking {
        val result = testAlgorithmCoverage()
        assertTrue(result.success, "Algorithm Coverage test failed: ${result.message}")
    }

    @Test
    fun runTestKeyStoreSignerIntegration() = runBlocking {
        val result = testKeyStoreSignerIntegration()
        assertTrue(result.success, "KeyStore Signer Integration test failed: ${result.message}")
    }

    @Test
    fun runTestStrongBoxSignerIntegration() = runBlocking {
        val result = testStrongBoxSignerIntegration()
        assertTrue(result.success, "StrongBox Signer Integration test failed: ${result.message}")
    }

    @Test
    fun runTestKeyStoreSignerKeyManagement() = runBlocking {
        val result = testKeyStoreSignerKeyManagement()
        assertTrue(result.success, "KeyStore Signer Key Management test failed: ${result.message}")
    }

    @Test
    fun runTestStrongBoxAvailability() = runBlocking {
        val result = testStrongBoxAvailability()
        assertTrue(result.success, "StrongBox Availability test failed: ${result.message}")
    }

    @Test
    fun runTestSignWithContextFromSettings() = runBlocking {
        val result = testSignWithContextFromSettings()
        assertTrue(result.success, "Sign With Context (settings signer) test failed: ${result.message}")
    }

    @Test
    fun runTestTimestampTokenEmbedded() = runBlocking {
        val result = testTimestampTokenEmbedded()
        // Skipped when the signing server, which serves the TSA, is not running
        if (result.status == TestStatus.SKIPPED) {
            println("Test skipped: ${result.message}")
        } else {
            assertTrue(result.success, "Timestamp Token Embedded test failed: ${result.message}")
        }
    }

    @Test
    fun runTestUnreachableTsaFailsSigning() = runBlocking {
        val result = testUnreachableTsaFailsSigning()
        assertTrue(result.success, "Unreachable TSA Fails Signing test failed: ${result.message}")
    }

    @Test
    fun runTestSignUnsupportedFormat() = runBlocking {
        val result = testSignUnsupportedFormat()
        assertTrue(result.success, "Sign Unsupported Format test failed: ${result.message}")
    }

    @Test
    fun runTestSignWithContextFromJson() = runBlocking {
        val result = testSignWithContextFromJson()
        assertTrue(result.success, "Sign With Context (fromJson builder) test failed: ${result.message}")
    }

    @Test
    fun runTestSignWithContextWithoutSigner() = runBlocking {
        val result = testSignWithContextWithoutSigner()
        assertTrue(result.success, "Sign With Context (no signer) test failed: ${result.message}")
    }

    @Test
    fun runTestCawgCombinedPemSigner() = runBlocking {
        val result = testCawgCombinedPemSigner()
        assertTrue(result.success, "CAWG Combined Signer (PEM + PEM) test failed: ${result.message}")
    }

    @Test
    fun runTestCawgCombinedCallbackSigner() = runBlocking {
        val result = testCawgCombinedCallbackSigner()
        assertTrue(result.success, "CAWG Combined Signer (Callback + Callback) test failed: ${result.message}")
    }

    @Test
    fun runTestCawgConsumesInputSigners() = runBlocking {
        val result = testCawgConsumesInputSigners()
        assertTrue(result.success, "CAWG Combined Signer Consumes Inputs test failed: ${result.message}")
    }

    @Test
    fun runTestCawgRejectsClosedSigner() = runBlocking {
        val result = testCawgRejectsClosedSigner()
        assertTrue(result.success, "CAWG Combined Signer Rejects Closed Input test failed: ${result.message}")
    }

    @Test
    fun runTestCawgRejectsInvalidInputs() = runBlocking {
        val result = testCawgRejectsInvalidInputs()
        assertTrue(result.success, "CAWG Combined Signer Rejects Invalid Inputs test failed: ${result.message}")
    }

    @Test
    fun runTestCawgCombinedStrongBoxIdentity() = runBlocking {
        val result = testCawgCombinedStrongBoxIdentity()
        assertTrue(result.success, "CAWG Combined Signer (StrongBox Identity) test failed: ${result.message}")
    }

    @Test
    fun runTestSignerWithOcspResponse() = runBlocking {
        val result = testSignerWithOcspResponse()
        assertTrue(result.success, "Signer OCSP Stapling test failed: ${result.message}")
    }

    @Test
    fun runTestSignerWithOcspResponseEmpty() = runBlocking {
        val result = testSignerWithOcspResponseEmpty()
        assertTrue(result.success, "Signer OCSP Stapling Empty Response test failed: ${result.message}")
    }

    @Test
    fun runTestCallbackSignerWithOcspResponse() = runBlocking {
        val result = testCallbackSignerWithOcspResponse()
        assertTrue(result.success, "Callback Signer OCSP Stapling test failed: ${result.message}")
    }

    @Test
    fun runTestContextSignerCallbackReleased() = runBlocking {
        val result = testContextSignerCallbackReleased()
        assertTrue(result.success, "Context Signer Callback Released test failed: ${result.message} ${result.details}")
    }
}
