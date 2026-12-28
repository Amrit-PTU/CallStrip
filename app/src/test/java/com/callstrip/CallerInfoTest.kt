package com.callstrip

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallerInfoTest {
    @Test fun noTitleMeansNothingToShow() {
        assertNull(CallerInfo.from(emptyMap()))
        assertNull(CallerInfo.from(mapOf("title" to "  ", "infoLineOne" to "Pune")))
    }

    @Test fun keepsOnlyTwoDetails() {
        val info = CallerInfo.from(mapOf("title" to " Asha  Verma ", "infoLineOne" to "Engineer", "infoLineTwo" to "Pune", "carrierAndNumber" to "Airtel"))
        assertEquals(CallerInfo("Asha Verma", "Engineer · Pune", false), info)
    }

    @Test fun skipsRepeatedText() {
        val info = CallerInfo.from(mapOf("title" to "Asha", "infoLineOne" to "Asha", "infoLineTwo" to "Pune", "infoLineAddress" to "Pune"))
        assertEquals("Pune", info!!.detail)
    }

    @Test fun spamComesFirst() {
        val info = CallerInfo.from(mapOf("title" to "Loan Offer", "infoLineOne" to "Delhi", "infoLineSpam" to "120 spam reports"))!!
        assertTrue(info.isSpam)
        assertEquals("120 spam reports · Delhi", info.detail)
    }

    @Test fun fraudTagIsAWarningButOtherTagsAreNot() {
        val fraud = CallerInfo.from(mapOf("title" to "Vi", "truecontext" to "Potential Fraud", "infoLineAddress" to "India", "carrierAndNumber" to "123"))
        assertEquals(CallerInfo("Vi", "Potential Fraud · India", true), fraud)
        assertFalse(CallerInfo.from(mapOf("title" to "City School", "tagView" to "Education"))!!.isSpam)
    }

    @Test fun warningIsNotLostWhilePopupFades() {
        val fraud = CallerInfo("Vi", "Potential Fraud · India", true)
        val faded = CallerInfo("Vi", "India", false)
        assertFalse(faded.mayReplace(fraud))
        assertFalse(fraud.mayReplace(fraud))
        assertTrue(fraud.mayReplace(faded))
        assertTrue(faded.mayReplace(null))
    }

    @Test fun waitsForNameToSettle() {
        val named = CallerInfo("आशा", "", false)
        assertFalse(ClosePolicy.shouldClose(named, 100, 100, 0))
        assertTrue(ClosePolicy.shouldClose(named, 2_000, 150, 0))
        assertFalse(ClosePolicy.shouldClose(named, 9_000, 9_000, ClosePolicy.MAX_CLOSES))
    }

    @Test fun waitsLongerWhileOnlyTheNumberIsKnown() {
        val number = CallerInfo("+91 98765 43210", "", false)
        assertFalse(ClosePolicy.shouldClose(number, 5_000, 5_000, 0))
        assertTrue(ClosePolicy.shouldClose(number, 8_000, 8_000, 0))
    }
}
