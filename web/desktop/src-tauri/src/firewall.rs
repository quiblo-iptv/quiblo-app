/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
//! Letting a phone in past the Windows firewall, from inside the program (FEAT-050).
//!
//! Only an administrator may add a rule. So the program starts itself once more with [`ARGUMENT`], Windows asks its
//! owner about that by the program's own name, and the second one adds the rule and ends.
use quiblo_bridge::firewall::lets_phones_in;
use std::env::{current_exe, var_os};
use std::os::windows::process::CommandExt;
use std::path::{Path, PathBuf};
use std::process::Command;
use windows_registry::LOCAL_MACHINE;

/// What the second start of the program is told, and it does nothing else.
pub const ARGUMENT: &str = "--let-phones-in";

const POLICY: &str = r"SYSTEM\CurrentControlSet\Services\SharedAccess\Parameters\FirewallPolicy";
const CREATE_NO_WINDOW: u32 = 0x0800_0000;

/// Whether a phone can reach this program. What cannot be read counts as yes, and Windows then asks in its own way.
pub fn is_open() -> bool {
    let Ok(program) = current_exe() else { return true };
    if !is_on("StandardProfile") && !is_on("PublicProfile") {
        return true;
    }
    let Ok(rules) = LOCAL_MACHINE
        .open(format!(r"{POLICY}\FirewallRules"))
        .and_then(|key| Ok(key.values()?.filter_map(|(_, value)| String::try_from(value).ok()).collect::<Vec<_>>()))
    else {
        return true;
    };
    lets_phones_in(rules.iter().map(String::as_str), &program.to_string_lossy())
}

fn is_on(profile: &str) -> bool {
    LOCAL_MACHINE
        .open(format!(r"{POLICY}\{profile}"))
        .and_then(|key| key.get_u32("EnableFirewall"))
        .is_ok_and(|it| it != 0)
}

/// Has Windows ask for the rule, waits for the answer, and says whether a phone can reach the program now.
pub fn ask() -> bool {
    if let Ok(program) = current_exe() {
        // A no is an error here. What counts is the rule.
        let _ = runas::Command::new(program).arg(ARGUMENT).show(false).status();
    }
    is_open()
}

/// The second start, as an administrator. Gives the code to end with.
pub fn add_rule() -> i32 {
    let (Ok(program), Some(windows)) = (current_exe(), var_os("SystemRoot")) else { return 1 };
    let netsh = PathBuf::from(windows).join(r"System32\netsh.exe");
    // Windows wrote one that blocks if its own question was ever closed without a yes, and that one would win.
    run(&netsh, &["delete", "rule", "name=all", "dir=in"], &program);
    let rule =
        ["add", "rule", "name=Quiblo", "dir=in", "action=allow", "protocol=TCP", "remoteip=localsubnet", "profile=any"];
    i32::from(!run(&netsh, &rule, &program))
}

fn run(netsh: &Path, rule: &[&str], program: &Path) -> bool {
    Command::new(netsh)
        .args(["advfirewall", "firewall"])
        .args(rule)
        .arg(format!("program={}", program.display()))
        .creation_flags(CREATE_NO_WINDOW)
        .status()
        .is_ok_and(|it| it.success())
}
