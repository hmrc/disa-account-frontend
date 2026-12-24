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

package uk.gov.hmrc.disaaccountfrontend.config

import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import javax.inject.{Inject, Singleton}
import play.api.Configuration
import uk.gov.hmrc.play.bootstrap.config.ServicesConfig

@Singleton
class AppConfig @Inject() (config: Configuration, servicesConfig: ServicesConfig) {

  val welshLanguageSupportEnabled: Boolean =
    config.getOptional[Boolean]("features.welsh-language-support").getOrElse(false)

  lazy val disaAccountBaseUrl: String = servicesConfig.baseUrl(serviceName = "disa-account")

  lazy val emailVerificationBaseUrl: String = servicesConfig.baseUrl(serviceName = "email-verification")

  lazy val disaReturnsSubmissionBaseUrl: String = servicesConfig.baseUrl(serviceName = "disa-returns-submission")

  lazy val disaReportingBaseUrl: String = servicesConfig.baseUrl(serviceName = "disa-reporting")

  lazy val internalAuthService: String = servicesConfig.baseUrl(serviceName = "internal-auth")

  val internalAuthToken: String = config.get[String]("internal-auth.token")

  val appName: String = config.get[String]("appName")

  val loginUrl: String           = config.get[String]("urls.login")
  val loginContinueUrl: String   = config.get[String]("urls.loginContinue")
  val signOutUrl: String         = config.get[String]("urls.signOut")
  val signOutContinueUrl: String = config.get[String]("urls.signOutContinue")

  lazy val signInUrl: String =
    s"$loginUrl?continue=${URLEncoder.encode(loginContinueUrl, StandardCharsets.UTF_8)}"

  lazy val monthlyReportSubmissionUrl: String =
    s"${servicesConfig.baseUrl(serviceName = "disa-returns-frontend")}/submit-manage-isas-return/monthly-report-submission"

  lazy val agentServicesAccountUrl: String = {
    val serviceName = "agent-services-account-frontend"
    val path        = "/agent-services-account/home"
    if (servicesConfig.getConfBool(s"$serviceName.use-relative-url", false)) path
    else s"${servicesConfig.baseUrl(serviceName)}$path"
  }

  val timeout: Int   = config.get[Int]("timeout-dialog.timeout")
  val countdown: Int = config.get[Int]("timeout-dialog.countdown")

  val manageIsaEnrolmentKey: String     = config.get[String]("enrolments.manageIsa")
  val zrefIdentifierKey: String         = config.get[String]("enrolments.zrefIdentifierKey")
  val agentEnrolmentKey: String         = config.get[String]("enrolments.agent")
  val registeredIsaManagersUrl: String  = config.get[String]("urls.external.registeredIsaManagers")
  val p2pLoansInformationUrl: String    = config.get[String]("urls.external.p2pLoansInformation")
  val isaManagerApplicationsUrl: String = config.get[String]("urls.external.isaManagerApplications")

  val cacheTtl: Long = config.get[Long]("cache.ttlInSeconds")

  val maxSignatories: Int     = config.get[Int]("max-signatories")
  val maxLiaisonOfficers: Int = config.get[Int]("max-liaison-officers")
}
