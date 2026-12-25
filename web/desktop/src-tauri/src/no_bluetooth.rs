/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
//! Where nobody has written the radio under Quiblo Remote yet: Linux and macOS. The QR code is there for them.

use quiblo_bridge::remote::{KnownPhone, Receiver};

#[expect(dead_code, reason = "Windows has the other one")]
pub enum Silence {
    Off,
    None,
}

pub enum Radio {}

impl Radio {
    pub fn start(_: Receiver) -> Result<Self, Silence> {
        Err(Silence::None)
    }

    pub fn wait_for_new(&self, _: bool) {
        match *self {}
    }

    pub fn answer(&self, _: bool) -> Option<KnownPhone> {
        match *self {}
    }

    pub fn forget(&self, _: &[u8; 32]) {
        match *self {}
    }
}
