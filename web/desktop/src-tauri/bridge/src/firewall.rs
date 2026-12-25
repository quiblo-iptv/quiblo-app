/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
//! Reading the rules of the Windows firewall (FEAT-050). What asks Windows for one is in the program itself.

const TCP: &str = "6";

/// Whether [rules] let a phone in the same home reach [program], on whatever network this computer is on tomorrow.
///
/// They are lines of the registry, and the only form of them that is not in the language of the computer:
/// `v2.33|Action=Allow|Active=TRUE|Dir=In|Protocol=6|Profile=Public|App=C:\…\quiblo.exe|Name=Quiblo|`.
///
/// One that blocks wins over all that allow, and Windows writes one when its own question is closed without a yes.
/// One for a single kind of network is not enough: on the other kind Windows neither lets a phone in nor asks again.
pub fn lets_phones_in<'a>(rules: impl IntoIterator<Item = &'a str>, program: &str) -> bool {
    let program = program.to_lowercase();
    let mut is_allowed = false;
    for rule in rules.into_iter().map(Rule).filter(|it| it.is_for(&program)) {
        match rule.first("Action") {
            Some("Allow") => is_allowed |= rule.is_for_every_home(),
            Some("Block") => return false,
            _ => {}
        }
    }
    is_allowed
}

#[derive(Clone, Copy)]
struct Rule<'a>(&'a str);

impl<'a> Rule<'a> {
    fn all(self, name: &'a str) -> impl Iterator<Item = &'a str> {
        self.0
            .split('|')
            .filter_map(|it| it.split_once('='))
            .filter(move |(key, _)| *key == name)
            .map(|(_, value)| value)
    }

    fn first(self, name: &'a str) -> Option<&'a str> {
        self.all(name).next()
    }

    fn is_for(self, program: &str) -> bool {
        self.first("App").is_some_and(|it| it.to_lowercase() == program)
            && self.first("Active") == Some("TRUE")
            && self.first("Dir") == Some("In")
            && self.first("Protocol").is_none_or(|it| it == TCP)
    }

    /// A rule that names no kind of network is for all of them. The port is another at each start.
    fn is_for_every_home(self) -> bool {
        let is_for = |kind| self.first("Profile").is_none() || self.all("Profile").any(|it| it == kind);
        let mut addresses = self.all("RA4").peekable();
        is_for("Private")
            && is_for("Public")
            && self.first("LPort").is_none()
            && (addresses.peek().is_none() || addresses.any(|it| it == "LocalSubnet"))
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const PROGRAM: &str = r"C:\Users\Zoë\AppData\Local\Quiblo\quiblo.exe";
    const OURS: &str = r"v2.33|Action=Allow|Active=TRUE|Dir=In|Protocol=6|RA4=LocalSubnet|RA6=LocalSubnet|App=C:\Users\Zoë\AppData\Local\Quiblo\quiblo.exe|Name=Quiblo|";
    /// As Windows writes them after its own question, in small letters.
    const YES: &str = r"v2.10|Action=Allow|Active=TRUE|Dir=In|Protocol=6|Profile=Public|App=C:\users\zoë\appdata\local\quiblo\quiblo.exe|Name=quiblo.exe|Defer=User|";
    const NO: &str = r"v2.10|Action=Block|Active=TRUE|Dir=In|Protocol=6|Profile=Public|App=C:\users\zoë\appdata\local\quiblo\quiblo.exe|Name=quiblo.exe|Defer=User|";

    fn let_in(rules: &[&str]) -> bool {
        lets_phones_in(rules.iter().copied(), PROGRAM)
    }

    #[test]
    fn the_rule_this_program_asks_for_is_enough() {
        assert!(let_in(&[OURS]));
        assert!(!let_in(&[]));
    }

    #[test]
    fn one_that_blocks_wins() {
        assert!(!let_in(&[OURS, NO]));
        assert!(!let_in(&[NO, OURS]));
        assert!(let_in(&[OURS, &NO.replace("TRUE", "FALSE")]));
    }

    #[test]
    fn a_yes_for_one_kind_of_network_is_not_a_yes_for_the_other() {
        assert!(!let_in(&[YES]));
        assert!(let_in(&[&YES.replace("Profile=Public", "Profile=Private|Profile=Public")]));
    }

    #[test]
    fn rules_for_something_else_say_nothing() {
        for (from, to) in [
            ("quiblo.exe", "other.exe"),
            ("Dir=In", "Dir=Out"),
            ("Protocol=6", "Protocol=17"),
            ("Protocol=6", "Protocol=6|LPort=80"),
            ("RA4=LocalSubnet", "RA4=192.0.2.1"),
        ] {
            assert!(!let_in(&[&OURS.replace(from, to)]), "{to}");
        }
        assert!(!let_in(&["", "v2.33", "App", OURS.trim_start_matches("v2.33|Action=Allow|")]));
        assert!(let_in(&[OURS, &NO.replace("Protocol=6", "Protocol=17")]));
    }
}
