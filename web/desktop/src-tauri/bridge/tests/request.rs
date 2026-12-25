/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
//! What the app asks a provider for, and how it is told that it did not work. Over real sockets.

mod support;

use quiblo_bridge::api_client;
use quiblo_bridge::request::{Answer, Fetcher, Reason, Request};
use std::sync::Arc;
use std::time::Duration;
use support::{header, provider};
use tokio::io::AsyncWriteExt;

/// `gzip` of `squeezed`.
const SQUEEZED: [u8; 28] = [
    0x1f, 0x8b, 0x08, 0x00, 0x00, 0x00, 0x00, 0x00, 0x02, 0x0a, 0x2b, 0x2e, 0x2c, 0x4d, 0x4d, 0xad, 0x4a, 0x4d, 0x01,
    0x00, 0xde, 0x26, 0x14, 0x00, 0x08, 0x00, 0x00, 0x00,
];

fn request(url: impl Into<String>) -> Request {
    Request { url: url.into(), headers: Default::default(), timeout_ms: None }
}

async fn get(request: Request) -> Result<Answer, Reason> {
    Fetcher::new(api_client()).get(1, request).await
}

/// A provider that says one thing and hangs up.
async fn saying(answer: impl Into<Vec<u8>>) -> String {
    let answer: Arc<[u8]> = answer.into().into();
    provider(move |_, mut socket| {
        let answer = Arc::clone(&answer);
        async move {
            let _ = socket.write_all(&answer).await;
        }
    })
    .await
    .0
}

#[tokio::test]
async fn an_answer_has_its_status_its_text_and_where_it_came_from() {
    let (provider, mut heads) = provider(|head, mut socket| async move {
        let answer = if head.starts_with("GET /old ") {
            "HTTP/1.1 301 Moved\r\nLocation: /new\r\nContent-Length: 0\r\n\r\n"
        } else {
            "HTTP/1.1 404 Not Found\r\nContent-Length: 4\r\n\r\ngone"
        };
        socket.write_all(answer.as_bytes()).await.unwrap();
    })
    .await;

    let mut asked = request(format!("{provider}/old"));
    asked.headers = [("X-Asked".into(), "yes".into()), ("not a header".into(), "\n".into())].into();
    let answer = get(asked).await.unwrap();

    assert_eq!((answer.status, answer.text.as_str()), (404, "gone"));
    assert_eq!(answer.url, format!("{provider}/new"));
    let first = heads.recv().await.unwrap();
    assert_eq!(header(&first, "x-asked"), Some("yes"));
    assert_eq!(header(&first, "user-agent"), Some("IPTVSmartersPlayer"));
    assert_eq!(header(&heads.recv().await.unwrap(), "referer"), None, "an account's address was told to the next host");
}

#[tokio::test]
async fn text_is_read_in_the_letters_it_was_written_in() {
    let head = "HTTP/1.1 200 OK\r\nConnection: close\r\nContent-Type: ";
    let arabic =
        [format!("{head}text/plain; Charset=\"windows-1256\"\r\n\r\n").into_bytes(), vec![0xc7, 0xe1]].concat();
    let plain = format!("{head}text/plain\r\n\r\nقناة");

    assert_eq!(get(request(saying(arabic).await)).await.unwrap().text, "ال");
    assert_eq!(get(request(saying(plain).await)).await.unwrap().text, "قناة");
}

#[tokio::test]
async fn a_squeezed_answer_is_opened_and_a_damaged_one_is_not_believed() {
    let squeezed = |bytes: &[u8]| {
        [b"HTTP/1.1 200 OK\r\nConnection: close\r\nContent-Encoding: gzip\r\n\r\n".as_slice(), bytes].concat()
    };
    let mut damaged = SQUEEZED;
    damaged[SQUEEZED.len() - 8] ^= 1;

    assert_eq!(get(request(saying(squeezed(&SQUEEZED)).await)).await.unwrap().text, "squeezed");
    assert_eq!(get(request(saying(squeezed(&damaged)).await)).await.err(), Some(Reason::CutOff));
}

#[tokio::test]
async fn a_line_that_drops_is_not_the_end_of_a_list() {
    let provider = saying("HTTP/1.1 200 OK\r\nContent-Length: 100\r\n\r\n#EXTM3U").await;

    assert_eq!(get(request(provider)).await.err(), Some(Reason::CutOff));
}

#[tokio::test]
async fn what_is_not_there_and_what_is_not_the_web_cannot_be_reached() {
    for url in ["http://127.0.0.1:1/", "http://quiblo.invalid/", "file:///etc/passwd", "nonsense", ""] {
        assert_eq!(get(request(url)).await.err(), Some(Reason::Unreachable), "{url}");
    }
}

#[tokio::test]
async fn a_redirect_out_of_the_web_is_not_followed() {
    for target in ["file:///etc/passwd", "ftp://example.invalid/list"] {
        let provider = saying(format!("HTTP/1.1 302 Found\r\nLocation: {target}\r\nContent-Length: 0\r\n\r\n")).await;
        let answer = get(request(&provider)).await.unwrap();

        assert_eq!((answer.status, answer.url), (302, format!("{provider}/")));
    }
}

#[tokio::test]
async fn a_provider_that_says_nothing_is_given_as_long_as_was_asked_for() {
    let (provider, _heads) = provider(|_, socket| async move {
        let _open = socket;
        std::future::pending().await
    })
    .await;

    let answer = get(Request { timeout_ms: Some(200), ..request(provider) }).await;

    assert_eq!(answer.err(), Some(Reason::Timeout));
}

#[tokio::test]
async fn a_slow_answer_is_waited_for_as_long_as_it_goes_on() {
    let (provider, _heads) = provider(|_, mut socket| async move {
        socket.write_all(b"HTTP/1.1 200 OK\r\nContent-Length: 6\r\n\r\n").await.unwrap();
        for _ in 0..6 {
            tokio::time::sleep(Duration::from_millis(100)).await;
            socket.write_all(b"x").await.unwrap();
        }
    })
    .await;

    let answer = get(Request { timeout_ms: Some(400), ..request(provider) }).await;

    assert_eq!(answer.unwrap().text, "xxxxxx");
}

#[tokio::test]
async fn a_request_can_be_taken_back() {
    let (provider, mut heads) = provider(|_, socket| async move {
        let _open = socket;
        std::future::pending().await
    })
    .await;
    let fetcher = Arc::new(Fetcher::new(api_client()));
    let asking = tokio::spawn({
        let fetcher = Arc::clone(&fetcher);
        async move { fetcher.get(7, request(provider)).await.err() }
    });
    heads.recv().await.unwrap();

    fetcher.cancel(8);
    tokio::time::sleep(Duration::from_millis(50)).await;
    assert!(!asking.is_finished(), "another request was taken back");
    fetcher.cancel(7);

    assert_eq!(asking.await.unwrap(), Some(Reason::Cancelled));
}
