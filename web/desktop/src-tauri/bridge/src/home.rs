/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
use netdev::interface::types::InterfaceType;
use std::net::Ipv4Addr;

/// One way this computer is connected.
struct Connection {
    is_wireless: bool,
    has_router: bool,
    addresses: Vec<Ipv4Addr>,
}

/// The address a phone in the same home can reach this computer at, or none when there is no such address.
///
/// `HomeAddress.kt`, with one thing more to choose by. A computer has networks a television has not: those of
/// virtual machines, which lead a phone nowhere and have no router in them. So one with a router is taken first,
/// and a cable before Wi-Fi only because one has to be.
pub fn home_address() -> Option<Ipv4Addr> {
    choose(
        netdev::get_interfaces()
            .into_iter()
            .filter(|it| it.is_up() && !it.is_loopback() && !it.is_point_to_point() && !it.is_tun())
            .filter(|it| !matches!(it.if_type, InterfaceType::Tunnel | InterfaceType::Ppp))
            .map(|it| Connection {
                is_wireless: it.if_type == InterfaceType::Wireless80211,
                has_router: it.gateway.is_some_and(|gateway| !gateway.ipv4.is_empty()),
                addresses: it.ipv4.iter().map(|net| net.addr()).collect(),
            }),
    )
}

fn choose(connections: impl Iterator<Item = Connection>) -> Option<Ipv4Addr> {
    connections
        .filter_map(|it| {
            let address = it.addresses.iter().copied().find(Ipv4Addr::is_private)?;
            Some((!it.has_router, it.is_wireless, address))
        })
        .min_by_key(|(no_router, is_wireless, _)| (*no_router, *is_wireless))
        .map(|(_, _, address)| address)
}

#[cfg(test)]
mod tests {
    use super::*;

    const CABLE: Ipv4Addr = Ipv4Addr::new(192, 168, 1, 20);
    const WIFI: Ipv4Addr = Ipv4Addr::new(192, 168, 1, 21);
    const VIRTUAL: Ipv4Addr = Ipv4Addr::new(172, 24, 0, 1);
    const PUBLIC: Ipv4Addr = Ipv4Addr::new(203, 0, 113, 7);

    fn connection(is_wireless: bool, has_router: bool, addresses: &[Ipv4Addr]) -> Connection {
        Connection { is_wireless, has_router, addresses: addresses.to_vec() }
    }

    #[test]
    fn the_one_with_a_router_is_taken_and_a_cable_before_wifi() {
        let wifi = || connection(true, true, &[WIFI]);
        let cable = || connection(false, true, &[CABLE]);
        let machine = || connection(false, false, &[VIRTUAL]);

        assert_eq!(choose([wifi(), cable()].into_iter()), Some(CABLE));
        assert_eq!(choose([machine(), wifi()].into_iter()), Some(WIFI));
        assert_eq!(choose([machine()].into_iter()), Some(VIRTUAL));
    }

    #[test]
    fn an_address_that_can_be_reached_from_outside_is_never_given() {
        assert_eq!(choose([connection(false, true, &[PUBLIC])].into_iter()), None);
        assert_eq!(choose([connection(false, true, &[PUBLIC, CABLE])].into_iter()), Some(CABLE));
        assert_eq!(choose([].into_iter()), None);
    }
}
