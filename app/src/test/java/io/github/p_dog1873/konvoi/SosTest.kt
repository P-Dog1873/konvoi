// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SosTest {

	private val now = 1_798_000_000_000L
	private val key = ByteArray(32) { it.toByte() }
	private val riderCodec = ReportCodec(key, 1)
	private val fatherCodec = ReportCodec(key, 2)
	private var rider = Sos()
	private var father = Sos()
	private var stamp = 0

	private fun report(sos: Sos) =
		Report(Position(47.5, 11.1, time = now), sos = sos.own, hasSeenSos = sos.companion, sosNumber = sos.number)

	private fun riderSends() {
		father = father.after(fatherCodec.decode(riderCodec.encode(report(rider), stamp++, now), now)!!.report)
	}

	private fun fatherSends() {
		rider = rider.after(riderCodec.decode(fatherCodec.encode(report(father), stamp++, now), now)!!.report)
	}

	@Test
	fun `end of the call reaches the companion`() {
		rider = rider.called()
		riderSends()
		assertTrue(father.isAlarm)
		fatherSends()
		assertTrue(rider.isReceived)
		assertFalse(rider.companion)
		rider = rider.ended()
		riderSends()
		assertEquals(false, father.companion)
	}

	@Test
	fun `companion switches the alarm off without calling for help`() {
		rider = rider.called()
		riderSends()
		father = father.dismissed()
		riderSends() // the call is still going on
		assertFalse(father.isAlarm)
		assertTrue(father.companion)
		fatherSends()
		assertTrue(rider.own)
		assertFalse(rider.companion)
	}

	@Test
	fun `both calls end independently`() {
		rider = rider.called()
		riderSends()
		father = father.called()
		fatherSends()
		rider = rider.ended()
		riderSends()
		assertFalse(father.companion)
		assertTrue(rider.isAlarm)
		rider = rider.dismissed()
		fatherSends()
		assertFalse(rider.isAlarm)
		father = father.ended()
		fatherSends()
		assertFalse(rider.companion)
	}

	@Test
	fun `next call sounds even if the end of the last one got lost`() {
		rider = rider.called()
		riderSends()
		father = father.dismissed()
		rider = rider.ended() // lost
		rider = rider.called()
		riderSends()
		assertTrue(father.isAlarm)
	}
}
