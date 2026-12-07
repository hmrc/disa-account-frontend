import sbt.Setting
import scoverage.ScoverageKeys

object CodeCoverageSettings {

  private val excludedPackages: Seq[String] = Seq(
    "<empty>",
    ".*\\$anon.*",
    "Reverse.*",
    "app.*",
    "prod.*",
    ".*Routes.*",
    "testOnly.*",
    "testOnlyDoNotUseInAppConf.*",
    "uk.gov.hmrc.BuildInfo",
    "uk.gov.hmrc.disaaccountfrontend.models.CorrespondenceAddress",
    "uk.gov.hmrc.disaaccountfrontend.models.certificatesofauthority.CertificatesOfAuthority",
    "uk.gov.hmrc.disaaccountfrontend.models.emailverification.SendEmailVerificationCodeRequest",
    "uk.gov.hmrc.disaaccountfrontend.models.emailverification.VerifyEmailCodeRequest",
    "uk.gov.hmrc.disaaccountfrontend.models.isaproducts.IsaProducts",
    "uk.gov.hmrc.disaaccountfrontend.models.registration.BusinessVerification",
    "uk.gov.hmrc.disaaccountfrontend.models.registration.OrganisationDetails",
    "uk.gov.hmrc.disaaccountfrontend.models.registration.OrganisationEmail"
  )

  val settings: Seq[Setting[?]] = Seq(
    ScoverageKeys.coverageExcludedPackages := excludedPackages.mkString(";"),
    ScoverageKeys.coverageMinimumStmtTotal := 90,
    ScoverageKeys.coverageFailOnMinimum := true,
    ScoverageKeys.coverageHighlighting := true
  )
}
