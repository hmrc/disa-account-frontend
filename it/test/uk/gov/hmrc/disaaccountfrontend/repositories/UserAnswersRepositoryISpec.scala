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

package uk.gov.hmrc.disaaccountfrontend.repositories

import org.mockito.Mockito.when
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.scalatestplus.mockito.MockitoSugar
import uk.gov.hmrc.disaaccountfrontend.config.AppConfig
import uk.gov.hmrc.disaaccountfrontend.models.AnswerUpdate.Assign
import uk.gov.hmrc.disaaccountfrontend.models.{SessionUpdates, UserAnswers}
import uk.gov.hmrc.mongo.test.{CleanMongoCollectionSupport, PlayMongoRepositorySupport}
import utils.TestData

import java.time.{Clock, Instant}
import java.time.temporal.ChronoUnit
import scala.concurrent.ExecutionContext.Implicits.global
import scala.concurrent.duration.*

class UserAnswersRepositoryISpec
    extends AnyWordSpec
    with Matchers
    with MockitoSugar
    with PlayMongoRepositorySupport[UserAnswers]
    with CleanMongoCollectionSupport
    with TestData {

  override implicit val patienceConfig: PatienceConfig = PatienceConfig(5.seconds, 100.millis)

  private val sessionId   = testSessionId
  private val reference   = canonicalClientZReference
  private val replacement = testZref
  private val cacheTtl    = 900L
  private val clock       = mock[Clock]
  private val config      = mock[AppConfig]
  private val now         = Instant.now().truncatedTo(ChronoUnit.MILLIS)

  when(config.cacheTtl).thenReturn(cacheTtl)

  override protected val repository: UserAnswersRepository =
    new UserAnswersRepository(mongoComponent, config, clock)

  override protected def beforeEach(): Unit = {
    super.beforeEach()
    when(clock.instant()).thenReturn(now)
  }

  "UserAnswersRepository pending client reference" should {

    "create a readable session document with default answers on the first search" in {
      repository.getPendingClientZReference(sessionId).futureValue shouldBe None

      repository.setPendingClientZReference(sessionId, reference).futureValue

      repository.get(sessionId).futureValue                                  shouldBe Some(
        UserAnswers(sessionId, lastUpdated = now, pendingClientZReference = Some(reference))
      )
      repository.getPendingClientZReference("different-session").futureValue shouldBe None
    }

    "refresh the timestamp and preserve existing answers when setting the pending reference" in {
      val updates = SessionUpdates(tradingName = Assign("Existing Trading Name"))
      repository.set(UserAnswers(sessionId, updates)).futureValue shouldBe true
      val searchedAt = now.plusSeconds(10)
      when(clock.instant()).thenReturn(searchedAt)

      repository.setPendingClientZReference(sessionId, reference).futureValue

      repository.get(sessionId).futureValue shouldBe Some(
        UserAnswers(sessionId, updates, searchedAt, Some(reference))
      )
    }

    "hide a pending reference at the TTL boundary even when Mongo still holds the record" in {
      repository.setPendingClientZReference(sessionId, reference).futureValue
      when(clock.instant()).thenReturn(now.plusSeconds(cacheTtl - 1))

      repository.getPendingClientZReference(sessionId).futureValue shouldBe Some(reference)
      when(clock.instant()).thenReturn(now.plusSeconds(cacheTtl))

      repository.getPendingClientZReference(sessionId).futureValue             shouldBe None
      repository.get(sessionId).futureValue.flatMap(_.pendingClientZReference) shouldBe Some(reference)
    }

    "clear only the expected reference and preserve the session and answers" in {
      val updates = SessionUpdates(tradingName = Assign("Existing Trading Name"))
      repository.set(UserAnswers(sessionId, updates)).futureValue shouldBe true
      repository.setPendingClientZReference(sessionId, reference).futureValue
      repository.setPendingClientZReference(sessionId, replacement).futureValue

      repository.clearPendingClientZReference(sessionId, reference).futureValue
      repository.getPendingClientZReference(sessionId).futureValue shouldBe Some(replacement)

      repository.clearPendingClientZReference(sessionId, replacement).futureValue
      repository.get(sessionId).futureValue shouldBe Some(UserAnswers(sessionId, updates, now))
    }
  }
}
