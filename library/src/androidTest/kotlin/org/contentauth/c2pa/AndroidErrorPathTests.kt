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
import org.contentauth.c2pa.test.shared.ErrorPathTests
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertTrue

/** Android instrumented tests for the library's failure paths. */
@RunWith(AndroidJUnit4::class)
class AndroidErrorPathTests : ErrorPathTests() {

    private val targetContext = InstrumentationRegistry.getInstrumentation().targetContext

    override fun getContext(): Context = targetContext

    override fun loadResourceAsBytes(resourceName: String): ByteArray =
        ResourceTestHelper.loadResourceAsBytes(resourceName)

    override fun loadResourceAsString(resourceName: String): String =
        ResourceTestHelper.loadResourceAsString(resourceName)

    override fun copyResourceToFile(resourceName: String, fileName: String): File =
        ResourceTestHelper.copyResourceToFile(targetContext, resourceName, fileName)

    @Test
    fun runTestBuilderNativeErrorPaths() = runBlocking {
        val result = testBuilderNativeErrorPaths()
        assertTrue(result.success, "BuilderNativeErrorPaths failed: ${result.message}")
    }

    @Test
    fun runTestReaderWithFragmentErrorPath() = runBlocking {
        val result = testReaderWithFragmentErrorPath()
        assertTrue(result.success, "ReaderWithFragmentErrorPath failed: ${result.message}")
    }

    @Test
    fun runTestSettingsSetValueErrorPath() = runBlocking {
        val result = testSettingsSetValueErrorPath()
        assertTrue(result.success, "SettingsSetValueErrorPath failed: ${result.message}")
    }

    @Test
    fun runTestCawgRolesLimit() = runBlocking {
        val result = testCawgRolesLimit()
        assertTrue(result.success, "CawgRolesLimit failed: ${result.message}")
    }

    @Test
    fun runTestC2PAFileErrorPaths() = runBlocking {
        val result = testC2PAFileErrorPaths()
        assertTrue(result.success, "C2PAFileErrorPaths failed: ${result.message}")
    }

    @Test
    fun runTestStreamErrorPaths() = runBlocking {
        val result = testStreamErrorPaths()
        assertTrue(result.success, "StreamErrorPaths failed: ${result.message}")
    }

    @Test
    fun runTestDerSignatureErrorPaths() = runBlocking {
        val result = testDerSignatureErrorPaths()
        assertTrue(result.success, "DerSignatureErrorPaths failed: ${result.message}")
    }

    @Test
    fun runTestWebServiceSignerErrorPaths() = runBlocking {
        val result = testWebServiceSignerErrorPaths()
        assertTrue(result.success, "WebServiceSignerErrorPaths failed: ${result.message}")
    }

    @Test
    fun runTestWebServiceSignFailure() = runBlocking {
        val result = testWebServiceSignFailure()
        assertTrue(result.success, "WebServiceSignFailure failed: ${result.message}")
    }

    @Test
    fun runTestSettingsDefinitionRejects() = runBlocking {
        val result = testSettingsDefinitionRejects()
        assertTrue(result.success, "SettingsDefinitionRejects failed: ${result.message}")
    }

    @Test
    fun runTestAssertionDefinitionRejects() = runBlocking {
        val result = testAssertionDefinitionRejects()
        assertTrue(result.success, "AssertionDefinitionRejects failed: ${result.message}")
    }

    @Test
    fun runTestValidatorIngredientWithoutRelationship() = runBlocking {
        val result = testValidatorIngredientWithoutRelationship()
        assertTrue(result.success, "ValidatorIngredientWithoutRelationship failed: ${result.message}")
    }

    @Test
    fun runTestCertificateManagerMissingKey() = runBlocking {
        val result = testCertificateManagerMissingKey()
        assertTrue(result.success, "CertificateManagerMissingKey failed: ${result.message}")
    }

    @Test
    fun runTestKeyStoreSignerErrorPaths() = runBlocking {
        val result = testKeyStoreSignerErrorPaths()
        assertTrue(result.success, "KeyStoreSignerErrorPaths failed: ${result.message}")
    }
}
