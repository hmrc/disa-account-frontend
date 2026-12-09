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
import org.mockito.Mockito.{verify, verifyNoInteractions, when}
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import uk.gov.hmrc.disaaccountfrontend.connectors.AgentClientSearchResult

import scala.concurrent.Future

class ClientSearchControllerSpec extends AgentControllerSpecSupport {

  "ClientSearchController" should {

    "prefill the pending reference without looking up saved preferences" in {
      when(mockUserAnswersRepository.getPendingClientZReference(testSessionId))
        .thenReturn(Future.successful(Some(testZref)))

      val application = agentApplication
      running(application) {
        val result = route(application, FakeRequest(GET, clientSearchEndpoint)).value

        status(result)                                                           shouldBe OK
        Jsoup.parse(contentAsString(result)).select("#zReference").attr("value") shouldBe testZref
        verifyNoInteractions(preferencesConnector)
      }
    }

    "prefill from saved preferences when there is no pending reference" in {
      when(mockUserAnswersRepository.getPendingClientZReference(testSessionId)).thenReturn(Future.successful(None))
      when(preferencesConnector.get()(any())).thenReturn(Future.successful(Some(testZref)))

      val application = agentApplication
      running(application) {
        val result = route(application, FakeRequest(GET, clientSearchEndpoint)).value

        status(result)                                                           shouldBe OK
        Jsoup.parse(contentAsString(result)).select("#zReference").attr("value") shouldBe testZref
      }
    }

    "reject invalid input before reading or writing journey data" in {
      val application = agentApplication
      running(application) {
        val result = route(application, submit(clientSearchEndpoint, invalidClientZReference)).value

        status(result) shouldBe BAD_REQUEST
        verifyNoInteractions(clientSearchConnector, mockUserAnswersRepository)
      }
    }

    "store the canonical matched reference before redirecting to confirmation" in {
      when(mockUserAnswersRepository.getPendingClientZReference(testSessionId)).thenReturn(Future.successful(None))
      when(clientSearchConnector.search(eqTo(canonicalClientZReference))(any()))
        .thenReturn(Future.successful(AgentClientSearchResult.Matched(testCompanyName)))
      when(mockUserAnswersRepository.setPendingClientZReference(testSessionId, canonicalClientZReference))
        .thenReturn(Future.successful(()))

      val application = agentApplication
      running(application) {
        val result = route(application, submit(clientSearchEndpoint, unnormalisedClientZReference)).value

        redirectLocation(result) shouldBe Some(confirmClientEndpoint)
        verify(mockUserAnswersRepository).setPendingClientZReference(testSessionId, canonicalClientZReference)
      }
    }
  }
}
