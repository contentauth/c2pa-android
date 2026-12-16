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

package org.contentauth.c2pa.signingserver.services

import org.bouncycastle.asn1.ASN1ObjectIdentifier
import org.bouncycastle.asn1.cmp.PKIFailureInfo
import org.bouncycastle.asn1.cmp.PKIStatus
import org.bouncycastle.asn1.nist.NISTObjectIdentifiers
import org.bouncycastle.asn1.x509.AlgorithmIdentifier
import org.bouncycastle.cert.jcajce.JcaCertStore
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoGeneratorBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder
import org.bouncycastle.tsp.TSPAlgorithms
import org.bouncycastle.tsp.TimeStampRequest
import org.bouncycastle.tsp.TimeStampResponseGenerator
import org.bouncycastle.tsp.TimeStampTokenGenerator
import java.math.BigInteger
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Security
import java.security.cert.X509Certificate
import java.util.Date

/**
 * The key and certificates a [TimeStampAuthority] signs tokens with.
 *
 * @property certificate The TSA's own certificate, carrying the critical `id-kp-timeStamping` EKU.
 * @property privateKey The private key matching [certificate].
 * @property chain The certificates to include in a token when the request asks for them,
 *   leaf first: TSA, intermediate, root.
 */
data class TimeStampingCredential(
    val certificate: X509Certificate,
    val privateKey: PrivateKey,
    val chain: List<X509Certificate>,
)

/**
 * A test-only RFC 3161 time-stamp authority.
 *
 * Answers a DER `TimeStampReq` with a DER `TimeStampResp`: a granted token for a well-formed
 * request with an accepted message imprint, and a rejection otherwise. The certificate it signs
 * with is issued by the signing server's test CA, so tokens are not trusted by any trust list.
 */
class TimeStampAuthority(private val credential: TimeStampingCredential) {

    companion object {
        /** Placeholder policy for test tokens. */
        val TEST_POLICY: ASN1ObjectIdentifier = ASN1ObjectIdentifier("1.2.3.4.1")

        private val ACCEPTED_ALGORITHMS = setOf(TSPAlgorithms.SHA256, TSPAlgorithms.SHA384, TSPAlgorithms.SHA512)
    }

    private val random = SecureRandom()

    init {
        // The generators below name the "BC" provider; register it here rather than relying on
        // another class having done so first.
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(BouncyCastleProvider())
        }
    }

    /**
     * Returns the DER `TimeStampResp` for [requestDer]. Never throws for bad input: a request that
     * cannot be parsed, that names an imprint algorithm other than SHA-256, SHA-384 or SHA-512, or
     * that asks for a policy other than [TEST_POLICY], gets a rejection.
     */
    fun respond(requestDer: ByteArray): ByteArray {
        // The generators keep per-token state, so each request gets its own.
        val signerInfo = JcaSimpleSignerInfoGeneratorBuilder()
            .setProvider("BC")
            .build("SHA256withECDSA", credential.privateKey, credential.certificate)
        val sha256 = JcaDigestCalculatorProviderBuilder()
            .setProvider("BC")
            .build()
            .get(AlgorithmIdentifier(NISTObjectIdentifiers.id_sha256))
        val tokenGenerator = TimeStampTokenGenerator(signerInfo, sha256, TEST_POLICY).apply {
            addCertificates(JcaCertStore(credential.chain))
        }

        // Accepting only the test policy rejects a request that asks for any other one, instead
        // of issuing a token under a policy this TSA does not operate.
        val responseGenerator = TimeStampResponseGenerator(tokenGenerator, ACCEPTED_ALGORITHMS, setOf(TEST_POLICY))

        val request = try {
            TimeStampRequest(requestDer)
        } catch (e: Exception) {
            return responseGenerator.generateFailResponse(
                PKIStatus.REJECTION,
                PKIFailureInfo.badDataFormat,
                "Request is not a DER TimeStampReq",
            ).encoded
        }

        // generate() turns a request it does not accept into a rejection rather than throwing.
        return responseGenerator.generate(request, BigInteger(64, random), Date()).encoded
    }
}
