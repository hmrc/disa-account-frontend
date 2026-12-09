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

import org.bson.conversions.Bson
import org.mongodb.scala.bson.BsonDocument
import org.mongodb.scala.model.*
import play.api.libs.json.Json
import uk.gov.hmrc.disaaccountfrontend.config.AppConfig
import uk.gov.hmrc.disaaccountfrontend.models.{SessionUpdates, UserAnswers}
import uk.gov.hmrc.mongo.MongoComponent
import uk.gov.hmrc.mongo.play.json.PlayMongoRepository

import java.time.{Clock, Instant}
import java.util.concurrent.TimeUnit
import javax.inject.{Inject, Singleton}
import scala.concurrent.{ExecutionContext, Future}

@Singleton
class UserAnswersRepository @Inject() (
  mongoComponent: MongoComponent,
  appConfig: AppConfig,
  clock: Clock
)(implicit ec: ExecutionContext)
    extends PlayMongoRepository[UserAnswers](
      collectionName = "user-answers",
      mongoComponent = mongoComponent,
      domainFormat = UserAnswers.format,
      indexes = Seq(
        IndexModel(
          Indexes.ascending("lastUpdated"),
          IndexOptions()
            .name("lastUpdatedIdx")
            .expireAfter(appConfig.cacheTtl, TimeUnit.SECONDS)
        )
      ),
      replaceIndexes = true
    ) {

  private def byId(id: String) = Filters.equal("id", id)

  def get(id: String): Future[Option[UserAnswers]] =
    collection.find(byId(id)).headOption()

  def getPendingClientZReference(id: String): Future[Option[String]] =
    collection.find(activeSession(id)).headOption().map(_.flatMap(_.pendingClientZReference))

  def setPendingClientZReference(id: String, zReference: String): Future[Unit] =
    collection
      .updateOne(
        byId(id),
        Updates.combine(
          Updates.set("pendingClientZReference", zReference),
          Updates.set("lastUpdated", clock.instant()),
          // Concurrent first searches for the same session must share a Mongo document ID.
          Updates.setOnInsert("_id", id),
          Updates.setOnInsert("updates", BsonDocument(Json.toJson(SessionUpdates()).toString))
        ),
        UpdateOptions().upsert(true)
      )
      .toFuture()
      .map(_ => ())

  def clearPendingClientZReference(id: String, zReference: String): Future[Unit] =
    collection
      .updateOne(
        Filters.and(byId(id), Filters.equal("pendingClientZReference", zReference)),
        Updates.unset("pendingClientZReference")
      )
      .toFuture()
      .map(_ => ())

  private def activeSession(id: String): Bson = {
    // Mongo's TTL cleanup is asynchronous. Use the same cutoff when reading a pending answer.
    val cutoff = clock.instant().minusSeconds(appConfig.cacheTtl)
    Filters.and(byId(id), Filters.gt("lastUpdated", cutoff))
  }

  def set(answers: UserAnswers): Future[Boolean] = {
    val updated = answers.copy(lastUpdated = Instant.now(clock))
    collection
      .replaceOne(byId(updated.id), updated, ReplaceOptions().upsert(true))
      .toFuture()
      .map(_.wasAcknowledged())
  }

  def clear(id: String): Future[Boolean] =
    collection
      .deleteOne(byId(id))
      .toFuture()
      .map(_.wasAcknowledged())
}
