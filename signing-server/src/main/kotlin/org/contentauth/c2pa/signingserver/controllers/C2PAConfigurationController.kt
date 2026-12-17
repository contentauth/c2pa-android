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

package org.contentauth.c2pa.signingserver.controllers

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.log
import io.ktor.server.response.respond
import org.contentauth.c2pa.signingserver.models.C2PAConfiguration
import java.util.Base64

class C2PAConfigurationController {

    companion object {
        private const val SERVER_URL_MISSING =
            "SIGNING_SERVER_URL environment variable is not set or is empty"

        /**
         * The server's ES256 signing configuration, or null after responding with an error when
         * `SIGNING_SERVER_URL` is not set.
         */
        internal suspend fun configurationOrRespond(call: ApplicationCall): C2PAConfiguration? {
            val serverURL = System.getenv("SIGNING_SERVER_URL")
            if (serverURL.isNullOrEmpty()) {
                call.application.log.error(SERVER_URL_MISSING)
                call.respond(HttpStatusCode.InternalServerError, mapOf("error" to SERVER_URL_MISSING))
                return null
            }

            val certificateChain =
                requireNotNull(
                    C2PAConfigurationController::class.java.classLoader?.getResourceAsStream(
                        "certs/es256_certs.pem",
                    ),
                ) { "Certificate file not found in resources" }
                    .bufferedReader()
                    .use { it.readText() }

            return C2PAConfiguration(
                algorithm = "es256",
                timestampUrl = "$serverURL/api/v1/timestamp",
                signingUrl = "$serverURL/api/v1/c2pa/sign",
                certificateChain = Base64.getEncoder().encodeToString(certificateChain.toByteArray()),
            )
        }
    }

    suspend fun getConfiguration(call: ApplicationCall) {
        try {
            val configuration = configurationOrRespond(call) ?: return
            call.application.log.info("Configuration: signingURL=${configuration.signingUrl}")

            call.respond(HttpStatusCode.OK, configuration)
        } catch (e: Exception) {
            call.application.log.error("Error getting configuration", e)
            call.respond(
                HttpStatusCode.InternalServerError,
                mapOf("error" to (e.message ?: "Failed to get configuration")),
            )
        }
    }
}
