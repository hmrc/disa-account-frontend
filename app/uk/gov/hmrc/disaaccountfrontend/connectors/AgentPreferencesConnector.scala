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

import play.api.http.Status.*
import play.api.libs.json.Json
import play.api.libs.ws.JsonBodyWritables.*
import uk.gov.hmrc.auth.core.SessionRecordNotFound
import uk.gov.hmrc.disaaccountfrontend.config.AppConfig
import uk.gov.hmrc.http.HttpReads.Implicits.*
import uk.gov.hmrc.http.client.HttpClientV2
import uk.gov.hmrc.http.{HeaderCarrier, HttpResponse, StringContextOps, UpstreamErrorResponse}

import javax.inject.Inject
import scala.concurrent.{ExecutionContext, Future}

class AgentPreferencesConnector @Inject() (http: HttpClientV2, config: AppConfig)(implicit ec: ExecutionContext) {

  private def preferencesUrl = url"${config.disaAccountBaseUrl}/disa-account/agents/preferences"

  def get()(implicit hc: HeaderCarrier): Future[Option[String]] =
    http.get(preferencesUrl).execute[HttpResponse].flatMap {
      case response if response.status == OK                                      =>
        Future.successful(Some((response.json \ "zReference").as[String]))
      case response if response.status == UNAUTHORIZED                            =>
        Future.failed(SessionRecordNotFound())
      case response if response.status == NOT_FOUND || delegationDenied(response) =>
        Future.successful(None)
      case response                                                               => Future.failed(UpstreamErrorResponse("Could not retrieve agent preferences", response.status))
    }

  def set(zReference: String)(implicit hc: HeaderCarrier): Future[Boolean] =
    http.put(preferencesUrl).withBody(Json.obj("zReference" -> zReference)).execute[HttpResponse].flatMap {
      case response if response.status == NO_CONTENT   => Future.successful(true)
      case response if response.status == UNAUTHORIZED => Future.failed(SessionRecordNotFound())
      case response if delegationDenied(response)      => Future.successful(false)
      case response                                    => Future.failed(UpstreamErrorResponse("Could not store agent preferences", response.status))
    }

  private def delegationDenied(response: HttpResponse): Boolean =
    response.status == FORBIDDEN &&
      (response.json \ "code").asOpt[String].contains("AGENT_CLIENT_RELATIONSHIP_NOT_ESTABLISHED")
}
