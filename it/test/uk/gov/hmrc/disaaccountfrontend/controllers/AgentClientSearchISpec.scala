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

import com.github.tomakehurst.wiremock.client.WireMock as WM
import org.jsoup.Jsoup
import org.mongodb.scala.SingleObservableFuture
import org.mongodb.scala.model.{Filters, Updates}
import play.api.Configuration
import play.api.libs.json.{JsObject, Json}
import play.api.mvc.{Result, Session, SessionCookieBaker}
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import uk.gov.hmrc.crypto.Crypted
import uk.gov.hmrc.disaaccountfrontend.config.AppConfig
import uk.gov.hmrc.disaaccountfrontend.repositories.UserAnswersRepository
import uk.gov.hmrc.disaaccountfrontend.utils.{BaseIntegrationSpec, WiremockHelper}
import uk.gov.hmrc.http.SessionKeys
import uk.gov.hmrc.play.bootstrap.config.ServicesConfig
import uk.gov.hmrc.play.bootstrap.frontend.filters.crypto.SessionCookieCrypto

import java.time.Instant
import java.util.Locale
import scala.concurrent.Future
import scala.jdk.CollectionConverters.*

class AgentClientSearchISpec extends BaseIntegrationSpec {

  import AgentClientSearchTestData.*

  override def config: Map[String, Any] = super.config ++ Map(
    "microservice.services.disa-returns-submission.host" -> WiremockHelper.wiremockHost,
    "microservice.services.disa-returns-submission.port" -> WiremockHelper.wiremockPort
  )

  private lazy val repository = inject[UserAnswersRepository]

  override def beforeEach(): Unit = {
    super.beforeEach()
    await(repository.clear(sessionId))
  }

  private def get(path: String): Future[Result] =
    route(app, FakeRequest(GET, path).withSession(authSession.data.toSeq*)).get

  private def submit(path: String, reference: String): Future[Result] =
    route(
      app,
      FakeRequest(POST, path)
        .withSession(authSession.data.toSeq*)
        .withHeaders("Csrf-Token" -> "nocheck")
        .withFormUrlEncodedBody("zReference" -> reference)
    ).get

  private def stubIdentity(isAgent: Boolean = true): Unit = {
    val wrongAffinity =
      WM.aResponse().withStatus(UNAUTHORIZED).withHeader("WWW-Authenticate", "MDTP detail=\"UnsupportedAffinityGroup\"")
    val response      = if (isAgent) {
      wireMockServer.stubFor(
        WM.post(WM.urlEqualTo(authorise))
          .withHeader("Authorization", WM.equalTo(token))
          .withRequestBody(WM.matchingJsonPath("$.authorise[?(@.affinityGroup == 'Organisation')]"))
          .willReturn(wrongAffinity)
      )
      WM.okJson(
        Json
          .obj(
            "optionalCredentials" -> Json.obj(
              "providerId"   -> testCredentialId,
              "providerType" -> "GovernmentGateway"
            )
          )
          .toString()
      )
    } else {
      wrongAffinity
    }

    wireMockServer.stubFor(
      WM.post(WM.urlEqualTo(authorise))
        .withHeader("Authorization", WM.equalTo(token))
        .withRequestBody(WM.matchingJsonPath("$.authorise[?(@.affinityGroup == 'Agent')]"))
        .withRequestBody(
          WM.matchingJsonPath("$.authorise[?(@.enrolment == 'HMRC-AS-AGENT' && @.state == 'Activated')]")
        )
        .willReturn(response)
    )
  }

  private def clientLookup(reference: String): String = s"$clients/$reference"

  private def stubSearch(reference: String, response: JsObject): Unit =
    wireMockServer.stubFor(
      WM.get(WM.urlEqualTo(clientLookup(reference)))
        .withHeader("Authorization", WM.equalTo(token))
        .willReturn(WM.okJson(response.toString()))
    )

  private def stubMatch(reference: String, companyName: String): Unit =
    stubSearch(reference, Json.obj("outcome" -> "matched", "companyName" -> companyName))

  private def stubDenied(reference: String, companyName: String): Unit =
    stubSearch(reference, Json.obj("outcome" -> "notAuthorised", "companyName" -> companyName))

