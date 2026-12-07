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

import controllers.actions.FakeAccountMaintenanceGuardAction
import org.jsoup.Jsoup
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.*
import play.api.test.Helpers.*
import play.api.test.*
import uk.gov.hmrc.disaaccountfrontend.models.AnswerUpdate.Assign
import uk.gov.hmrc.disaaccountfrontend.models.articles.FcaArticles
import uk.gov.hmrc.disaaccountfrontend.models.articles.FcaArticles.{FcaArticle14, FcaArticle64}
import uk.gov.hmrc.disaaccountfrontend.models.*
import utils.BaseUnitSpec

import scala.concurrent.Future

class FcaArticlesControllerSpec extends BaseUnitSpec {
  private def checkboxIsChecked(html: String, product: String): Boolean =
    Jsoup.parse(html).select(s"input.govuk-checkboxes__input[value=$product]").hasAttr("checked")

  private val enrolledEffectiveAnswers = Answers(
    fcaArticles = Some(testFcaArticlesCheckedBoxes)
  )

  "FcaArticlesController.onPageLoad" should {

    "redirect to manage ISAs when an ISA product change is under review" in {
      val application = applicationBuilder(
        accountMaintenanceGuard = new FakeAccountMaintenanceGuardAction(blocked = true)
      ).build()

      running(application) {
        val result = route(application, FakeRequest(GET, fcaArticlesEndpoint)).value

        status(result)                 shouldBe SEE_OTHER
        redirectLocation(result).value shouldBe manageIsasEndpoint
      }
    }

    "render an empty page when Financial Articles were newly added in the session" in {
      val answers     = UserAnswers(
        testSessionId
      )
      val application = applicationBuilder(sessionAnswers = Some(answers)).build()

      running(application) {
        val result = route(application, FakeRequest(GET, fcaArticlesEndpoint)).value
        val html   = contentAsString(result)

        status(result) shouldBe OK
        FcaArticles.values.foreach { product =>
          checkboxIsChecked(html, product.toString) shouldBe false
        }
      }
    }

    "render and prefill the page from effective answers when Fca Articles are already offered" in {
      val application = applicationBuilder(
        effectiveAnswers = enrolledEffectiveAnswers
      ).build()

      running(application) {
        val result = route(application, FakeRequest(GET, fcaArticlesEndpoint)).value
        val html   = contentAsString(result)

        status(result)                                 shouldBe OK
        html                                             should include("FCA Articles that apply to your organisation")
        checkboxIsChecked(html, FcaArticle14.toString) shouldBe true
        checkboxIsChecked(html, FcaArticle64.toString) shouldBe true
      }
    }
  }
  "FcaArticlesController.onSubmit" should {

    "redirect to manage ISAs when an ISA product change is under review" in {
      val application = applicationBuilder(
        accountMaintenanceGuard = new FakeAccountMaintenanceGuardAction(blocked = true)
      ).build()

      running(application) {
        val request = FakeRequest(POST, fcaArticlesEndpoint).withHeaders("Csrf-Token" -> "nocheck")
        val result  = route(application, request).value

        status(result)                 shouldBe SEE_OTHER
        redirectLocation(result).value shouldBe manageIsasEndpoint
      }
    }

    "return Bad Request with the exact inline error when no product is selected" in {
      val application = applicationBuilder().build()

      running(application) {
        val request = FakeRequest(POST, fcaArticlesEndpoint).withHeaders("Csrf-Token" -> "nocheck")
        val result  = route(application, request).value
        val html    = contentAsString(result)
        val doc     = Jsoup.parse(html)

        status(result)                                    shouldBe BAD_REQUEST
        doc.select(".govuk-error-message").text()           should include(
          "Select which of the Articles apply to your organisation"
        )
        doc.select(".govuk-error-summary a").attr("href") shouldBe "#value_0"
        doc.title()                                         should startWith("Error:")
        verify(mockUserAnswersRepository, never).set(any())
      }

    }

    "save the selected FCA articles, preserve existing updates and redirect to change of circumstances" in {
      val existingUpdates = SessionUpdates(organisationTelephoneNumber = Assign(testOrgTelephoneNumber))
      when(mockUserAnswersRepository.set(any())).thenReturn(Future.successful(true))
      val application     = applicationBuilder(
        sessionAnswers = Some(UserAnswers(testSessionId, existingUpdates))
      ).build()

      running(application) {
        val request = FakeRequest(POST, fcaArticlesEndpoint)
          .withFormUrlEncodedBody("value[0]" -> FcaArticle14.toString, "value[1]" -> FcaArticle64.toString)
          .withHeaders("Csrf-Token" -> "nocheck")
        val result  = route(application, request).value

        status(result)                 shouldBe SEE_OTHER
        redirectLocation(result).value shouldBe changeOfCircumstancesEndpoint

        val captor = ArgumentCaptor.forClass(classOf[UserAnswers])
        verify(mockUserAnswersRepository).set(captor.capture())

        val savedAnswers  = captor.getValue
        val savedArticles = savedAnswers.updates.fcaArticles.getEffectiveAnswer(None).value
        savedAnswers.id                                  shouldBe testSessionId
        savedArticles                                      should contain theSameElementsAs testFcaArticlesCheckedBoxes
        savedAnswers.updates.organisationTelephoneNumber shouldBe existingUpdates.organisationTelephoneNumber
      }
    }
  }
}
