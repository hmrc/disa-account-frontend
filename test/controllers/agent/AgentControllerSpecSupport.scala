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

import org.mockito.Mockito.reset
import play.api.inject.bind
import play.api.mvc.{BodyParsers, Request, Result}
import play.api.test.FakeRequest
import uk.gov.hmrc.disaaccountfrontend.connectors.{AgentClientSearchConnector, AgentPreferencesConnector}
import uk.gov.hmrc.disaaccountfrontend.controllers.actions.{AgentIdentifierAction, AgentRequest}
import utils.BaseUnitSpec

import scala.concurrent.Future

private[agent] abstract class AgentControllerSpecSupport extends BaseUnitSpec {

  protected val clientSearchConnector: AgentClientSearchConnector = mock[AgentClientSearchConnector]
  protected val preferencesConnector: AgentPreferencesConnector   = mock[AgentPreferencesConnector]

  override def beforeEach(): Unit = {
    super.beforeEach()
    reset(clientSearchConnector, preferencesConnector)
  }

  protected def agentApplication = {
    val identify = new AgentIdentifierAction(mockAuthConnector, mockAppConfig, inject[BodyParsers.Default]) {
      override def invokeBlock[A](request: Request[A], block: AgentRequest[A] => Future[Result]): Future[Result] =
        block(AgentRequest(request, testSessionId, testCredentialId))
    }

    applicationBuilder()
      .overrides(
        bind[AgentIdentifierAction].toInstance(identify),
        bind[AgentClientSearchConnector].toInstance(clientSearchConnector),
        bind[AgentPreferencesConnector].toInstance(preferencesConnector)
      )
      .build()
  }

  protected def submit(path: String, reference: String) =
    FakeRequest("POST", path)
      .withHeaders("Csrf-Token" -> "nocheck")
      .withFormUrlEncodedBody("zReference" -> reference)
}
