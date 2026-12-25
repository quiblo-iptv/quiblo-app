/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
use base64::Engine;
use base64::engine::general_purpose::URL_SAFE_NO_PAD;
use chacha20poly1305::aead::{Aead, KeyInit};
use chacha20poly1305::{ChaCha20Poly1305, Key, Nonce};

const KEY_BYTES: usize = 32;
const NONCE_BYTES: usize = 12;

/// The key one QR code carries, and what it opens: `SetupKey.kt`, which says why it is sealed at all.
pub(crate) struct SetupKey([u8; KEY_BYTES]);

impl SetupKey {
    pub(crate) fn random() -> Self {
        Self(random())
    }

    /// As it is written after the `#`.
    pub(crate) fn as_text(&self) -> String {
        URL_SAFE_NO_PAD.encode(self.0)
    }

    /// What was sealed, or none when it was not sealed with this key.
    pub(crate) fn open(&self, sealed: &[u8]) -> Option<Vec<u8>> {
        let message = URL_SAFE_NO_PAD.decode(sealed.trim_ascii()).ok()?;
        let (nonce, sealed) = message.split_first_chunk::<NONCE_BYTES>()?;
        ChaCha20Poly1305::new(&Key::from(self.0)).decrypt(&Nonce::from(*nonce), sealed).ok()
    }
}

/// A secret for an address.
pub(crate) fn random_text() -> String {
    URL_SAFE_NO_PAD.encode(random())
}

fn random() -> [u8; KEY_BYTES] {
    let mut bytes = [0; KEY_BYTES];
    getrandom::fill(&mut bytes).expect("the system has random numbers");
    bytes
}

#[cfg(test)]
mod tests {
    use super::*;

    /// `SetupKeyTest.kt` has the same one: sealed by the page's own script with a fixed key and nonce.
    const SEALED_BY_THE_PAGE: &str = "ZGVmZ2hpamtsbW5vTzPVq_XAVGjZ_Dldh_u0sUrk-kDrIJiX6RCTyptfvJ-vl9uO2VsmGvvN5s-d0I26qrrieD1RFJox\
        0o75atNz3TA8VBfswg8aj2RWmQ1cyku4l0C8h6WG9BCpUcgZlGt18y1njcJTRmFEcFz0k42o0YK-lYm6KO4a";

    fn key() -> SetupKey {
        SetupKey(std::array::from_fn(|i| i as u8))
    }

    #[test]
    fn what_the_page_sealed_is_opened() {
        let text = String::from_utf8(key().open(SEALED_BY_THE_PAGE.as_bytes()).unwrap()).unwrap();

        assert!(text.contains("https://example.invalid") && text.contains("كلمة سر"), "{text}");
    }

    #[test]
    fn anything_else_is_not() {
        let changed = SEALED_BY_THE_PAGE.replacen(
            "ZGVmZ2hpamtsbW5vTzPVq_XAVGjZ_Dldh_u0sUr",
            "ZGVmZ2hpamtsbW5vTzPVq_XAVGjZ_Dldh_u0sU0",
            1,
        );

        assert_ne!(changed, SEALED_BY_THE_PAGE);
        assert!(SetupKey::random().open(SEALED_BY_THE_PAGE.as_bytes()).is_none(), "another key opened it");
        assert!(key().open(changed.as_bytes()).is_none(), "a changed form was accepted");
        assert!(key().open(b"").is_none());
        assert!(key().open(b"not base64 at all!").is_none());
    }
}
