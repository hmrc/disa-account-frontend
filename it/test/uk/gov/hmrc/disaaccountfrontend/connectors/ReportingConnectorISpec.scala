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
import play.api.http.Status.*
import play.api.libs.json.*
import play.api.test.Helpers.await
import uk.gov.hmrc.disaaccountfrontend.models.reportingstatus.{MonthlyReconciliationReportCallback, MonthlyReconciliationReportCallbackStatus}
import uk.gov.hmrc.disaaccountfrontend.utils.BaseIntegrationSpec
import uk.gov.hmrc.disaaccountfrontend.utils.WiremockHelper.*
import uk.gov.hmrc.http.UpstreamErrorResponse

import java.time.Instant

class ReportingConnectorISpec extends BaseIntegrationSpec {

  override def config: Map[String, Any] = super.config ++ Map(
    "microservice.services.disa-reporting.host" -> wiremockHost,
    "microservice.services.disa-reporting.port" -> wiremockPort
  )

  private val connector = inject[ReportingConnector]
  private val callbackUrl = s"/monthly/$testZref/callbacks/reconciliation/latest"
  private val responseBody = Json.obj(
    "zReference" -> testZref,
    "taxYear" -> "2026-27",
    "month" -> 11,
    "status" -> Json.obj(
      "state" -> "CALLBACK_RECEIVED",
      "date" -> "2026-12-23T02:06:20.744Z"
    ),
    "expiresAt" -> "2027-01-19T23:59:59Z"
  )

  "ReportingConnector.getLatestMonthlyReportCallback" should {

    "read a monthly reconciliation callback from the exact unprefixed URL" in {
      stubGet(callbackUrl, OK, responseBody.toString)

      await(connector.getLatestMonthlyReportCallback(testZref)) shouldBe Some(
        MonthlyReconciliationReportCallback(
          zReference = testZref,
          taxYear = "2026-27",
          month = 11,
          status = MonthlyReconciliationReportCallbackStatus("CALLBACK_RECEIVED", Instant.parse("2026-12-23T02:06:20.744Z")),
          expiresAt = Instant.parse("2027-01-19T23:59:59Z")
        )
      )
      verify(getRequestedFor(urlEqualTo(callbackUrl)))
    }

    "return None when the callback is not found" in {
      stubGet(callbackUrl, NOT_FOUND, "")

      await(connector.getLatestMonthlyReportCallback(testZref)) shouldBe None
      verify(getRequestedFor(urlEqualTo(callbackUrl)))
    }

    "propagate non-404 upstream errors" in {
      stubGet(callbackUrl, INTERNAL_SERVER_ERROR, "")

      intercept[UpstreamErrorResponse] {
        await(connector.getLatestMonthlyReportCallback(testZref))
      }.statusCode shouldBe INTERNAL_SERVER_ERROR
      verify(getRequestedFor(urlEqualTo(callbackUrl)))
    }
  }
}
