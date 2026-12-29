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

package uk.gov.hmrc.disaaccountfrontend.controllers

import play.api.Logging
import play.api.i18n.{I18nSupport, MessagesApi}
import play.api.mvc.*
import uk.gov.hmrc.disaaccountfrontend.config.{AppConfig, ErrorHandler}
import uk.gov.hmrc.disaaccountfrontend.connectors.*
import uk.gov.hmrc.disaaccountfrontend.controllers.actions.IdentifierAction
import uk.gov.hmrc.disaaccountfrontend.models.ReconciliationReportViewModel
import uk.gov.hmrc.disaaccountfrontend.models.registration.RegistrationDetails
import uk.gov.hmrc.disaaccountfrontend.models.reportingstatus.ReportingStatus
import uk.gov.hmrc.disaaccountfrontend.models.requests.IdentifierRequest
import uk.gov.hmrc.disaaccountfrontend.services.ReportingPeriodService
import uk.gov.hmrc.disaaccountfrontend.views.html.ManageIsasView
import uk.gov.hmrc.http.HeaderCarrier
import uk.gov.hmrc.play.bootstrap.frontend.controller.FrontendBaseController
import uk.gov.hmrc.play.http.HeaderCarrierConverter

import javax.inject.Inject
import scala.concurrent.{ExecutionContext, Future}
import scala.util.control.NonFatal

class ManageIsasController @Inject() (
  override val messagesApi: MessagesApi,
  identify: IdentifierAction,
  registrationConnector: RegistrationConnector,
  reportingStatusConnector: ReportingStatusConnector,
  reportingConnector: ReportingConnector,
  reportingPeriodService: ReportingPeriodService,
  appConfig: AppConfig,
  errorHandler: ErrorHandler,
  val controllerComponents: MessagesControllerComponents,
  view: ManageIsasView
)(implicit ec: ExecutionContext)
    extends FrontendBaseController
    with I18nSupport
    with Logging {

  def onPageLoad(): Action[AnyContent] = identify.forPortal.async { implicit request =>
    implicit val hc: HeaderCarrier = HeaderCarrierConverter.fromRequestAndSession(request, request.session)

    val registrationDetails = registrationConnector.getRegistrationDetails(request.zReference)
    val reportingStatus     = reportingStatusConnector.getReportingStatus(request.zReference)

    for {
      registration  <- registrationDetails
      currentStatus <- reportingStatus
      response      <- renderManageIsas(registration, currentStatus)
    } yield response
  }

  private def renderManageIsas(registration: Option[RegistrationDetails], currentStatus: ReportingStatus)(implicit
    request: IdentifierRequest[?],
    hc: HeaderCarrier
  ): Future[Result] =
    registration.flatMap(_.companyName) match {
      case None              => errorHandler.internalServerError
      case Some(companyName) =>
        reconciliationReport(request.zReference, currentStatus).map { report =>
          Ok(
            view(
              companyName = companyName,
              reportingWindowOpen = currentStatus.reportingWindowOpen,
              reportingWindowMonth = reportingPeriodService.reportingWindowMonth(currentStatus.reportingWindowEnd),
              reportingPeriodMonth = reportingPeriodService.reportingPeriodMonth(currentStatus.reportingWindowEnd),
              closingDateFormatted = reportingPeriodService.closingDateFormatted(currentStatus.reportingWindowEnd),
              daysRemaining =
                reportingPeriodService.daysRemaining(currentStatus.resolvedAt, currentStatus.reportingWindowEnd),
              submitReportUrl = appConfig.monthlyReportSubmissionUrl,
              isaProductsChangeUnderReview = registration.exists(_.isaProductsChangeUnderReview),
              isSignatory = !request.isAgent && registration
                .flatMap(_.signatories)
                .exists(_.containsEmail(request.email)),
              agentZReference = Option.when(request.isAgent)(request.zReference),
              reconciliationReport = report
            )
          )
        }
    }

  private def reconciliationReport(zReference: String, status: ReportingStatus)(implicit
    hc: HeaderCarrier
  ): Future[Option[ReconciliationReportViewModel]] =
    reportingConnector
      .getLatestMonthlyReportCallback(zReference)
      .map { callback =>
        callback
          .filter(_.status.state == "CALLBACK_RECEIVED")
          .map { receivedCallback =>
            ReconciliationReportViewModel(
              monthName = reportingPeriodService.monthName(receivedCallback.month),
              daysRemaining = reportingPeriodService.daysRemaining(status.resolvedAt, receivedCallback.expiresAt)
            )
          }
      }
      .recover { case NonFatal(error) =>
        logger.warn("Monthly reconciliation report callback lookup failed", error)
        None
      }
}
