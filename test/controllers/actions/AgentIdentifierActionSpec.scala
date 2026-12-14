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

package controllers.actions

import org.mockito.ArgumentMatchers.{any, eq as eqTo}
import org.mockito.Mockito.when
import play.api.mvc.BodyParsers
import play.api.mvc.Results.Ok
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import uk.gov.hmrc.auth.core.*
import uk.gov.hmrc.auth.core.retrieve.Credentials
import uk.gov.hmrc.auth.core.retrieve.v2.Retrievals.credentials
import uk.gov.hmrc.disaaccountfrontend.controllers.actions.AgentIdentifierAction
import uk.gov.hmrc.disaaccountfrontend.controllers.routes
import uk.gov.hmrc.http.SessionKeys
import utils.BaseUnitSpec

import scala.concurrent.Future

class AgentIdentifierActionSpec extends BaseUnitSpec {

  private val agentPredicate = AffinityGroup.Agent and Enrolment(testAgentEnrolmentKey)
  private val request        = FakeRequest().withSession(SessionKeys.sessionId -> testSessionId)

  private def action = new AgentIdentifierAction(mockAuthConnector, mockAppConfig, inject[BodyParsers.Default])

  private def stubAuth(result: Future[Option[Credentials]]): Unit = {
    when(mockAppConfig.agentEnrolmentKey).thenReturn(testAgentEnrolmentKey)
    when(mockAuthConnector.authorise(eqTo(agentPredicate), eqTo(credentials))(any(), any())).thenReturn(result)
  }

  "AgentIdentifierAction" should {

    "require the agent enrolment and pass the authenticated identity to the action" in {
      stubAuth(Future.successful(Some(testCredentials)))

      val result =
        action.invokeBlock(request, agent => Future.successful(Ok(s"${agent.sessionId}:${agent.credentialId}")))

      status(result)          shouldBe OK
      contentAsString(result) shouldBe s"$testSessionId:$testCredentialId"
    }

    "send a signed-in non-agent to Manage ISAs" in {
      stubAuth(Future.failed(UnsupportedAffinityGroup()))

      val result = action.invokeBlock(request, _ => fail("The agent action was invoked"))

      redirectLocation(result) shouldBe Some(routes.ManageIsasController.onPageLoad().url)
    }

    "send a request without a session id to sign-in even if Auth returns credentials" in {
      stubAuth(Future.successful(Some(testCredentials)))

      val result = action.invokeBlock(FakeRequest(), _ => fail("The agent action was invoked"))

      redirectLocation(result).value should startWith(s"$authLoginStubSignInEndpoint?continue=")
    }

    "send an expired session to sign-in" in {
      stubAuth(Future.failed(SessionRecordNotFound()))

      val result = action.invokeBlock(request, _ => fail("The agent action was invoked"))

      redirectLocation(result).value should startWith(s"$authLoginStubSignInEndpoint?continue=")
    }

    "send an agent to sign-in when their session expires during the protected action" in {
      stubAuth(Future.successful(Some(testCredentials)))

      val result = action.invokeBlock(request, _ => Future.failed(SessionRecordNotFound()))

      redirectLocation(result).value should startWith(s"$authLoginStubSignInEndpoint?continue=")
    }

    "send an agent without credentials or the required enrolment to unauthorised" in
      Seq(Future.successful(None), Future.failed(InsufficientEnrolments())).foreach { response =>
        stubAuth(response)

        val result = action.invokeBlock(request, _ => fail("The agent action was invoked"))

        redirectLocation(result) shouldBe Some(routes.UnauthorisedController.onPageLoad().url)
      }
  }
}
