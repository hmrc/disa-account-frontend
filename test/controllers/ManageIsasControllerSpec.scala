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

package controllers

import org.jsoup.Jsoup
import org.mockito.ArgumentMatchers.{any, eq as eqTo}
import org.mockito.Mockito.*
import play.api.inject.bind
import play.api.test.FakeRequest
import play.api.test.Helpers.*
import uk.gov.hmrc.disaaccountfrontend.models.registration.RegistrationDetails
import uk.gov.hmrc.disaaccountfrontend.models.reportingstatus.*
import utils.BaseUnitSpec

import java.time.*
import scala.concurrent.Future

class ManageIsasControllerSpec extends BaseUnitSpec {

  private val fixedClock: Clock =
    Clock.fixed(Instant.parse("2026-07-08T09:00:00Z"), ZoneOffset.UTC)

  private val defaultWindowStart: Instant = Instant.parse("2026-07-06T00:00:00Z")
  private val defaultWindowEnd: Instant   = Instant.parse("2026-07-19T23:59:59Z")
  private val defaultResolvedAt: Instant  = Instant.parse("2026-07-08T09:00:00Z")

  private val monthlyReportSubmissionUrl: String =
    s"http://localhost:1205/submit-manage-isas-return/monthly-report-submission"

  private def application(
    windowOpen: Boolean,
    registrationDetails: Option[RegistrationDetails],
    windowStart: Instant = defaultWindowStart,
    windowEnd: Instant = defaultWindowEnd,
    resolvedAt: Instant = defaultResolvedAt,
    email: Option[String] = None,
    callbackResponse: Future[Option[MonthlyReconciliationReportCallback]] = Future.successful(None)
  ) = {
    when(mockRegistrationConnector.getRegistrationDetails(any())(any()))
      .thenReturn(Future.successful(registrationDetails))
    when(mockReportingStatusConnector.getReportingStatus(any())(any())).thenReturn(
      Future.successful(ReportingStatus(windowOpen, windowStart, windowEnd, resolvedAt))
    )
    when(mockReportingConnector.getLatestMonthlyReportCallback(any())(any())).thenReturn(callbackResponse)

    applicationBuilder(email = email)
      .overrides(bind[Clock].toInstance(fixedClock))
      .build()
  }

