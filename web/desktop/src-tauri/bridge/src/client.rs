/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
use reqwest::redirect::Policy;
use reqwest::{Client, ClientBuilder, Url};
use rustls::crypto::ring;
use rustls::{ClientConfig, RootCertStore};
use std::sync::Arc;
use std::time::Duration;

/// The agent the Android app gives, for its reason (`core/network/NetworkModule.kt`): some panels answer only to a
/// player they know. It says nothing about the device.
const USER_AGENT: &str = "IPTVSmartersPlayer";

/// `NetworkModule.kt`, all of them.
const CONNECT_TIMEOUT: Duration = Duration::from_secs(10);
const READ_TIMEOUT: Duration = Duration::from_secs(15);
const MAX_IDLE_CONNECTIONS: usize = 8;
/// What a browser allows. Android's client gives up after as many.
const MAX_REDIRECTS: usize = 20;

/// For lists, guides and descriptions. How long one may be silent is the caller's to say.
pub fn api_client() -> Client {
    build(Client::builder())
}

/// For streams and pictures, which have to arrive as they were sent for a range of them to mean anything.
pub fn stream_client() -> Client {
    build(Client::builder().no_gzip().read_timeout(READ_TIMEOUT))
}

pub(crate) fn is_web(url: &Url) -> bool {
    matches!(url.scheme(), "http" | "https") && url.has_host()
}

fn build(builder: ClientBuilder) -> Client {
    builder
        .tls_backend_preconfigured(tls())
        .user_agent(USER_AGENT)
        .connect_timeout(CONNECT_TIMEOUT)
        .pool_max_idle_per_host(MAX_IDLE_CONNECTIONS)
        // The address of an account has its password in it, and the next host has no business with that.
        .referer(false)
        .redirect(redirects())
        .build()
        .expect("a client with nothing in it that can fail")
}

/// The certificates Mozilla trusts and no others: the answer of `network_security_config.xml`, where an authority
/// somebody added to the machine is not trusted either. Plain HTTP is allowed there and here, for the same reason.
///
/// `ring` and not `aws-lc-rs`, which needs a C library and an assembler wherever this is built.
#[expect(deprecated, reason = "it warns that ring has no post-quantum key exchange, and TLS works without one")]
fn tls() -> ClientConfig {
    let roots = RootCertStore { roots: webpki_roots::TLS_SERVER_ROOTS.to_vec() };
    ClientConfig::builder_with_provider(Arc::new(ring::default_provider()))
        .with_safe_default_protocol_versions()
        .expect("ring knows both versions of TLS")
        .with_root_certificates(roots)
        .with_no_client_auth()
}

fn redirects() -> Policy {
    Policy::custom(|attempt| {
        if attempt.previous().len() > MAX_REDIRECTS {
            attempt.error("too many redirects")
        } else if is_web(attempt.url()) {
            attempt.follow()
        } else {
            // The answer is then the redirect itself, as it is on Android.
            attempt.stop()
        }
    })
}