  private def stubRegistration(reference: String, companyName: String): Unit = {
    val json = Json
      .obj(
        "businessVerification" -> Json.obj("companyName" -> companyName)
      )
      .toString()
    WiremockHelper.stubGet(s"$registration/$reference", OK, json)
  }

  private def stubPreferences(reference: Option[String]): Unit =
    wireMockServer.stubFor(
      WM.get(WM.urlEqualTo(preferences))
        .withHeader("Authorization", WM.equalTo(token))
        .willReturn(
          reference.fold(WM.status(NOT_FOUND))(value => WM.okJson(Json.obj("zReference" -> value).toString()))
        )
    )

  private def stubSave(reference: String, responseStatus: Int, body: String = ""): Unit =
    wireMockServer.stubFor(
      WM.put(WM.urlEqualTo(preferences))
        .withHeader("Authorization", WM.equalTo(token))
        .withRequestBody(WM.equalToJson(Json.obj("zReference" -> reference).toString()))
        .willReturn(WM.status(responseStatus).withBody(body))
    )

  private def referenceInput(result: Future[Result]): String =
    Jsoup.parse(contentAsString(result)).select("input[name=zReference]").attr("value")

  private def sessionCookieData(result: Future[Result]): Map[String, String] = {
    val baker  = inject[SessionCookieBaker]
    val crypto = inject[SessionCookieCrypto].crypto
    val cookie = cookies(result).get(baker.COOKIE_NAME).map { encrypted =>
      encrypted.copy(value = crypto.decrypt(Crypted(encrypted.value)).value)
    }
    baker.decodeFromCookie(cookie).data
  }

