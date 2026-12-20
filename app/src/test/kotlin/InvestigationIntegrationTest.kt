package bijlicheck.vision.records

import bijlicheck.vision.bill.BillEntry
import bijlicheck.vision.bill.BillField
import bijlicheck.vision.bill.Supply
import bijlicheck.vision.bill.Utility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

/** Feeds the M2 bill from tgspdcl_ground_truth.json through the real engine. */
class InvestigationIntegrationTest {

    /** M2 bill: meter 6301189, 158 units, ₹839, single phase, 30 days ending 2026-12-06. */
    private fun m2Entry() = BillEntry(
        mapOf(
            BillField.METER to "6301189",
            BillField.FROM to "06-11-2026",
            BillField.TO to "06-12-2026",
            BillField.UNITS to "158",
            BillField.LOAD to "1",
            BillField.PAYABLE to "839",
            BillField.ENERGY to "618.40",
            BillField.FIXED to "19.40",
            BillField.CUSTOMER to "90.00",
            BillField.TAXES to "9.48",
            BillField.ARREARS to "0.00",
            BillField.PP_TRUE_UP to "102.00"
        ),
        Utility.APEPDCL,
        Supply.HOME,
        threePhase = false,
        corporationArea = false,
        actualReading = true,
        everyCharge = true
    )

    private fun m2Saved() = SavedBill("bill-m2", m2Entry())

    @Test
    fun `M2 bill reaches real diagnosis with no prior bill`() {
        val saved = m2Saved()
        val input = InvestigationInput(saved)

        val result = investigate(input)

        // Step 1: Bill period is parsed
        assertNotNull("current period should be parsed", result.current)
        assertEquals(30, result.current!!.days)
        assertEquals(BigDecimal("158").setScale(10), result.current!!.kWh.setScale(10))

        // Step 2: Findings are produced
        assertTrue("should have at least one finding", result.findings.isNotEmpty())

        // Step 3: Without prior bill, the engine asks for a previous bill
        val missingPrior = result.findings.any {
            it.cause == Cause.INSUFFICIENT_EVIDENCE && it.action == NextAction.ADD_PREVIOUS_BILL
        }
        assertTrue("should note missing prior bill", missingPrior)

        // Step 4: The engine prioritises the PP true-up charge for review
        assertEquals(NextAction.REVIEW_CHARGES, result.nextAction)

        // Step 5: Bill check enriches the result
        val enriched = result.withBillCheck(input)
        assertNotNull("billCheck should be populated when bill is ready", enriched.billCheck)
    }

    @Test
    fun `M2 bill with prior bill shows comparison findings`() {
        val current = m2Saved()

        // Prior: same meter, earlier period, lower consumption
        val priorEntry = BillEntry(
            mapOf(
                BillField.METER to "6301189",
                BillField.FROM to "07-10-2026",
                BillField.TO to "06-11-2026",
                BillField.UNITS to "120",
                BillField.LOAD to "1",
                BillField.PAYABLE to "550",
                BillField.ENERGY to "400.00",
                BillField.FIXED to "10.00",
                BillField.CUSTOMER to "70.00",
                BillField.TAXES to "7.20",
                BillField.ARREARS to "0.00"
            ),
            Utility.APEPDCL,
            Supply.HOME,
            threePhase = false,
            corporationArea = false,
            actualReading = true,
            everyCharge = true
        )
        val prior = SavedBill("bill-m2-prior", priorEntry)

        val input = InvestigationInput(current, listOf(prior))

        val result = investigate(input)

        // Both periods parsed
        assertNotNull("current period should be parsed", result.current)
        assertNotNull("prior period should be parsed", result.previous)

        // Consumption comparison findings
        val hasComparison = result.findings.any {
            it.cause == Cause.CONSUMPTION || it.cause == Cause.LONGER_PERIOD
        }
        assertTrue("should find consumption or period change", hasComparison)

        // Enrich with checkBill
        val enriched = result.withBillCheck(input)
        assertNotNull("billCheck should be populated", enriched.billCheck)
    }

    @Test
    fun `incomplete bill returns insufficient evidence`() {
        // Bill without FROM date — cannot compute period
        val incomplete = BillEntry(
            mapOf(
                BillField.METER to "6301189",
                BillField.TO to "06-12-2026",
                BillField.UNITS to "158"
            ),
            null, null, null, null, null, null
        )
        val saved = SavedBill("bill-incomplete", incomplete)
        val result = investigate(InvestigationInput(saved))

        assertTrue("current period should be null", result.current == null)
        val finding = result.findings.firstOrNull { it.cause == Cause.INSUFFICIENT_EVIDENCE }
        assertNotNull("should have insufficient evidence finding", finding)
        assertEquals(NextAction.COMPLETE_BILL, result.nextAction)
    }

    @Test
    fun `usageChanges helper builds from app answers`() {
        val changes = usageChanges("Geyser", true)
        assertEquals(2, changes.size)
        assertEquals("Geyser", changes[0].appliance)
        assertEquals("General use", changes[1].appliance)

        val none = usageChanges("", false)
        assertTrue(none.isEmpty())
    }

    @Test
    fun `result from M2 bill has all six workflow steps addressable`() {
        val result = investigate(InvestigationInput(m2Saved()))

        // Step 1: current bill (already tested above)
        assertNotNull(result.current)

        // Step 2: prior bill — calling without prior still produces result
        // Step 3: readings — result produced regardless
        // Step 4: household changes — result produced regardless
        // Step 5: diagnosis — findings present
        assertTrue(result.findings.isNotEmpty())

        // Step 6: action — nextAction set
        assertNotNull(result.nextAction)
    }
}
