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
import org.mockito.Mockito.{verifyNoInteractions, when}
import play.api.mvc.Results.Ok
import play.api.mvc.BodyParsers
import play.api.test.FakeRequest
import play.api.test.Helpers._
import uk.gov.hmrc.auth.core.*
import uk.gov.hmrc.auth.core.retrieve.v2.Retrievals.credentials
import uk.gov.hmrc.disaaccountfrontend.connectors.AgentPreferencesConnector
import uk.gov.hmrc.disaaccountfrontend.controllers.actions.{AgentIdentifierAction, AuthenticatedIdentifierAction}
import uk.gov.hmrc.disaaccountfrontend.controllers.agent.routes.ClientSearchController
import uk.gov.hmrc.disaaccountfrontend.controllers.routes.ManageIsasController
import uk.gov.hmrc.disaaccountfrontend.models.requests.IdentifierRequest
import uk.gov.hmrc.disaaccountfrontend.validators.RegexZReferenceValidator
import uk.gov.hmrc.http.SessionKeys
import utils.BaseUnitSpec

import scala.concurrent.Future

class IdentifierActionSpec extends BaseUnitSpec {

  val defaultBodyParser: BodyParsers.Default = inject[BodyParsers.Default]

  def action(authConnector: uk.gov.hmrc.auth.core.AuthConnector): AuthenticatedIdentifierAction =
    new AuthenticatedIdentifierAction(
      authConnector,
      mockAppConfig,
      defaultBodyParser,
      mock[AgentIdentifierAction],
      mock[AgentPreferencesConnector],
      new RegexZReferenceValidator
    )

  def sessionRequest: FakeRequest[play.api.mvc.AnyContentAsEmpty.type] =
    FakeRequest().withSession(SessionKeys.sessionId -> testSessionId)

  private def agentAction(preferences: AgentPreferencesConnector): AuthenticatedIdentifierAction = {
    when(mockAppConfig.agentEnrolmentKey).thenReturn(testAgentEnrolmentKey)
    val predicate = AffinityGroup.Agent and Enrolment(testAgentEnrolmentKey)
    when(mockAuthConnector.authorise(eqTo(predicate), eqTo(credentials))(any(), any()))
      .thenReturn(Future.successful(Some(testCredentials)))

    new AuthenticatedIdentifierAction(
      failingAuthConnector(UnsupportedAffinityGroup()),
      mockAppConfig,
      defaultBodyParser,
      new AgentIdentifierAction(mockAuthConnector, mockAppConfig, defaultBodyParser),
      preferences,
      new RegexZReferenceValidator
    )
  }

  "AuthenticatedIdentifierAction.forSession" should {
    "supply the agent session id without looking up a confirmed client" in {
      val preferences = mock[AgentPreferencesConnector]
      val result      = agentAction(preferences).forSession.invokeBlock(
        sessionRequest,
        request => Future.successful(Ok(request.sessionId))
      )

      contentAsString(result) shouldBe testSessionId
      verifyNoInteractions(preferences)
    }
  }

  "AuthenticatedIdentifierAction.forPortal" should {
    "supply the saved client reference and identify the request as an agent request" in {
      val preferences = mock[AgentPreferencesConnector]
      val reference   = canonicalClientZReference
      when(preferences.get()(any())).thenReturn(Future.successful(Some(reference)))

      val result = agentAction(preferences).forPortal.invokeBlock(
        sessionRequest,
        request => {
          request.zReference   shouldBe reference
          request.credentialId shouldBe testCredentialId
          request.sessionId    shouldBe testSessionId
          request.isAgent      shouldBe true
          Future.successful(Ok)
        }
      )

      status(result) shouldBe OK
    }

    "direct an agent to search when their saved client reference is missing or invalid" in {
      val preferences = mock[AgentPreferencesConnector]
      val identify    = agentAction(preferences)

      Seq(None, Some(invalidClientZReference)).foreach { reference =>
        when(preferences.get()(any())).thenReturn(Future.successful(reference))
        val result = identify.forPortal.invokeBlock(sessionRequest, _ => fail("The portal action was invoked"))

        redirectLocation(result) shouldBe Some(ClientSearchController.onPageLoad().url)
      }
    }

    "fall back to the organisation's own enrolment without looking up agent preferences" in {
      when(mockAppConfig.agentEnrolmentKey).thenReturn(testAgentEnrolmentKey)
      val preferences = mock[AgentPreferencesConnector]
      val identify    = new AuthenticatedIdentifierAction(
        successfulAuthConnector(),
        mockAppConfig,
        defaultBodyParser,
        new AgentIdentifierAction(failingAuthConnector(UnsupportedAffinityGroup()), mockAppConfig, defaultBodyParser),
        preferences,
        new RegexZReferenceValidator
      )

      val result = identify.forPortal.invokeBlock(
        sessionRequest,
        request => {
          request.zReference shouldBe testZref
          request.isAgent    shouldBe false
          Future.successful(Ok)
        }
      )

      status(result) shouldBe OK
      verifyNoInteractions(preferences)
    }
  }

