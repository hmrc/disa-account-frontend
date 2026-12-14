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

import uk.gov.hmrc.auth.core.retrieve.Credentials
import uk.gov.hmrc.auth.core.{Enrolment, EnrolmentIdentifier, Enrolments}
import uk.gov.hmrc.disaaccountfrontend.models.CorrespondenceAddress
import uk.gov.hmrc.disaaccountfrontend.models.articles.FcaArticles
import uk.gov.hmrc.disaaccountfrontend.models.articles.FcaArticles.{FcaArticle14, FcaArticle64}
import uk.gov.hmrc.disaaccountfrontend.models.certificatesofauthority.FinancialOrganisation.{BuildingSociety, InsuranceCompany}
import uk.gov.hmrc.disaaccountfrontend.models.certificatesofauthority.{CertificatesOfAuthority, FinancialOrganisation}
import uk.gov.hmrc.disaaccountfrontend.models.isaproducts.InnovativeFinancialProduct.{CrowdFundedDebentures, PeertopeerLoansAndHave36hPermissions}
import uk.gov.hmrc.disaaccountfrontend.models.isaproducts.IsaProduct.{CashIsas, InnovativeFinanceIsas}
import uk.gov.hmrc.disaaccountfrontend.models.isaproducts.{InnovativeFinancialProduct, IsaProduct, IsaProducts}
import uk.gov.hmrc.disaaccountfrontend.models.liaisonofficers.LiaisonOfficerCommunication.{ByEmail, ByPhone}
import uk.gov.hmrc.disaaccountfrontend.models.liaisonofficers.{LiaisonOfficer, LiaisonOfficers}
import uk.gov.hmrc.disaaccountfrontend.models.registration.{BusinessVerification, OrganisationDetails, OrganisationEmail, RegistrationDetails}
import uk.gov.hmrc.disaaccountfrontend.models.signatories.{Signatories, Signatory}

import java.util.Locale
import java.util.concurrent.ThreadLocalRandom

trait TestData {

  val accountFrontendRoutePrefix: String = "/manage-isas-account"

  val clientSearchEndpoint         = s"$accountFrontendRoutePrefix/agent/client-search"
  val confirmClientEndpoint        = s"$accountFrontendRoutePrefix/agent/confirm-client"
  val canonicalClientZReference    = "Z010203"
  val unnormalisedClientZReference = s" ${canonicalClientZReference.toLowerCase(Locale.ROOT)} "
  val invalidClientZReference      = "Z12345"
  val invalidClientZReferences     = Seq(
    "Z123",
    invalidClientZReference,
    "Z1234567",
    "X1234",
    "Z12A4",
    "Z١٢٣٤",
    "Z12 34"
  )

  val notAuthorisedHeading = "You have not been authorised"
  val notEnrolledHeading   = "The organisation has not enrolled onto Manage ISAs"
  val returnToAccountText  = "Return to your agent services account"

  val testZref: String         = f"Z${ThreadLocalRandom.current().nextInt(10000)}%04d"
  val testCredentialId: String = "cred-1234"
  val testSessionId: String    = "session-1234"
  val testBearerToken: String  = "Bearer test-token"

  val testDisaEnrolmentKey: String         = "HMRC-DISA-ORG"
  val testAgentEnrolmentKey: String        = "HMRC-AS-AGENT"
  val testZReferenceIdentifierKey: String  = "ZREF"
  val testActivatedEnrolmentStatus: String = "Activated"
  val testProviderType: String             = "GovernmentGateway"

  val testEnrolments: Enrolments   = Enrolments(
    Set(
      Enrolment(
        testDisaEnrolmentKey,
        Seq(EnrolmentIdentifier(testZReferenceIdentifierKey, testZref)),
        testActivatedEnrolmentStatus
      )
    )
  )
  val testCredentials: Credentials = Credentials(testCredentialId, testProviderType)

  val testCorrespondenceAddress: CorrespondenceAddress = CorrespondenceAddress(
    addressLine1 = Some("1 Test Street"),
    addressLine2 = Some("Test Town"),
    addressLine3 = Some("Test County"),
    postCode = Some("AA1 1AA")
  )

  val testOrgTelephoneNumber: String       = "01642123456"
  val testOrganisationEmailAddress: String = "test@example.com"
  val testP2pPlatform: String              = "Platform r Us"
  val testP2pPlatformNumber: String        = "1234567"
  val testCompanyName: String              = "Test Company Ltd"

  val testRegistrationDetails: RegistrationDetails = RegistrationDetails(
    businessVerification = Some(BusinessVerification(companyName = Some(testCompanyName))),
    organisationDetails = Some(
      OrganisationDetails(
        correspondenceAddress = Some(testCorrespondenceAddress),
        orgTelephoneNumber = Some(testOrgTelephoneNumber)
      )
    ),
    organisationEmail = Some(
      OrganisationEmail(organisationEmail = Some(testOrganisationEmailAddress))
    )
  )

  val testIsaProductSelections: Seq[IsaProduct] = Seq(CashIsas, InnovativeFinanceIsas)

  val testInnovativeFinancialProductSelections: Seq[InnovativeFinancialProduct] =
    Seq(PeertopeerLoansAndHave36hPermissions, CrowdFundedDebentures)

  val testRegistrationDetailsWithInnovativeFinanceIsa: RegistrationDetails =
    testRegistrationDetails.copy(
      isaProducts = Some(
        IsaProducts(
          isaProducts = Some(testIsaProductSelections),
          innovativeFinancialProducts = Some(testInnovativeFinancialProductSelections),
          p2pPlatform = Some(testP2pPlatform),
          p2pPlatformNumber = Some(testP2pPlatformNumber)
        )
      )
    )

  val testFinancialOrganisationSelections: Seq[FinancialOrganisation] =
    Seq(BuildingSociety, InsuranceCompany)
  val testFcaArticlesCheckedBoxes: Seq[FcaArticles]                   = Seq(FcaArticle14, FcaArticle64)

  val testName: String                     = "Jane Smith"
  val testEmail: String                    = "jane.smith@example.com"
  val testLiaisonOfficerId: String         = "liaison-officer-1"
  val testLiaisonOfficer                   = LiaisonOfficer(
    id = testLiaisonOfficerId,
    fullName = Some(testName),
    phoneNumber = Some("07777777777"),
    communication = Set(ByEmail, ByPhone),
    email = Some(testEmail)
  )
  val testLiaisonOfficers: LiaisonOfficers = LiaisonOfficers(
    Seq(testLiaisonOfficer)
  )

  val testSignatoryId: String       = "signatory-1"
  val testSignatoryJobTitle: String = "Director"
  val testSignatoryEmail: String    = "signatory@example.com"

  val testSignatories: Signatories = Signatories(
    Seq(
      Signatory(
        id = testSignatoryId,
        fullName = Some(testName),
        jobTitle = Some(testSignatoryJobTitle),
        email = Some(testSignatoryEmail)
      )
    )
  )

  val testRegistrationDetailsWithFinancialOrganisation: RegistrationDetails =
    testRegistrationDetailsWithInnovativeFinanceIsa.copy(
      certificatesOfAuthority = Some(
        CertificatesOfAuthority(
          fcaArticles = Some(testFcaArticlesCheckedBoxes),
          financialOrganisation = Some(testFinancialOrganisationSelections)
        )
      ),
      liaisonOfficers = Some(testLiaisonOfficers),
      signatories = Some(testSignatories)
    )

  val testRegistrationDetailsWithSignatories: RegistrationDetails =
    testRegistrationDetailsWithFinancialOrganisation.copy(
      signatories = Some(testSignatories)
    )
}
