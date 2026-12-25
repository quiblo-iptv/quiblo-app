/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
//! AC-WEB-05, and what a player needs of the relay. Over real sockets.

mod support;

use base64::Engine;
use base64::engine::general_purpose::URL_SAFE_NO_PAD;
use quiblo_bridge::relay::Relay;
use quiblo_bridge::stream_client;
use std::net::SocketAddr;
use std::time::Duration;
use support::{Answer, exchange, header, provider, read_head};
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::TcpStream;
use tokio::sync::mpsc::unbounded_channel;

const OWN: &str = "http://tauri.localhost";

struct Address {
    socket: SocketAddr,
    path: String,
}

async fn relay() -> Relay {
    Relay::start(stream_client(), &[OWN]).await.unwrap()
}

fn relayed(relay: &Relay, target: &str) -> Address {
    let base = relay.bases().remove(0);
    let (host, prefix) = base.strip_prefix("http://").unwrap().split_once('/').unwrap();
    Address { socket: host.parse().unwrap(), path: format!("/{prefix}{}", URL_SAFE_NO_PAD.encode(target)) }
}

async fn ask(method: &str, address: &Address, headers: &str) -> Answer {
    let Address { socket, path } = address;
    let request = format!("{method} {path} HTTP/1.1\r\nHost: {socket}\r\nConnection: close\r\n{headers}\r\n");
    exchange(*socket, request.as_bytes()).await.unwrap()
}

#[tokio::test]
async fn a_range_goes_there_and_what_was_sent_comes_back() {
    let (provider, mut heads) = provider(|head, mut socket| async move {
        let answer = if head.starts_with("GET /film ") {
            "HTTP/1.1 302 Found\r\nLocation: /elsewhere/film.mp4\r\nContent-Length: 0\r\n\r\n"
        } else {
            "HTTP/1.1 206 Partial Content\r\nContent-Type: video/mp4\r\nContent-Length: 4\r\n\
             Content-Range: bytes 2-5/10\r\nAccept-Ranges: bytes\r\nSet-Cookie: a=b\r\n\r\ncdef"
        };
        socket.write_all(answer.as_bytes()).await.unwrap();
    })
    .await;
    let relay = relay().await;

    let answer = ask(
        "GET",
        &relayed(&relay, &format!("{provider}/film")),
        &format!("Origin: {OWN}\r\nReferer: {OWN}/\r\nRange: bytes=2-5\r\n"),
    )
    .await;

    assert_eq!((answer.status, answer.body.as_slice()), (206, b"cdef".as_slice()));
    assert_eq!(answer.header("content-type"), Some("video/mp4"));
    assert_eq!(answer.header("content-length"), Some("4"));
    assert_eq!(answer.header("content-range"), Some("bytes 2-5/10"));
    assert_eq!(answer.header("accept-ranges"), Some("bytes"));
    assert_eq!(answer.header("x-quiblo-url"), Some(format!("{provider}/elsewhere/film.mp4").as_str()));
    assert_eq!(answer.header("access-control-allow-origin"), Some(OWN));
    assert!(answer.header("access-control-expose-headers").unwrap().contains("X-Quiblo-Url"));
    assert_eq!(answer.header("set-cookie"), None);

    for head in [heads.recv().await.unwrap(), heads.recv().await.unwrap()] {
        assert_eq!(header(&head, "range"), Some("bytes=2-5"));
        assert_eq!(header(&head, "user-agent"), Some("IPTVSmartersPlayer"));
        assert_eq!((header(&head, "referer"), header(&head, "origin")), (None, None));
        assert_eq!(
            header(&head, "accept-encoding"),
            None,
            "a range of something squeezed is a range of something else"
        );
    }
}

#[tokio::test]
async fn whoever_has_no_key_is_told_there_is_nothing_here() {
    let (provider, mut heads) = provider(|_, mut socket| async move {
        let _ = socket.write_all(b"HTTP/1.1 200 OK\r\nContent-Length: 0\r\n\r\n").await;
    })
    .await;
    let relay = relay().await;
    let good = relayed(&relay, &provider);
    let target = good.path.rsplit('/').next().unwrap();
    let at = |path: String| Address { socket: good.socket, path };

    assert_eq!(ask("GET", &at("/".into()), "").await.status, 404);
    assert_eq!(ask("GET", &at(format!("/{target}")), "").await.status, 404);
    assert_eq!(ask("GET", &at(format!("/{}/{target}", URL_SAFE_NO_PAD.encode([0; 32]))), "").await.status, 404);
    // The key of the launch before this one.
    let other = Relay::start(stream_client(), &[OWN]).await.unwrap();
    assert_eq!(ask("GET", &at(relayed(&other, &provider).path), "").await.status, 404);
    // Another page in some browser, which has got hold of the key.
    assert_eq!(ask("GET", &good, "Origin: https://example.invalid\r\n").await.status, 404);
    assert_eq!(ask("GET", &good, "Origin: null\r\n").await.status, 404);
    // A name of somebody else's that leads to this computer.
    let rebound = format!("GET {} HTTP/1.1\r\nHost: example.invalid\r\nConnection: close\r\n\r\n", good.path);
    let rebound = exchange(good.socket, rebound.as_bytes()).await.unwrap();
    assert_eq!((rebound.status, rebound.header("x-quiblo-url")), (404, None));
    // The key is right, and the address is of something that is not on the web.
    assert_eq!(ask("GET", &relayed(&relay, "file:///etc/passwd"), "").await.status, 404);
    assert_eq!(ask("POST", &good, "Content-Length: 0\r\n").await.status, 405);
    assert!(heads.try_recv().is_err(), "the provider was asked by somebody without the key");

    assert_eq!(ask("GET", &good, "").await.status, 200);
}

