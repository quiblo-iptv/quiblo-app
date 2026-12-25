/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
//! Makes the two pages a phone can be given.
//!
//! The page that sets the program up is the Android television app's own file, with that app's own words, so that
//! there is one of it. The remote's page is here, and takes the sealing from the other. A computer is not a
//! television, so the sentences that say which it is are in `pages/words.json`, with all of the remote's.

use serde_json::{Map, Value};
use std::path::{Path, PathBuf};
use std::{env, fs};

const SETUP_PAGE: &str = "app-tv/src/main/res/raw/tv_setup_page.html";
const STRINGS: &str = "app-tv/src/main/res/values/strings.xml";
const KEY_LINK: &str = "feature/designsystem/src/main/kotlin/dev/quiblo/designsystem/OpenLink.kt";

/// `WORDS` in `SetupPage.kt`, without what `words.json` says instead.
const WORDS: [(&str, &str); 12] = [
    ("source_title", "tv_setup_page_source_title"),
    ("source_hint", "tv_sources_form_hint"),
    ("name", "tv_sources_name"),
    ("url", "tv_sources_url"),
    ("username", "tv_sources_username"),
    ("password", "tv_sources_password"),
    ("show_password", "tv_setup_page_show_password"),
    ("key_title", "tv_setup_page_key_title"),
    ("key_hint", "tv_setup_page_key_hint"),
    ("key_link", "tv_setup_page_key_link"),
    ("key", "tv_setup_page_key"),
    ("save", "tv_setup_page_save"),
];

/// What the script says later, by itself. `SCRIPT_WORDS` in `SetupPage.kt`.
const SCRIPT_WORDS: [(&str, &str); 2] =
    [("sending", "tv_setup_page_sending"), ("incomplete", "tv_setup_page_incomplete")];

fn main() {
    let here = PathBuf::from(env::var_os("CARGO_MANIFEST_DIR").unwrap());
    let repository = here.ancestors().nth(4).expect("this is web/desktop/src-tauri/bridge");
    let pages = here.join("../pages");
    let out = PathBuf::from(env::var_os("OUT_DIR").unwrap());

    let setup = read(&repository.join(SETUP_PAGE));
    let words: Value = serde_json::from_str(&read(&pages.join("words.json"))).expect("words.json");
    fs::write(out.join("setup.html"), setup_page(&setup, repository, &words["setup"])).unwrap();
    fs::write(out.join("remote.html"), remote_page(&read(&pages.join("remote.html")), &setup, &words["remote"]))
        .unwrap();
}

fn setup_page(page: &str, repository: &Path, ours: &Value) -> String {
    let strings = read(&repository.join(STRINGS));
    let mut words = ours.as_object().expect("the words of the setup page").clone();
    for (name, resource) in WORDS.iter().chain(&SCRIPT_WORDS) {
        words.insert(name.to_string(), android_string(&strings, resource).into());
    }
    words.insert("key_url".into(), key_url(&read(&repository.join(KEY_LINK))).into());
    fill(page, &words)
}

fn remote_page(page: &str, setup: &str, words: &Value) -> String {
    let start = setup.find("// Sealing").expect("the sealing in the setup page");
    let end = start + setup[start..].find("</script>").expect("the end of the sealing");
    // First, because a script has braces of its own.
    let page = fill(page, words.as_object().expect("the words of the remote's page"));
    page.replace("/* the sealing of the setup page */", &setup[start..end])
}

/// Puts [words] where the braces are, and all of them in the page's `words` for its script.
///
/// A name nobody filled in is a mistake in a page, so it ends the build.
fn fill(page: &str, words: &Map<String, Value>) -> String {
    let mut filled = String::new();
    let mut rest = page;
    while let Some((before, after)) = rest.split_once("{{") {
        let (name, after) = after.split_once("}}").expect("braces that are closed");
        filled.push_str(before);
        filled.push_str(&match name {
            "language" => "en".into(),
            "direction" => "ltr".into(),
            // Safe inside a script element, where the only thing that can end it early is a `<`.
            "words" => serde_json::to_string(words).unwrap().replace('<', "\\u003c"),
            _ => as_html(words.get(name).and_then(Value::as_str).unwrap_or_else(|| panic!("no word for {name}"))),
        });
        rest = after;
    }
    filled + rest
}

fn as_html(text: &str) -> String {
    text.replace('&', "&amp;").replace('<', "&lt;").replace('>', "&gt;").replace('"', "&quot;")
}

/// Enough of an Android string resource for one line of words.
fn android_string(strings: &str, name: &str) -> String {
    let start = format!("<string name=\"{name}\">");
    let (_, after) = strings.split_once(&start).unwrap_or_else(|| panic!("no string {name}"));
    let (text, _) = after.split_once("</string>").expect("a string that ends");
    assert!(!text.contains("television"), "{name} says it is a television, so it belongs in words.json");
    text.replace("\\'", "'").replace("\\\"", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
}

fn key_url(kotlin: &str) -> String {
    let (_, after) = kotlin.split_once("const val TMDB_API_KEY_URL = \"").expect("the address of the key page");
    let address = after.split('"').next().unwrap();
    if address.contains("://") { address.into() } else { format!("https://{address}") }
}

fn read(path: &Path) -> String {
    println!("cargo::rerun-if-changed={}", path.display());
    fs::read_to_string(path).unwrap_or_else(|error| panic!("{}: {error}", path.display()))
}
