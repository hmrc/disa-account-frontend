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

package controllers

import org.jsoup.Jsoup
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import utils.BaseUnitSpec

class UnauthorisedControllerSpec extends BaseUnitSpec {

  "UnauthorisedController.onPageLoad" should {

    "render the page explaining which organisation can access the service" in {
      val application = applicationBuilder().build()

      running(application) {
        val result = route(application, FakeRequest(GET, s"$accountFrontendRoutePrefix/unauthorised")).value
        val doc    = Jsoup.parse(contentAsString(result))

        status(result)          shouldBe OK
        doc.title()             shouldBe "You cannot access this service - Manage ISAs - GOV.UK"
        doc.select("h1").text() shouldBe "You cannot access this service"
        doc.select("main").text() should include(
          "You need to be signed in with an organisation that is enrolled to manage ISAs to use this service."
        )
      }
    }
  }
}
