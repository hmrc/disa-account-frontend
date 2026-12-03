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

import com.github.tomakehurst.wiremock.client.WireMock.{status => _, *}
import org.scalatestplus.mockito.MockitoSugar
import play.api.Application
import play.api.inject.bind
import play.api.inject.guice.GuiceApplicationBuilder
import play.api.libs.json.Json
import play.api.mvc.Results
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import uk.gov.hmrc.auth.core.AffinityGroup
import uk.gov.hmrc.disaaccountfrontend.controllers.routes
import uk.gov.hmrc.disaaccountfrontend.utils.BaseIntegrationSpec
import uk.gov.hmrc.disaaccountfrontend.repositories.UserAnswersRepository
import uk.gov.hmrc.http.SessionKeys

import scala.concurrent.Future

class IdentifierActionISpec extends BaseIntegrationSpec with MockitoSugar {

  override lazy val app: Application = new GuiceApplicationBuilder()
    .configure(config)
    .overrides(bind[UserAnswersRepository].toInstance(mock[UserAnswersRepository]))
    .build()

  private val authRequest = s"""{
    "authorise":[
      {"affinityGroup":"${AffinityGroup.Organisation}"},
      {"enrolment":"$testDisaEnrolmentKey","identifiers":[],"state":"$testActivatedEnrolmentStatus"}
    ],
    "retrieve":["authorisedEnrolments","optionalCredentials","email","affinityGroup"]
  }"""

  private val identity = Json.obj(
    "optionalCredentials" -> Json.obj("providerId" -> testCredentialId, "providerType" -> testProviderType),
    "email"               -> testSignatoryEmail
  )

  private def stubIdentity(enrolmentKey: Option[String], affinityGroup: Option[AffinityGroup]): Unit = {
    val enrolments = enrolmentKey.fold(Json.arr()) { key =>
      Json.arr(
        Json.obj(
          "key"         -> key,
          "identifiers" -> (if (key == testDisaEnrolmentKey)
                              Json.arr(Json.obj("key" -> testZReferenceIdentifierKey, "value" -> testZref))
                            else Json.arr()),
          "state"       -> testActivatedEnrolmentStatus
        )
      )
    }
    val response   = identity ++ Json.obj("authorisedEnrolments" -> enrolments) ++
      affinityGroup.fold(Json.obj())(affinity => Json.obj("affinityGroup" -> affinity.toString))

    wireMockServer.stubFor(
      post(urlEqualTo("/auth/authorise"))
        .withRequestBody(equalToJson(authRequest))
        .willReturn(
          okJson(Json.stringify(response))
        )
    )
  }

  private def request = FakeRequest().withSession(
    SessionKeys.authToken -> testBearerToken,
    SessionKeys.sessionId -> testSessionId
  )

  "Organisation authorisation over HTTP" should {
    "allow an Organisation with a DISA enrolment and preserve its identity" in {
      stubIdentity(Some(testDisaEnrolmentKey), Some(AffinityGroup.Organisation))

      val result = app.injector
        .instanceOf[AuthenticatedIdentifierAction]
        .invokeBlock(
          request,
          identified => {
            identified.zReference   shouldBe testZref
            identified.credentialId shouldBe testCredentialId
            identified.sessionId    shouldBe testSessionId
            identified.email        shouldBe Some(testSignatoryEmail)
            Future.successful(Results.Ok)
          }
        )

      status(result) shouldBe OK
    }

    for {
      (affinityDescription, affinity)      <- Seq(
                                                "an Individual"                -> Some(AffinityGroup.Individual),
                                                "an Agent"                     -> Some(AffinityGroup.Agent),
                                                "a user with missing affinity" -> None
                                              )
      (enrolmentDescription, enrolmentKey) <- Seq(
                                                "no enrolment"    -> None,
                                                "agent enrolment" -> Some(testAgentEnrolmentKey),
                                                "DISA enrolment"  -> Some(testDisaEnrolmentKey)
                                              )
    }
      s"reject $affinityDescription with $enrolmentDescription" in {
        stubIdentity(enrolmentKey, affinity)
        val result = app.injector
          .instanceOf[AuthenticatedIdentifierAction]
          .invokeBlock(
            request,
            _ => fail("Protected block was invoked")
          )

        status(result)           shouldBe SEE_OTHER
        redirectLocation(result) shouldBe Some(routes.UnauthorisedController.onPageLoad().url)
      }
  }
}
