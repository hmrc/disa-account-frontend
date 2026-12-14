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

package forms

import uk.gov.hmrc.disaaccountfrontend.forms.ClientZReferenceFormProvider
import uk.gov.hmrc.disaaccountfrontend.validators.RegexZReferenceValidator
import utils.BaseUnitSpec

class ClientZReferenceFormProviderSpec extends BaseUnitSpec {

  private val validator = new RegexZReferenceValidator
  private val form      = new ClientZReferenceFormProvider(validator)()

  "ClientZReferenceFormProvider" should {
    "bind four- and six-digit references, including leading zeroes" in
      Seq("Z0123", canonicalClientZReference).foreach { reference =>
        form.bind(Map("zReference" -> reference)).value shouldBe Some(reference)
      }

    "normalise surrounding whitespace and lowercase Z" in {
      form.bind(Map("zReference" -> unnormalisedClientZReference)).value shouldBe Some(canonicalClientZReference)
    }

    "report a missing or blank reference" in
      Seq(Map.empty[String, String], Map("zReference" -> "  ")).foreach { data =>
        form.bind(data).errors.map(_.message) shouldBe Seq("agent.search.error.required")
      }

    "reject other lengths, letters, non-ASCII digits and embedded spaces" in
      invalidClientZReferences.foreach { reference =>
        form.bind(Map("zReference" -> reference)).errors.map(_.message) shouldBe Seq("agent.search.error.invalid")
      }
  }

  "RegexZReferenceValidator" should {
    "validate canonical references and handle null" in {
      validator.isValid("Z1234")   shouldBe true
      validator.isValid("Z123456") shouldBe true
      validator.isValid(" z1234 ") shouldBe false
      validator.isValid(null)      shouldBe false
      validator.normalise(null)    shouldBe None
    }
  }
}
