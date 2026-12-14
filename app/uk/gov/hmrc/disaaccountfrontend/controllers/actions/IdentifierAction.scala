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

package uk.gov.hmrc.disaaccountfrontend.controllers.actions

import play.api.Logging
import play.api.mvc.Results.Redirect
import play.api.mvc.*
import uk.gov.hmrc.auth.core.*
import uk.gov.hmrc.auth.core.AffinityGroup.Organisation
import uk.gov.hmrc.auth.core.retrieve.v2.Retrievals.*
import uk.gov.hmrc.auth.core.retrieve.~
import uk.gov.hmrc.disaaccountfrontend.config.AppConfig
import uk.gov.hmrc.disaaccountfrontend.connectors.AgentPreferencesConnector
import uk.gov.hmrc.disaaccountfrontend.controllers.routes
import uk.gov.hmrc.disaaccountfrontend.controllers.agent.routes as agentRoutes
import uk.gov.hmrc.disaaccountfrontend.models.requests.IdentifierRequest
import uk.gov.hmrc.disaaccountfrontend.validators.ZReferenceValidator
import uk.gov.hmrc.http.HeaderCarrier
import uk.gov.hmrc.play.http.HeaderCarrierConverter

import javax.inject.Inject
import scala.concurrent.{ExecutionContext, Future}

trait IdentifierAction
    extends ActionBuilder[IdentifierRequest, AnyContent]
    with ActionFunction[Request, IdentifierRequest] {
  // Agents need a delegated confirmed client for the portal
  def forPortal: ActionBuilder[IdentifierRequest, AnyContent]

  // Sign-out and keep-alive need the authenticated session even before a client is selected
  def forSession: ActionBuilder[SessionRequest, AnyContent]
}

case class SessionRequest[A](request: Request[A], sessionId: String) extends WrappedRequest[A](request)

class AuthenticatedIdentifierAction @Inject() (
  override val authConnector: AuthConnector,
  config: AppConfig,
  val parser: BodyParsers.Default,
  identifyAgent: AgentIdentifierAction,
  preferences: AgentPreferencesConnector,
  validator: ZReferenceValidator
)(implicit val executionContext: ExecutionContext)
    extends IdentifierAction
    with AuthorisedFunctions
    with Logging {

  private val enrolmentKey  = config.manageIsaEnrolmentKey
  private val identifierKey = config.zrefIdentifierKey

  override val forPortal: ActionBuilder[IdentifierRequest, AnyContent] =
    new ActionBuilder[IdentifierRequest, AnyContent] {
      override def parser: BodyParser[AnyContent]               = AuthenticatedIdentifierAction.this.parser
      override protected def executionContext: ExecutionContext = AuthenticatedIdentifierAction.this.executionContext

      override def invokeBlock[A](request: Request[A], block: IdentifierRequest[A] => Future[Result]): Future[Result] =
        identifyAgent.withIdentity(request)(
          agent => withDelegatedClient(agent)(block),
          identifyOrganisation(request, block)(unauthorised)
        )
    }

  override val forSession: ActionBuilder[SessionRequest, AnyContent] = new ActionBuilder[SessionRequest, AnyContent] {
    override def parser: BodyParser[AnyContent]               = AuthenticatedIdentifierAction.this.parser
    override protected def executionContext: ExecutionContext = AuthenticatedIdentifierAction.this.executionContext

    override def invokeBlock[A](request: Request[A], block: SessionRequest[A] => Future[Result]): Future[Result] =
      identifyAgent.withIdentity(request)(
        agent => block(SessionRequest(request, agent.sessionId)),
        identifyOrganisation(request, org => block(SessionRequest(request, org.sessionId)))(unauthorised)
      )
  }

  override def invokeBlock[A](request: Request[A], block: IdentifierRequest[A] => Future[Result]): Future[Result] =
    identifyOrganisation(request, block) {
      identifyAgent.withIdentity(request)(
        agent => withDelegatedClient(agent)(_ => Future.successful(Redirect(routes.ManageIsasController.onPageLoad()))),
        unauthorised
      )
    }

  private def withDelegatedClient[A](agent: AgentRequest[A])(
    block: IdentifierRequest[A] => Future[Result]
  ): Future[Result] = {
    implicit val hc: HeaderCarrier = HeaderCarrierConverter.fromRequestAndSession(agent, agent.session)
    preferences.get().map(_.filter(validator.isValid)).flatMap {
      case Some(zReference) =>
        block(IdentifierRequest(agent.request, zReference, agent.credentialId, agent.sessionId, isAgent = true))
      case None             => Future.successful(Redirect(agentRoutes.ClientSearchController.onPageLoad()))
    }
  }

  private def unauthorised: Future[Result] = Future.successful(Redirect(routes.UnauthorisedController.onPageLoad()))

  private def identifyOrganisation[A](request: Request[A], block: IdentifierRequest[A] => Future[Result])(
    onOtherAffinity: => Future[Result]
  ): Future[Result] = {
    implicit val hc: HeaderCarrier = HeaderCarrierConverter.fromRequestAndSession(request, request.session)

    authorised(Organisation and Enrolment(enrolmentKey))
      .retrieve(authorisedEnrolments and credentials and email and affinityGroup) {
        case enrolments ~ credentials ~ email ~ Some(Organisation) =>
          val zref      = enrolments
            .getEnrolment(enrolmentKey)
            .flatMap(_.getIdentifier(identifierKey))
            .map(_.value)
            .filter(validator.isValid)
          val sessionId = hc.sessionId.map(_.value)

          (zref, credentials, sessionId) match {
            case (Some(zref), Some(creds), Some(sessionId)) =>
              block(IdentifierRequest(request, zref, creds.providerId, sessionId, email))
            case (None, _, _)                               =>
              logger.warn(
                s"[AuthenticatedIdentifierAction][invokeBlock] User with enrolment [$enrolmentKey] had a missing or invalid [$identifierKey]"
              )
              Future.successful(Redirect(routes.UnauthorisedController.onPageLoad()))
            case (_, None, _)                               =>
              logger.warn(
                "[AuthenticatedIdentifierAction][invokeBlock] User with DISA enrolment was missing credentials"
              )
              Future.successful(Redirect(routes.UnauthorisedController.onPageLoad()))
            case (_, _, None)                               =>
              logger.warn("[AuthenticatedIdentifierAction][invokeBlock] Request was missing a session ID")
              Future.successful(Redirect(config.loginUrl, Map("continue" -> Seq(config.loginContinueUrl))))
          }
        case _                                                     =>
          logger.warn("[AuthenticatedIdentifierAction][invokeBlock] User does not have Organisation affinity")
          Future.successful(Redirect(routes.UnauthorisedController.onPageLoad()))
      } recoverWith {
      case _: UnsupportedAffinityGroup => onOtherAffinity
      case _: NoActiveSession          =>
        Future.successful(Redirect(config.loginUrl, Map("continue" -> Seq(config.loginContinueUrl))))
      case _: AuthorisationException   => unauthorised
    }
  }
}
