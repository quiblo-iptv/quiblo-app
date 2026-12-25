/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
//! The window round the web app, and the few things a page cannot do for itself (`FREEZE.md` Amendment 15).
//!
//! `web/src/platform/desktop.ts` is the other half of every command here.

// No console behind the window.
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

#[cfg(windows)]
mod firewall;

use quiblo_bridge::phone::{PhoneServer, Purpose};
use quiblo_bridge::relay::Relay;
use quiblo_bridge::request::{Fetcher, Reason, Request};
use quiblo_bridge::{api_client, home_address, stream_client};
use serde::{Deserialize, Serialize};
use std::net::Ipv4Addr;
use tauri::async_runtime::{Mutex, block_on};
use tauri::ipc::Response;
use tauri::{AppHandle, Emitter, State, Url, WebviewWindow, WebviewWindowBuilder};

/// The page's own addresses, on Windows and on the others. In development it is Vite's.
const ORIGINS: &[&str] = &[
    "http://tauri.localhost",
    "tauri://localhost",
    #[cfg(debug_assertions)]
    "http://localhost:5173",
];

/// What to do about a computer whose web view is missing or half installed.
const NO_WEB_VIEW: &str = "https://github.com/quiblo-iptv/quiblo-app/blob/main/web/desktop/README.md#it-does-not-open";

/// Told to the page for each thing a phone sends.
const PHONE_EVENT: &str = "phone";

/// The one phone there is a code for.
#[derive(Default)]
struct Phone(Mutex<Option<PhoneServer>>);

#[tauri::command]
fn relays(relay: State<Relay>) -> Vec<String> {
    relay.bases()
}

/// The status and the address as JSON on a line, and the text after it. As bytes, because a guide is a hundred
/// megabytes and JSON would make a second hundred of it.
#[tauri::command]
async fn request(fetcher: State<'_, Fetcher>, id: u32, request: Request) -> Result<Response, Reason> {
    #[derive(Serialize)]
    struct Head {
        status: u16,
        url: String,
    }
    let answer = fetcher.get(id, request).await?;
    let mut bytes = serde_json::to_vec(&Head { status: answer.status, url: answer.url }).expect("two plain fields");
    bytes.reserve_exact(1 + answer.text.len());
    bytes.push(b'\n');
    bytes.extend_from_slice(answer.text.as_bytes());
    Ok(Response::new(bytes))
}

#[tauri::command]
fn cancel_request(fetcher: State<Fetcher>, id: u32) {
    fetcher.cancel(id);
}

/// Whether the system's firewall lets a phone in. Only Windows keeps one out without a question that can be answered.
#[tauri::command]
async fn phone_can_come() -> bool {
    // Without a home network there is something else to say first.
    #[cfg(windows)]
    if listening_address().is_some_and(|it| !it.is_loopback()) {
        return tauri::async_runtime::spawn_blocking(firewall::is_open).await.unwrap_or(true);
    }
    true
}

/// Has the system ask its owner to let phones in. Gives the answer when there is one.
#[tauri::command]
async fn let_phone_come() -> bool {
    #[cfg(windows)]
    return tauri::async_runtime::spawn_blocking(firewall::ask).await.unwrap_or(false);
    #[cfg(not(windows))]
    true
}

/// Gives the link for the QR code, and none when this computer is on no network a phone could be on.
#[tauri::command]
async fn start_phone(app: AppHandle, phone: State<'_, Phone>, purpose: Purpose) -> Result<Option<String>, String> {
    let mut current = phone.0.lock().await;
    if let Some(former) = current.take() {
        former.stop().await;
    }
    let Some(address) = listening_address() else { return Ok(None) };
    let server = PhoneServer::start(purpose, address, move |event| {
        // Fails only when the window is gone, and then there is nobody to tell.
        let _ = app.emit(PHONE_EVENT, event);
    })
    .await
    .map_err(|error| error.kind().to_string())?;
    Ok(Some(current.insert(server).link().to_owned()))
}

/// For trying the phone's page on the computer itself, where a firewall has no question to ask.
#[cfg(debug_assertions)]
fn listening_address() -> Option<Ipv4Addr> {
    std::env::var("QUIBLO_PHONE_ADDRESS").ok().and_then(|address| address.parse().ok()).or_else(home_address)
}

#[cfg(not(debug_assertions))]
fn listening_address() -> Option<Ipv4Addr> {
    home_address()
}

#[tauri::command]
async fn stop_phone(phone: State<'_, Phone>) -> Result<(), ()> {
    if let Some(server) = phone.0.lock().await.take() {
        server.stop().await;
    }
    Ok(())
}

/// In the system's browser, and nothing that is not a page: the system would run a file.
#[tauri::command]
async fn open_outside(url: Url) {
    if matches!(url.scheme(), "http" | "https") {
        let _ = open::that_detached(url.as_str());
    }
}

#[tauri::command]
fn toggle_full_screen(window: WebviewWindow) -> tauri::Result<()> {
    window.set_fullscreen(!window.is_fullscreen()?)
}

/// Whether the page draws the top of the window (`web/src/ui/frame.tsx`). On a Mac the system goes on doing it.
const HAS_OWN_FRAME: bool = !cfg!(target_os = "macos");

/// How the window is, for whoever draws its frame, and none where the system does.
#[tauri::command]
fn window_size(window: WebviewWindow) -> tauri::Result<Option<&'static str>> {
    Ok(if !HAS_OWN_FRAME {
        None
    } else if window.is_fullscreen()? {
        Some("full")
    } else if window.is_maximized()? {
        Some("maximized")
    } else {
        Some("normal")
    })
}

#[derive(Deserialize)]
#[serde(rename_all = "lowercase")]
enum FrameAction {
    Minimize,
    Maximize,
    Close,
    /// Until the button of the mouse is let go.
    Drag,
}

/// What somebody did with the frame.
#[tauri::command]
fn frame(window: WebviewWindow, action: FrameAction) -> tauri::Result<()> {
    match action {
        FrameAction::Minimize => window.minimize(),
        FrameAction::Maximize if window.is_maximized()? => window.unmaximize(),
        FrameAction::Maximize => window.maximize(),
        FrameAction::Close => window.close(),
        FrameAction::Drag => window.start_dragging(),
    }
}

#[tauri::command]
fn exit(app: AppHandle) {
    app.exit(0);
}

fn main() {
    #[cfg(windows)]
    if std::env::args().nth(1).as_deref() == Some(firewall::ARGUMENT) {
        std::process::exit(firewall::add_rule());
    }
    // There is no window to say it in, so without this the program would be opened and nothing would happen.
    if let Err(error) = tauri::webview_version() {
        eprintln!("No web view: {error}");
        let _ = open::that_detached(NO_WEB_VIEW);
        std::process::exit(1);
    }
    let relay = block_on(Relay::start(stream_client(), ORIGINS)).expect("a port on this computer");
    tauri::Builder::default()
        .manage(relay)
        .manage(Fetcher::new(api_client()))
        .manage(Phone::default())
        .invoke_handler(tauri::generate_handler![
            relays,
            request,
            cancel_request,
            phone_can_come,
            let_phone_come,
            start_phone,
            stop_phone,
            open_outside,
            toggle_full_screen,
            window_size,
            frame,
            exit
        ])
        .setup(|app| {
            let window = &app.config().app.windows[0];
            WebviewWindowBuilder::from_config(app.handle(), window)?.decorations(!HAS_OWN_FRAME).build()?;
            Ok(())
        })
        .run(tauri::generate_context!())
        .expect("a window");
}
