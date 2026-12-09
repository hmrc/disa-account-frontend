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
import org.mockito.ArgumentMatchers.{any, eq as eqTo}
import org.mockito.Mockito.{inOrder as mockitoInOrder, never, verify, verifyNoInteractions, when}
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import uk.gov.hmrc.disaaccountfrontend.connectors.AgentClientSearchResult
import uk.gov.hmrc.disaaccountfrontend.controllers.routes.ManageIsasController

import scala.concurrent.Future

class ConfirmClientControllerSpec extends AgentControllerSpecSupport {

  private def stubPending(reference: Option[String]): Unit =
    when(mockUserAnswersRepository.getPendingClientZReference(testSessionId)).thenReturn(Future.successful(reference))

  "ConfirmClientController" should {

    "display the company name and pending reference below their labels after rechecking the match" in {
      stubPending(Some(canonicalClientZReference))
      when(clientSearchConnector.search(eqTo(canonicalClientZReference))(any()))
        .thenReturn(Future.successful(AgentClientSearchResult.Matched(testCompanyName)))

      val application = agentApplication
      running(application) {
        val result = route(application, FakeRequest(GET, confirmClientEndpoint)).value
        val page   = Jsoup.parse(contentAsString(result))

        status(result)                     shouldBe OK
        page.select("dl > dt").text()      shouldBe "Client’s organisation name Client’s Z-reference number"
        page.select("dl > dt + dd").text() shouldBe s"$testCompanyName $canonicalClientZReference"
        verifyNoInteractions(preferencesConnector)
      }
    }

    "redirect to search when the submitted reference differs from the pending reference" in {
      stubPending(Some(canonicalClientZReference))

      val application = agentApplication
      running(application) {
        val result = route(application, submit(confirmClientEndpoint, testZref)).value

        redirectLocation(result) shouldBe Some(clientSearchEndpoint)
        verifyNoInteractions(preferencesConnector)
        verify(mockUserAnswersRepository, never())
          .clearPendingClientZReference(testSessionId, canonicalClientZReference)
      }
    }

    "save the canonical preference before clearing the pending reference and opening Manage ISAs" in {
      stubPending(Some(canonicalClientZReference))
      when(preferencesConnector.set(eqTo(canonicalClientZReference))(any())).thenReturn(Future.successful(true))
      when(mockUserAnswersRepository.clearPendingClientZReference(testSessionId, canonicalClientZReference))
        .thenReturn(Future.successful(()))

      val application = agentApplication
      running(application) {
        val result = route(application, submit(confirmClientEndpoint, unnormalisedClientZReference)).value

        redirectLocation(result) shouldBe Some(ManageIsasController.onPageLoad().url)
        val order = mockitoInOrder(preferencesConnector, mockUserAnswersRepository)
        order.verify(preferencesConnector).set(eqTo(canonicalClientZReference))(any())
        order.verify(mockUserAnswersRepository).clearPendingClientZReference(testSessionId, canonicalClientZReference)
      }
    }

    "retain the pending reference when the preferences write fails" in {
      stubPending(Some(canonicalClientZReference))
      when(preferencesConnector.set(eqTo(canonicalClientZReference))(any()))
        .thenReturn(Future.failed(new IllegalStateException("Preferences unavailable")))

      val application = agentApplication
      running(application) {
        val result = route(application, submit(confirmClientEndpoint, canonicalClientZReference)).value

        status(result) shouldBe INTERNAL_SERVER_ERROR
        verify(mockUserAnswersRepository, never())
          .clearPendingClientZReference(testSessionId, canonicalClientZReference)
      }
    }
  }
}
