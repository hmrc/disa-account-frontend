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
import scala.concurrent.Future
import scala.jdk.CollectionConverters.*

class AgentClientSearchISpec extends BaseIntegrationSpec {

  import JourneyFixtures.*

  override def config: Map[String, Any] = super.config ++ Map(
    "microservice.services.disa-returns-submission.host" -> WiremockHelper.wiremockHost,
    "microservice.services.disa-returns-submission.port" -> WiremockHelper.wiremockPort,
    "microservice.services.disa-reporting.host"          -> WiremockHelper.wiremockHost,
    "microservice.services.disa-reporting.port"          -> WiremockHelper.wiremockPort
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

      redirectLocation(get(portal))      shouldBe Some(clientSearchEndpoint)
      redirectLocation(get(maintenance)) shouldBe Some(clientSearchEndpoint)
      val result = get(clientSearchEndpoint)
      status(result)         shouldBe OK
      referenceInput(result) shouldBe ""
      val form    = Jsoup.parse(contentAsString(result)).selectFirst(s"form[action='$clientSearchEndpoint']")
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
        val result = submit(clientSearchEndpoint, reference)
        status(result)                            shouldBe BAD_REQUEST
        Jsoup.parse(contentAsString(result)).text() should include(error)
      }
      wireMockServer.verify(0, WM.getRequestedFor(WM.urlPathMatching(s"$clients/.*")))
    }

    "confirm a matched client and use the saved preference on the portal and on return to search" in {
      stubIdentity()
      stubPreferences(Some(firstReference))
      stubRegistration(canonicalClientZReference, secondCompanyName)
      stubMatch(canonicalClientZReference, secondCompanyName)
      stubSave(canonicalClientZReference, NO_CONTENT)

      val searchResult = submit(clientSearchEndpoint, unnormalisedClientZReference)
      redirectLocation(searchResult)                                      shouldBe Some(confirmClientEndpoint)
      await(repository.get(sessionId)).flatMap(_.pendingClientZReference) shouldBe Some(canonicalClientZReference)
      val searchCookie = sessionCookieData(searchResult)
      searchCookie.keys.exists(_.startsWith("agent")) shouldBe false
      searchCookie.values                               should not contain canonicalClientZReference
      referenceInput(get(clientSearchEndpoint))       shouldBe canonicalClientZReference
      val confirmationPage = Jsoup.parse(contentAsString(get(confirmClientEndpoint)))
      confirmationPage.select("dl > dt + dd").eachText().asScala.toSeq shouldBe
        Seq(secondCompanyName, canonicalClientZReference)

      val staleConfirmation = submit(confirmClientEndpoint, firstReference)
      redirectLocation(staleConfirmation) shouldBe Some(clientSearchEndpoint)
      wireMockServer.verify(0, WM.putRequestedFor(WM.urlEqualTo(preferences)))

      val confirmationResult = submit(confirmClientEndpoint, canonicalClientZReference)
      redirectLocation(confirmationResult)                                     shouldBe Some(portal)
      await(repository.get(sessionId)).map(_.pendingClientZReference)          shouldBe Some(None)
      sessionCookieData(confirmationResult).keys.exists(_.startsWith("agent")) shouldBe false
      stubPreferences(Some(canonicalClientZReference))
      WiremockHelper.stubGet(
        s"/disa-returns-submission/reporting-window/status/$canonicalClientZReference",
        OK,
        reportingWindowStatus
      )
      val reportingStatusPath = s"/disa-returns-submission/monthly/$canonicalClientZReference/reporting-status"
      WiremockHelper.stubGet(reportingStatusPath, OK, reportingWindowStatus)
      val callbackPath        = s"/monthly/$canonicalClientZReference/callbacks/reconciliation/latest"
      WiremockHelper.stubGet(
        callbackPath,
        OK,
        Json
          .obj(
            "zReference" -> canonicalClientZReference,
            "taxYear"    -> "2026-27",
            "month"      -> 6,
            "status"     -> Json.obj("state" -> "CALLBACK_RECEIVED", "date" -> "2026-06-30T12:00:00Z"),
            "expiresAt"  -> "2026-08-03T12:00:00Z"
          )
          .toString()
      )

      referenceInput(get(clientSearchEndpoint)) shouldBe canonicalClientZReference
      val portalResult = get(portal)
      val portalPage   = Jsoup.parse(contentAsString(portalResult))
      status(portalResult)            shouldBe OK
      portalPage.select("h1").text()  shouldBe s"Manage $secondCompanyName ISAs"
      portalPage.text()                 should include(s"Z-reference number: $canonicalClientZReference")
      portalPage.select("a").eachText() should contain(changeClientText)
      val clientLinks   = portalPage.select(s"a[href='$clientSearchEndpoint']").first().closest("ul")
      val reportHeading = clientLinks.nextElementSibling()
      reportHeading.text()                                                                          shouldBe "June reconciliation report"
      reportHeading.nextElementSibling().text()                                                     shouldBe "Your submission from June has issues to resolve."
      portalPage.select("a").eachText()                                                               should not contain maintenanceLinkText
      portalPage.select("h2:contains(Cessation)").isEmpty                                           shouldBe true
      portalPage.select("a:contains(Manage organisation information)").isEmpty                      shouldBe true
      portalPage.select("a[href='https://www.gov.uk/guidance/apply-to-be-an-isa-manager']").isEmpty shouldBe true

      val closedStatus = Json.parse(reportingWindowStatus).as[JsObject] ++ Json.obj(
        "reportingWindowOpen"  -> false,
        "reportingWindowStart" -> "2026-08-06T00:00:00Z",
        "reportingWindowEnd"   -> "2026-08-19T23:59:59Z",
        "resolvedAt"           -> "2026-08-01T12:00:00Z"
      )
      WiremockHelper.stubGet(reportingStatusPath, OK, closedStatus.toString())
      val closedResult = get(portal)
      status(closedResult) shouldBe OK
      val closedPage = Jsoup.parse(contentAsString(closedResult))
      closedPage.select(".govuk-notification-banner").isEmpty shouldBe true
      val closedReportHeading =
        closedPage.selectFirst(s"a[href='$clientSearchEndpoint']").closest("ul").nextElementSibling()
      closedReportHeading.text()                      shouldBe "June reconciliation report"
      closedReportHeading.nextElementSibling().text() shouldBe "Your submission from June has issues to resolve."
      val countdown = closedReportHeading.nextElementSibling().nextElementSibling()
      countdown.text()                                            shouldBe "You have 2 days to download the full report."
      countdown.select("a.govuk-link").attr("href")               shouldBe "#"
      closedPage.select("a:contains(upload your report)").isEmpty shouldBe true
      val closedPeriod = closedPage.select("p:contains(Reporting period for August is closed.)").first()
      val templateLink = closedPeriod.nextElementSibling().select("a:contains(Download Excel template file)")
      templateLink.size()                                                      shouldBe 1
      templateLink.text()                                                      shouldBe "Download Excel template file"
      templateLink.first().parent().tagName()                                  shouldBe "p"
      closedPage.select("ul a:contains(Download Excel template file)").isEmpty shouldBe true

      wireMockServer.verify(2, WM.getRequestedFor(WM.urlEqualTo(callbackPath)))
      wireMockServer.verify(2, WM.getRequestedFor(WM.urlEqualTo(clientLookup(canonicalClientZReference))))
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
      WiremockHelper.stubGet(
        s"/disa-returns-submission/monthly/$firstReference/reporting-status",
        OK,
        reportingWindowStatus
      )

      status(get(portal)) shouldBe INTERNAL_SERVER_ERROR
    }

    "show the company name on the dedicated denial page" in {
      stubIdentity()
      stubDenied(deniedReference, deniedCompanyName)

      stubMatch(firstReference, firstCompanyName)
      redirectLocation(submit(clientSearchEndpoint, firstReference)) shouldBe Some(confirmClientEndpoint)
      val result = submit(clientSearchEndpoint, deniedReference)
      val page   = Jsoup.parse(contentAsString(result))
      status(result)                                                          shouldBe OK
      page.select("h1").text()                                                shouldBe notAuthorisedHeading
      page.text()                                                               should include(s"$notAuthorisedHeading by $deniedCompanyName")
      page.select(s"a[href='$agentServicesAccount']").first().parent().text() shouldBe
        returnToAccountText
      page.select(s"a[href='$clientSearchEndpoint']").isEmpty                 shouldBe false
      await(repository.getPendingClientZReference(sessionId))                 shouldBe None
      wireMockServer.verify(1, WM.getRequestedFor(WM.urlEqualTo(clientLookup(deniedReference))))
      wireMockServer.verify(0, WM.putRequestedFor(WM.urlEqualTo(preferences)))
    }

    "show the generic not-enrolled page for the backend outcome" in {
      stubIdentity()
      stubSearch(notEnrolledReference, Json.obj("outcome" -> "notEnrolled"))

      stubMatch(firstReference, firstCompanyName)
      redirectLocation(submit(clientSearchEndpoint, firstReference)) shouldBe Some(confirmClientEndpoint)
      val result = submit(clientSearchEndpoint, notEnrolledReference)
      status(result) shouldBe OK
      val page = Jsoup.parse(contentAsString(result))
      page.select("h1").text()                                shouldBe notEnrolledHeading
      page.select(s"a[href='$agentServicesAccount']").text()  shouldBe returnToAccountText
      await(repository.getPendingClientZReference(sessionId)) shouldBe None
      wireMockServer.verify(1, WM.getRequestedFor(WM.urlEqualTo(clientLookup(notEnrolledReference))))
    }

    "return a signed-in non-agent to the organisation portal" in {
      stubIdentity(isAgent = false)

      redirectLocation(get(clientSearchEndpoint))                    shouldBe Some(portal)
      redirectLocation(submit(clientSearchEndpoint, firstReference)) shouldBe Some(portal)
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

      redirectLocation(submit(clientSearchEndpoint, firstReference)).get should include(signIn)
    }

    "redirect to sign in if the session expires while retrieving the saved client" in {
      stubIdentity()
      WiremockHelper.stubGet(preferences, UNAUTHORIZED, "")

      val signInUrl = app.injector.instanceOf[AppConfig].signInUrl
      Seq(clientSearchEndpoint, portal, maintenance).foreach { path =>
        redirectLocation(get(path)) shouldBe Some(signInUrl)
      }
      wireMockServer.verify(0, WM.getRequestedFor(WM.urlPathMatching(s"$registration/.*")))
    }

    "redirect to sign in if the session expires while saving the confirmed client" in {
      stubIdentity()
      stubMatch(firstReference, firstCompanyName)
      stubSave(firstReference, UNAUTHORIZED)

      val searchResult = submit(clientSearchEndpoint, firstReference)
      redirectLocation(searchResult) shouldBe Some(confirmClientEndpoint)

      val signInUrl = app.injector.instanceOf[AppConfig].signInUrl
      redirectLocation(submit(confirmClientEndpoint, firstReference)) shouldBe Some(signInUrl)
      wireMockServer.verify(1, WM.putRequestedFor(WM.urlEqualTo(preferences)))
    }

    "redirect direct confirmation requests when there is no pending reference" in {
      stubIdentity()

      redirectLocation(get(confirmClientEndpoint))                    shouldBe Some(clientSearchEndpoint)
      redirectLocation(submit(confirmClientEndpoint, firstReference)) shouldBe Some(clientSearchEndpoint)
      wireMockServer.verify(0, WM.putRequestedFor(WM.urlEqualTo(preferences)))
    }

    "fall back to the saved client when the Mongo session expires" in {
      stubIdentity()
      stubPreferences(Some(firstReference))
      stubMatch(canonicalClientZReference, secondCompanyName)

      redirectLocation(submit(clientSearchEndpoint, canonicalClientZReference)) shouldBe Some(confirmClientEndpoint)
      referenceInput(get(clientSearchEndpoint))                                 shouldBe canonicalClientZReference

      val appConfig = inject[AppConfig]
      await(
        repository.collection
          .updateOne(
            Filters.equal("id", sessionId),
            Updates.set("lastUpdated", Instant.now().minusSeconds(appConfig.cacheTtl + 1))
          )
          .toFuture()
      )

      referenceInput(get(clientSearchEndpoint))                                  shouldBe firstReference
      redirectLocation(get(confirmClientEndpoint))                               shouldBe Some(clientSearchEndpoint)
      redirectLocation(submit(confirmClientEndpoint, canonicalClientZReference)) shouldBe Some(clientSearchEndpoint)
      wireMockServer.verify(0, WM.putRequestedFor(WM.urlEqualTo(preferences)))
    }

    "return to search when delegated access to the saved client has been revoked" in {
      stubIdentity()
      WiremockHelper.stubGet(preferences, FORBIDDEN, revokedDelegation)

      redirectLocation(get(portal))                         shouldBe Some(clientSearchEndpoint)
      redirectLocation(get(maintenance))                    shouldBe Some(clientSearchEndpoint)
      redirectLocation(submit(maintenance, firstReference)) shouldBe Some(clientSearchEndpoint)
      referenceInput(get(clientSearchEndpoint))             shouldBe ""
      wireMockServer.verify(0, WM.getRequestedFor(WM.urlPathMatching(s"$registration/.*")))
    }

    "prevent agents with current delegation from accessing or submitting product cessation through account maintenance" in {
      stubIdentity()
      stubPreferences(Some(firstReference))

      Seq(
        maintenance,
        s"$accountFrontendRoutePrefix/change-products",
        s"$accountFrontendRoutePrefix/declaration-for-changes"
      ).foreach { path =>
        val pageResult = get(path)
        status(pageResult)           shouldBe SEE_OTHER
        redirectLocation(pageResult) shouldBe Some(portal)
        val submitResult = submit(path, firstReference)
        status(submitResult)           shouldBe SEE_OTHER
        redirectLocation(submitResult) shouldBe Some(portal)
      }
      wireMockServer.verify(0, WM.getRequestedFor(WM.urlPathMatching(s"$registration/.*")))
      wireMockServer.verify(0, WM.putRequestedFor(WM.urlPathMatching(s"$registration/.*")))
      await(repository.get(sessionId)) shouldBe None
    }

    "recheck the current delegation before displaying a pending confirmation" in {
      stubIdentity()
      stubMatch(firstReference, firstCompanyName)

      val searchResult = submit(clientSearchEndpoint, firstReference)
      redirectLocation(searchResult) shouldBe Some(confirmClientEndpoint)
      stubDenied(firstReference, firstCompanyName)

      val result = get(confirmClientEndpoint)
      status(result)                                           shouldBe OK
      Jsoup.parse(contentAsString(result)).select("h1").text() shouldBe notAuthorisedHeading
      await(repository.getPendingClientZReference(sessionId))  shouldBe None
      wireMockServer.verify(0, WM.putRequestedFor(WM.urlEqualTo(preferences)))
    }

    "show the dedicated denial when saving the preference detects revoked access" in {
      stubIdentity()
      stubMatch(firstReference, firstCompanyName)
      stubSave(firstReference, FORBIDDEN, revokedDelegation)

      val searchResult = submit(clientSearchEndpoint, firstReference)
      redirectLocation(searchResult) shouldBe Some(confirmClientEndpoint)
      stubDenied(firstReference, firstCompanyName)
      val confirmation = submit(confirmClientEndpoint, firstReference)
      status(confirmation)                                    shouldBe OK
      contentAsString(confirmation)                             should include(firstCompanyName)
      await(repository.getPendingClientZReference(sessionId)) shouldBe None
      wireMockServer.verify(1, WM.putRequestedFor(WM.urlEqualTo(preferences)))
    }

    "retain a pending match when the preferences write fails" in {
      stubIdentity()
      stubMatch(firstReference, firstCompanyName)
      stubSave(firstReference, SERVICE_UNAVAILABLE)

      val searchResult = submit(clientSearchEndpoint, firstReference)
      redirectLocation(searchResult) shouldBe Some(confirmClientEndpoint)

      status(submit(confirmClientEndpoint, firstReference)) shouldBe INTERNAL_SERVER_ERROR
      referenceInput(get(clientSearchEndpoint))             shouldBe firstReference
      contentAsString(get(confirmClientEndpoint))             should include(firstCompanyName)
    }
  }

  private object JourneyFixtures {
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
    val secondCompanyName                   = "Second ISA Manager Ltd"
    val deniedReference                     = "Z0103"
    val deniedCompanyName                   = "Unauthorised ISA Manager Ltd"
    val notEnrolledReference                = "Z0404"
    val findReferenceText                   = "Find your client's Z-reference number"
    val changeClientText                    = "Change client"
    val maintenanceLinkText                 = "Update information about your organisation"
    val revokedDelegation                   = Json.obj("code" -> "AGENT_CLIENT_RELATIONSHIP_NOT_ESTABLISHED").toString()
    val invalidReferences                   =
      ("" -> "Enter your client's Z-reference number") +:
        invalidClientZReferences.map(_ -> "Enter a Z-reference number in the correct format")
    val reportingWindowStatus = Json
      .obj(
        "reportingWindowOpen"  -> true,
        "reportingWindowStart" -> "2026-07-06T00:00:00Z",
        "reportingWindowEnd"   -> "2026-07-19T23:59:59Z",
        "resolvedAt"           -> "2026-07-08T09:00:00Z"
      )
      .toString()
  }
}
