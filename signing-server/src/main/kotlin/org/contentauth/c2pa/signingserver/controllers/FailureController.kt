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

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import java.util.Base64

/**
 * Serves deliberately broken signing configurations and a signing endpoint that always fails, so
 * tests can drive the web-service signer's error handling. The routes need no bearer token.
 */
class FailureController {

    companion object {
        /** The path, under the server URL, of the signing endpoint that always fails. */
        const val FAILING_SIGN_PATH = "/api/v1/failures/sign"
    }

    /** `GET /api/v1/failures/configuration/{case}`. */
    suspend fun configuration(call: ApplicationCall) {
        when (call.parameters["case"]) {
            "http-error" ->
                call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "configured failure"))

            "unsupported-algorithm" -> {
                val configuration = C2PAConfigurationController.configurationOrRespond(call) ?: return
                call.respond(HttpStatusCode.OK, configuration.copy(algorithm = "rs999"))
            }

            "invalid-chain" -> {
                val configuration = C2PAConfigurationController.configurationOrRespond(call) ?: return
                val chain = Base64.getEncoder().encodeToString("not a cert".toByteArray())
                call.respond(HttpStatusCode.OK, configuration.copy(certificateChain = chain))
            }

            "sign-fails" -> {
                val configuration = C2PAConfigurationController.configurationOrRespond(call) ?: return
                val serverURL = configuration.signingUrl.substringBefore("/api/v1/")
                call.respond(HttpStatusCode.OK, configuration.copy(signingUrl = serverURL + FAILING_SIGN_PATH))
            }

            else -> call.respond(HttpStatusCode.NotFound, mapOf("error" to "unknown failure case"))
        }
    }

    /** `POST /api/v1/failures/sign`. */
    suspend fun sign(call: ApplicationCall) {
        call.respondText("boom", ContentType.Text.Plain, HttpStatusCode.InternalServerError)
    }
}
