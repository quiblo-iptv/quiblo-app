/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
use crate::client::is_web;
use crate::key::random_text;
use base64::Engine;
use base64::engine::general_purpose::URL_SAFE_NO_PAD;
use hyper::body::Incoming;
use hyper::header::{self, HeaderMap, HeaderName, HeaderValue};
use hyper::service::service_fn;
use hyper::{Method, Request, Response, StatusCode};
use hyper_util::rt::{TokioIo, TokioTimer};
use reqwest::{Body, Client, Url};
use std::convert::Infallible;
use std::io;
use std::net::{Ipv4Addr, SocketAddr};
use std::sync::Arc;
use std::time::Duration;
use tokio::net::{TcpListener, TcpStream};

/// The address an answer came from in the end, which is what the ones inside a playlist are relative to.
const FINAL_URL: HeaderName = HeaderName::from_static("x-quiblo-url");
/// What the page may read of an answer. The rest of it is nobody's business but the web view's.
const EXPOSED: &str = "X-Quiblo-Url, Content-Length, Content-Range, Accept-Ranges";

const ASKED: [HeaderName; 2] = [header::RANGE, header::IF_RANGE];
const ANSWERED: [HeaderName; 5] = [
    header::CONTENT_TYPE,
    header::CONTENT_LENGTH,
    header::CONTENT_RANGE,
    header::CONTENT_ENCODING,
    header::ACCEPT_RANGES,
];

/// A browser opens six connections to one address and no more. Every provider would share them here, and six
/// pictures from a host that has gone away would keep a film from starting. So there are several addresses, and the
/// page sends each host to one of them.
const LANES: usize = 8;
const HEAD_TIMEOUT: Duration = Duration::from_secs(30);
const RETRY_AFTER: Duration = Duration::from_millis(100);

/// Streams and pictures for the program's own window (`FREEZE.md` Amendment 15).
///
/// A web view gives a page nothing from another host, so the program fetches it and gives it to the page from
/// this computer's loopback address. The addresses have a key in them, made at each launch, and whoever does not
/// have it is told there is nothing here (AC-WEB-05).
pub struct Relay {
    addresses: Vec<SocketAddr>,
    key: String,
}

struct Lane {
    client: Client,
    /// The only pages that may read an answer: the program's own.
    origins: Arc<[HeaderValue]>,
    host: String,
    prefix: String,
}

impl Relay {
    /// Listens for as long as the runtime it is started on lives, which is as long as the window does.
    pub async fn start(client: Client, origins: &[&'static str]) -> io::Result<Self> {
        let key = random_text();
        let origins: Arc<[HeaderValue]> = origins.iter().map(|it| HeaderValue::from_static(it)).collect();
        let mut addresses = Vec::with_capacity(LANES);
        for _ in 0..LANES {
            let listener = TcpListener::bind((Ipv4Addr::LOCALHOST, 0)).await?;
            let address = listener.local_addr()?;
            addresses.push(address);
            let lane = Lane {
                client: client.clone(),
                origins: Arc::clone(&origins),
                host: address.to_string(),
                prefix: format!("/{key}/"),
            };
            tokio::spawn(listen(listener, Arc::new(lane)));
        }
        Ok(Self { addresses, key })
    }

    /// What an address in base64url is written after.
    pub fn bases(&self) -> Vec<String> {
        self.addresses.iter().map(|address| format!("http://{address}/{}/", self.key)).collect()
    }
}

async fn listen(listener: TcpListener, lane: Arc<Lane>) {
    loop {
        match listener.accept().await {
            Ok((socket, _)) => drop(tokio::spawn(serve(socket, Arc::clone(&lane)))),
            // Out of sockets, most likely. They come back.
            Err(_) => tokio::time::sleep(RETRY_AFTER).await,
        }
    }
}

async fn serve(socket: TcpStream, lane: Arc<Lane>) {
    let _ = socket.set_nodelay(true);
    let service = service_fn(|request| {
        let lane = Arc::clone(&lane);
        async move { Ok::<_, Infallible>(lane.answer(request).await) }
    });
    // When the page goes away this ends, and everything it was fetching ends with it.
    let _ = hyper::server::conn::http1::Builder::new()
        .timer(TokioTimer::new())
        .header_read_timeout(HEAD_TIMEOUT)
        .serve_connection(TokioIo::new(socket), service)
        .await;
}

impl Lane {
    async fn answer(&self, request: Request<Incoming>) -> Response<Body> {
        let origin = request.headers().get(header::ORIGIN);
        let Some(target) = self.target(&request).filter(|_| origin.is_none_or(|it| self.origins.contains(it))) else {
            return empty(StatusCode::NOT_FOUND);
        };
        let mut answer = match *request.method() {
            Method::OPTIONS => preflight(),
            Method::GET => self.fetch(target, request.headers()).await,
            _ => empty(StatusCode::METHOD_NOT_ALLOWED),
        };
        if let Some(origin) = origin {
            let headers = answer.headers_mut();
            headers.insert(header::ACCESS_CONTROL_ALLOW_ORIGIN, origin.clone());
            headers.insert(header::ACCESS_CONTROL_EXPOSE_HEADERS, HeaderValue::from_static(EXPOSED));
            headers.insert(header::VARY, HeaderValue::from_static("Origin"));
        }
        answer
    }

