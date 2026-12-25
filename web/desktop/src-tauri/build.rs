/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
use tauri_build::{AppManifest, Attributes};

/// Named here, so that the page may call these and `capabilities/main.json` has to say so.
const COMMANDS: &[&str] = &[
    "relays",
    "request",
    "cancel_request",
    "phone_can_come",
    "let_phone_come",
    "start_phone",
    "stop_phone",
    "has_remote",
    "open_remote",
    "close_remote",
    "wait_for_phone",
    "answer_phone",
    "forget_phone",
    "open_outside",
    "toggle_full_screen",
    "window_size",
    "frame",
    "exit",
];

fn main() {
    // `tauri.conf.json` takes the version from it.
    println!("cargo::rerun-if-changed=../../package.json");
    tauri_build::try_build(Attributes::new().app_manifest(AppManifest::new().commands(COMMANDS)))
        .expect("the configuration of the program");
}
