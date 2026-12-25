/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
//! What the desktop program does over a network, apart from its window (`FREEZE.md` Amendments 15 and 16).
//!
//! - [`request`] asks a provider for something, past the rules a web view has about other hosts.
//! - [`relay`] hands streams and pictures to the program's own window, and to nobody else.
//! - [`phone`] is the page a phone opens from a QR code, while the code is wanted.
//! - [`remote`] is Quiblo Remote's conversation, whatever radio carries it.
//! - [`firewall`] tells whether Windows would let that phone in.

mod client;
pub mod firewall;
mod home;
mod key;
pub mod phone;
pub mod relay;
pub mod remote;
pub mod request;

pub use client::{api_client, stream_client};
pub use home::home_address;