#[tokio::test]
async fn it_listens_on_loopback_only() {
    for base in relay().await.bases() {
        assert!(base.starts_with("http://127.0.0.1:"), "{base}");
    }
}

#[tokio::test]
async fn a_live_channel_is_passed_on_as_it_comes_and_ends_with_the_page() {
    let (gone, mut provider_was_left) = unbounded_channel();
    let (provider, _heads) = provider(move |_, mut socket| {
        let gone = gone.clone();
        async move {
            socket.write_all(b"HTTP/1.1 200 OK\r\nContent-Type: video/mp2t\r\n\r\nfirst").await.unwrap();
            // Nothing more, for as long as anybody is there: a read only ends when the other side goes.
            let _ = socket.read_u8().await;
            gone.send(()).unwrap();
        }
    })
    .await;
    let relay = relay().await;
    let Address { socket, path } = relayed(&relay, &format!("{provider}/live.ts"));

    let mut page = TcpStream::connect(socket).await.unwrap();
    page.write_all(format!("GET {path} HTTP/1.1\r\nHost: {socket}\r\n\r\n").as_bytes()).await.unwrap();
    let head = read_head(&mut page).await;
    let mut chunk = [0; 10];
    page.read_exact(&mut chunk).await.unwrap();

    assert_eq!(header(&head, "transfer-encoding"), Some("chunked"));
    assert_eq!(&chunk, b"5\r\nfirst\r\n", "the first of it waited for the rest");
    assert!(provider_was_left.try_recv().is_err());
    drop(page);
    let left = tokio::time::timeout(Duration::from_secs(3), provider_was_left.recv()).await;
    assert!(left.is_ok(), "the provider went on sending to nobody");
}

#[tokio::test]
async fn a_page_that_gives_up_waiting_ends_the_request_too() {
    let (gone, mut provider_was_left) = unbounded_channel();
    let (provider, mut heads) = provider(move |_, mut socket| {
        let gone = gone.clone();
        async move {
            let _ = socket.read_u8().await;
            gone.send(()).unwrap();
        }
    })
    .await;
    let relay = relay().await;
    let Address { socket, path } = relayed(&relay, &provider);

    let mut page = TcpStream::connect(socket).await.unwrap();
    page.write_all(format!("GET {path} HTTP/1.1\r\nHost: {socket}\r\n\r\n").as_bytes()).await.unwrap();
    heads.recv().await.unwrap();
    drop(page);

    let left = tokio::time::timeout(Duration::from_secs(3), provider_was_left.recv()).await;
    assert!(left.is_ok(), "the provider was still being asked for nobody");
}

#[tokio::test]
async fn a_provider_that_is_not_there_is_told_from_one_that_refuses() {
    let (provider, _heads) = provider(|head, mut socket| async move {
        let answer = if head.starts_with("GET /out ") {
            "HTTP/1.1 302 Found\r\nLocation: file:///etc/passwd\r\nContent-Length: 0\r\n\r\n"
        } else {
            "HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\n\r\n"
        };
        socket.write_all(answer.as_bytes()).await.unwrap();
    })
    .await;
    let relay = relay().await;

    let refused = ask("GET", &relayed(&relay, &format!("{provider}/film")), "").await;
    let absent = ask("GET", &relayed(&relay, "http://127.0.0.1:1/film"), &format!("Origin: {OWN}\r\n")).await;
    let out = ask("GET", &relayed(&relay, &format!("{provider}/out")), "").await;

    assert_eq!((refused.status, refused.header("x-quiblo-url").is_some()), (403, true));
    assert_eq!((absent.status, absent.header("x-quiblo-url").is_some()), (502, false));
    assert_eq!(absent.header("access-control-allow-origin"), Some(OWN));
    assert_eq!((out.status, out.header("location")), (302, None), "a redirect out of the web was followed");
}

#[tokio::test]
async fn a_page_may_ask_for_a_range() {
    let relay = relay().await;
    let address = relayed(&relay, "http://example.invalid/film");

    let asked =
        format!("Origin: {OWN}\r\nAccess-Control-Request-Method: GET\r\nAccess-Control-Request-Headers: range\r\n");
    let answer = ask("OPTIONS", &address, &asked).await;

    assert_eq!(answer.status, 204);
    assert_eq!(answer.header("access-control-allow-origin"), Some(OWN));
    assert!(answer.header("access-control-allow-headers").unwrap().contains("Range"));
}
