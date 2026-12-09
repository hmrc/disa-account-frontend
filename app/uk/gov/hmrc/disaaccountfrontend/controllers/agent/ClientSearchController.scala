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

import play.api.i18n.I18nSupport
import play.api.mvc.{Action, AnyContent, MessagesControllerComponents}
import uk.gov.hmrc.disaaccountfrontend.connectors.{AgentClientSearchConnector, AgentClientSearchResult, AgentPreferencesConnector}
import uk.gov.hmrc.disaaccountfrontend.controllers.actions.AgentIdentifierAction
import uk.gov.hmrc.disaaccountfrontend.forms.ClientZReferenceFormProvider
import uk.gov.hmrc.disaaccountfrontend.repositories.UserAnswersRepository
import uk.gov.hmrc.disaaccountfrontend.validators.ZReferenceValidator
import uk.gov.hmrc.disaaccountfrontend.views.html.agent.ClientSearchView
import uk.gov.hmrc.http.HeaderCarrier
import uk.gov.hmrc.play.bootstrap.frontend.controller.FrontendBaseController
import uk.gov.hmrc.play.http.HeaderCarrierConverter

import javax.inject.Inject
import scala.concurrent.{ExecutionContext, Future}

class ClientSearchController @Inject() (
  identify: AgentIdentifierAction,
  clientSearch: AgentClientSearchConnector,
  preferences: AgentPreferencesConnector,
  userAnswersRepository: UserAnswersRepository,
  formProvider: ClientZReferenceFormProvider,
  validator: ZReferenceValidator,
  notAuthorised: ClientNotAuthorisedController,
  notEnrolled: ClientNotEnrolledController,
  val controllerComponents: MessagesControllerComponents,
  view: ClientSearchView
)(implicit ec: ExecutionContext)
    extends FrontendBaseController
    with I18nSupport {

  private val form = formProvider()

  def onPageLoad(): Action[AnyContent] = identify.async { implicit request =>
    implicit val hc: HeaderCarrier = HeaderCarrierConverter.fromRequestAndSession(request, request.session)
    userAnswersRepository.getPendingClientZReference(request.sessionId).flatMap { pending =>
      pending
        .filter(validator.isValid)
        .fold(preferences.get().map(_.filter(validator.isValid)))(value => Future.successful(Some(value)))
        .map(reference => Ok(view(reference.fold(form)(form.fill))))
    }
  }

  def onSubmit(): Action[AnyContent] = identify.async { implicit request =>
    implicit val hc: HeaderCarrier = HeaderCarrierConverter.fromRequestAndSession(request, request.session)

    form
      .bindFromRequest()
      .fold(
        errors => Future.successful(BadRequest(view(errors))),
        zReference =>
          userAnswersRepository.getPendingClientZReference(request.sessionId).flatMap { pending =>
            def clearPending(): Future[Unit] =
              pending
                .fold(Future.successful(()))(userAnswersRepository.clearPendingClientZReference(request.sessionId, _))

            clientSearch.search(zReference).flatMap {
              case AgentClientSearchResult.Matched(_)                 =>
                userAnswersRepository
                  .setPendingClientZReference(request.sessionId, zReference)
                  .map(_ => Redirect(routes.ConfirmClientController.onPageLoad()))
              case AgentClientSearchResult.NotAuthorised(companyName) =>
                clearPending().map(_ => notAuthorised.render(companyName))
              case AgentClientSearchResult.NotEnrolled                =>
                clearPending().map(_ => notEnrolled.render())
            }
          }
      )
  }
}
