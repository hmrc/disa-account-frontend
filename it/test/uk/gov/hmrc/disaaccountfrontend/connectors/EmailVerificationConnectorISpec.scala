/*
 * Copyright 2026 HM Revenue & Customs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package uk.gov.hmrc.disaaccountfrontend.connectors

import com.github.tomakehurst.wiremock.client.WireMock.*
import play.api.http.Status.OK
import play.api.libs.json.Json
import play.api.test.Helpers.await
import uk.gov.hmrc.disaaccountfrontend.models.emailverification.VerifyEmailCodeResult.Verified
import uk.gov.hmrc.disaaccountfrontend.utils.BaseIntegrationSpec
import uk.gov.hmrc.disaaccountfrontend.utils.WiremockHelper.stubPost

class EmailVerificationConnectorISpec extends BaseIntegrationSpec {

  private val connector     = inject[EmailVerificationConnector]
  private val sendCodeUrl   = "/email-verification/v2/send-code"
  private val verifyCodeUrl = "/email-verification/v2/verify-code"

  "EmailVerificationConnector.sendCode" should {

    "send the email address in the request body" in {
      val expectedBody = Json.obj("email" -> testOrganisationEmailAddress)
      stubPost(sendCodeUrl, OK, """{"result":"sent"}""")

      await(connector.sendCode(testOrganisationEmailAddress))

      verify(postRequestedFor(urlEqualTo(sendCodeUrl)).withRequestBody(equalToJson(expectedBody.toString)))
    }
  }

  "EmailVerificationConnector.verifyCode" should {

    "send the email address and verification code in the request body" in {
      val verificationCode = "ABC123"
      val expectedBody     =
        Json.obj("email" -> testOrganisationEmailAddress, "verificationCode" -> verificationCode)
      stubPost(verifyCodeUrl, OK, """{"result":"verified"}""")

      await(connector.verifyCode(testOrganisationEmailAddress, verificationCode)) shouldBe Verified

      verify(postRequestedFor(urlEqualTo(verifyCodeUrl)).withRequestBody(equalToJson(expectedBody.toString)))
    }
  }
}
