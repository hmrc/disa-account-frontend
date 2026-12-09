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
import play.api.libs.json.*
import play.api.test.Helpers.await
import uk.gov.hmrc.disaaccountfrontend.models.reportingwindow.ReportingWindowStatus
import uk.gov.hmrc.disaaccountfrontend.utils.BaseIntegrationSpec
import uk.gov.hmrc.disaaccountfrontend.utils.WiremockHelper.stubGet
import uk.gov.hmrc.http.JsValidationException

import java.time.Instant

class ReportingWindowConnectorISpec extends BaseIntegrationSpec {

  private lazy val internalAuthToken = "test-internal-auth-token"

  override def config: Map[String, Any] = super.config + ("internal-auth.token" -> internalAuthToken)

  private val connector    = inject[ReportingWindowConnector]
  private val statusUrl    = s"/disa-returns-submission/monthly/$testZref/reporting-status"
  private val responseBody = Json.obj(
    "reportingWindowOpen"   -> true,
    "reportingWindowStart"  -> "2026-07-06T00:00:00Z",
    "reportingWindowEnd"    -> "2026-07-19T23:59:59Z",
    "resolvedAt"            -> "2026-07-08T09:00:00Z",
    "taxYear"               -> "2026-27",
    "month"                 -> 3,
    "obligationClosed"      -> false,
    "monthlyReturnDeclared" -> false
  )

  "ReportingWindowConnector.getReportingWindowStatus" should {

    "send the internal auth token and read the reporting window timestamps" in {
      stubGet(statusUrl, OK, responseBody.toString)

      await(connector.getReportingWindowStatus(testZref)) shouldBe ReportingWindowStatus(
        reportingWindowOpen = true,
        reportingWindowStart = Instant.parse("2026-07-06T00:00:00Z"),
        reportingWindowEnd = Instant.parse("2026-07-19T23:59:59Z"),
        resolvedAt = Instant.parse("2026-07-08T09:00:00Z")
      )
      verify(getRequestedFor(urlEqualTo(statusUrl)).withHeader("Authorization", equalTo(internalAuthToken)))
    }

    Seq(
      (JsString("2026-07-19"), "invalid instant"),
      (JsNumber(123), "instant must be a string")
    ).foreach { case (invalidValue, expectedError) =>
      s"fail to read the response when the reporting window end is $invalidValue" in {
        val invalidResponse = responseBody ++ Json.obj("reportingWindowEnd" -> invalidValue)
        stubGet(statusUrl, OK, invalidResponse.toString)

        val error = intercept[JsValidationException] {
          await(connector.getReportingWindowStatus(testZref))
        }

        error.getMessage should include(expectedError)
      }
    }
  }
}
