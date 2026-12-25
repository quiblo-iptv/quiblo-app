/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
use crate::key::SetupKey;
use http_body_util::{BodyExt, Full, Limited};
use hyper::body::{Bytes, Incoming};
use hyper::header::{self, HeaderName, HeaderValue};
use hyper::service::service_fn;
use hyper::{Method, Request, Response, StatusCode};
use hyper_util::rt::{TokioIo, TokioTimer};
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::convert::Infallible;
use std::io;
use std::net::Ipv4Addr;
use std::sync::{Arc, Mutex, OnceLock};
use std::time::Duration;
use tokio::net::{TcpListener, TcpStream};
use tokio::task::{JoinHandle, JoinSet};

/// `SetupServer.kt` and `SetupRequest.kt`, all of them: far more than a browser sends, and little enough that nobody
/// can fill the memory with it.
const MAX_HEAD_BYTES: usize = 16 * 1024;
const MAX_BODY_BYTES: usize = 32 * 1024;
const MAX_CONNECTIONS: usize = 16;
const READ_TIMEOUT: Duration = Duration::from_secs(5);
const RETRY_AFTER: Duration = Duration::from_millis(100);

/// Each time the page is opened counts as another phone. Only somebody with the code can open one that counts.
const MAX_PHONES: usize = 1024;
const MAX_PHONE_NAME_BYTES: usize = 64;

/// The page may talk to this server and to nothing else, and nothing keeps a copy of it.
const HEADERS: [(HeaderName, &str); 5] = [
    (header::CONTENT_TYPE, "text/html; charset=utf-8"),
    (
        header::CONTENT_SECURITY_POLICY,
        "default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; connect-src 'self'; \
         form-action 'none'; base-uri 'none'; frame-ancestors 'none'",
    ),
    (header::CACHE_CONTROL, "no-store"),
    (header::REFERRER_POLICY, "no-referrer"),
    (header::X_CONTENT_TYPE_OPTIONS, "nosniff"),
];

/// Both made by `build.rs`, which takes the first from the Android television app.
const SETUP_PAGE: &str = include_str!(concat!(env!("OUT_DIR"), "/setup.html"));
const REMOTE_PAGE: &str = include_str!(concat!(env!("OUT_DIR"), "/remote.html"));

#[derive(Clone, Copy, Debug, Deserialize, Eq, PartialEq)]
#[serde(rename_all = "lowercase")]
pub enum Purpose {
    /// One form, and the server is gone.
    Setup,
    /// Until it is stopped.
    Remote,
}

/// `PhoneSetup` in `web/src/platform/platform.ts`, and `SetupForm.kt`.
#[derive(Clone, Default, Deserialize, Eq, PartialEq, Serialize)]
#[serde(default, rename_all = "camelCase")]
pub struct SetupForm {
    pub name: String,
    pub url: String,
    pub username: String,
    pub password: String,
    pub tmdb_key: String,
}

impl SetupForm {
    /// An address alone is a playlist, an account needs both of its halves, and a key by itself is enough.
    pub fn is_complete(&self) -> bool {
        let has = |text: &str| !text.trim().is_empty();
        let is_account = has(&self.username) || has(&self.password);
        match (has(&self.url), is_account) {
            (true, true) => has(&self.username) && has(&self.password),
            (true, false) => true,
            (false, _) => !is_account && has(&self.tmdb_key),
        }
    }
}

/// Never the values. A form in a log line would be a password in a log line (AC-XT-04).
impl std::fmt::Debug for SetupForm {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.debug_struct("SetupForm").finish_non_exhaustive()
    }
}

#[derive(Clone, Copy, Debug, Deserialize, Eq, PartialEq, Serialize)]
#[serde(rename_all = "lowercase")]
pub enum KeyState {
    Down,
    /// Still down.
    Repeat,
    Up,
}

#[derive(Clone, Debug, Eq, PartialEq, Serialize)]
#[serde(rename_all = "lowercase", tag = "type")]
pub enum PhoneEvent {
    /// The remote's page is open on a phone that has the key.
    Connected,
    Setup {
        form: SetupForm,
    },
    Key {
        key: String,
        state: KeyState,
    },
    Text {
        text: String,
    },
}

/// `RemoteKey` in `web/src/platform/platform.ts`, as far as the page has them.
const KEYS: [&str; 11] =
    ["up", "down", "left", "right", "ok", "back", "playPause", "rewind", "forward", "channelUp", "channelDown"];

/// What the remote's page seals. One with neither a key nor a text asks whether anybody is still there.
#[derive(Deserialize)]
struct Press {
    /// Made up by the page each time it is opened, so that two phones each have a count of their own.
    phone: String,
    count: u64,
    key: Option<String>,
    state: Option<KeyState>,
    text: Option<String>,
}

/// The page a phone opens from a QR code, and the only thing that answers it.
///
/// It exists from [`PhoneServer::start`] until [`PhoneServer::stop`], or until a form has arrived, and answers at
/// one address of the home network (`FREEZE.md` Amendments 14 and 16).
pub struct PhoneServer {
    link: String,
    task: JoinHandle<()>,
}

impl PhoneServer {
    pub async fn start(
        purpose: Purpose,
        address: Ipv4Addr,
        on_event: impl Fn(PhoneEvent) + Send + Sync + 'static,
    ) -> io::Result<Self> {
        let listener = TcpListener::bind((address, 0)).await?;
        let key = SetupKey::random();
        let link = format!("http://{}/#{}", listener.local_addr()?, key.as_text());
        let desk = Desk { purpose, key, counts: Mutex::default(), on_event: Box::new(on_event) };
        Ok(Self { link, task: tokio::spawn(listen(listener, Arc::new(desk))) })
    }