  "The agent client journey" should {

    "send an agent without a confirmed client to search" in {
      stubIdentity()
      stubPreferences(None)

      redirectLocation(get(portal))      shouldBe Some(search)
      redirectLocation(get(maintenance)) shouldBe Some(search)
      val result = get(search)
      status(result)         shouldBe OK
      referenceInput(result) shouldBe ""
      val form    = Jsoup.parse(contentAsString(result)).selectFirst(s"form[action='$search']")
      val heading = form.selectFirst("header:has(h1)")
      val help    = heading.nextElementSibling().selectFirst("a")
      help.text()                                                      shouldBe findReferenceText
      help.attr("href")                                                shouldBe registeredIsaManagers
      help.parent().nextElementSibling().select(".govuk-hint").isEmpty shouldBe false
      form.select("details").isEmpty                                   shouldBe true
    }

    "validate the reference inline before calling the account backend" in {
      stubIdentity()
      invalidReferences.foreach { case (reference, error) =>
        val result = submit(search, reference)
        status(result)                            shouldBe BAD_REQUEST
        Jsoup.parse(contentAsString(result)).text() should include(error)
      }
      wireMockServer.verify(0, WM.getRequestedFor(WM.urlPathMatching(s"$clients/.*")))
    }

    "confirm a matched client and use the saved preference on the portal and on return to search" in {
      stubIdentity()
      stubPreferences(Some(firstReference))
      stubRegistration(secondReference, secondCompanyName)
      stubMatch(secondReference, secondCompanyName)
      stubSave(secondReference, NO_CONTENT)

      val searchResult = submit(search, s" ${secondReference.toLowerCase(Locale.ROOT)} ")
      redirectLocation(searchResult)                                      shouldBe Some(confirm)
      await(repository.get(sessionId)).flatMap(_.pendingClientZReference) shouldBe Some(secondReference)
      val searchCookie = sessionCookieData(searchResult)
      searchCookie.keys.exists(_.startsWith("agent")) shouldBe false
      searchCookie.values                               should not contain secondReference
      referenceInput(get(search))                     shouldBe secondReference
      val confirmationPage = Jsoup.parse(contentAsString(get(confirm)))
      confirmationPage.select(".govuk-summary-list__value").eachText().asScala.toSeq shouldBe
        Seq(secondCompanyName, secondReference)

      val staleConfirmation = submit(confirm, firstReference)
      redirectLocation(staleConfirmation) shouldBe Some(search)
      wireMockServer.verify(0, WM.putRequestedFor(WM.urlEqualTo(preferences)))

      val confirmationResult = submit(confirm, secondReference)
      redirectLocation(confirmationResult)                                     shouldBe Some(portal)
      await(repository.get(sessionId)).map(_.pendingClientZReference)          shouldBe Some(None)
      sessionCookieData(confirmationResult).keys.exists(_.startsWith("agent")) shouldBe false
      stubPreferences(Some(secondReference))
      WiremockHelper.stubGet(
        s"/disa-returns-submission/reporting-window/status/$secondReference",
        OK,
        reportingWindowStatus
      )

      referenceInput(get(search)) shouldBe secondReference
      val portalResult = get(portal)
      val portalPage   = Jsoup.parse(contentAsString(portalResult))
      status(portalResult)            shouldBe OK
      portalPage.select("h1").text()  shouldBe s"Manage $secondCompanyName ISAs"
      portalPage.text()                 should include(s"Z-reference number: $secondReference")
      portalPage.select("a").eachText() should contain(changeClientText)
      portalPage.select("a").eachText() should not contain maintenanceLinkText
      wireMockServer.verify(2, WM.getRequestedFor(WM.urlEqualTo(clientLookup(secondReference))))
      wireMockServer.verify(0, WM.getRequestedFor(WM.urlPathMatching("/etmp/registration/.*")))
    }

    "show a service error on the agent portal when the company name is missing" in {
      stubIdentity()
      stubPreferences(Some(firstReference))
      WiremockHelper.stubGet(
        s"$registration/$firstReference",
        OK,
        Json.obj("organisationDetails" -> Json.obj("tradingName" -> "Example Trading")).toString()
      )
      WiremockHelper.stubGet(
        s"/disa-returns-submission/reporting-window/status/$firstReference",
        OK,
        reportingWindowStatus
      )

      status(get(portal)) shouldBe INTERNAL_SERVER_ERROR
    }

    "show the company name on the dedicated denial page" in {
      stubIdentity()
      stubDenied(deniedReference, deniedCompanyName)

      stubMatch(firstReference, firstCompanyName)
      redirectLocation(submit(search, firstReference)) shouldBe Some(confirm)
      val result = submit(search, deniedReference)
      val page   = Jsoup.parse(contentAsString(result))
      status(result)                                                          shouldBe OK
      page.select("h1").text()                                                shouldBe notAuthorisedHeading
      page.text()                                                               should include(s"$notAuthorisedHeading by $deniedCompanyName")
      page.select(s"a[href='$agentServicesAccount']").first().parent().text() shouldBe
        returnToAccountText
      page.select(s"a[href='$search']").isEmpty                               shouldBe false
      await(repository.getPendingClientZReference(sessionId))                 shouldBe None
      wireMockServer.verify(1, WM.getRequestedFor(WM.urlEqualTo(clientLookup(deniedReference))))
      wireMockServer.verify(0, WM.putRequestedFor(WM.urlEqualTo(preferences)))
    }

    "show the generic not-enrolled page for the backend outcome" in {
      stubIdentity()
      stubSearch(notEnrolledReference, Json.obj("outcome" -> "notEnrolled"))

      stubMatch(firstReference, firstCompanyName)
      redirectLocation(submit(search, firstReference)) shouldBe Some(confirm)
      val result = submit(search, notEnrolledReference)
      status(result) shouldBe OK
      val page = Jsoup.parse(contentAsString(result))
      page.select("h1").text()                                shouldBe notEnrolledHeading
      page.select(s"a[href='$agentServicesAccount']").text()  shouldBe returnToAccountText
      await(repository.getPendingClientZReference(sessionId)) shouldBe None
      wireMockServer.verify(1, WM.getRequestedFor(WM.urlEqualTo(clientLookup(notEnrolledReference))))
    }

    "return a signed-in non-agent to the organisation portal" in {
      stubIdentity(isAgent = false)

      redirectLocation(get(search))                    shouldBe Some(portal)
      redirectLocation(submit(search, firstReference)) shouldBe Some(portal)
      wireMockServer.verify(0, WM.getRequestedFor(WM.urlPathMatching(s"$clients/.*")))
    }

    "use a same-origin Agent Services Account link when configured" in {
      val deploymentConfig = Configuration(relativeAgentServicesAccountSetting -> true).withFallback(app.configuration)
      val appConfig        = new AppConfig(deploymentConfig, new ServicesConfig(deploymentConfig))

      appConfig.agentServicesAccountUrl shouldBe agentServicesAccountPath
    }

    "redirect to sign in if the session expires during the backend lookup" in {
      stubIdentity()
      WiremockHelper.stubGet(clientLookup(firstReference), UNAUTHORIZED, "")

      redirectLocation(submit(search, firstReference)).get should include(signIn)
    }

    "redirect to sign in if the session expires while retrieving the saved client" in {
      stubIdentity()
      WiremockHelper.stubGet(preferences, UNAUTHORIZED, "")

      val signInUrl = app.injector.instanceOf[AppConfig].signInUrl
      Seq(search, portal, maintenance).foreach { path =>
        redirectLocation(get(path)) shouldBe Some(signInUrl)
      }
      wireMockServer.verify(0, WM.getRequestedFor(WM.urlPathMatching(s"$registration/.*")))
    }

    "redirect to sign in if the session expires while saving the confirmed client" in {
      stubIdentity()
      stubMatch(firstReference, firstCompanyName)
      stubSave(firstReference, UNAUTHORIZED)

      val searchResult = submit(search, firstReference)
      redirectLocation(searchResult) shouldBe Some(confirm)

      val signInUrl = app.injector.instanceOf[AppConfig].signInUrl
      redirectLocation(submit(confirm, firstReference)) shouldBe Some(signInUrl)
      wireMockServer.verify(1, WM.putRequestedFor(WM.urlEqualTo(preferences)))
    }

    "redirect direct confirmation requests when there is no pending reference" in {
      stubIdentity()

      redirectLocation(get(confirm))                    shouldBe Some(search)
      redirectLocation(submit(confirm, firstReference)) shouldBe Some(search)
      wireMockServer.verify(0, WM.putRequestedFor(WM.urlEqualTo(preferences)))
    }

    "fall back to the saved client when the Mongo session expires" in {
      stubIdentity()
      stubPreferences(Some(firstReference))
      stubMatch(secondReference, secondCompanyName)

      redirectLocation(submit(search, secondReference)) shouldBe Some(confirm)
      referenceInput(get(search))                       shouldBe secondReference

      val appConfig = inject[AppConfig]
      await(
        repository.collection
          .updateOne(
            Filters.equal("id", sessionId),
            Updates.set("lastUpdated", Instant.now().minusSeconds(appConfig.cacheTtl + 1))
          )
          .toFuture()
      )

      referenceInput(get(search))                        shouldBe firstReference
      redirectLocation(get(confirm))                     shouldBe Some(search)
      redirectLocation(submit(confirm, secondReference)) shouldBe Some(search)
      wireMockServer.verify(0, WM.putRequestedFor(WM.urlEqualTo(preferences)))
    }

    "return to search when delegated access to the saved client has been revoked" in {
      stubIdentity()
      WiremockHelper.stubGet(preferences, FORBIDDEN, revokedDelegation)

      redirectLocation(get(portal))                         shouldBe Some(search)
      redirectLocation(get(maintenance))                    shouldBe Some(search)
      redirectLocation(submit(maintenance, firstReference)) shouldBe Some(search)
      referenceInput(get(search))                           shouldBe ""
      wireMockServer.verify(0, WM.getRequestedFor(WM.urlPathMatching(s"$registration/.*")))
    }

    "return agents with current delegation from organisation maintenance to the portal" in {
      stubIdentity()
      stubPreferences(Some(firstReference))

      redirectLocation(get(maintenance))                    shouldBe Some(portal)
      redirectLocation(submit(maintenance, firstReference)) shouldBe Some(portal)
      wireMockServer.verify(0, WM.getRequestedFor(WM.urlPathMatching(s"$registration/.*")))
    }

    "recheck the current delegation before displaying a pending confirmation" in {
      stubIdentity()
      stubMatch(firstReference, firstCompanyName)

      val searchResult = submit(search, firstReference)
      redirectLocation(searchResult) shouldBe Some(confirm)
      stubDenied(firstReference, firstCompanyName)

      val result = get(confirm)
      status(result)                                           shouldBe OK
      Jsoup.parse(contentAsString(result)).select("h1").text() shouldBe notAuthorisedHeading
      await(repository.getPendingClientZReference(sessionId))  shouldBe None
      wireMockServer.verify(0, WM.putRequestedFor(WM.urlEqualTo(preferences)))
    }

    "show the dedicated denial when saving the preference detects revoked access" in {
      stubIdentity()
      stubMatch(firstReference, firstCompanyName)
      stubSave(firstReference, FORBIDDEN, revokedDelegation)

      val searchResult = submit(search, firstReference)
      redirectLocation(searchResult) shouldBe Some(confirm)
      stubDenied(firstReference, firstCompanyName)
      val confirmation = submit(confirm, firstReference)
      status(confirmation)                                    shouldBe OK
      contentAsString(confirmation)                             should include(firstCompanyName)
      await(repository.getPendingClientZReference(sessionId)) shouldBe None
      wireMockServer.verify(1, WM.putRequestedFor(WM.urlEqualTo(preferences)))
    }

    "retain a pending match when the preferences write fails" in {
      stubIdentity()
      stubMatch(firstReference, firstCompanyName)
      stubSave(firstReference, SERVICE_UNAVAILABLE)

      val searchResult = submit(search, firstReference)
      redirectLocation(searchResult) shouldBe Some(confirm)

      status(submit(confirm, firstReference)) shouldBe INTERNAL_SERVER_ERROR
      referenceInput(get(search))             shouldBe firstReference
      contentAsString(get(confirm))             should include(firstCompanyName)
    }
  }

