/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
//! AC-SETUP-02 to 04 and AC-REMOTE-01 to 03: `SetupServerTest.kt`, and what a remote adds to it. Over real sockets.

mod support;

use base64::Engine;
use base64::engine::general_purpose::URL_SAFE_NO_PAD;
use chacha20poly1305::aead::{Aead, KeyInit};
use chacha20poly1305::{ChaCha20Poly1305, Key, Nonce};
use quiblo_bridge::phone::{KeyState, PhoneEvent, PhoneServer, Purpose, SetupForm};
use std::io;
use std::net::{Ipv4Addr, SocketAddr};
use std::time::{Duration, Instant};
use support::{Answer, exchange};
use tokio::net::TcpStream;
use tokio::sync::mpsc::{UnboundedReceiver, unbounded_channel};

const HOME: &str = r#"{"url":"https://example.invalid"}"#;
const KEY_ALONE: &str = r#"{"tmdbKey":"k"}"#;

struct Served {
    server: PhoneServer,
    events: UnboundedReceiver<PhoneEvent>,
    address: SocketAddr,
    key: [u8; 32],
}

impl Served {
    async fn start(purpose: Purpose) -> Self {
        let (tell, events) = unbounded_channel();
        let server = PhoneServer::start(purpose, Ipv4Addr::LOCALHOST, move |event| tell.send(event).unwrap()).await;
        let server = server.unwrap();
        let (address, key) = server.link().strip_prefix("http://").unwrap().split_once("/#").unwrap();
        let key = URL_SAFE_NO_PAD.decode(key).unwrap().try_into().unwrap();
        Self { address: address.parse().unwrap(), key, server, events }
    }

    async fn get(&self) -> io::Result<Answer> {
        get(self.address).await
    }

    async fn post(&self, path: &str, body: &str) -> u16 {
        let head = format!(
            "POST {path} HTTP/1.1\r\nHost: phone\r\nConnection: close\r\nContent-Length: {}\r\n\r\n",
            body.len()
        );
        exchange(self.address, (head + body).as_bytes()).await.unwrap().status
    }

    async fn send(&self, message: &str) -> u16 {
        self.post("/", &seal(self.key, message)).await
    }

    async fn event(&mut self) -> PhoneEvent {
        tokio::time::timeout(Duration::from_secs(5), self.events.recv()).await.unwrap().unwrap()
    }
}

async fn get(address: SocketAddr) -> io::Result<Answer> {
    exchange(address, b"GET / HTTP/1.1\r\nHost: phone\r\nConnection: close\r\n\r\n").await
}

/// What the pages' script does.
fn seal(key: [u8; 32], text: &str) -> String {
    let mut nonce = [0; 12];
    getrandom::fill(&mut nonce).unwrap();
    let sealed = ChaCha20Poly1305::new(&Key::from(key)).encrypt(&Nonce::from(nonce), text.as_bytes()).unwrap();
    URL_SAFE_NO_PAD.encode([nonce.as_slice(), &sealed].concat())
}