  "AuthenticatedIdentifierAction" should {

    "send an agent with a saved client to Manage ISAs when they access organisation maintenance" in {
      val preferences = mock[AgentPreferencesConnector]
      when(preferences.get()(any())).thenReturn(Future.successful(Some(testZref)))

      val result = agentAction(preferences).invokeBlock(sessionRequest, _ => fail("The maintenance action was invoked"))

      redirectLocation(result) shouldBe Some(ManageIsasController.onPageLoad().url)
    }

    for {
      (affinityDescription, affinity)    <- Seq(
                                              "an Individual"                -> Some(AffinityGroup.Individual),
                                              "an Agent"                     -> Some(AffinityGroup.Agent),
                                              "a user with missing affinity" -> None
                                            )
      (enrolmentDescription, enrolments) <- Seq(
                                              "no enrolment"    -> Enrolments(Set.empty),
                                              "agent enrolment" -> Enrolments(Set(Enrolment(testAgentEnrolmentKey))),
                                              "DISA enrolment"  -> testEnrolments
                                            )
    }
      s"reject $affinityDescription with $enrolmentDescription" in {
        val result = action(
          successfulAuthConnector(
            enrolments = enrolments,
            affinityGroup = affinity
          )
        ).invokeBlock(sessionRequest, (_: IdentifierRequest[_]) => fail("Protected block was invoked"))

        status(result)           shouldBe SEE_OTHER
        redirectLocation(result) shouldBe Some(
          uk.gov.hmrc.disaaccountfrontend.controllers.routes.UnauthorisedController.onPageLoad().url
        )
      }

    "call the block with the zref, credential id, session id and email when authorised" in {
      val result = action(successfulAuthConnector()).invokeBlock(
        sessionRequest,
        (request: IdentifierRequest[_]) =>
          Future.successful(
            Ok(s"${request.zReference}-${request.credentialId}-${request.sessionId}-${request.email.value}")
          )
      )

      status(result)          shouldBe OK
      contentAsString(result) shouldBe s"$testZref-$testCredentialId-$testSessionId-$testSignatoryEmail"
    }

    "call the block when the email retrieval is empty" in {
      val result = action(successfulAuthConnector(email = None)).invokeBlock(
        sessionRequest,
        (request: IdentifierRequest[_]) => Future.successful(Ok(request.email.toString))
      )

      status(result)          shouldBe OK
      contentAsString(result) shouldBe "None"
    }

    "redirect to unauthorised when the enrolment has no ZREF identifier" in {
      val enrolmentWithoutZref =
        Enrolments(Set(Enrolment("HMRC-DISA-ORG", Seq.empty[EnrolmentIdentifier], "Activated")))

      val result = action(successfulAuthConnector(enrolments = enrolmentWithoutZref)).invokeBlock(
        sessionRequest,
        (_: IdentifierRequest[_]) => Future.successful(Ok("should not reach here"))
      )

      status(result)         shouldBe SEE_OTHER
      redirectLocation(result) should contain(
        uk.gov.hmrc.disaaccountfrontend.controllers.routes.UnauthorisedController.onPageLoad().url
      )
    }

    "redirect to unauthorised when credentials are missing" in {
      val result = action(successfulAuthConnector(credentials = None)).invokeBlock(
        sessionRequest,
        (_: IdentifierRequest[_]) => Future.successful(Ok("should not reach here"))
      )

      status(result)         shouldBe SEE_OTHER
      redirectLocation(result) should contain(
        uk.gov.hmrc.disaaccountfrontend.controllers.routes.UnauthorisedController.onPageLoad().url
      )
    }

    "redirect to sign-in when there is no session id" in {
      val result = action(successfulAuthConnector()).invokeBlock(
        FakeRequest(),
        (_: IdentifierRequest[_]) => Future.successful(Ok("should not reach here"))
      )

      status(result)             shouldBe SEE_OTHER
      redirectLocation(result).get should startWith(authLoginStubSignInEndpoint)
    }

    "redirect to sign-in when there is no active session" in {
      val result = action(failingAuthConnector(uk.gov.hmrc.auth.core.MissingBearerToken())).invokeBlock(
        sessionRequest,
        (_: IdentifierRequest[_]) => Future.successful(Ok("should not reach here"))
      )

      status(result)             shouldBe SEE_OTHER
      redirectLocation(result).get should startWith(authLoginStubSignInEndpoint)
    }

    "redirect to unauthorised when auth rejects the user's enrolments" in {
      val result = action(failingAuthConnector(InsufficientEnrolments())).invokeBlock(
        sessionRequest,
        (_: IdentifierRequest[_]) => Future.successful(Ok("should not reach here"))
      )

      status(result)         shouldBe SEE_OTHER
      redirectLocation(result) should contain(
        uk.gov.hmrc.disaaccountfrontend.controllers.routes.UnauthorisedController.onPageLoad().url
      )
    }
  }
}
