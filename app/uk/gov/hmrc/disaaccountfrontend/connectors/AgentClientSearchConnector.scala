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

package uk.gov.hmrc.disaaccountfrontend.connectors

import play.api.http.Status.UNAUTHORIZED
import play.api.libs.json.{JsError, JsObject, JsResultException, JsSuccess}
import uk.gov.hmrc.auth.core.SessionRecordNotFound
import uk.gov.hmrc.disaaccountfrontend.config.AppConfig
import uk.gov.hmrc.http.HttpReads.Implicits.*
import uk.gov.hmrc.http.client.HttpClientV2
import uk.gov.hmrc.http.{HeaderCarrier, StringContextOps, UpstreamErrorResponse}

import javax.inject.Inject
import scala.concurrent.{ExecutionContext, Future}

enum AgentClientSearchResult {
  case Matched(companyName: String)
  case NotAuthorised(companyName: Option[String])
  case NotEnrolled
}

class AgentClientSearchConnector @Inject() (http: HttpClientV2, config: AppConfig)(implicit ec: ExecutionContext) {

  import AgentClientSearchResult.*

  def search(zReference: String)(implicit hc: HeaderCarrier): Future[AgentClientSearchResult] =
    http
      .get(url"${config.disaAccountBaseUrl}/disa-account/agents/clients/$zReference")
      .execute[Either[UpstreamErrorResponse, JsObject]]
      .flatMap {
        case Right(body)                                     =>
          val outcome = (body \ "outcome").validate[String].flatMap {
            case "matched"       => (body \ "companyName").validate[String].map(Matched.apply)
            case "notAuthorised" => (body \ "companyName").validateOpt[String].map(NotAuthorised.apply)
            case "notEnrolled"   => JsSuccess(NotEnrolled)
            case _               => JsError("Unexpected agent client search outcome")
          }
          outcome.fold(errors => Future.failed(JsResultException(errors)), Future.successful)
        case Left(error) if error.statusCode == UNAUTHORIZED => Future.failed(SessionRecordNotFound())
        case Left(error)                                     => Future.failed(error)
      }
}
