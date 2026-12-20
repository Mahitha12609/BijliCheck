package bijlicheck.vision

import bijlicheck.vision.bill.BillEntry
import bijlicheck.vision.bill.BillField
import bijlicheck.vision.records.SavedBill
import bijlicheck.vision.records.SavedTest
import bijlicheck.vision.truth.Off
import bijlicheck.vision.truth.Verdict
import bijlicheck.vision.voice.Ask
import bijlicheck.vision.voice.VoiceAnswers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class VoiceTest {

    private val bill = SavedBill(
        "bill-20261210T000000000Z",
        BillEntry(
            text = mapOf(
                BillField.UNITS to "240",
                BillField.PAYABLE to "1,890",
                BillField.DUE to "05/01/2027",
                BillField.ARREARS to "0"
            )
        )
    )

    private val test = SavedTest(
        id = "test-20261212T000000000Z",
        at = Instant.parse("2026-12-12T10:00:00Z"),
        serial = "MP123",
        impPerKwh = 3200,
        offVideo = null,
        off = Off.QUIET,
        mainSwitch = true,
        offPulses = 0,
        offSeconds = 120,
        loadVideo = null,
        label = null,
        verdict = Verdict.NORMAL,
        watts = null,
        metered = null,
        high = null
    )

    @Test
    fun answersWhyBillIsHigh() {
        val a = VoiceAnswers.answer("Why is my bill high?", listOf(bill), listOf(test))
        assertEquals(Ask.HIGH_BILL, a.kind)
        assertEquals("1,890", a.parts["payable"])
        assertEquals("240", a.parts["units"])
        assertEquals("0", a.parts["arrears"])
    }

    @Test
    fun answersHowManyUnits() {
        val a = VoiceAnswers.answer("How many units did I use?", listOf(bill), listOf(test))
        assertEquals(Ask.UNITS, a.kind)
        assertEquals("240", a.parts["units"])
    }

    @Test
    fun answersWhenDue() {
        val a = VoiceAnswers.answer("When is the bill due?", listOf(bill), listOf(test))
        assertEquals(Ask.DUE, a.kind)
        assertEquals("05/01/2027", a.parts["day"])
    }

    @Test
    fun answersIsMeterOk() {
        val a = VoiceAnswers.answer("Is my meter OK?", listOf(bill), listOf(test))
        assertEquals(Ask.METER, a.kind)
        assertEquals("NORMAL", a.parts["verdict"])
        assertEquals("QUIET", a.parts["off"])
    }

    @Test
    fun understandsHindiQuestions() {
        assertEquals(Ask.HIGH_BILL, VoiceAnswers.answer("मेरा बिल ज़्यादा क्यों है?", listOf(bill), emptyList()).kind)
        assertEquals(Ask.UNITS, VoiceAnswers.answer("कितनी यूनिट हैं?", listOf(bill), emptyList()).kind)
    }

    @Test
    fun noDataMeansEmptyParts() {
        val a = VoiceAnswers.answer("Why is my bill high?", emptyList(), emptyList())
        assertEquals(Ask.HIGH_BILL, a.kind)
        assertTrue(a.parts.isEmpty())
        val m = VoiceAnswers.answer("Is my meter OK?", emptyList(), emptyList())
        assertEquals(Ask.METER, m.kind)
        assertTrue(m.parts.isEmpty())
    }

    @Test
    fun unknownQuestionGivesNone() {
        assertEquals(Ask.NONE, VoiceAnswers.answer("What is the weather?", emptyList(), emptyList()).kind)
    }

    @Test
    fun creepOnlyTestKeepsJustOff() {
        val creep = test.copy(verdict = null)
        val a = VoiceAnswers.answer("Is my meter OK?", emptyList(), listOf(creep))
        assertEquals(Ask.METER, a.kind)
        assertFalse(a.parts.containsKey("verdict"))
        assertEquals("QUIET", a.parts["off"])
    }
}