  "ManageIsasController.onPageLoad" should {

    Seq(true, false).foreach { windowOpen =>
      s"show cessation links for a recognised signatory when reportingWindowOpen is $windowOpen" in {
        val app = application(
          windowOpen = windowOpen,
          registrationDetails = Some(testRegistrationDetailsWithSignatories),
          email = Some(s"  ${testSignatoryEmail.toUpperCase}  ")
        )

        running(app) {
          val result = route(app, FakeRequest(GET, manageIsasEndpoint)).value
          val doc    = Jsoup.parse(contentAsString(result))

          status(result) shouldBe OK
          val heading           = doc.select("h2:contains(Cessation)").first()
          val productsParagraph = heading.nextElementSibling()
          productsParagraph.text()                        shouldBe
            "You can stop offering specific ISA products in the Manage organisation information section."
          productsParagraph.select("a").attr("href")      shouldBe changeInformationEndpoint
          productsParagraph.select("a").hasAttr("target") shouldBe false

          val managerParagraph = productsParagraph.nextElementSibling()
          managerParagraph.text() shouldBe
            "To cease acting as an ISA manager you will need to follow the process as set out in the Applications for ISA manager status (opens in new tab) guidance."
          val guidanceLink = managerParagraph.select("a")
          guidanceLink.attr("href")         shouldBe "https://www.gov.uk/guidance/apply-to-be-an-isa-manager"
          guidanceLink.attr("target")       shouldBe "_blank"
          guidanceLink.attr("rel").split(" ") should contain("noopener")
        }
      }

      Seq(None, Some(""), Some("   "), Some("not-a-signatory@example.com")).foreach { email =>
        s"hide cessation for an unrecognised signatory email $email when reportingWindowOpen is $windowOpen" in {
          val app = application(
            windowOpen = windowOpen,
            registrationDetails = Some(testRegistrationDetailsWithSignatories),
            email = email
          )

          running(app) {
            val result = route(app, FakeRequest(GET, manageIsasEndpoint)).value
            val doc    = Jsoup.parse(contentAsString(result))

            status(result)                                                                         shouldBe OK
            doc.select("h2:contains(Cessation)").isEmpty                                           shouldBe true
            doc.select("a:contains(Manage organisation information)").isEmpty                      shouldBe true
            doc.select("a[href='https://www.gov.uk/guidance/apply-to-be-an-isa-manager']").isEmpty shouldBe true
            doc
              .select("a:contains(Update information about your organisation)")
              .attr("href")                                                                        shouldBe changeInformationEndpoint
          }
        }
      }
    }

    Seq(
      "missing"                 -> None,
      "empty"                   -> Some(testSignatories.copy(signatories = Seq.empty)),
      "without email addresses" -> Some(
        testSignatories.copy(signatories = testSignatories.signatories.map(_.copy(email = None)))
      )
    ).foreach { case (description, signatories) =>
      s"hide cessation when the registered signatories are $description" in {
        val app = application(
          windowOpen = true,
          registrationDetails = Some(testRegistrationDetails.copy(signatories = signatories)),
          email = Some(testSignatoryEmail)
        )

        running(app) {
          val result = route(app, FakeRequest(GET, manageIsasEndpoint)).value
          val doc    = Jsoup.parse(contentAsString(result))

          status(result)                                                                         shouldBe OK
          doc.select("h2:contains(Cessation)").isEmpty                                           shouldBe true
          doc.select("a:contains(Manage organisation information)").isEmpty                      shouldBe true
          doc.select("a[href='https://www.gov.uk/guidance/apply-to-be-an-isa-manager']").isEmpty shouldBe true
        }
      }
    }

    "show the closed reporting window content, without a notification banner" in {
      val app = application(windowOpen = false, registrationDetails = Some(testRegistrationDetails))

      running(app) {
        val result = route(app, FakeRequest(GET, manageIsasEndpoint)).value
        val doc    = Jsoup.parse(contentAsString(result))

        status(result)                                   shouldBe OK
        doc.select("h1").text()                          shouldBe s"Manage $testCompanyName ISAs"
        doc.text()                                         should include("Reporting period for July is closed.")
        doc.select(".govuk-notification-banner").isEmpty shouldBe true
      }
    }

    "show the open reporting window content, with a notification banner" in {
      val app = application(windowOpen = true, registrationDetails = Some(testRegistrationDetails))

      running(app) {
        val result = route(app, FakeRequest(GET, manageIsasEndpoint)).value
        val doc    = Jsoup.parse(contentAsString(result))

        status(result)          shouldBe OK
        doc.select("h1").text() shouldBe s"Manage $testCompanyName ISAs"
        doc.text()                should include(
          "The reporting period for July is open. You can now:"
        )
        doc.text()                should include("It closes at 11:59pm on 19 July.")
        doc.text()                should include("You have 11 days left to submit your monthly report.")
        val uploadLink   = doc.select("a:contains(upload your report)").first()
        val templateLink = doc.select("a:contains(Download Excel template file)").first()
        uploadLink.parent().parent()                     shouldBe templateLink.parent().parent()
        doc.select(".govuk-notification-banner").isEmpty shouldBe false
      }
    }

    Seq(
      "2026-07-18T09:00:00Z" -> "You have 1 day left",
      "2026-07-19T09:00:00Z" -> "You have less than a day left"
    ).foreach { case (date, countdown) =>
      s"display '$countdown' for submission and reconciliation on $date" in {
        val callback = MonthlyReconciliationReportCallback(
          zReference = testZref,
          taxYear = "2026-27",
          month = 6,
          status = MonthlyReconciliationReportCallbackStatus("CALLBACK_RECEIVED", defaultResolvedAt),
          expiresAt = defaultWindowEnd
        )
        val app      = application(
          windowOpen = true,
          registrationDetails = Some(testRegistrationDetails),
          resolvedAt = Instant.parse(date),
          callbackResponse = Future.successful(Some(callback))
        )

        running(app) {
          val result = route(app, FakeRequest(GET, manageIsasEndpoint)).value
          val doc    = Jsoup.parse(contentAsString(result))

          status(result) shouldBe OK
          doc.text()       should include(s"$countdown to submit your monthly report.")
          doc.text()       should include(s"$countdown to download the full report.")
        }
      }
    }

    "show the reconciliation report for a received callback using its independent expiry countdown" in {
      val callbackDate = Instant.parse("2026-06-30T12:00:00Z")
      val callback     = MonthlyReconciliationReportCallback(
        zReference = testZref,
        taxYear = "2026-27",
        month = 6,
        status = MonthlyReconciliationReportCallbackStatus("CALLBACK_RECEIVED", callbackDate),
        expiresAt = Instant.parse("2026-07-12T23:59:59Z")
      )
      val app          = application(
        windowOpen = true,
        registrationDetails = Some(testRegistrationDetails),
        callbackResponse = Future.successful(Some(callback))
      )

      running(app) {
        val result = route(app, FakeRequest(GET, manageIsasEndpoint)).value
        val doc    = Jsoup.parse(contentAsString(result))

        status(result) shouldBe OK
        val heading = doc.select("h2.govuk-heading-m:contains(June reconciliation report)").first()
        heading.text()                      shouldBe "June reconciliation report"
        heading.nextElementSibling().text() shouldBe "Your submission from June has issues to resolve."
        val countdown = heading.nextElementSibling().nextElementSibling()
        countdown.text()                              shouldBe "You have 4 days to download the full report."
        countdown.select("a.govuk-link").attr("href") shouldBe "#"
        doc.text()                                      should include("You have 11 days left to submit your monthly report.")
        verify(mockReportingConnector).getLatestMonthlyReportCallback(eqTo(testZref))(any())
      }
    }

    "show a live reconciliation report when the reporting window is closed" in {
      val callback = MonthlyReconciliationReportCallback(
        zReference = testZref,
        taxYear = "2026-27",
        month = 6,
        status = MonthlyReconciliationReportCallbackStatus("CALLBACK_RECEIVED", defaultResolvedAt),
        expiresAt = Instant.parse("2026-07-12T23:59:59Z")
      )
      val app      = application(
        windowOpen = false,
        windowEnd = defaultResolvedAt.minusSeconds(12 * 60 * 60),
        registrationDetails = Some(testRegistrationDetails),
        callbackResponse = Future.successful(Some(callback))
      )

      running(app) {
        val result = route(app, FakeRequest(GET, manageIsasEndpoint)).value
        val doc    = Jsoup.parse(contentAsString(result))

        status(result)                                                                            shouldBe OK
        doc.select("h2:contains(June reconciliation report)").text()                              shouldBe "June reconciliation report"
        doc.select("h2:contains(June reconciliation report)").first().nextElementSibling().text() shouldBe
          "Your submission from June has issues to resolve."
        doc.text()                                                                                  should include("You have 4 days to download the full report.")
        doc.text()                                                                                  should include("Reporting period for July is closed.")
        doc.select("a.govuk-link:contains(download the full report)").attr("href")                shouldBe "#"
        doc.select(".govuk-notification-banner").isEmpty                                          shouldBe true
        doc.select("a:contains(upload your report)").isEmpty                                      shouldBe true
        val closedPeriod = doc.select("p:contains(Reporting period for July is closed.)").first()
        val templateLink = closedPeriod.nextElementSibling().select("a:contains(Download Excel template file)")
        templateLink.size()                                               shouldBe 1
        templateLink.text()                                               shouldBe "Download Excel template file"
        templateLink.first().parent().tagName()                           shouldBe "p"
        doc.select("ul a:contains(Download Excel template file)").isEmpty shouldBe true
        verify(mockReportingConnector).getLatestMonthlyReportCallback(eqTo(testZref))(any())
      }
    }

    "not show reconciliation report content when no callback is found" in {
      val app = application(
        windowOpen = true,
        registrationDetails = Some(testRegistrationDetails)
      )

      running(app) {
        val result = route(app, FakeRequest(GET, manageIsasEndpoint)).value
        val doc    = Jsoup.parse(contentAsString(result))

        status(result)                                           shouldBe OK
        doc.select("h2:contains(reconciliation report)").isEmpty shouldBe true
      }
    }

    "not show reconciliation report content when the callback lookup fails" in {
      val app = application(
        windowOpen = true,
        registrationDetails = Some(testRegistrationDetails),
        callbackResponse = Future.failed(new RuntimeException("Callback service unavailable"))
      )

      running(app) {
        val result = route(app, FakeRequest(GET, manageIsasEndpoint)).value
        val doc    = Jsoup.parse(contentAsString(result))

        status(result)                                           shouldBe OK
        doc.select("h2:contains(reconciliation report)").isEmpty shouldBe true
      }
    }

    "not show reconciliation report content when no callback is found and the reporting window is closed" in {
      val app = application(windowOpen = false, registrationDetails = Some(testRegistrationDetails))

      running(app) {
        val result = route(app, FakeRequest(GET, manageIsasEndpoint)).value
        val doc    = Jsoup.parse(contentAsString(result))

        status(result)                                           shouldBe OK
        doc.select("h2:contains(reconciliation report)").isEmpty shouldBe true
        verify(mockReportingConnector).getLatestMonthlyReportCallback(eqTo(testZref))(any())
      }
    }

    "show 'Submit report' as a plain heading, not a link" in {
      val app = application(windowOpen = true, registrationDetails = Some(testRegistrationDetails))

      running(app) {
        val result = route(app, FakeRequest(GET, manageIsasEndpoint)).value
        val doc    = Jsoup.parse(contentAsString(result))

        val heading = doc.select("h2:contains(Submit report)")
        heading.text()              shouldBe "Submit report"
        heading.select("a").isEmpty shouldBe true
      }
    }

    "show upload and template links when the window is open" in {
      val app = application(windowOpen = true, registrationDetails = Some(testRegistrationDetails))

      running(app) {
        val result = route(app, FakeRequest(GET, manageIsasEndpoint)).value
        val doc    = Jsoup.parse(contentAsString(result))

        val submitReportLink = doc.select("a:contains(upload your report)")
        submitReportLink.attr("href")                                 shouldBe monthlyReportSubmissionUrl
        doc.select("a:contains(download Excel template file)").size() shouldBe 1
        submitReportLink.first().parent().parent()                    shouldBe
          doc.select("a:contains(download Excel template file)").first().parent().parent()
      }
    }

    "show a standalone template link without an upload link when the window is closed and there is no report" in {
      val app = application(windowOpen = false, registrationDetails = Some(testRegistrationDetails))

      running(app) {
        val result = route(app, FakeRequest(GET, manageIsasEndpoint)).value
        val doc    = Jsoup.parse(contentAsString(result))

        doc.select(s"""a[href="$monthlyReportSubmissionUrl"]""").isEmpty shouldBe true
        doc.select("a:contains(upload your report)").isEmpty             shouldBe true
        val templateLink = doc.select("a:contains(Download Excel template file)")
        templateLink.size()                                               shouldBe 1
        templateLink.text()                                               shouldBe "Download Excel template file"
        templateLink.first().parent().tagName()                           shouldBe "p"
        doc.select("ul a:contains(Download Excel template file)").isEmpty shouldBe true
      }
    }

    "show the change-under-review warning when an ISA products change is under review" in {
      val underReview = testRegistrationDetails.copy(isaProductsChangeUnderReview = true)
      val app         = application(windowOpen = false, registrationDetails = Some(underReview))

      running(app) {
        val result = route(app, FakeRequest(GET, manageIsasEndpoint)).value
        val doc    = Jsoup.parse(contentAsString(result))

        doc.text()                                                                     should include("Change of circumstances")
        doc.text()                                                                     should include(
          "You changed the ISA products your organisation offers. This is being checked by HMRC."
        )
        doc.text()                                                                     should include(
          "You will not be able to make any further changes until HMRC have agreed to the current changes."
        )
        doc.text()                                                                     should include("You will receive a letter from HMRC once the changes have been approved.")
        doc.select("a:contains(Update information about your organisation)").isEmpty shouldBe true
      }
    }

    "show the change of circumstances link when no ISA products change is under review" in {
      val app = application(windowOpen = false, registrationDetails = Some(testRegistrationDetails))

      running(app) {
        val result = route(app, FakeRequest(GET, manageIsasEndpoint)).value
        val doc    = Jsoup.parse(contentAsString(result))

        doc.text()        should include("Change of circumstances")
        doc.text()        should include(
          "Only administrators can carry out any change of circumstances that relate to the organisation."
        )
        doc
          .select("a:contains(Update information about your organisation)")
          .attr("href") shouldBe changeInformationEndpoint
      }
    }

    "return an internal server error page when no registration is found" in {
      val app = application(windowOpen = false, registrationDetails = None)

      running(app) {
        val result = route(app, FakeRequest(GET, manageIsasEndpoint)).value

        status(result) shouldBe INTERNAL_SERVER_ERROR
      }
    }

    "return an internal server error page when the registration has no company name" in {
      val noCompanyName = testRegistrationDetails.copy(businessVerification = None)
      val app           = application(windowOpen = false, registrationDetails = Some(noCompanyName))

      running(app) {
        val result = route(app, FakeRequest(GET, manageIsasEndpoint)).value

        status(result) shouldBe INTERNAL_SERVER_ERROR
      }
    }

    "reflect an overridden reporting window end date, not the default declaration period" in {
      val overriddenWindowEnd = Instant.parse("2026-07-25T23:59:59Z")
      val app                 = application(
        windowOpen = true,
        registrationDetails = Some(testRegistrationDetails),
        windowEnd = overriddenWindowEnd
      )

      running(app) {
        val result = route(app, FakeRequest(GET, manageIsasEndpoint)).value
        val doc    = Jsoup.parse(contentAsString(result))

        doc.text()                                                  should include("It closes at 11:59pm on 25 July.")
        doc.text()                                                  should include("You have 17 days left to submit your monthly report.")
        doc.select(".govuk-notification-banner").text()             should include("You can upload your June report.")
        doc.select("a:contains(upload your report)").attr("href") shouldBe monthlyReportSubmissionUrl
        doc.text()                                                  should not include "19 July"
        doc.text()                                                  should not include "11 days left"
      }
    }

    "derive the reporting window and reporting period months from the overridden window end, not the local clock" in {
      val juneWindowEnd  = Instant.parse("2026-06-19T23:59:59Z")
      val juneResolvedAt = Instant.parse("2026-06-12T00:00:00Z")
      val app            = application(
        windowOpen = true,
        registrationDetails = Some(testRegistrationDetails),
        windowEnd = juneWindowEnd,
        resolvedAt = juneResolvedAt
      )

      running(app) {
        val result = route(app, FakeRequest(GET, manageIsasEndpoint)).value
        val doc    = Jsoup.parse(contentAsString(result))

        doc.text()                                                  should include("The reporting period for June is open. You can now:")
        doc.select(".govuk-notification-banner").text()             should include("You can upload your May report.")
        doc.select("a:contains(upload your report)").attr("href") shouldBe monthlyReportSubmissionUrl
        doc.text()                                                  should not include "July"
      }
    }

    "derive days remaining from resolvedAt, not the local clock, when the window is overridden to a different month" in {
      val juneResolvedAt = Instant.parse("2026-06-12T00:00:00Z")
      val juneWindowEnd  = Instant.parse("2026-06-19T23:59:59Z")
      val app            = application(
        windowOpen = true,
        registrationDetails = Some(testRegistrationDetails),
        windowEnd = juneWindowEnd,
        resolvedAt = juneResolvedAt
      )

      running(app) {
        val result = route(app, FakeRequest(GET, manageIsasEndpoint)).value
        val doc    = Jsoup.parse(contentAsString(result))

        doc.text() should include("You have 7 days left to submit your monthly report.")
      }
    }
  }
}
