package bijlicheck.billing

import org.junit.Test
import bijlicheck.billing.complaint.main as complaint
import bijlicheck.billing.prepaid.main as prepaid
import bijlicheck.billing.rights.main as rights
import bijlicheck.billing.savings.main as savings
import bijlicheck.billing.tariff.main as tariff
import bijlicheck.billing.usage.main as usage
import bijlicheck.billing.xray.main as xray

/** Runs each module's own checks, which throw on failure, as part of the Gradle build. */
class BillingTest {
    @Test fun tariffs() = tariff()
    @Test fun billXray() = xray()
    @Test fun usageTrends() = usage()
    @Test fun savingPlan() = savings()
    @Test fun complaintDraft() = complaint(emptyArray())
    @Test fun prepaidGuard() = prepaid()
    @Test fun disconnectionRights() = rights()
}
