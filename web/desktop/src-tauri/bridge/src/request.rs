/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
use crate::client::is_web;
use encoding_rs::{Encoding, UTF_8};
use reqwest::header::{CONTENT_TYPE, HeaderMap, HeaderName, HeaderValue};
use reqwest::{Client, Response, Url};
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::sync::Mutex;
use std::time::Duration;
use tokio::sync::oneshot;
use tokio::time::timeout;

/// How long an answer may stay silent, at its start and at any point in it, when nobody said. `http.ts` has the same
/// for the televisions: a long list over a slow line takes minutes, and all of them are the provider answering.
const SILENCE: Duration = Duration::from_secs(30);

/// More than any guide, and little enough that an answer without an end does not take the machine's memory.
const MAX_BODY_BYTES: usize = 256 * 1024 * 1024;

/// `Request` in `web/src/platform/platform.ts`.
#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Request {
    pub url: String,
    #[serde(default)]
    pub headers: HashMap<String, String>,
    /// Instead of [`SILENCE`].
    pub timeout_ms: Option<u64>,
}

pub struct Answer {
    pub status: u16,
    /// Where it was answered from, after any redirects.
    pub url: String,
    pub text: String,
}

/// The reasons of `RequestError` that can be told from here. None of them carries an address, because an address
/// here has a password in it (AC-XT-04).
#[derive(Clone, Copy, Debug, Eq, PartialEq, Serialize)]
#[serde(rename_all = "kebab-case")]
pub enum Reason {
    Timeout,
    Unreachable,
    Cancelled,
    CutOff,
}

/// Asks for things, and can be told to stop.
pub struct Fetcher {
    client: Client,
    running: Mutex<HashMap<u32, oneshot::Sender<()>>>,
}

impl Fetcher {
    pub fn new(client: Client) -> Self {
        Self { client, running: Mutex::default() }
    }

    /// One `GET`. [`id`] is the caller's own, for [`Fetcher::cancel`].
    pub async fn get(&self, id: u32, request: Request) -> Result<Answer, Reason> {
        let (cancel, cancelled) = oneshot::channel();
        self.running().insert(id, cancel);
        let answer = tokio::select! {
            answer = fetch(&self.client, request) => answer,
            Ok(()) = cancelled => Err(Reason::Cancelled),
        };
        self.running().remove(&id);
        answer
    }

    pub fn cancel(&self, id: u32) {
        if let Some(cancel) = self.running().remove(&id) {
            let _ = cancel.send(());
        }
    }

    fn running(&self) -> std::sync::MutexGuard<'_, HashMap<u32, oneshot::Sender<()>>> {
        self.running.lock().unwrap_or_else(|poisoned| poisoned.into_inner())
    }
}

async fn fetch(client: &Client, request: Request) -> Result<Answer, Reason> {
    let url = Url::parse(request.url.trim()).ok().filter(is_web).ok_or(Reason::Unreachable)?;
    let silence = request.timeout_ms.map_or(SILENCE, Duration::from_millis);
    let mut answer = timeout(silence, client.get(url).headers(headers(&request.headers)).send())
        .await
        .map_err(|_| Reason::Timeout)?
        .map_err(|error| if error.is_timeout() { Reason::Timeout } else { Reason::Unreachable })?;

    let mut body = Vec::new();
    // Half a list must not pass for a whole one (`BUG-071`).
    while let Some(piece) =
        timeout(silence, answer.chunk()).await.map_err(|_| Reason::Timeout)?.map_err(|_| Reason::CutOff)?
    {
        if body.len() + piece.len() > MAX_BODY_BYTES {
            return Err(Reason::CutOff);
        }
        body.extend_from_slice(&piece);
    }
    let text = charset(&answer).decode(&body).0.into_owned();
    Ok(Answer { status: answer.status().as_u16(), url: answer.url().to_string(), text })
}

/// The one the server named, or UTF-8.
fn charset(answer: &Response) -> &'static Encoding {
    answer
        .headers()
        .get(CONTENT_TYPE)
        .and_then(|value| value.to_str().ok())
        .into_iter()
        .flat_map(|value| value.split(';').skip(1))
        .filter_map(|parameter| parameter.split_once('='))
        .find(|(name, _)| name.trim().eq_ignore_ascii_case("charset"))
        .and_then(|(_, label)| Encoding::for_label(label.trim().trim_matches('"').as_bytes()))
        .unwrap_or(UTF_8)
}

/// What cannot be sent as a header is not sent.
fn headers(wanted: &HashMap<String, String>) -> HeaderMap {
    wanted
        .iter()
        .filter_map(|(name, value)| Some((HeaderName::try_from(name).ok()?, HeaderValue::try_from(value).ok()?)))
        .collect()
}
