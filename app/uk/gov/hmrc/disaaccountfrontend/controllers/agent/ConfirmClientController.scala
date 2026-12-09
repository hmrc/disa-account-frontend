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

import play.api.Logging
import play.api.i18n.I18nSupport
import play.api.mvc.{Action, AnyContent, MessagesControllerComponents}
import uk.gov.hmrc.auth.core.NoActiveSession
import uk.gov.hmrc.disaaccountfrontend.config.ErrorHandler
import uk.gov.hmrc.disaaccountfrontend.connectors.{AgentClientSearchConnector, AgentClientSearchResult, AgentPreferencesConnector}
import uk.gov.hmrc.disaaccountfrontend.controllers.actions.AgentIdentifierAction
import uk.gov.hmrc.disaaccountfrontend.controllers.routes.ManageIsasController
import uk.gov.hmrc.disaaccountfrontend.repositories.UserAnswersRepository
import uk.gov.hmrc.disaaccountfrontend.validators.ZReferenceValidator
import uk.gov.hmrc.disaaccountfrontend.views.html.agent.ConfirmClientView
import uk.gov.hmrc.http.HeaderCarrier
import uk.gov.hmrc.play.bootstrap.frontend.controller.FrontendBaseController
import uk.gov.hmrc.play.http.HeaderCarrierConverter

import javax.inject.Inject
import scala.concurrent.{ExecutionContext, Future}
import scala.util.control.NonFatal

class ConfirmClientController @Inject() (
  identify: AgentIdentifierAction,
  clientSearch: AgentClientSearchConnector,
  preferences: AgentPreferencesConnector,
  userAnswersRepository: UserAnswersRepository,
  errorHandler: ErrorHandler,
  validator: ZReferenceValidator,
  notAuthorised: ClientNotAuthorisedController,
  notEnrolled: ClientNotEnrolledController,
  val controllerComponents: MessagesControllerComponents,
  view: ConfirmClientView
)(implicit ec: ExecutionContext)
    extends FrontendBaseController
    with I18nSupport
    with Logging {

  def onPageLoad(): Action[AnyContent] = identify.async { implicit request =>
    implicit val hc: HeaderCarrier = HeaderCarrierConverter.fromRequestAndSession(request, request.session)

    userAnswersRepository.getPendingClientZReference(request.sessionId).map(_.filter(validator.isValid)).flatMap {
      case Some(zReference) =>
        clientSearch.search(zReference).flatMap {
          case AgentClientSearchResult.Matched(name)              =>
            Future.successful(Ok(view(zReference, name)))
          case AgentClientSearchResult.NotAuthorised(companyName) =>
            userAnswersRepository
              .clearPendingClientZReference(request.sessionId, zReference)
              .map(_ => notAuthorised.render(companyName))
          case AgentClientSearchResult.NotEnrolled                =>
            userAnswersRepository
              .clearPendingClientZReference(request.sessionId, zReference)
              .map(_ => notEnrolled.render())
        }
      case None             => Future.successful(Redirect(routes.ClientSearchController.onPageLoad()))
    }
  }

  def onSubmit(): Action[AnyContent] = identify.async { implicit request =>
    implicit val hc: HeaderCarrier = HeaderCarrierConverter.fromRequestAndSession(request, request.session)
    val submittedReference         = request.body.asFormUrlEncoded
      .flatMap(_.get("zReference"))
      .flatMap(_.headOption)
      .flatMap(validator.normalise)

    userAnswersRepository.getPendingClientZReference(request.sessionId).flatMap {
      case Some(zReference) if submittedReference.contains(zReference) =>
        preferences
          .set(zReference)
          .flatMap {
            case true  =>
              userAnswersRepository
                .clearPendingClientZReference(request.sessionId, zReference)
                .map(_ => Redirect(ManageIsasController.onPageLoad()))
            case false =>
              userAnswersRepository
                .clearPendingClientZReference(request.sessionId, zReference)
                .flatMap(_ => clientSearch.search(zReference))
                .map {
                  case AgentClientSearchResult.NotAuthorised(companyName) => notAuthorised.render(companyName)
                  case AgentClientSearchResult.NotEnrolled                => notEnrolled.render()
                  case AgentClientSearchResult.Matched(_)                 => notAuthorised.render(None)
                }
          }
          .recoverWith {
            case expired: NoActiveSession => Future.failed(expired)
            case NonFatal(error)          =>
              logger.error("Failed to save the agent's selected client", error)
              errorHandler.internalServerError
          }
      case _                                                           => Future.successful(Redirect(routes.ClientSearchController.onPageLoad()))
    }
  }
}
