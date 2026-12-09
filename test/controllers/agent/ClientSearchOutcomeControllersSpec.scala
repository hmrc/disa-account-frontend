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

package uk.gov.hmrc.disaaccountfrontend.controllers.agent

import org.jsoup.Jsoup
import play.api.mvc.RequestHeader
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import uk.gov.hmrc.disaaccountfrontend.config.AppConfig
import utils.BaseUnitSpec

import scala.concurrent.Future

class ClientSearchOutcomeControllersSpec extends BaseUnitSpec {

  private implicit val request: RequestHeader = FakeRequest()

  "ClientNotAuthorisedController" should {

    "show the company name when available and link back to search and the Agent Services Account" in {
      val application = applicationBuilder().build()

      running(application) {
        val controller = application.injector.instanceOf[ClientNotAuthorisedController]
        val result     = Future.successful(controller.render(Some(testCompanyName)))
        val page       = Jsoup.parse(contentAsString(result))
        val accountUrl = application.injector.instanceOf[AppConfig].agentServicesAccountUrl

        status(result)                                          shouldBe OK
        page.select("h1").text()                                shouldBe notAuthorisedHeading
        page.text()                                               should include(testCompanyName)
        page.select(s"a[href='$clientSearchEndpoint']").isEmpty shouldBe false
        page.select(s"a[href='$accountUrl']").text()            shouldBe returnToAccountText
      }
    }

    "show generic copy when no company name is available" in {
      val application = applicationBuilder().build()

      running(application) {
        val result = Future.successful(application.injector.instanceOf[ClientNotAuthorisedController].render(None))

        status(result)                            shouldBe OK
        Jsoup.parse(contentAsString(result)).text() should include("You have not been authorised by the organisation")
      }
    }
  }

  "ClientNotEnrolledController" should {

    "show the not-enrolled outcome with links back to search and the Agent Services Account" in {
      val application = applicationBuilder().build()

      running(application) {
        val result     = Future.successful(application.injector.instanceOf[ClientNotEnrolledController].render())
        val page       = Jsoup.parse(contentAsString(result))
        val accountUrl = application.injector.instanceOf[AppConfig].agentServicesAccountUrl

        status(result)                                          shouldBe OK
        page.select("h1").text()                                shouldBe notEnrolledHeading
        page.select(s"a[href='$clientSearchEndpoint']").isEmpty shouldBe false
        page.select(s"a[href='$accountUrl']").text()            shouldBe returnToAccountText
      }
    }
  }
}
