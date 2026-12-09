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

package utils

trait TestEndpoints {

  private val accountFrontendRoutePrefix: String = "/manage-isas-account"

  val changeInformationEndpoint: String                 = s"$accountFrontendRoutePrefix/change-information"
  val changeProductsEndpoint: String                    = s"$accountFrontendRoutePrefix/change-products"
  val enterYourOrganisationAddressEndpoint: String      =
    s"$accountFrontendRoutePrefix/enter-your-organisation-address"
  val organisationTelephoneNumberEndpoint: String       =
    s"$accountFrontendRoutePrefix/organisation-telephone-number"
  val tradingNameEndpoint: String                       = s"$accountFrontendRoutePrefix/trading-name"
  val innovativeFinancialProductsEndpoint: String       =
    s"$accountFrontendRoutePrefix/innovative-financial-products"
  val peerToPeerPlatformEndpoint: String                = s"$accountFrontendRoutePrefix/peer-to-peer-loans"
  val peerToPeerPlatformNumberEndpoint: String          = s"$accountFrontendRoutePrefix/fca-platform-number"
  val organisationEmailAddressEndpoint: String          = s"$accountFrontendRoutePrefix/organisation-email-address"
  val emailVerificationCodeEndpoint: String             = s"$accountFrontendRoutePrefix/email-verification-code"
  val requestNewCodeEndpoint: String                    = s"$accountFrontendRoutePrefix/request-new-code"
  val financialOrganisationEndpoint: String             = s"$accountFrontendRoutePrefix/financial-organisation"
  val signatoryNameEndpoint: String                     = s"$accountFrontendRoutePrefix/signatory-name"
  val changeSignatoryNameEndpoint: String               = s"$accountFrontendRoutePrefix/change-signatory-name"
  val signatoryJobTitleEndpoint: String                 = s"$accountFrontendRoutePrefix/signatory-job-title"
  val changeSignatoryJobTitleEndpoint: String           =
    s"$accountFrontendRoutePrefix/change-signatory-job-title"
  val checkSignatoryDetailsEndpoint: String             = s"$accountFrontendRoutePrefix/check-signatory-details"
  val addedSignatoriesEndpoint: String                  = s"$accountFrontendRoutePrefix/added-signatories"
  val removeSignatoryEndpoint: String                   = s"$accountFrontendRoutePrefix/remove-signatory"
  val liaisonOfficerNameEndpoint: String                = s"$accountFrontendRoutePrefix/liaison-officer-name"
  val changeLiaisonOfficerNameEndpoint: String          = s"$accountFrontendRoutePrefix/change-liaison-officer-name"
  val liaisonOfficerEmailEndpoint: String               = s"$accountFrontendRoutePrefix/liaison-officer-email"
  val changeLiaisonOfficerEmailEndpoint: String         = s"$accountFrontendRoutePrefix/change-liaison-officer-email"
  val liaisonOfficerPhoneNumberEndpoint: String         =
    s"$accountFrontendRoutePrefix/liaison-officer-phone-number"
  val changeLiaisonOfficerPhoneNumberEndpoint: String   =
    s"$accountFrontendRoutePrefix/change-liaison-officer-phone-number"
  val liaisonOfficerCommunicationEndpoint: String       =
    s"$accountFrontendRoutePrefix/liaison-officer-communication"
  val changeLiaisonOfficerCommunicationEndpoint: String =
    s"$accountFrontendRoutePrefix/change-liaison-officer-communication"
  val addedLiaisonOfficerEndpoint: String               = s"$accountFrontendRoutePrefix/added-liaison-officers"
  val removeLiaisonOfficerEndpoint: String              = s"$accountFrontendRoutePrefix/remove-liaison-officer"
  val checkLiaisonOfficerDetailsEndpoint: String        = s"$accountFrontendRoutePrefix/check-added-liaison-officer"
  val changeOfCircumstancesEndpoint: String             = s"$accountFrontendRoutePrefix/change-of-circumstances"
  val declarationForChangesEndpoint: String             = s"$accountFrontendRoutePrefix/declaration-for-changes"
  val changesCompletedEndpoint: String                  = s"$accountFrontendRoutePrefix/changes-completed"
  val manageIsasEndpoint: String                        = s"$accountFrontendRoutePrefix/manage-isas"
  val fcaArticlesEndpoint: String                       = s"$accountFrontendRoutePrefix/fca-articles"
  val keepAliveEndpoint: String                         = s"$accountFrontendRoutePrefix/refresh-session"
  val signOutEndpoint: String                           = s"$accountFrontendRoutePrefix/sign-out"
  val signedOutEndpoint: String                         = s"$accountFrontendRoutePrefix/signed-out"
  val customRedirectEndpoint: String                    = "/custom-redirect"

  val authLoginStubSignInEndpoint: String  = "http://localhost:9949/auth-login-stub/gg-sign-in"
  val loginContinueEndpoint: String        =
    "http://localhost:12107/disa-account-frontend/enter-your-organisation-address"
  val basGatewaySignOutEndpoint: String    = "http://localhost:9553/bas-gateway/sign-out-without-state"
  val signOutContinueEndpoint: String      = s"http://localhost:12104$signedOutEndpoint"
  val disaAccountBaseUrl: String           = "http://localhost:12105"
  val emailVerificationBaseUrl: String     = "http://localhost:9891"
  val disaReturnsSubmissionBaseUrl: String = "http://localhost:12103"

  def disaAccountRegistrationEndpoint(zReference: String): String =
    s"$disaAccountBaseUrl/disa-account/registration/$zReference"

  def reportingWindowStatusEndpoint(zReference: String): String =
    s"$disaReturnsSubmissionBaseUrl/disa-returns-submission/monthly/$zReference/reporting-status"

  val emailVerificationSendCodeEndpoint: String =
    s"$emailVerificationBaseUrl/email-verification/v2/send-code"

  val emailVerificationVerifyCodeEndpoint: String =
    s"$emailVerificationBaseUrl/email-verification/v2/verify-code"

  def liaisonOfficerNameEndpointFor(id: String): String = s"$liaisonOfficerNameEndpoint?id=$id"

  def changeLiaisonOfficerNameEndpointFor(id: String): String = s"$changeLiaisonOfficerNameEndpoint?id=$id"

  def liaisonOfficerEmailEndpointFor(id: String): String = s"$liaisonOfficerEmailEndpoint?id=$id"

  def changeLiaisonOfficerEmailEndpointFor(id: String): String = s"$changeLiaisonOfficerEmailEndpoint?id=$id"

  def liaisonOfficerPhoneNumberEndpointFor(id: String): String = s"$liaisonOfficerPhoneNumberEndpoint?id=$id"

  def changeLiaisonOfficerPhoneNumberEndpointFor(id: String): String =
    s"$changeLiaisonOfficerPhoneNumberEndpoint?id=$id"

  def liaisonOfficerCommunicationEndpointFor(id: String): String =
    s"$liaisonOfficerCommunicationEndpoint?id=$id"

  def changeLiaisonOfficerCommunicationEndpointFor(id: String): String =
    s"$changeLiaisonOfficerCommunicationEndpoint?id=$id"
}
