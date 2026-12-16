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
import io.ktor.server.request.contentType
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import org.contentauth.c2pa.signingserver.services.TimeStampAuthority

/** Serves RFC 3161 time-stamp requests over HTTP, as a time-stamp client expects. */
class TimeStampController(private val authority: TimeStampAuthority) {

    private val queryType = ContentType("application", "timestamp-query")
    private val replyType = ContentType("application", "timestamp-reply")

    /**
     * Answers a `POST` of a DER `TimeStampReq` with a DER `TimeStampResp`. The reply is HTTP 200
     * whether the request is granted or rejected; only a body of the wrong content type, or a
     * `Content-Type` header that cannot be parsed, gets an HTTP error.
     */
    suspend fun timestamp(call: ApplicationCall) {
        val requestType = runCatching { call.request.contentType() }.getOrNull()
        if (requestType == null || !requestType.match(queryType)) {
            call.respond(
                HttpStatusCode.UnsupportedMediaType,
                mapOf("error" to "Expected Content-Type: $queryType"),
            )
            return
        }
        call.respondBytes(authority.respond(call.receive<ByteArray>()), replyType)
    }
}
