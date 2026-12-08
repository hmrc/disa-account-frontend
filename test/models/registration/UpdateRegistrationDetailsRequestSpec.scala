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

package models.registration

import play.api.libs.json.{JsSuccess, Json}
import uk.gov.hmrc.disaaccountfrontend.models.Answers
import uk.gov.hmrc.disaaccountfrontend.models.registration.UpdateRegistrationDetailsRequest
import utils.BaseUnitSpec

class UpdateRegistrationDetailsRequestSpec extends BaseUnitSpec {

  "UpdateRegistrationDetailsRequest" should {

    "serialise the effective answers to the registration update JSON" in {
      val request      = UpdateRegistrationDetailsRequest(
        Answers(
          correspondenceAddress = Some(testCorrespondenceAddress),
          organisationTelephoneNumber = Some(testOrgTelephoneNumber),
          tradingName = Some("Updated trading name"),
          isaProducts = Some(testIsaProductSelections),
          innovativeFinancialProducts = Some(testInnovativeFinancialProductSelections),
          p2pPlatform = Some(testP2pPlatform),
          p2pPlatformNumber = Some(testP2pPlatformNumber),
          fcaArticles = Some(testFcaArticlesCheckedBoxes),
          organisationEmailAddress = Some(testOrganisationEmailAddress),
          organisationEmailVerified = Some(false),
          financialOrganisation = Some(testFinancialOrganisationSelections),
          signatories = Some(testSignatories),
          liaisonOfficers = Some(testLiaisonOfficers)
        )
      )
      val expectedJson = Json.obj(
        "correspondenceAddress"       -> Json.toJson(testCorrespondenceAddress),
        "organisationTelephoneNumber" -> testOrgTelephoneNumber,
        "tradingName"                 -> "Updated trading name",
        "isaProducts"                 -> Json.arr("cashIsas", "innovativeFinanceIsas"),
        "innovativeFinancialProducts" -> Json.arr("peerToPeerLoansAndHave36HPermissions", "crowdfundedDebentures"),
        "p2pPlatform"                 -> testP2pPlatform,
        "p2pPlatformNumber"           -> testP2pPlatformNumber,
        "fcaArticles"                 -> Json.arr("article14", "article64"),
        "organisationEmailAddress"    -> testOrganisationEmailAddress,
        "organisationEmailVerified"   -> false,
        "financialOrganisation"       -> Json.arr("buildingSociety", "insuranceCompany"),
        "signatories"                 -> Json.toJson(testSignatories),
        "liaisonOfficers"             -> Json.toJson(testLiaisonOfficers)
      )

      Json.toJson(request)                                    shouldBe expectedJson
      expectedJson.validate[UpdateRegistrationDetailsRequest] shouldBe JsSuccess(request)
    }
  }
}