  private object AgentClientSearchTestData {
    val search                              = s"$accountFrontendRoutePrefix/agent/client-search"
    val confirm                             = s"$accountFrontendRoutePrefix/agent/confirm-client"
    val portal                              = s"$accountFrontendRoutePrefix/manage-isas"
    val maintenance                         = s"$accountFrontendRoutePrefix/change-information"
    val signIn                              = "/auth-login-stub/gg-sign-in"
    val authorise                           = "/auth/authorise"
    val preferences                         = "/disa-account/agents/preferences"
    val clients                             = "/disa-account/agents/clients"
    val registration                        = "/disa-account/registration"
    val agentServicesAccountPath            = "/agent-services-account/home"
    val agentServicesAccount                = s"http://localhost:9401$agentServicesAccountPath"
    val relativeAgentServicesAccountSetting = "microservice.services.agent-services-account-frontend.use-relative-url"
    val registeredIsaManagers               =
      "https://www.gov.uk/government/publications/list-of-individual-savings-account-isa-managers-approved-by-hmrc/registered-individual-savings-account-isa-managers"
    val token                               = "Bearer mock-bearer-token"
    val sessionId                           = s"$testSessionId-agent-search"
    val authSession                         = Session(Map(SessionKeys.authToken -> token, SessionKeys.sessionId -> sessionId))
    val firstReference                      = "Z0101"
    val firstCompanyName                    = "First ISA Manager Ltd"
    val secondReference                     = "Z010203"
    val secondCompanyName                   = "Second ISA Manager Ltd"
    val deniedReference                     = "Z0103"
    val deniedCompanyName                   = "Unauthorised ISA Manager Ltd"
    val notEnrolledReference                = "Z0404"
    val findReferenceText                   = "Find your client's Z-reference number"
    val returnToAccountText                 = "Return to your agent services account"
    val notAuthorisedHeading                = "You have not been authorised"
    val notEnrolledHeading                  = "The organisation has not enrolled onto Manage ISAs"
    val changeClientText                    = "Change client"
    val maintenanceLinkText                 = "Update information about your organisation"
    val revokedDelegation                   = Json.obj("code" -> "AGENT_CLIENT_RELATIONSHIP_NOT_ESTABLISHED").toString()
    val invalidReferences                   = Seq(
      ""         -> "Enter your client's Z-reference number",
      "Z12X4"    -> "Enter a Z-reference number in the correct format",
      "Z123"     -> "Enter a Z-reference number in the correct format",
      "Z12345"   -> "Enter a Z-reference number in the correct format",
      "Z1234567" -> "Enter a Z-reference number in the correct format"
    )
    val reportingWindowStatus               = Json
      .obj(
        "reportingWindowOpen"  -> true,
        "reportingWindowStart" -> "2026-07-06T00:00:00Z",
        "reportingWindowEnd"   -> "2026-07-19T23:59:59Z",
        "resolvedAt"           -> "2026-07-08T09:00:00Z"
      )
      .toString()
  }
}