    /// `http://address:port/#key`. A browser never sends what is after the `#`.
    pub fn link(&self) -> &str {
        &self.link
    }

    /// Gives back a closed port, with every connection to it gone.
    pub async fn stop(self) {
        self.task.abort();
        let _ = self.task.await;
    }
}

struct Desk {
    purpose: Purpose,
    key: SetupKey,
    /// The last count heard from each phone.
    counts: Mutex<HashMap<String, u64>>,
    on_event: Box<dyn Fn(PhoneEvent) + Send + Sync>,
}

async fn listen(listener: TcpListener, desk: Arc<Desk>) {
    // Holds the connections, so that they end when this does. A browser opens some it may never use.
    let mut open = JoinSet::new();
    loop {
        tokio::select! {
            accepted = listener.accept() => match accepted {
                Ok((socket, _)) if open.len() < MAX_CONNECTIONS => drop(open.spawn(serve(socket, Arc::clone(&desk)))),
                Ok(_) => {}
                Err(_) => tokio::time::sleep(RETRY_AFTER).await,
            },
            // Heard after the answer is written, so the phone is told before the server goes.
            Some(Ok(Some(form))) = open.join_next(), if !open.is_empty() => {
                drop(open);
                drop(listener);
                (desk.on_event)(PhoneEvent::Setup { form });
                return;
            }
        }
    }
}

/// One connection, and the form that came by it.
async fn serve(socket: TcpStream, desk: Arc<Desk>) -> Option<SetupForm> {
    let _ = socket.set_nodelay(true);
    let received = OnceLock::new();
    let service = service_fn(|request| async {
        let (status, page) = desk.answer(request, &received).await;
        Ok::<_, Infallible>(send(status, page))
    });
    let _ = hyper::server::conn::http1::Builder::new()
        .timer(TokioTimer::new())
        .header_read_timeout(READ_TIMEOUT)
        .max_header_size(MAX_HEAD_BYTES)
        // A remote sends a press every few hundred milliseconds, and a form is sent once.
        .keep_alive(desk.purpose == Purpose::Remote)
        .serve_connection(TokioIo::new(socket), service)
        .await;
    received.into_inner()
}

impl Desk {
    async fn answer(&self, request: Request<Incoming>, received: &OnceLock<SetupForm>) -> (StatusCode, &'static str) {
        let is_root = request.uri().path() == "/";
        let method = request.method().clone();
        // Read whatever was asked, so that the answer is not lost with the connection.
        let body = Limited::new(request.into_body(), MAX_BODY_BYTES).collect();
        let Ok(Ok(body)) = tokio::time::timeout(READ_TIMEOUT, body).await else {
            return (StatusCode::BAD_REQUEST, "");
        };
        match (is_root, method) {
            (true, Method::GET) => (StatusCode::OK, self.page()),
            (true, Method::POST) => (self.receive(&body.to_bytes(), received), ""),
            _ => (StatusCode::NOT_FOUND, ""),
        }
    }

    fn page(&self) -> &'static str {
        match self.purpose {
            Purpose::Setup => SETUP_PAGE,
            Purpose::Remote => REMOTE_PAGE,
        }
    }

    fn receive(&self, sealed: &[u8], received: &OnceLock<SetupForm>) -> StatusCode {
        let Some(message) = self.key.open(sealed) else { return StatusCode::FORBIDDEN };
        match self.purpose {
            Purpose::Setup => match serde_json::from_slice::<SetupForm>(&message) {
                Err(_) => StatusCode::FORBIDDEN,
                Ok(form) if !form.is_complete() => StatusCode::UNPROCESSABLE_ENTITY,
                Ok(form) => {
                    let _ = received.set(form);
                    StatusCode::OK
                }
            },
            Purpose::Remote => match serde_json::from_slice::<Press>(&message) {
                Err(_) => StatusCode::FORBIDDEN,
                Ok(press) => self.press(press),
            },
        }
    }

    fn press(&self, press: Press) -> StatusCode {
        let event = match (press.key, press.state, press.text) {
            (None, None, None) => None,
            (Some(key), Some(state), None) if KEYS.contains(&key.as_str()) => Some(PhoneEvent::Key { key, state }),
            (None, None, Some(text)) => Some(PhoneEvent::Text { text }),
            _ => return StatusCode::UNPROCESSABLE_ENTITY,
        };
        // Held until the event is given on, so that two presses cannot pass each other.
        let mut counts = self.counts.lock().unwrap_or_else(|poisoned| poisoned.into_inner());
        let last = counts.get(&press.phone).copied();
        // Heard already. Somebody on the network is sending it again (AC-REMOTE-02).
        if last.is_some_and(|last| press.count <= last) {
            return StatusCode::CONFLICT;
        }
        if last.is_none() && (counts.len() >= MAX_PHONES || press.phone.len() > MAX_PHONE_NAME_BYTES) {
            return StatusCode::UNPROCESSABLE_ENTITY;
        }
        counts.insert(press.phone, press.count);
        if last.is_none() {
            (self.on_event)(PhoneEvent::Connected);
        }
        if let Some(event) = event {
            (self.on_event)(event);
        }
        StatusCode::OK
    }
}

fn send(status: StatusCode, page: &'static str) -> Response<Full<Bytes>> {
    let mut answer = Response::new(Full::from(page));
    *answer.status_mut() = status;
    answer.headers_mut().extend(HEADERS.map(|(name, value)| (name, HeaderValue::from_static(value))));
    answer
}