    /// The address that was asked for, or none for anybody without the key.
    ///
    /// The host is looked at as well: a page elsewhere can have its own name lead to this computer, and it would
    /// then ask under that name.
    fn target(&self, request: &Request<Incoming>) -> Option<Url> {
        if request.headers().get(header::HOST)?.as_bytes() != self.host.as_bytes() {
            return None;
        }
        let (prefix, address) = request.uri().path().split_at_checked(self.prefix.len())?;
        if !is_same(prefix.as_bytes(), self.prefix.as_bytes()) {
            return None;
        }
        let address = String::from_utf8(URL_SAFE_NO_PAD.decode(address).ok()?).ok()?;
        Url::parse(&address).ok().filter(is_web)
    }

    /// An answer without an `X-Quiblo-Url` is this program's own: nobody else answered.
    async fn fetch(&self, target: Url, asked: &HeaderMap) -> Response<Body> {
        let sent = self.client.get(target).headers(only(asked, &ASKED)).send().await;
        let upstream = match sent {
            Ok(upstream) => upstream,
            Err(error) if error.is_timeout() => return empty(StatusCode::GATEWAY_TIMEOUT),
            Err(_) => return empty(StatusCode::BAD_GATEWAY),
        };
        let mut headers = only(upstream.headers(), &ANSWERED);
        headers.insert(header::CACHE_CONTROL, HeaderValue::from_static("no-store"));
        if let Ok(url) = HeaderValue::try_from(upstream.url().as_str()) {
            headers.insert(FINAL_URL, url);
        }
        let mut answer = Response::new(Body::default());
        *answer.status_mut() = upstream.status();
        *answer.headers_mut() = headers;
        *answer.body_mut() = upstream.into();
        answer
    }
}

fn empty(status: StatusCode) -> Response<Body> {
    let mut answer = Response::new(Body::default());
    *answer.status_mut() = status;
    answer
}

/// A web view asks first when a page wants a range, and again because this is the computer's own address.
fn preflight() -> Response<Body> {
    let mut answer = empty(StatusCode::NO_CONTENT);
    let headers = answer.headers_mut();
    headers.insert(header::ACCESS_CONTROL_ALLOW_METHODS, HeaderValue::from_static("GET"));
    headers.insert(header::ACCESS_CONTROL_ALLOW_HEADERS, HeaderValue::from_static("Range, If-Range"));
    headers.insert(header::ACCESS_CONTROL_MAX_AGE, HeaderValue::from_static("7200"));
    headers.insert(HeaderName::from_static("access-control-allow-private-network"), HeaderValue::from_static("true"));
    answer
}

fn only(headers: &HeaderMap, wanted: &[HeaderName]) -> HeaderMap {
    wanted.iter().filter_map(|name| Some((name.clone(), headers.get(name)?.clone()))).collect()
}

/// Takes as long for a key that is nearly right as for one that is not at all.
fn is_same(one: &[u8], other: &[u8]) -> bool {
    one.len() == other.len() && one.iter().zip(other).fold(0, |different, (a, b)| different | (a ^ b)) == 0
}