fn press(count: u64, rest: &str) -> String {
    format!(r#"{{"phone":"a","count":{count}{rest}}}"#)
}

fn form(event: PhoneEvent) -> SetupForm {
    match event {
        PhoneEvent::Setup { form } => form,
        other => panic!("{other:?}"),
    }
}

#[tokio::test]
async fn a_phone_is_given_the_page_and_its_form_ends_the_server() {
    let mut served = Served::start(Purpose::Setup).await;
    let page = served.get().await.unwrap();
    let text = String::from_utf8(page.body.clone()).unwrap();

    assert_eq!(page.status, 200);
    assert_eq!(page.header("cache-control"), Some("no-store"));
    assert_eq!(page.header("referrer-policy"), Some("no-referrer"));
    assert!(page.header("content-security-policy").unwrap().starts_with("default-src 'none'"));
    assert!(text.contains("Set up Quiblo") && text.contains("Playlist URL, or Xtream server address"));

    assert_eq!(served.send(HOME).await, 200);
    assert_eq!(form(served.event().await).url, "https://example.invalid");
    // Closed, not only finished with: nothing is left for anybody on the network to talk to.
    assert!(TcpStream::connect(served.address).await.is_err());
}

#[tokio::test]
async fn a_wrong_key_half_an_account_and_nonsense_are_refused_and_the_page_goes_on_working() {
    let mut served = Served::start(Purpose::Setup).await;

    assert_eq!(served.post("/", &seal([0; 32], HOME)).await, 403);
    assert_eq!(served.post("/", HOME).await, 403);
    assert_eq!(served.send(r#"{"url":"https://example.invalid","username":"a"}"#).await, 422);
    assert_eq!(served.post("/", &"x".repeat(33 * 1024)).await, 400);
    assert_eq!(served.post("/elsewhere", &seal(served.key, KEY_ALONE)).await, 404);
    assert!(served.events.try_recv().is_err(), "the server gave up on somebody else's mistake");

    assert_eq!(served.send(KEY_ALONE).await, 200);
    assert_eq!(form(served.event().await).tmdb_key, "k");
}

/// A browser opens connections ahead of needing them, and one that says nothing must not hold up the rest.
#[tokio::test]
async fn a_silent_connection_delays_nobody() {
    let mut served = Served::start(Purpose::Setup).await;
    let _silent = TcpStream::connect(served.address).await.unwrap();
    let started = Instant::now();

    assert_eq!(served.send(KEY_ALONE).await, 200);
    served.event().await;

    assert!(started.elapsed() < Duration::from_secs(3), "waited for a connection that said nothing");
}

#[tokio::test]
async fn stopping_closes_the_port_at_once_with_whoever_is_on_it() {
    for purpose in [Purpose::Setup, Purpose::Remote] {
        let served = Served::start(purpose).await;
        let open = TcpStream::connect(served.address).await.unwrap();
        assert_eq!(served.get().await.unwrap().status, 200);

        served.server.stop().await;

        assert!(TcpStream::connect(served.address).await.is_err(), "still listening");
        open.readable().await.unwrap();
        assert!(!matches!(open.try_read(&mut [0]), Ok(1..)), "still talking");
    }
}

#[tokio::test]
async fn a_press_and_a_text_arrive_in_order_and_the_remote_goes_on() {
    let mut served = Served::start(Purpose::Remote).await;
    let page = String::from_utf8(served.get().await.unwrap().body).unwrap();
    assert!(page.contains("Quiblo remote") && page.contains("function seal(") && !page.contains("{{"));

    assert_eq!(served.send(&press(1, "")).await, 200);
    assert_eq!(served.send(&press(2, r#","key":"up","state":"down""#)).await, 200);
    assert_eq!(served.send(&press(3, r#","key":"up","state":"up""#)).await, 200);
    assert_eq!(served.send(&press(7, r#","text":"قناة""#)).await, 200);

    assert_eq!(served.event().await, PhoneEvent::Connected);
    assert_eq!(served.event().await, PhoneEvent::Key { key: "up".into(), state: KeyState::Down });
    assert_eq!(served.event().await, PhoneEvent::Key { key: "up".into(), state: KeyState::Up });
    assert_eq!(served.event().await, PhoneEvent::Text { text: "قناة".into() });
    assert_eq!(served.get().await.unwrap().status, 200);
}

#[tokio::test]
async fn a_press_sent_again_or_sealed_with_another_key_does_nothing() {
    let mut served = Served::start(Purpose::Remote).await;
    let ok = r#","key":"ok","state":"down""#;
    let overheard = seal(served.key, &press(5, ok));

    assert_eq!(served.post("/", &overheard).await, 200);
    assert_eq!(served.event().await, PhoneEvent::Connected);
    assert!(matches!(served.event().await, PhoneEvent::Key { .. }));

    assert_eq!(served.post("/", &overheard).await, 409);
    assert_eq!(served.send(&press(5, ok)).await, 409);
    assert_eq!(served.send(&press(4, ok)).await, 409);
    assert_eq!(served.post("/", &seal([0; 32], &press(6, ok))).await, 403);
    assert_eq!(served.post("/", &press(6, ok)).await, 403);
    assert_eq!(served.send(&press(6, r#","key":"power","state":"down""#)).await, 422);
    assert!(served.events.try_recv().is_err());

    // A second phone, or the page opened again, has a count of its own.
    assert_eq!(served.send(r#"{"phone":"b","count":1,"key":"ok","state":"down"}"#).await, 200);
    assert_eq!(served.event().await, PhoneEvent::Connected);
}

#[tokio::test]
async fn what_opens_one_code_does_not_open_the_next() {
    let first = Served::start(Purpose::Remote).await;
    let second = Served::start(Purpose::Remote).await;

    assert_ne!(first.key, second.key);
    assert_eq!(second.post("/", &seal(first.key, &press(1, ""))).await, 403);
}

#[test]
fn an_address_is_a_playlist_and_an_account_needs_both_halves() {
    let form = |url: &str, username: &str, password: &str, tmdb_key: &str| SetupForm {
        name: String::new(),
        url: url.into(),
        username: username.into(),
        password: password.into(),
        tmdb_key: tmdb_key.into(),
    };
    let address = "https://example.invalid";

    assert!(form(address, "", "", "").is_complete());
    assert!(form(address, "a", "b", "").is_complete());
    assert!(form("", "", "", "k").is_complete(), "a key by itself is enough");
    assert!(!form(address, "a", "", "").is_complete());
    assert!(!form("", "a", "b", "k").is_complete());
    assert!(!form("", "", "", "").is_complete());

    let printed = format!("{:?}", form(address, "someone", "secret", "k"));
    assert!(!printed.contains("secret") && !printed.contains("someone") && !printed.contains(address), "{printed}");
}
