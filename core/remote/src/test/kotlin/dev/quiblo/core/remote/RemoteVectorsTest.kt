/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package dev.quiblo.core.remote

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The same numbers as in `web/desktop/src-tauri/bridge/src/remote.rs`, whose end of the conversation is written in
 * another language. When one of these has to change, phones that are out there stop being the remote.
 */
class RemoteVectorsTest {

    private val phoneNonce = ByteArray(RemoteProtocol.NONCE_BYTES) { it.toByte() }
    private val quibloNonce = ByteArray(RemoteProtocol.NONCE_BYTES) { (it + 100).toByte() }
    private val key = SharedKey(ByteArray(SharedKey.BYTES) { (it + 7).toByte() })

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

    @Test
    fun `keys, numbers and seals are the same on both sides`() {
        assertEquals("94107ae12b1d8ddc", key.phoneId.hex())
        val phoneKey = ByteArray(RemoteProtocol.PUBLIC_KEY_BYTES) { 1 }
        val quibloKey = ByteArray(RemoteProtocol.PUBLIC_KEY_BYTES) { 2 }
        assertEquals("947498", numberOf(phoneKey, quibloKey, phoneNonce, quibloNonce))
        val session = key.session(phoneNonce, quibloNonce)
        assertEquals(
            "466eb59fbd28ea209152756c79df79ab0df89d4490e686219126c57db0d7",
            session.toPhone.close("تلفزيون".toByteArray()).hex(),
        )
        assertEquals("056aa438d8d56b6d8753cc3a1b6eb932d3", session.toQuiblo.close(Press.Here.toBytes()).hex())
        val press = Press.Button(RemoteButton.MUTE, ButtonState.UP)
        assertEquals("204e116d4285651d07776922396406ef1bc7ae", session.toQuiblo.close(press.toBytes()).hex())
        val text = Press.Text("سلام")
        assertEquals("e65256e1589dc42c4ab75246bc223858dfc975f5ee999219a2", session.toQuiblo.close(text.toBytes()).hex())
    }

    @Test
    fun `two halves of a key make the same whole`() {
        val secret = ByteArray(32) { (it * 3).toByte() }
        assertEquals(
            "8263b733140cf2ddda9695b3990179de98951db094a26b837147ac33d017511d",
            SharedKey.fromSecret(secret, phoneNonce, quibloNonce).bytes.hex(),
        )
    }
}
