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

package models

import play.api.libs.json.*
import uk.gov.hmrc.disaaccountfrontend.models.AnswerUpdate.*
import uk.gov.hmrc.disaaccountfrontend.models.ChangeInformationSelection.{AuthorisedUsers, OrganisationInformation}
import uk.gov.hmrc.disaaccountfrontend.models.certificatesofauthority.FinancialOrganisation.{Bank, BuildingSociety}
import uk.gov.hmrc.disaaccountfrontend.models.signatories.{Signatories, Signatory}
import uk.gov.hmrc.disaaccountfrontend.models.liaisonofficers.{LiaisonOfficer, LiaisonOfficers}
import uk.gov.hmrc.disaaccountfrontend.models.{Answers, SessionUpdates}
import utils.BaseUnitSpec

class SessionUpdatesSpec extends BaseUnitSpec {

  private val updatedOrgTelephoneNumber = "07777777777"

  "SessionUpdates" should {

    "round-trip typed updates through JSON" in {
      val sessionUpdates = SessionUpdates(
        correspondenceAddress = Assign(testCorrespondenceAddress),
        isaProducts = Assign(Seq.empty),
        financialOrganisation = Assign(Seq(Bank)),
        signatories = Assign(testSignatories),
        liaisonOfficers = Assign(testLiaisonOfficers),
        changeInformationSelections = Assign(Seq(OrganisationInformation, AuthorisedUsers)),
        p2pPlatform = Clear
      )

      Json.toJson(sessionUpdates).validate[SessionUpdates] shouldBe JsSuccess(sessionUpdates)
    }

    "default missing fields to unchanged" in {
      Json.obj().validate[SessionUpdates] shouldBe JsSuccess(SessionUpdates())
    }

    "read legacy cached values as set and legacy nulls as unchanged" in {
      val legacyJson = Json.obj(
        "correspondenceAddress"       -> Json.toJson(testCorrespondenceAddress),
        "organisationTelephoneNumber" -> JsNull,
        "p2pPlatform"                 -> testP2pPlatform
      )

      legacyJson.validate[SessionUpdates] shouldBe JsSuccess(
        SessionUpdates(
          correspondenceAddress = Assign(testCorrespondenceAddress),
          organisationTelephoneNumber = Unchanged,
          p2pPlatform = Assign(testP2pPlatform)
        )
      )
    }

    "reject an unknown state in a cached field update" in {
      val json = Json.obj("tradingName" -> Json.obj("state" -> "unexpected", "value" -> "Updated name"))

      json.validate[SessionUpdates] shouldBe JsError(
        JsPath \ "tradingName" \ "state",
        "Unknown answer update state: unexpected"
      )
    }

    "apply typed updates to an answer snapshot" in {
      val answers          = Answers(
        correspondenceAddress = Some(testCorrespondenceAddress),
        organisationTelephoneNumber = Some(testOrgTelephoneNumber),
        financialOrganisation = Some(Seq(BuildingSociety)),
        signatories = Some(testSignatories),
        p2pPlatform = Some(testP2pPlatform)
      )
      val updatedSignatory = Signatory(testSignatoryId, fullName = Some("Updated Name"))
      val updates          = SessionUpdates(
        organisationTelephoneNumber = Assign(updatedOrgTelephoneNumber),
        financialOrganisation = Assign(Seq(Bank)),
        signatories = Assign(Signatories(Seq(updatedSignatory))),
        liaisonOfficers = Assign(LiaisonOfficers(Seq(LiaisonOfficer("new-id", Some("New Name"))))),
        p2pPlatform = Clear
      )

      updates.getUpdatedEffectiveAnswers(answers) shouldBe Answers(
        correspondenceAddress = Some(testCorrespondenceAddress),
        organisationTelephoneNumber = Some(updatedOrgTelephoneNumber),
        financialOrganisation = Some(Seq(Bank)),
        signatories = Some(Signatories(Seq(updatedSignatory))),
        liaisonOfficers = Some(LiaisonOfficers(Seq(LiaisonOfficer("new-id", Some("New Name")))))
      )
    }
  }
}
